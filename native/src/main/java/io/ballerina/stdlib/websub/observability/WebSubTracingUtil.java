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

import io.ballerina.runtime.api.Environment;
import io.ballerina.runtime.api.utils.StringUtils;
import io.ballerina.runtime.api.values.BArray;
import io.ballerina.runtime.api.values.BMap;
import io.ballerina.runtime.api.values.BObject;
import io.ballerina.runtime.api.values.BString;
import io.ballerina.runtime.observability.ObservabilityConstants;
import io.ballerina.runtime.observability.ObserveUtils;
import io.ballerina.runtime.observability.ObserverContext;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import java.nio.charset.StandardCharsets;
import java.util.HashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;

/**
 * {@code WebSubTracingUtil} makes a subscriber handler span a child of the HTTP server span of its request.
 */
public final class WebSubTracingUtil {

    private static final Logger log = LoggerFactory.getLogger(WebSubTracingUtil.class);

    private static final String TRACEPARENT = "traceparent";
    private static final List<String> TRACE_HEADERS = List.of(TRACEPARENT, "tracestate", "baggage");
    private static final String NATIVE_EVENT_SIZE = "WebSubEventSize";
    private static final BString FIELD_HEADERS = StringUtils.fromString("headers");
    private static final BString FIELD_CONTENT_TYPE = StringUtils.fromString("contentType");

    private WebSubTracingUtil() {
    }

    public static long eventSize(BObject request, BString payload) {
        if (!ObserveUtils.isObservabilityEnabled() || payload == null) {
            return 0;
        }
        try {
            long size = payload.getValue().getBytes(StandardCharsets.UTF_8).length;
            if (request != null) {
                request.addNativeData(NATIVE_EVENT_SIZE, size);
            }
            return size;
        } catch (Throwable t) {
            log.debug("Failed to measure a WebSub notification", t);
            return 0;
        }
    }

    // The runtime picks up the observer context of the current frame when the handler starts
    public static HandlerScope startHandler(Environment env, WebSubEventObserver observer, String handlerName,
                                            BMap<BString, Object> message, BObject request) {
        if (!ObserveUtils.isObservabilityEnabled()) {
            return null;
        }
        try {
            ObserverContext current = ObserveUtils.getObserverContextOfCurrentFrame(env);
            boolean tracing = ObserveUtils.isTracingEnabled();
            ObserverContext context;
            if (tracing) {
                Map<String, String> headers = headersOf(message);
                context = new WebSubDeliveryObserverContext(spanTags(observer, message, headers, request));
                Map<String, String> traceContext = traceHeadersOf(headers);
                if (!traceContext.isEmpty()) {
                    // used only when there is no parent span
                    context.addProperty(ObservabilityConstants.PROPERTY_TRACE_PROPERTIES, traceContext);
                }
            } else {
                context = new ObserverContext();
            }
            observer.tagRuntimeContext(context, handlerName);
            if (current != null && (!tracing || current.getSpan() != null)) {
                context.setParent(current);
            }
            ObserveUtils.setObserverContextToCurrentFrame(env, context);
            return new HandlerScope(current);
        } catch (Throwable t) {
            log.debug("Failed to create the observer context of a WebSub handler", t);
            return null;
        }
    }

    public static void endHandler(Environment env, HandlerScope scope) {
        if (scope == null) {
            return;
        }
        try {
            ObserveUtils.setObserverContextToCurrentFrame(env, scope.previous);
        } catch (Throwable t) {
            log.debug("Failed to restore the observer context after a WebSub handler", t);
        }
    }

    /**
     * The observer context that was on the strand before a handler ran.
     */
    public static final class HandlerScope {

        private final ObserverContext previous;

        private HandlerScope(ObserverContext previous) {
            this.previous = previous;
        }
    }

    static Map<String, String> spanTags(WebSubEventObserver observer, BMap<BString, Object> message,
                                        Map<String, String> headers, BObject request) {
        Map<String, String> tags = new HashMap<>();
        tags.put(WebSubObservabilityConstants.TAG_SERVER_ADDRESS, observer.getServerAddress());
        tags.put(WebSubObservabilityConstants.TAG_SERVER_PORT, observer.getServerPort());
        tags.put(WebSubObservabilityConstants.TAG_DESTINATION_KIND,
                WebSubObservabilityConstants.DESTINATION_KIND_TOPIC);
        tags.put(WebSubObservabilityConstants.TAG_DESTINATION_NAME, observer.getDestination());
        if (request == null) {
            return tags;
        }
        tags.put(WebSubObservabilityConstants.TAG_EVENT_TYPE, WebSubObservabilityConstants.EVENT_TYPE_NOTIFICATION);
        Object size = request.getNativeData(NATIVE_EVENT_SIZE);
        if (size != null) {
            tags.put(WebSubObservabilityConstants.TAG_EVENT_SIZE, String.valueOf(size));
        }
        String contentType = message != null && message.get(FIELD_CONTENT_TYPE) instanceof BString value
                ? value.getValue() : headers.get(WebSubObservabilityConstants.HEADER_CONTENT_TYPE);
        putIfPresent(tags, WebSubObservabilityConstants.TAG_EVENT_CONTENT_TYPE, contentType);
        putIfPresent(tags, WebSubObservabilityConstants.TAG_EVENT_ID,
                headers.get(WebSubObservabilityConstants.HEADER_CLOUDEVENTS_ID));
        return tags;
    }

    static Map<String, String> headersOf(BMap<BString, Object> message) {
        Map<String, String> headers = new HashMap<>();
        if (message == null || !(message.get(FIELD_HEADERS) instanceof BMap<?, ?> headerMap)) {
            return headers;
        }
        for (Map.Entry<?, ?> entry : headerMap.entrySet()) {
            String value = firstValue(entry.getValue());
            if (value != null) {
                headers.put(String.valueOf(entry.getKey()).toLowerCase(Locale.ROOT), value);
            }
        }
        return headers;
    }

    static Map<String, String> traceHeadersOf(Map<String, String> headers) {
        Map<String, String> traceHeaders = new HashMap<>();
        if (headers == null || headers.get(TRACEPARENT) == null) {
            return traceHeaders;
        }
        for (String key : TRACE_HEADERS) {
            String value = headers.get(key);
            if (value != null) {
                traceHeaders.put(key, value);
            }
        }
        return traceHeaders;
    }

    private static String firstValue(Object value) {
        if (value instanceof BString text) {
            return text.getValue();
        }
        if (value instanceof BArray array && array.size() > 0) {
            Object first = array.get(0);
            return first instanceof BString text ? text.getValue() : first == null ? null : String.valueOf(first);
        }
        return null;
    }

    private static void putIfPresent(Map<String, String> tags, String key, String value) {
        if (value != null && !value.isEmpty()) {
            tags.put(key, value);
        }
    }
}
