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

import io.ballerina.runtime.api.creators.ErrorCreator;
import io.ballerina.runtime.api.utils.StringUtils;
import io.ballerina.runtime.observability.ObserverContext;
import org.testng.Assert;
import org.testng.annotations.Test;

import java.io.IOException;
import java.util.HashSet;
import java.util.Map;
import java.util.Set;

/**
 * Tests the {@code event_*} series a subscriber observer records, read from a recording metric provider.
 */
public class WebSubEventMetricsTest {

    private static final String HUB = "http://127.0.0.1:9191/hub";
    private static final String EVENTS = "event_total";
    private static final String BYTES = "event_bytes_transferred_total";
    private static final String DURATION = "event_internal_operation_duration_seconds";
    private static final String LINKS = "event_links_active";
    private static final Set<String> SERVER_KEYS = Set.of("module", "protocol", "type", "server.address",
            "server.port", "destination.template");

    @Test
    public void testNotificationStages() {
        try (RecordingMetricProvider metrics = RecordingMetricProvider.install()) {
            WebSubEventObserver observer = new WebSubEventObserver(true);
            observer.target(HUB, "orders");
            observer.received(10);
            observer.discarded("signature_invalid");
            observer.settled(202, false);
            observer.received(32);
            observer.settled(202, true);
            observer.received(5);
            observer.settled(0, true);
            // An empty notification counts, but transfers no bytes
            observer.received(0);
            observer.settled(400, true);

            Assert.assertEquals(metrics.counter(EVENTS, Map.of("event.stage", "received", "event.outcome", "success",
                    "event.outcome_reason", "none", "handler.name", "none")), 4);
            Assert.assertEquals(metrics.counter(EVENTS, Map.of("event.stage", "received", "event.outcome", "skipped",
                    "event.outcome_reason", "signature_invalid")), 1);
            Assert.assertEquals(metrics.counter(EVENTS, Map.of("event.outcome", "accepted", "handler.name", "none")),
                    1);
            Assert.assertEquals(metrics.counter(EVENTS, Map.of("event.outcome", "accepted",
                    "handler.name", "onEventNotification")), 1);
            Assert.assertEquals(metrics.counter(EVENTS, Map.of("event.outcome", "released",
                    "handler.name", "onEventNotification")), 1);
            Assert.assertEquals(metrics.counter(EVENTS, Map.of("event.stage", "settled", "event.outcome", "rejected")),
                    1);
            Assert.assertEquals(metrics.counter(EVENTS, Map.of("server.address", "127.0.0.1", "server.port", "9191",
                    "destination.template", "orders", "destination.kind", "topic", "consumer.group", "none",
                    "destination.partition", "none", "event.type", "notification", "event.backfill", "none")), 9);
            Assert.assertEquals(metrics.counter(BYTES, Map.of("direction", "inbound")), 47);
            Assert.assertEquals(metrics.onlyTags(BYTES).keySet(), union(SERVER_KEYS, "direction"));
        }
    }

    @Test
    public void testSubscriptionRequestDurations() {
        try (RecordingMetricProvider metrics = RecordingMetricProvider.install()) {
            WebSubEventObserver observer = new WebSubEventObserver(true);
            observer.target(HUB, "orders");
            long start = System.nanoTime();
            observer.subscriptionRequest("subscribe", start, null);
            observer.subscriptionRequest("unsubscribe", start, new IOException("down"));
            observer.subscriptionRequest("subscribe", start, ErrorCreator.createError(StringUtils.fromString("x")));

            Assert.assertEquals(metrics.series(DURATION, Map.of("operation.type", "subscribe", "error.type", "none")),
                    1);
            Assert.assertTrue(metrics.gauge(DURATION, Map.of("operation.type", "subscribe", "error.type", "none"))
                    >= 0);
            Assert.assertEquals(metrics.series(DURATION, Map.of("operation.type", "unsubscribe",
                    "error.type", "IOException")), 1);
            Assert.assertEquals(metrics.series(DURATION, Map.of("operation.type", "subscribe", "error.type", "error")),
                    1);
            Assert.assertEquals(metrics.series(DURATION, Map.of()), 3);
        }
    }

    @Test
    public void testNewTargetMovesActiveLink() {
        try (RecordingMetricProvider metrics = RecordingMetricProvider.install()) {
            WebSubEventObserver observer = new WebSubEventObserver(true);
            observer.target(HUB, "orders");
            // A subscription without a lease never lapses, so no expiry check is scheduled
            observer.verified(null);
            Assert.assertEquals(metrics.gauge(LINKS, Map.of("destination.template", "orders")), 1.0);
            Assert.assertEquals(metrics.onlyTags(LINKS).keySet(), union(SERVER_KEYS, "link.kind"));
            Assert.assertEquals(metrics.onlyTags(LINKS).get("link.kind"), "subscription");

            observer.target(HUB, "orders");
            Assert.assertEquals(metrics.series(LINKS, Map.of()), 1);

            observer.target("https://hub.example.com/hub", "payments");
            Assert.assertEquals(metrics.gauge(LINKS, Map.of("destination.template", "orders")), 0.0);
            Assert.assertEquals(metrics.gauge(LINKS, Map.of("destination.template", "payments",
                    "server.address", "hub.example.com", "server.port", "443")), 1.0);

            observer.ended();
            Assert.assertEquals(metrics.gauge(LINKS, Map.of()), 0.0);
            // A new target of a subscription that is not active adds no link
            observer.target(HUB, "refunds");
            Assert.assertEquals(metrics.series(LINKS, Map.of("destination.template", "refunds")), 0);
        }
    }

