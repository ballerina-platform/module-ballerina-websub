/*
 * Copyright (c) 2026, WSO2 LLC. (https://www.wso2.com).
 *
 * WSO2 LLC. licenses this file to you under the Apache License,
 * Version 2.0 (the "License"); you may not use this file except
 * in compliance with the License.
 * You may obtain a copy of the License at
 *
 *    http://www.apache.org/licenses/LICENSE-2.0
 *
 * Unless required by applicable law or agreed to in writing,
 * software distributed under the License is distributed on an
 * "AS IS" BASIS, WITHOUT WARRANTIES OR CONDITIONS OF ANY
 * KIND, either express or implied. See the License for the
 * specific language governing permissions and limitations
 * under the License.
 */

package io.ballerina.stdlib.websub.observability;

import io.ballerina.runtime.api.utils.TypeUtils;
import io.ballerina.runtime.api.values.BError;
import io.ballerina.runtime.observability.ObserveUtils;
import io.ballerina.runtime.observability.ObserverContext;
import io.ballerina.runtime.observability.metrics.PolledGauge;

import java.time.Duration;
import java.time.Instant;
import java.util.Locale;
import java.util.concurrent.ScheduledFuture;

import static io.ballerina.stdlib.websub.observability.WebSubObservabilityConstants.NONE;

/**
 * {@code WebSubEventObserver} records the {@code event_*} metrics of one subscriber service and its subscription.
 */
public final class WebSubEventObserver {

    private enum LinkState { NONE, ACTIVE, EXPIRED, CLOSED }

    private final boolean enabled;

    private volatile String serverAddress = NONE;
    private volatile String serverPort = NONE;
    private volatile String destination = NONE;

    private LinkState linkState = LinkState.NONE;
    // null when the hub granted no lease
    private volatile Instant expiresAt;
    // the tags event_links_active was incremented with, so the same series is decremented
    private WebSubEventObserverContext linkContext;
    private PolledGauge expiryGauge;
    private ScheduledFuture<?> expiryCheck;

    WebSubEventObserver(boolean enabled) {
        this.enabled = enabled;
    }

    public static WebSubEventObserver create() {
        return new WebSubEventObserver(ObserveUtils.isMetricsEnabled());
    }

    String getServerAddress() {
        return serverAddress;
    }

    String getServerPort() {
        return serverPort;
    }

    String getDestination() {
        return destination;
    }

    public void target(String hubUrl, String topic) {
        String[] server = parseHub(hubUrl);
        String template = destinationTemplate(topic);
        synchronized (this) {
            if (server[0].equals(serverAddress) && server[1].equals(serverPort) && template.equals(destination)) {
                return;
            }
            serverAddress = server[0];
            serverPort = server[1];
            destination = template;
            if (enabled && linkState == LinkState.ACTIVE) {
                WebSubMetricsUtil.reportLinksActive(linkContext, -1);
                linkContext = context();
                WebSubMetricsUtil.reportLinksActive(linkContext, 1);
                registerExpiryGauge();
            }
        }
    }

    public void received(long bytes) {
        if (!enabled) {
            return;
        }
        WebSubMetricsUtil.reportEventStage(context(), WebSubObservabilityConstants.STAGE_RECEIVED,
                WebSubObservabilityConstants.OUTCOME_SUCCESS, NONE, NONE);
        WebSubMetricsUtil.reportBytesTransferred(context(), bytes);
    }

    public void discarded(String reason) {
        if (!enabled) {
            return;
        }
        WebSubMetricsUtil.reportEventStage(context(), WebSubObservabilityConstants.STAGE_RECEIVED,
                WebSubObservabilityConstants.OUTCOME_SKIPPED, reason, NONE);
    }

    public void settled(int statusCode, boolean dispatched) {
        if (!enabled) {
            return;
        }
        WebSubMetricsUtil.reportEventStage(context(), WebSubObservabilityConstants.STAGE_SETTLED,
                outcomeOf(statusCode), NONE,
                dispatched ? WebSubObservabilityConstants.HANDLER_ON_EVENT_NOTIFICATION : NONE);
    }

