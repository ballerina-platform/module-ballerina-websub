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

import io.ballerina.runtime.api.creators.ValueCreator;
import io.ballerina.runtime.api.utils.StringUtils;
import io.ballerina.runtime.api.values.BMap;
import io.ballerina.runtime.api.values.BObject;
import io.ballerina.runtime.api.values.BString;
import io.ballerina.runtime.observability.ObserveUtils;
import io.ballerina.runtime.observability.ObserverContext;
import io.ballerina.stdlib.websub.observability.TestRuntime.TestEnvironment;
import org.testng.Assert;
import org.testng.annotations.Test;

import java.util.Map;

/**
 * Tests the observer context of a subscriber handler run and the values read for its span, with metrics on and
 * tracing off.
 */
public class WebSubTracingUtilTest {

    @Test
    public void testHandlerContextWithoutParent() {
        TestEnvironment env = new TestEnvironment();
        WebSubTracingUtil.HandlerScope scope = WebSubTracingUtil.startHandler(env, observer(), "onEventNotification",
                null, null);
        Assert.assertNotNull(scope);
        ObserverContext context = ObserveUtils.getObserverContextOfCurrentFrame(env);
        Assert.assertNotNull(context);
        // With tracing off, the run gets a plain context that only carries the tags of the runtime's metrics
        Assert.assertFalse(context instanceof WebSubDeliveryObserverContext);
        Assert.assertEquals(context.getTag("module").getValue(), "websub");
        Assert.assertEquals(context.getTag("protocol").getValue(), "http_webhook");
        Assert.assertEquals(context.getTag("type").getValue(), "listener");
        Assert.assertEquals(context.getTag("destination.template").getValue(), "orders");
        Assert.assertNull(context.getTag("handler.name"));
        Assert.assertNull(context.getParent());

        WebSubTracingUtil.endHandler(env, scope);
        Assert.assertNull(ObserveUtils.getObserverContextOfCurrentFrame(env));
    }

    @Test
    public void testHandlerContextKeepsParent() {
        TestEnvironment env = new TestEnvironment();
        ObserverContext request = new ObserverContext();
        ObserveUtils.setObserverContextToCurrentFrame(env, request);
        WebSubTracingUtil.HandlerScope scope = WebSubTracingUtil.startHandler(env, observer(),
                "onSubscriptionVerification", null, null);
        ObserverContext context = ObserveUtils.getObserverContextOfCurrentFrame(env);
        Assert.assertNotSame(context, request);
        Assert.assertSame(context.getParent(), request);

        WebSubTracingUtil.endHandler(env, scope);
        Assert.assertSame(ObserveUtils.getObserverContextOfCurrentFrame(env), request);
    }

    @Test
    public void testBrokenStrandDoesNotFailHandler() {
        TestEnvironment broken = new TestEnvironment();
        broken.breakStrandLocals();
        Assert.assertNull(WebSubTracingUtil.startHandler(broken, observer(), "onEventNotification", null, null));
        WebSubTracingUtil.endHandler(broken, null);

        TestEnvironment env = new TestEnvironment();
        WebSubTracingUtil.HandlerScope scope = WebSubTracingUtil.startHandler(env, observer(), "onEventNotification",
                null, null);
        Assert.assertNotNull(scope);
        // The strand fails before the handler's context is taken off: the handler result still goes back
        env.breakStrandLocals();
        WebSubTracingUtil.endHandler(env, scope);
    }

    @Test
    public void testEventSize() {
        Assert.assertEquals(WebSubTracingUtil.eventSize(null, StringUtils.fromString("héllo")), 6);
        Assert.assertEquals(WebSubTracingUtil.eventSize(TestRuntime.object(), null), 0);
    }

    @Test
    public void testNotificationSpanTags() {
        BObject request = TestRuntime.object();
        Assert.assertEquals(WebSubTracingUtil.eventSize(request, StringUtils.fromString("{\"id\":1}")), 8);
        Map<String, String> tags = WebSubTracingUtil.spanTags(observer(), "onEventNotification",
                Map.of("ce-id", "evt-1"), request);
        Assert.assertEquals(tags.get("event.type"), "notification");
        Assert.assertEquals(tags.get("event.size"), "8");
        Assert.assertEquals(tags.get("event.id"), "evt-1");
        Assert.assertEquals(tags.get("destination.name"), "orders");
        Assert.assertEquals(tags.get("destination.kind"), "topic");

        // A notification that was not measured, with an empty CloudEvents id
        Map<String, String> unmeasured = WebSubTracingUtil.spanTags(observer(), "onEventNotification",
                Map.of("ce-id", ""), TestRuntime.object());
        Assert.assertEquals(unmeasured.get("event.type"), "notification");
        Assert.assertNull(unmeasured.get("event.size"));
        Assert.assertNull(unmeasured.get("event.id"));
        Assert.assertNull(WebSubTracingUtil.spanTags(observer(), "onEventNotification", Map.of(), request)
                .get("event.id"));
    }

    @Test
    public void testHeadersOfMessage() {
        Assert.assertTrue(WebSubTracingUtil.headersOf(null).isEmpty());
        BMap<BString, Object> withoutHeaders = ValueCreator.createMapValue();
        Assert.assertTrue(WebSubTracingUtil.headersOf(withoutHeaders).isEmpty());

        BMap<BString, Object> headers = ValueCreator.createMapValue();
        headers.put(StringUtils.fromString("Content-Type"), StringUtils.fromString("application/json"));
        headers.put(StringUtils.fromString("CE-ID"), ValueCreator.createArrayValue(
                new BString[]{StringUtils.fromString("evt-1"), StringUtils.fromString("evt-2")}));
        headers.put(StringUtils.fromString("x-retries"), ValueCreator.createArrayValue(new long[]{3}));
        headers.put(StringUtils.fromString("x-empty"), ValueCreator.createArrayValue(new BString[0]));
        headers.put(StringUtils.fromString("x-count"), 7L);
        BMap<BString, Object> message = ValueCreator.createMapValue();
        message.put(StringUtils.fromString("headers"), headers);

        Map<String, String> read = WebSubTracingUtil.headersOf(message);
        Assert.assertEquals(read, Map.of("content-type", "application/json", "ce-id", "evt-1", "x-retries", "3"));
    }

    private static WebSubEventObserver observer() {
        WebSubEventObserver observer = new WebSubEventObserver(false);
        observer.target("http://localhost:9191/hub", "orders");
        return observer;
    }
}
