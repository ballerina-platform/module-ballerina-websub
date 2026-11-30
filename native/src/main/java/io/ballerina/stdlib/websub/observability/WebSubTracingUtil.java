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
import io.ballerina.runtime.api.values.BString;
import io.ballerina.runtime.observability.ObserveUtils;
import io.ballerina.runtime.observability.ObserverContext;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import java.nio.charset.StandardCharsets;

/**
 * {@code WebSubTracingUtil} sets the observer context of a subscriber handler run on the strand.
 */
public final class WebSubTracingUtil {

    private static final Logger log = LoggerFactory.getLogger(WebSubTracingUtil.class);

    private WebSubTracingUtil() {
    }

    public static long eventSize(BString payload) {
        if (!ObserveUtils.isObservabilityEnabled() || payload == null) {
            return 0;
        }
        try {
            return payload.getValue().getBytes(StandardCharsets.UTF_8).length;
        } catch (Throwable t) {
            log.debug("Failed to measure a WebSub notification", t);
            return 0;
        }
    }

    // The runtime picks up the observer context of the current frame when the handler starts
    public static HandlerScope startHandler(Environment env, WebSubEventObserver observer, String handlerName) {
        if (!ObserveUtils.isObservabilityEnabled()) {
            return null;
        }
        try {
            ObserverContext current = ObserveUtils.getObserverContextOfCurrentFrame(env);
            boolean tracing = ObserveUtils.isTracingEnabled();
            ObserverContext context = new ObserverContext();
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
}
