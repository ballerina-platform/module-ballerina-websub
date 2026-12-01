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

import io.ballerina.runtime.observability.ObserverContext;
import io.ballerina.runtime.observability.metrics.MetricId;
import io.ballerina.runtime.observability.metrics.MetricRegistry;
import io.ballerina.runtime.observability.metrics.Tag;
import io.ballerina.runtime.observability.metrics.noop.NoOpMetricProvider;
import org.testng.Assert;
import org.testng.annotations.Test;

import java.io.IOException;
import java.time.Clock;
import java.time.Instant;
import java.time.ZoneId;
import java.time.ZoneOffset;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.concurrent.ScheduledFuture;

/**
 * Tests the parts of the WebSub subscriber observability that do not need a hub.
 */
public class WebSubObservabilityTest {

    private static final String TRACEPARENT = "00-0af7651916cd43dd8448eb211c80319c-b7ad6b7169203331-01";
    private static final Instant T0 = Instant.parse("2026-01-01T00:00:00Z");

    @Test
    public void testHubOverHttps() {
        Assert.assertEquals(WebSubEventObserver.parseHub("https://Hub.Example.com/hub"),
                new String[]{"hub.example.com", "443"});
    }

    @Test
    public void testHubOverHttp() {
        Assert.assertEquals(WebSubEventObserver.parseHub("http://localhost/websub/hub"),
                new String[]{"localhost", "80"});
    }

    @Test
    public void testHubWithPort() {
        Assert.assertEquals(WebSubEventObserver.parseHub("http://127.0.0.1:9191/websub/hub?x=1"),
                new String[]{"127.0.0.1", "9191"});
    }

    @Test
    public void testCredentialsAreNotInHub() {
        String[] server = WebSubEventObserver.parseHub("https://user:s3cret@hub.example.com:8443/hub");
        Assert.assertEquals(server, new String[]{"hub.example.com", "8443"});
        Assert.assertFalse(String.join(",", server).contains("s3cret"));
    }

    @Test
    public void testIpv6Hub() {
        Assert.assertEquals(WebSubEventObserver.parseHub("http://[::1]:9090/hub"), new String[]{"[::1]", "9090"});
        Assert.assertEquals(WebSubEventObserver.parseHub("https://[::1]/hub"), new String[]{"[::1]", "443"});
    }

    @Test
    public void testMissingHub() {
        Assert.assertEquals(WebSubEventObserver.parseHub(null), new String[]{"none", "none"});
        Assert.assertEquals(WebSubEventObserver.parseHub(" "), new String[]{"none", "none"});
        Assert.assertEquals(WebSubEventObserver.parseHub("https:///hub"), new String[]{"none", "none"});
    }

    @Test
    public void testTopicTemplate() {
        Assert.assertEquals(WebSubEventObserver.destinationTemplate("HTTPS://Topics.Example.com/orders?page=2#top"),
                "https://topics.example.com/orders");
        Assert.assertEquals(WebSubEventObserver.destinationTemplate("https://topics.example.com"),
                "https://topics.example.com");
    }

    @Test
    public void testCredentialsAreNotInTopic() {
        String template = WebSubEventObserver.destinationTemplate(
                "https://user:s3cret@topics.example.com/orders?token=abc");
        Assert.assertEquals(template, "https://topics.example.com/orders");
        Assert.assertFalse(template.contains("s3cret"));
        Assert.assertFalse(template.contains("abc"));
    }

    @Test
    public void testTopicThatIsNotUrl() {
        Assert.assertEquals(WebSubEventObserver.destinationTemplate("wso2-LOGINS"), "wso2-LOGINS");
        Assert.assertEquals(WebSubEventObserver.destinationTemplate("test?x=1"), "test");
        Assert.assertEquals(WebSubEventObserver.destinationTemplate(null), "none");
        Assert.assertEquals(WebSubEventObserver.destinationTemplate("?x=1"), "none");
    }

