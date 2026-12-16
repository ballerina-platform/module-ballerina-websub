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

package io.ballerina.stdlib.websub;

import io.ballerina.runtime.api.utils.StringUtils;
import io.ballerina.runtime.api.values.BObject;
import io.ballerina.stdlib.websub.observability.RecordingMetricProvider;
import io.ballerina.stdlib.websub.observability.TestRuntime;
import org.testng.Assert;
import org.testng.annotations.Test;

import java.util.HashMap;
import java.util.Map;

import static io.ballerina.stdlib.websub.Constants.SERVICE_REGISTRY;

/**
 * Tests how the activity of a subscriber service reaches its observer.
 */
public class NativeSubscriptionObserverTest {

    private static final String EVENTS = "event_total";
    private static final String LINKS = "event_links_active";
    private static final Map<String, String> ORDERS = Map.of("server.address", "127.0.0.1", "server.port", "9191",
            "destination.template", "orders");

    @Test
    public void testLeaseSecondsParameter() {
        Assert.assertEquals(NativeSubscriptionObserver.parseLeaseSeconds(StringUtils.fromString("100")),
                Long.valueOf(100));
        Assert.assertEquals(NativeSubscriptionObserver.parseLeaseSeconds(StringUtils.fromString(" 5 ")),
                Long.valueOf(5));
        Assert.assertNull(NativeSubscriptionObserver.parseLeaseSeconds(StringUtils.fromString("ten")));
        Assert.assertNull(NativeSubscriptionObserver.parseLeaseSeconds(StringUtils.fromString("-1")));
        Assert.assertNull(NativeSubscriptionObserver.parseLeaseSeconds(null));
    }

    @Test
    public void testSubscriberAndHttpServiceShareObserver() {
        BObject subscriber = TestRuntime.object();
        BObject httpService = TestRuntime.object();
        NativeSubscriptionObserver.attach(subscriber, httpService);
        Assert.assertNotNull(NativeSubscriptionObserver.observerOf(httpService));
        Assert.assertSame(NativeSubscriptionObserver.observerOf(subscriber),
                NativeSubscriptionObserver.observerOf(httpService));
        Assert.assertNull(NativeSubscriptionObserver.observerOf(TestRuntime.object()));
        Assert.assertNull(NativeSubscriptionObserver.observerOf(null));
    }

    @Test
    public void testSubscriberActivity() {
        try (RecordingMetricProvider metrics = RecordingMetricProvider.install()) {
            BObject httpService = attachedService();
            NativeSubscriptionObserver.observeReceived(httpService, TestRuntime.object(),
                    StringUtils.fromString("{\"id\":1}"));
            // A notification whose body could not be read is counted without bytes
            NativeSubscriptionObserver.observeReceived(httpService, TestRuntime.object(), null);
            NativeSubscriptionObserver.observeDiscarded(httpService, StringUtils.fromString("validation_failed"));
            // A discard without a reason is counted with none
            NativeSubscriptionObserver.observeDiscarded(httpService, null);
            NativeSubscriptionObserver.observeSettled(httpService, 202, true);
            NativeSubscriptionObserver.observeSettled(httpService, 500, false);
            NativeSubscriptionObserver.observeSubscriptionRequest(httpService, StringUtils.fromString("subscribe"),
                    System.nanoTime(), null);

            Assert.assertEquals(metrics.counter(EVENTS, with(ORDERS, "event.outcome", "success")), 2);
            Assert.assertEquals(metrics.counter(EVENTS, with(ORDERS, "event.outcome_reason", "validation_failed")),
                    1);
            Assert.assertEquals(metrics.counter(EVENTS, Map.of("event.outcome", "skipped",
                    "event.outcome_reason", "none")), 1);
            Assert.assertEquals(metrics.counter(EVENTS, with(ORDERS, "event.outcome", "accepted")), 1);
            Assert.assertEquals(metrics.counter(EVENTS, with(ORDERS, "event.outcome", "released")), 1);
            Assert.assertEquals(metrics.counter("event_bytes_transferred_total", ORDERS), 8);
            Assert.assertEquals(metrics.series("event_internal_operation_duration_seconds",
                    with(ORDERS, "operation.type", "subscribe")), 1);

            // Calls for a service that has no observer record nothing
            NativeSubscriptionObserver.observeSettled(TestRuntime.object(), 202, true);
            NativeSubscriptionObserver.observeSettled(null, 202, true);
            Assert.assertEquals(metrics.counter(EVENTS, Map.of()), 6);
        }
    }

    @Test
    public void testSubscriptionLifecycle() {
        try (RecordingMetricProvider metrics = RecordingMetricProvider.install()) {
            BObject httpService = attachedService();
            NativeSubscriptionObserver.subscriptionVerified(httpService, StringUtils.fromString("3600"));
            Assert.assertEquals(metrics.gauge(LINKS, ORDERS), 1.0);
            NativeSubscriptionObserver.subscriptionDenied(httpService);
            Assert.assertEquals(metrics.gauge(LINKS, ORDERS), 0.0);
            NativeSubscriptionObserver.subscriptionVerified(httpService, null);
            Assert.assertEquals(metrics.gauge(LINKS, ORDERS), 1.0);
            NativeSubscriptionObserver.unsubscriptionVerified(httpService);
            Assert.assertEquals(metrics.gauge(LINKS, ORDERS), 0.0);
            NativeSubscriptionObserver.subscriptionVerified(httpService, StringUtils.fromString("60"));
            NativeSubscriptionObserver.closed(httpService);
            Assert.assertEquals(metrics.gauge(LINKS, ORDERS), 0.0);
        }
    }

    @Test
    public void testStoppingListenerClosesSubscriptions() {
        try (RecordingMetricProvider metrics = RecordingMetricProvider.install()) {
            // A listener that never had a service attached has nothing to close
            NativeSubscriptionObserver.stopSubscriptions(TestRuntime.object());

            BObject httpService = attachedService();
            NativeSubscriptionObserver.subscriptionVerified(httpService, StringUtils.fromString("3600"));
            ServiceRegistry registry = ServiceRegistry.getInstance();
            registry.addHttpService(StringUtils.fromString("orders"), httpService);
            BObject listener = TestRuntime.object();
            listener.addNativeData(SERVICE_REGISTRY, registry);
            NativeSubscriptionObserver.stopSubscriptions(listener);
            Assert.assertEquals(metrics.gauge(LINKS, ORDERS), 0.0);
            // A verification that arrives after the listener stopped does not bring the subscription back
            NativeSubscriptionObserver.subscriptionVerified(httpService, StringUtils.fromString("3600"));
            Assert.assertEquals(metrics.gauge(LINKS, ORDERS), 0.0);
        }
    }

    private static BObject attachedService() {
        BObject httpService = TestRuntime.object();
        NativeSubscriptionObserver.attach(TestRuntime.object(), httpService);
        NativeSubscriptionObserver.observeTarget(httpService, StringUtils.fromString("http://127.0.0.1:9191/hub"),
                StringUtils.fromString("orders"));
        return httpService;
    }

    private static Map<String, String> with(Map<String, String> tags, String key, String value) {
        Map<String, String> all = new HashMap<>(tags);
        all.put(key, value);
        return all;
    }
}
