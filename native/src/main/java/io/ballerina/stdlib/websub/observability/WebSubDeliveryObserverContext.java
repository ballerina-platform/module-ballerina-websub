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
import io.ballerina.runtime.observability.tracer.BSpan;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import java.util.Map;

/**
 * {@code WebSubDeliveryObserverContext} tags the span of a subscriber handler run when the runtime attaches it.
 */
class WebSubDeliveryObserverContext extends ObserverContext {

    private static final Logger log = LoggerFactory.getLogger(WebSubDeliveryObserverContext.class);

    private final Map<String, String> spanTags;

    WebSubDeliveryObserverContext(Map<String, String> spanTags) {
        this.spanTags = spanTags;
    }

    @Override
    public void setSpan(BSpan span) {
        super.setSpan(span);
        if (span == null) {
            return;
        }
        try {
            span.addTags(spanTags);
        } catch (Throwable t) {
            log.debug("Failed to tag a WebSub handler span", t);
        }
    }
}