    @Test
    public void testOutcomesOfStatusCodes() {
        Assert.assertEquals(WebSubEventObserver.outcomeOf(200), "accepted");
        Assert.assertEquals(WebSubEventObserver.outcomeOf(202), "accepted");
        Assert.assertEquals(WebSubEventObserver.outcomeOf(400), "rejected");
        Assert.assertEquals(WebSubEventObserver.outcomeOf(410), "rejected");
        Assert.assertEquals(WebSubEventObserver.outcomeOf(500), "released");
        Assert.assertEquals(WebSubEventObserver.outcomeOf(501), "released");
        // No response reached the hub, which delivers the notification again
        Assert.assertEquals(WebSubEventObserver.outcomeOf(0), "released");
    }

    @Test
    public void testReverificationExtendsLease() {
        WebSubEventObserver observer = new WebSubEventObserver(true);
        Assert.assertTrue(observer.verify(T0, 60L));
        Assert.assertTrue(observer.isLinkActive());
        // The hub verifying an active subscription again is not a new link, and the lease runs from now
        Assert.assertFalse(observer.verify(T0.plusSeconds(30), 60L));
        Assert.assertTrue(observer.isLinkActive());
        Assert.assertEquals(observer.expirySeconds(T0.plusSeconds(30)), 60.0);
        Assert.assertFalse(observer.expireIfLapsed(T0.plusSeconds(60)));
        Assert.assertTrue(observer.expireIfLapsed(T0.plusSeconds(90)));
    }

    @Test
    public void testLeaseExpires() {
        WebSubEventObserver observer = new WebSubEventObserver(true);
        observer.verify(T0, 60L);
        Assert.assertFalse(observer.expireIfLapsed(T0.plusSeconds(59)));
        Assert.assertTrue(observer.isLinkActive());
        Assert.assertTrue(observer.expireIfLapsed(T0.plusSeconds(60)));
        Assert.assertFalse(observer.isLinkActive());
        // It expires once
        Assert.assertFalse(observer.expireIfLapsed(T0.plusSeconds(61)));
        // A later verification brings it back up
        Assert.assertTrue(observer.verify(T0.plusSeconds(70), 60L));
        Assert.assertTrue(observer.isLinkActive());
    }

    @Test
    public void testExpirySeconds() {
        WebSubEventObserver observer = new WebSubEventObserver(true);
        Assert.assertTrue(Double.isNaN(observer.expirySeconds(T0)));
        observer.verify(T0, 60L);
        Assert.assertEquals(observer.expirySeconds(T0.plusSeconds(15)), 45.0);
        Assert.assertEquals(observer.expirySeconds(T0.plusSeconds(75)), -15.0);
    }

    @Test
    public void testLeaseWithoutExpiry() {
        WebSubEventObserver observer = new WebSubEventObserver(true);
        observer.verify(T0, null);
        Assert.assertTrue(observer.isLinkActive());
        Assert.assertTrue(Double.isNaN(observer.expirySeconds(T0)));
        Assert.assertFalse(observer.expireIfLapsed(T0.plusSeconds(1_000_000)));
        observer.verify(T0, 0L);
        Assert.assertTrue(Double.isNaN(observer.expirySeconds(T0)));
    }

    @Test
    public void testOversizedLeaseIsCapped() {
        WebSubEventObserver observer = new WebSubEventObserver(true);
        Assert.assertTrue(observer.verify(T0, Long.MAX_VALUE));
        Assert.assertTrue(observer.isLinkActive());
        Assert.assertEquals(observer.expirySeconds(T0), (double) WebSubEventObserver.MAX_LEASE_SECONDS);
    }

    @Test
    public void testOversizedLeaseIsScheduled() {
        TestClock clock = new TestClock(T0);
        RecordingScheduler scheduler = new RecordingScheduler();
        WebSubEventObserver observer = new WebSubEventObserver(true, clock, scheduler);
        observer.verified(Long.MAX_VALUE);
        Assert.assertTrue(observer.isLinkActive());
        Assert.assertEquals(scheduler.delays.get(0).longValue(), WebSubEventObserver.MAX_LEASE_SECONDS * 1000 + 1);
    }