    // The hub delivers again after a server error or when no response arrives (status code 0)
    static String outcomeOf(int statusCode) {
        if (statusCode >= 200 && statusCode < 300) {
            return WebSubObservabilityConstants.OUTCOME_ACCEPTED;
        }
        if (statusCode >= 400 && statusCode < 500) {
            return WebSubObservabilityConstants.OUTCOME_REJECTED;
        }
        return WebSubObservabilityConstants.OUTCOME_RELEASED;
    }

    public void subscriptionRequest(String operation, long startNanos, Object error) {
        if (!enabled) {
            return;
        }
        WebSubMetricsUtil.reportInternalOperationDuration(context(), operation, errorType(error),
                (System.nanoTime() - startNanos) / 1_000_000_000.0);
    }

    public synchronized void verified(Long leaseSeconds) {
        if (!enabled) {
            return;
        }
        boolean cameUp = verify(Instant.now(), leaseSeconds);
        if (linkState != LinkState.ACTIVE) {
            return;
        }
        if (cameUp) {
            linkContext = context();
            WebSubMetricsUtil.reportLinksActive(linkContext, 1);
        }
        registerExpiryGauge();
        LeaseScheduler.cancel(expiryCheck);
        expiryCheck = null;
        Instant deadline = expiresAt;
        if (deadline != null) {
            expiryCheck = LeaseScheduler.schedule(this::expireIfLapsed,
                    Duration.between(Instant.now(), deadline).toMillis() + 1);
        }
    }

    // Returns whether the subscription came up with this verification. A verification of an active subscription,
    // which only the hub can start, resets the lease without a transition.
    synchronized boolean verify(Instant now, Long leaseSeconds) {
        if (linkState == LinkState.CLOSED) {
            return false;
        }
        boolean cameUp = linkState != LinkState.ACTIVE;
        linkState = LinkState.ACTIVE;
        expiresAt = leaseSeconds != null && leaseSeconds > 0 ? now.plusSeconds(leaseSeconds) : null;
        return cameUp;
    }

    private synchronized void expireIfLapsed() {
        if (expireIfLapsed(Instant.now())) {
            WebSubMetricsUtil.reportLinksActive(linkContext, -1);
            WebSubMetricsUtil.reportLinkTransition(context(), WebSubObservabilityConstants.TRANSITION_EXPIRED, NONE);
        }
    }

    synchronized boolean expireIfLapsed(Instant now) {
        Instant deadline = expiresAt;
        if (linkState != LinkState.ACTIVE || deadline == null || now.isBefore(deadline)) {
            return false;
        }
        linkState = LinkState.EXPIRED;
        return true;
    }

    public synchronized void ended() {
        if (!enabled || linkState == LinkState.CLOSED) {
            return;
        }
        takeDown();
        linkState = LinkState.NONE;
    }

    public synchronized void closed() {
        if (!enabled || linkState == LinkState.CLOSED) {
            return;
        }
        takeDown();
        linkState = LinkState.CLOSED;
    }

    private void takeDown() {
        if (linkState == LinkState.ACTIVE) {
            WebSubMetricsUtil.reportLinksActive(linkContext, -1);
        }
        LeaseScheduler.cancel(expiryCheck);
        expiryCheck = null;
        WebSubMetricsUtil.unregister(expiryGauge);
        expiryGauge = null;
        expiresAt = null;
    }

    synchronized boolean isLinkActive() {
        return linkState == LinkState.ACTIVE;
    }

    double expirySeconds() {
        return expirySeconds(Instant.now());
    }

    // Negative once the lease has run out, NaN when the hub granted none
    double expirySeconds(Instant now) {
        Instant deadline = expiresAt;
        return deadline == null ? Double.NaN : Duration.between(now, deadline).toMillis() / 1000.0;
    }

    private void registerExpiryGauge() {
        WebSubMetricsUtil.unregister(expiryGauge);
        expiryGauge = expiresAt == null ? null
                : WebSubMetricsUtil.registerLinkExpiry(context(), this, WebSubEventObserver::expirySeconds);
    }