    @Test
    public void testDisabledObserverRecordsNoSeries() {
        try (RecordingMetricProvider metrics = RecordingMetricProvider.install()) {
            WebSubEventObserver observer = new WebSubEventObserver(false);
            observer.target(HUB, "orders");
            observer.received(10);
            observer.discarded("no_handler_matched");
            observer.settled(501, false);
            observer.subscriptionRequest("subscribe", System.nanoTime(), null);
            observer.verified(60L);
            observer.ended();
            observer.closed();
            Assert.assertFalse(observer.isLinkActive());
            for (String name : new String[]{EVENTS, BYTES, DURATION, LINKS}) {
                Assert.assertEquals(metrics.series(name, Map.of()), 0, name);
            }
        }
    }

    @Test
    public void testClosedObserverStaysDown() {
        try (RecordingMetricProvider metrics = RecordingMetricProvider.install()) {
            WebSubEventObserver observer = new WebSubEventObserver(true);
            observer.target(HUB, "orders");
            observer.verified(null);
            observer.closed();
            Assert.assertEquals(metrics.gauge(LINKS, Map.of()), 0.0);
            // Nothing that arrives after the listener let the subscriber go brings the link back
            observer.verified(60L);
            observer.ended();
            observer.closed();
            Assert.assertFalse(observer.isLinkActive());
            Assert.assertEquals(metrics.gauge(LINKS, Map.of()), 0.0);
        }
    }

    @Test
    public void testFailedReportsStayInside() {
        try (RecordingMetricProvider metrics = RecordingMetricProvider.install()) {
            WebSubMetricsUtil.reportEventStage(null, "received", "success", null, null);
            WebSubMetricsUtil.reportBytesTransferred(null, 10);
            WebSubMetricsUtil.reportInternalOperationDuration(null, "subscribe", "none", 0.5);
            WebSubMetricsUtil.reportLinksActive(null, 1);
            Assert.assertEquals(metrics.series(EVENTS, Map.of()) + metrics.series(BYTES, Map.of())
                    + metrics.series(DURATION, Map.of()) + metrics.series(LINKS, Map.of()), 0);

            WebSubEventObserverContext context = new WebSubEventObserverContext(null, null, null);
            WebSubMetricsUtil.reportEventStage(context, "received", "success", null, null);
            Assert.assertEquals(metrics.counter(EVENTS, Map.of("server.address", "none", "server.port", "none",
                    "destination.template", "none", "event.outcome_reason", "none", "handler.name", "none")), 1);
            // A change of nothing registers the series without moving it
            WebSubMetricsUtil.reportLinksActive(new WebSubEventObserverContext(null, null, null), 0);
            Assert.assertEquals(metrics.series(LINKS, Map.of()), 1);
            Assert.assertEquals(metrics.gauge(LINKS, Map.of()), 0.0);
        }
    }

    @Test
    public void testRuntimeContextIsOptional() {
        WebSubEventObserver observer = new WebSubEventObserver(true);
        observer.tagRuntimeContext(null);
        ObserverContext context = new ObserverContext();
        observer.tagRuntimeContext(context);
        Assert.assertEquals(context.getTag("destination.template").getValue(), "none");
        String instanceUrl = WebSubMetricsUtil.getInstanceUrl();
        if (instanceUrl == null) {
            Assert.assertNull(context.getTag("host"));
        } else {
            Assert.assertEquals(context.getTag("host").getValue(), instanceUrl);
        }
    }

    @Test
    public void testDeliveryContextWithoutSpan() {
        WebSubDeliveryObserverContext context = new WebSubDeliveryObserverContext(Map.of("handler.name", "x"));
        context.setSpan(null);
        Assert.assertNull(context.getSpan());
    }

    @Test
    public void testErrorTypesWithoutName() {
        Assert.assertEquals(WebSubEventObserver.errorType(ErrorCreator.createError(StringUtils.fromString("x"))),
                "error");
        // An anonymous exception class has no simple name
        Assert.assertEquals(WebSubEventObserver.errorType(new IllegalStateException() { }), "_OTHER");
    }

    @Test
    public void testHubForms() {
        Assert.assertEquals(WebSubEventObserver.parseHub("Hub.Example.com:8080/hub"),
                new String[]{"hub.example.com", "8080"});
        Assert.assertEquals(WebSubEventObserver.parseHub("http://hub.example.com:/hub"),
                new String[]{"hub.example.com", "80"});
        Assert.assertEquals(WebSubEventObserver.parseHub("http://[::1]:/hub"), new String[]{"[::1]", "80"});
        Assert.assertEquals(WebSubEventObserver.parseHub("http://[::1]x/hub"), new String[]{"[::1]", "80"});
        Assert.assertEquals(WebSubEventObserver.parseHub("http://[::1/hub"), new String[]{"[::1", "80"});
    }

    @Test
    public void testTopicForms() {
        Assert.assertEquals(WebSubEventObserver.destinationTemplate("   "), "none");
        Assert.assertEquals(WebSubEventObserver.destinationTemplate("orders#top?page=1"), "orders");
        Assert.assertEquals(WebSubEventObserver.destinationTemplate("orders?page=1#top"), "orders");
        Assert.assertEquals(WebSubEventObserver.destinationTemplate(" orders "), "orders");
    }

    private static Set<String> union(Set<String> keys, String key) {
        Set<String> all = new HashSet<>(keys);
        all.add(key);
        return all;
    }
}