    @Test
    public void testEarlyExpiryCheckChecksAgain() {
        TestClock clock = new TestClock(T0);
        RecordingScheduler scheduler = new RecordingScheduler();
        WebSubEventObserver observer = new WebSubEventObserver(true, clock, scheduler);
        observer.verified(60L);
        Assert.assertEquals(scheduler.delays.get(0).longValue(), 60_001L);
        // The timer runs while the wall clock, set back, is still before the deadline
        clock.now = T0.plusSeconds(30);
        scheduler.tasks.get(0).run();
        Assert.assertTrue(observer.isLinkActive());
        Assert.assertEquals(scheduler.tasks.size(), 2);
        Assert.assertEquals(scheduler.delays.get(1).longValue(), 30_001L);
        clock.now = T0.plusSeconds(60);
        scheduler.tasks.get(1).run();
        Assert.assertFalse(observer.isLinkActive());
        Assert.assertEquals(scheduler.tasks.size(), 2);
    }

    @Test
    public void testReplacedExpiryCheckDoesNothing() {
        TestClock clock = new TestClock(T0);
        RecordingScheduler scheduler = new RecordingScheduler();
        WebSubEventObserver observer = new WebSubEventObserver(true, clock, scheduler);
        observer.verified(60L);
        clock.now = T0.plusSeconds(30);
        observer.verified(60L);
        Assert.assertEquals(scheduler.tasks.size(), 2);
        // The first check still runs at its time, after the renewal replaced it
        clock.now = T0.plusSeconds(60);
        scheduler.tasks.get(0).run();
        Assert.assertTrue(observer.isLinkActive());
        Assert.assertEquals(scheduler.tasks.size(), 2);
        clock.now = T0.plusSeconds(90);
        scheduler.tasks.get(1).run();
        Assert.assertFalse(observer.isLinkActive());
    }

    @Test
    public void testExpiryCheckAfterCloseDoesNothing() {
        TestClock clock = new TestClock(T0);
        RecordingScheduler scheduler = new RecordingScheduler();
        WebSubEventObserver observer = new WebSubEventObserver(true, clock, scheduler);
        observer.verified(60L);
        observer.closed();
        clock.now = T0.plusSeconds(30);
        scheduler.tasks.get(0).run();
        Assert.assertFalse(observer.isLinkActive());
        Assert.assertEquals(scheduler.tasks.size(), 1);
    }

    @Test
    public void testSubscribersShareTheExpirySeries() {
        MetricRegistry registry = new MetricRegistry(new NoOpMetricProvider());
        LinkExpiryGauges gauges = new LinkExpiryGauges(() -> registry);
        MetricId id = new MetricId("event_link_expiry_seconds", "", Set.of(Tag.of("link.kind", "subscription")));
        LinkExpiryGauges.Owner first = gauges.register(id, () -> 30.0);
        LinkExpiryGauges.Owner second = gauges.register(id, () -> 10.0);
        Assert.assertEquals(registry.getAllMetrics().length, 1);
        Assert.assertEquals(first.seriesValue(), 10.0);
        // The series stays while another subscriber owns it, and reports what remains
        gauges.unregister(second);
        Assert.assertNotNull(registry.lookup(id));
        Assert.assertEquals(first.seriesValue(), 30.0);
        gauges.unregister(second);
        Assert.assertNotNull(registry.lookup(id));
        gauges.unregister(first);
        Assert.assertNull(registry.lookup(id));
        LinkExpiryGauges.Owner third = gauges.register(id, () -> Double.NaN);
        Assert.assertNotNull(registry.lookup(id));
        Assert.assertTrue(Double.isNaN(third.seriesValue()));
    }

    @Test
    public void testSubscriptionAfterUnsubscription() {
        WebSubEventObserver observer = new WebSubEventObserver(true);
        observer.verify(T0, 60L);
        observer.ended();
        Assert.assertFalse(observer.isLinkActive());
        Assert.assertTrue(observer.verify(T0.plusSeconds(5), 60L));
    }

    @Test
    public void testNothingAfterClose() {
        WebSubEventObserver observer = new WebSubEventObserver(true);
        observer.verify(T0, 60L);
        observer.closed();
        Assert.assertFalse(observer.isLinkActive());
        Assert.assertFalse(observer.verify(T0.plusSeconds(5), 60L));
        Assert.assertFalse(observer.isLinkActive());
    }