    // The runtime reads these tags when it records the handler run
    void tagRuntimeContext(ObserverContext context, String handlerName) {
        if (context == null) {
            return;
        }
        context.addTag(WebSubObservabilityConstants.TAG_MODULE, WebSubObservabilityConstants.MODULE_WEBSUB);
        context.addTag(WebSubObservabilityConstants.TAG_PROTOCOL, WebSubObservabilityConstants.PROTOCOL_HTTP_WEBHOOK);
        context.addTag(WebSubObservabilityConstants.TAG_TYPE, WebSubObservabilityConstants.TYPE_LISTENER);
        context.addTag(WebSubObservabilityConstants.TAG_DESTINATION_TEMPLATE, destination);
        context.addTag(WebSubObservabilityConstants.TAG_HANDLER_NAME, handlerName);
        String instanceUrl = WebSubMetricsUtil.getInstanceUrl();
        if (instanceUrl != null) {
            context.addTag(WebSubObservabilityConstants.TAG_INSTANCE_URL, instanceUrl);
        }
    }

    private WebSubEventObserverContext context() {
        return new WebSubEventObserverContext(serverAddress, serverPort, destination);
    }

    static String errorType(Object error) {
        if (error == null) {
            return NONE;
        }
        if (error instanceof BError bError) {
            String name = TypeUtils.getType(bError).getName();
            return name == null || name.isEmpty() ? WebSubObservabilityConstants.OTHER_ERROR : name;
        }
        if (error instanceof Throwable) {
            String name = error.getClass().getSimpleName();
            return name.isEmpty() ? WebSubObservabilityConstants.OTHER_ERROR : name;
        }
        return WebSubObservabilityConstants.OTHER_ERROR;
    }

    // User information in the URL is never read
    static String[] parseHub(String hubUrl) {
        if (hubUrl == null || hubUrl.isBlank()) {
            return new String[]{NONE, NONE};
        }
        String url = hubUrl.trim();
        String port = WebSubObservabilityConstants.PORT_HTTP;
        int scheme = url.indexOf("://");
        if (scheme >= 0) {
            if ("https".equalsIgnoreCase(url.substring(0, scheme))) {
                port = WebSubObservabilityConstants.PORT_HTTPS;
            }
            url = url.substring(scheme + 3);
        }
        String host = authorityOf(url);
        if (host.startsWith("[")) {
            int end = host.indexOf(']');
            if (end > 0 && host.length() > end + 2 && host.charAt(end + 1) == ':') {
                port = host.substring(end + 2);
            }
            host = end > 0 ? host.substring(0, end + 1) : host;
        } else {
            int colon = host.lastIndexOf(':');
            if (colon >= 0) {
                if (colon < host.length() - 1) {
                    port = host.substring(colon + 1);
                }
                host = host.substring(0, colon);
            }
        }
        return host.isEmpty() ? new String[]{NONE, NONE} : new String[]{host.toLowerCase(Locale.ROOT), port};
    }

    // Drops user information, query string and fragment to keep the tag low-cardinality and free of credentials
    static String destinationTemplate(String topic) {
        if (topic == null || topic.isBlank()) {
            return NONE;
        }
        String template = topic.trim();
        int cut = indexOfAny(template, '?', '#');
        if (cut >= 0) {
            template = template.substring(0, cut);
        }
        int scheme = template.indexOf("://");
        if (scheme > 0) {
            String rest = template.substring(scheme + 3);
            int slash = rest.indexOf('/');
            String path = slash >= 0 ? rest.substring(slash) : "";
            template = template.substring(0, scheme).toLowerCase(Locale.ROOT) + "://"
                    + authorityOf(rest).toLowerCase(Locale.ROOT) + path;
        }
        return template.isEmpty() ? NONE : template;
    }

    private static String authorityOf(String url) {
        int end = indexOfAny(url, '/', '?', '#');
        String authority = end >= 0 ? url.substring(0, end) : url;
        int at = authority.lastIndexOf('@');
        return at >= 0 ? authority.substring(at + 1) : authority;
    }

    private static int indexOfAny(String value, char... characters) {
        int first = -1;
        for (char character : characters) {
            int index = value.indexOf(character);
            if (index >= 0 && (first < 0 || index < first)) {
                first = index;
            }
        }
        return first;
    }
}
