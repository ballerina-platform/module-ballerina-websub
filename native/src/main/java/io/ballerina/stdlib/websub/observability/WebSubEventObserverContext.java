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

import static io.ballerina.stdlib.websub.observability.WebSubObservabilityConstants.NONE;

/**
 * {@code WebSubEventObserverContext} carries the identity, hub and topic tags of the {@code event_*} metrics.
 */
class WebSubEventObserverContext extends ObserverContext {

    WebSubEventObserverContext(String serverAddress, String serverPort, String destination) {
        addTag(WebSubObservabilityConstants.TAG_MODULE, WebSubObservabilityConstants.MODULE_WEBSUB);
        addTag(WebSubObservabilityConstants.TAG_PROTOCOL, WebSubObservabilityConstants.PROTOCOL_HTTP_WEBHOOK);
        addTag(WebSubObservabilityConstants.TAG_TYPE, WebSubObservabilityConstants.TYPE_LISTENER);
        addTag(WebSubObservabilityConstants.TAG_SERVER_ADDRESS, serverAddress != null ? serverAddress : NONE);
        addTag(WebSubObservabilityConstants.TAG_SERVER_PORT, serverPort != null ? serverPort : NONE);
        addTag(WebSubObservabilityConstants.TAG_DESTINATION_TEMPLATE, destination != null ? destination : NONE);
    }
}