    @Test
    public void testDisabledObserverRecordsNothing() {
        WebSubEventObserver observer = new WebSubEventObserver(false);
        observer.verified(60L);
        observer.received(10);
        observer.settled(202, true);
        Assert.assertFalse(observer.isLinkActive());
    }

    @Test
    public void testTargetSetsTags() {
        WebSubEventObserver observer = new WebSubEventObserver(false);
        observer.target("https://hub.example.com/hub", "https://topics.example.com/orders?id=7");
        Assert.assertEquals(observer.getServerAddress(), "hub.example.com");
        Assert.assertEquals(observer.getServerPort(), "443");
        Assert.assertEquals(observer.getDestination(), "https://topics.example.com/orders");
    }

    @Test
    public void testRuntimeContextTags() {
        WebSubEventObserver observer = new WebSubEventObserver(false);
        observer.target("http://localhost:9191/hub", "orders");
        ObserverContext context = new ObserverContext();
        observer.tagRuntimeContext(context, "onEventNotification");
        Assert.assertEquals(context.getTag("module").getValue(), "websub");
        Assert.assertEquals(context.getTag("protocol").getValue(), "http_webhook");
        Assert.assertEquals(context.getTag("type").getValue(), "listener");
        Assert.assertEquals(context.getTag("destination.template").getValue(), "orders");
        Assert.assertEquals(context.getTag("handler.name").getValue(), "onEventNotification");
    }

    @Test
    public void testSpanTags() {
        WebSubEventObserver observer = new WebSubEventObserver(false);
        observer.target("http://localhost:9191/hub", "orders");
        Map<String, String> tags = WebSubTracingUtil.spanTags(observer, null,
                Map.of("ce-id", "evt-1", "content-type", "application/json"), null);
        Assert.assertEquals(tags.get("server.address"), "localhost");
        Assert.assertEquals(tags.get("server.port"), "9191");
        Assert.assertEquals(tags.get("destination.name"), "orders");
        // A verification run is not a notification
        Assert.assertNull(tags.get("event.id"));
        Assert.assertNull(tags.get("event.type"));
    }

    @Test
    public void testTraceHeadersNeedTraceparent() {
        Map<String, String> headers = new HashMap<>();
        headers.put("tracestate", "a=b");
        Assert.assertTrue(WebSubTracingUtil.traceHeadersOf(headers).isEmpty());
        Assert.assertTrue(WebSubTracingUtil.traceHeadersOf(null).isEmpty());
    }

    @Test
    public void testTraceHeadersAreRead() {
        Map<String, String> headers = new HashMap<>();
        headers.put("traceparent", TRACEPARENT);
        headers.put("tracestate", "a=b");
        headers.put("baggage", "k=v");
        headers.put("content-type", "application/json");
        Map<String, String> traceHeaders = WebSubTracingUtil.traceHeadersOf(headers);
        Assert.assertEquals(traceHeaders.size(), 3);
        Assert.assertEquals(traceHeaders.get("traceparent"), TRACEPARENT);
        Assert.assertEquals(traceHeaders.get("baggage"), "k=v");
    }

    @Test
    public void testErrorType() {
        Assert.assertEquals(WebSubEventObserver.errorType(null), "none");
        Assert.assertEquals(WebSubEventObserver.errorType(new IOException("down")), "IOException");
        Assert.assertEquals(WebSubEventObserver.errorType("not an error"), "_OTHER");
    }

    private static final class TestClock extends Clock {
        private Instant now;

        private TestClock(Instant now) {
            this.now = now;
        }

        @Override
        public ZoneId getZone() {
            return ZoneOffset.UTC;
        }

        @Override
        public Clock withZone(ZoneId zone) {
            return this;
        }

        @Override
        public Instant instant() {
            return now;
        }
    }

    private static final class RecordingScheduler implements WebSubEventObserver.ExpiryScheduler {
        private final List<Runnable> tasks = new ArrayList<>();
        private final List<Long> delays = new ArrayList<>();

        @Override
        public ScheduledFuture<?> schedule(Runnable task, long delayMillis) {
            tasks.add(task);
            delays.add(delayMillis);
            return null;
        }
    }
}
