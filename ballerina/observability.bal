// Copyright (c) 2026, WSO2 LLC. (https://www.wso2.com).
//
// WSO2 LLC. licenses this file to you under the Apache License,
// Version 2.0 (the "License"); you may not use this file except
// in compliance with the License.
// You may obtain a copy of the License at
//
// http://www.apache.org/licenses/LICENSE-2.0
//
// Unless required by applicable law or agreed to in writing,
// software distributed under the License is distributed on an
// "AS IS" BASIS, WITHOUT WARRANTIES OR CONDITIONS OF ANY
// KIND, either express or implied.  See the License for the
// specific language governing permissions and limitations
// under the License.

import ballerina/http;
import ballerina/jballerina.java;

// `event.outcome_reason` values
const string REASON_NO_HANDLER_MATCHED = "no_handler_matched";
const string REASON_SIGNATURE_INVALID = "signature_invalid";
const string REASON_VALIDATION_FAILED = "validation_failed";

// `operation.type` values
const string OPERATION_SUBSCRIBE = "subscribe";
const string OPERATION_UNSUBSCRIBE = "unsubscribe";

isolated function observeTarget(HttpService subscriber, string hub, string topic) = @java:Method {
    'class: "io.ballerina.stdlib.websub.NativeSubscriptionObserver"
} external;

isolated function observeReceived(HttpService subscriber, http:Request request, string? payload) = @java:Method {
    'class: "io.ballerina.stdlib.websub.NativeSubscriptionObserver"
} external;

isolated function observeDiscarded(HttpService subscriber, string reason) = @java:Method {
    'class: "io.ballerina.stdlib.websub.NativeSubscriptionObserver"
} external;

isolated function observeSettled(HttpService subscriber, int statusCode, boolean dispatched) = @java:Method {
    'class: "io.ballerina.stdlib.websub.NativeSubscriptionObserver"
} external;

isolated function observeSubscriptionRequest(HttpService subscriber, string operation, int startNanos,
                                             error? err) = @java:Method {
    'class: "io.ballerina.stdlib.websub.NativeSubscriptionObserver"
} external;

isolated function subscriptionVerified(HttpService subscriber, string? leaseSeconds) = @java:Method {
    'class: "io.ballerina.stdlib.websub.NativeSubscriptionObserver"
} external;

isolated function subscriptionDenied(HttpService subscriber) = @java:Method {
    'class: "io.ballerina.stdlib.websub.NativeSubscriptionObserver"
} external;

isolated function unsubscriptionVerified(HttpService subscriber) = @java:Method {
    'class: "io.ballerina.stdlib.websub.NativeSubscriptionObserver"
} external;

isolated function isObservabilityEnabled() returns boolean = @java:Method {
    'class: "io.ballerina.runtime.observability.ObserveUtils"
} external;

isolated function nanoTime() returns int = @java:Method {
    'class: "java.lang.System"
} external;
