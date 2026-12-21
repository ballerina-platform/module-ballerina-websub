// Copyright (c) 2026, WSO2 LLC. (http://www.wso2.com).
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
import ballerina/lang.runtime;
import ballerina/log;
import ballerina/observe;
import ballerina/observe.mockextension;
import ballerina/test;
import ballerina/url;
import ballerina/uuid;

// Observability is on for the whole test run (see tests/Config.toml). These tests drive real subscribers against a
// hub of their own, and read the metrics and the spans of the mock tracer that the subscribers produce.

const string OBS_GROUP = "observability";
const string OBS_SPAN_GROUP = "observability-spans";

const string OBS_SECRET = "obs-secret";
const string OBS_HUB_ADDRESS = "127.0.0.1";
// The query string and the user information are not part of the tags
const string OBS_TOPIC = "https://obs:pass@Obs.Topic.Example.com/orders?key=s3cret";
const string OBS_TOPIC_TEMPLATE = "https://obs.topic.example.com/orders";
const string OBS_NO_HANDLER_TOPIC = "obs-no-handler";
const string OBS_FAILED_TOPIC = "obs-failed";
const string OBS_EVENT_ID = "obs-event-1";
const string OBS_TRACE_ID = "4bf92f3577b34da6a3ce929d0e0e4736";
const string OBS_TRACEPARENT_SPAN_ID = "00f067aa0ba902b7";
const string OBS_TRACEPARENT = "00-" + OBS_TRACE_ID + "-" + OBS_TRACEPARENT_SPAN_ID + "-01";
const string OBS_LEASE_SECONDS = "3600";

final string obsHubUrl = string `http://${OBS_HUB_ADDRESS}:${OBS_HUB_PORT}/obs/hub`;

final readonly & map<string[]> OBS_ALLOWED_TAG_KEYS = {
    "event_total": ["module", "protocol", "type", "server.address", "server.port", "destination.template",
        "destination.kind", "consumer.group", "destination.partition", "event.stage", "event.outcome",
        "event.outcome_reason", "handler.name", "event.type", "event.backfill"],
    "event_bytes_transferred_total": ["module", "protocol", "type", "server.address", "server.port",
        "destination.template", "direction"],
    "event_internal_operation_duration_seconds": ["module", "protocol", "type", "server.address", "server.port",
        "destination.template", "operation.type", "error.type"],
    "event_links_active": ["module", "protocol", "type", "server.address", "server.port", "destination.template",
        "link.kind"]
};

final readonly & string[] OBS_EVENT_SCOPED_TAGS = ["event.id", "event.size", "destination.name"];

// The hub of these tests: it accepts every subscription change request and verifies the intent right away
service /obs on new http:Listener(OBS_HUB_PORT) {
    isolated resource function post hub(http:Caller caller, http:Request request) returns error? {
        map<string> params = check request.getFormParams();
        check caller->respond();
        error? verified = obsVerifyIntent(params.get(HUB_CALLBACK), params.get(HUB_MODE), params.get(HUB_TOPIC));
        if verified is error {
            log:printError("[OBS_HUB] intent verification failed", verified);
        }
    }
}

isolated function obsVerifyIntent(string callback, string mode, string topic) returns error? {
    http:Client subscriber = check new (callback);
    string challenge = uuid:createType4AsString();
    string encodedTopic = check url:encode(topic, "UTF-8");
    string response = check subscriber->get(string `?${HUB_MODE}=${mode}&${HUB_TOPIC}=${encodedTopic}` +
            string `&${HUB_CHALLENGE}=${challenge}&${HUB_LEASE_SECONDS}=${OBS_LEASE_SECONDS}`);
    if response != challenge {
        return error(string `intent verification of ${mode} failed`);
    }
}

isolated int obsNotifications = 0;

isolated function obsNotificationCount() returns int {
    lock {
        return obsNotifications;
    }
}

SubscriberService obsSubscriber = @SubscriberServiceConfig {
    target: [obsHubUrl, OBS_TOPIC],
    leaseSeconds: 3600,
    secret: OBS_SECRET,
    unsubscribeOnShutdown: true
}
service object {
    isolated remote function onSubscriptionVerification(SubscriptionVerification msg)
            returns SubscriptionVerificationSuccess {
        log:printDebug("onSubscriptionVerification invoked ", verificationMessage = msg);
        return SUBSCRIPTION_VERIFICATION_SUCCESS;
    }

    isolated remote function onEventNotification(ContentDistributionMessage event)
            returns Acknowledgement|SubscriptionDeletedError? {
        lock {
            obsNotifications += 1;
        }
        json content = <json>event.content;
        if content is map<json> && content["action"] == "delete" {
            return SUBSCRIPTION_DELETED_ERROR;
        }
        return ACKNOWLEDGEMENT;
    }
};

// A subscriber that takes no notifications
SubscriberService obsNoHandlerSubscriber = @SubscriberServiceConfig {
    target: [obsHubUrl, OBS_NO_HANDLER_TOPIC],
    leaseSeconds: 3600,
    unsubscribeOnShutdown: false
}
service object {
    isolated remote function onSubscriptionVerification(SubscriptionVerification msg)
            returns SubscriptionVerificationSuccess {
        log:printDebug("onSubscriptionVerification invoked ", verificationMessage = msg);
        return SUBSCRIPTION_VERIFICATION_SUCCESS;
    }
};

// A subscriber whose hub is down
SubscriberService obsFailedSubscriber = @SubscriberServiceConfig {
    target: [string `http://${OBS_HUB_ADDRESS}:${OBS_DOWN_HUB_PORT}/hub`, OBS_FAILED_TOPIC],
    unsubscribeOnShutdown: false
}
service object {
    isolated remote function onEventNotification(ContentDistributionMessage event) returns Acknowledgement {
        log:printDebug("onEventNotification invoked ", contentDistributionMessage = event);
        return ACKNOWLEDGEMENT;
    }
};

final http:Client obsSubscriberClient = check new (string `http://localhost:${OBS_SUB_PORT}/obs-sub`);
final http:Client obsNoHandlerClient = check new (string `http://localhost:${OBS_NO_HANDLER_SUB_PORT}/obs-sub`);

function obsMetricValue(string name, map<string> tags) returns float {
    float total = 0;
    foreach observe:Metric metric in observe:getAllMetrics() {
        if metric.name != name || !obsHasTags(metric.tags, tags) {
            continue;
        }
        int|float value = metric.value;
        total += value is int ? <float>value : value;
    }
    return total;
}

function obsMetrics(string name, map<string> tags) returns observe:Metric[] =>
    observe:getAllMetrics().filter(metric => metric.name == name && obsHasTags(metric.tags, tags));

function obsHasTags(map<string> actual, map<string> expected) returns boolean {
    foreach [string, string] [key, value] in expected.entries() {
        if actual[key] != value {
            return false;
        }
    }
    return true;
}

function obsServerTags(string port, string template) returns map<string> => {
    "module": "websub",
    "protocol": "http_webhook",
    "type": "listener",
    "server.address": OBS_HUB_ADDRESS,
    "server.port": port,
    "destination.template": template
};

function obsEventTags(string template, string stage, string outcome, string reason, string handlerName)
        returns map<string> {
    map<string> tags = obsServerTags(OBS_HUB_PORT.toString(), template);
    tags["destination.kind"] = "topic";
    tags["consumer.group"] = "none";
    tags["destination.partition"] = "none";
    tags["event.stage"] = stage;
    tags["event.outcome"] = outcome;
    tags["event.outcome_reason"] = reason;
    tags["handler.name"] = handlerName;
    tags["event.type"] = "notification";
    tags["event.backfill"] = "none";
    return tags;
}

function obsEventCount(map<string> tags) returns int => <int>obsMetricValue("event_total", tags);

function obsLinksActive(string template) returns float {
    map<string> tags = obsServerTags(OBS_HUB_PORT.toString(), template);
    tags["link.kind"] = "subscription";
    return obsMetricValue("event_links_active", tags);
}

function obsOperations(string port, string template, string operation, string errorType)
        returns observe:Metric[] {
    map<string> tags = obsServerTags(port, template);
    tags["operation.type"] = operation;
    tags["error.type"] = errorType;
    return obsMetrics("event_internal_operation_duration_seconds", tags);
}

function obsWaitUntil(function () returns boolean condition, decimal timeoutSeconds = 30) returns boolean {
    int attempts = <int>(timeoutSeconds * 10);
    foreach int i in 0 ..< attempts {
        if condition() {
            return true;
        }
        runtime:sleep(0.1);
    }
    return condition();
}

function obsNotify(http:Client subscriber, string payload, string contentType, string? signature = (),
        map<string> headers = {}) returns int|error {
    http:Request request = new;
    request.setTextPayload(payload);
    check request.setContentType(contentType);
    if signature is string {
        request.setHeader(X_HUB_SIGNATURE, signature);
    }
    foreach [string, string] [name, value] in headers.entries() {
        request.setHeader(name, value);
    }
    http:Response response = check subscriber->post("/", request);
    return response.statusCode;
}

function obsSign(string payload) returns string|error {
    byte[] signature = check retrievePayloadSignature(OBS_SECRET, payload);
    return string `sha256=${signature.toBase16()}`;
}

function obsVerify(string mode) returns int|error {
    http:Response response = check obsSubscriberClient->get(
            string `?${HUB_MODE}=${mode}&${HUB_TOPIC}=orders&${HUB_CHALLENGE}=obs&${HUB_LEASE_SECONDS}=60`);
    return response.statusCode;
}

const string OBS_ACCEPTED_PAYLOAD = "{\"action\":\"publish\",\"id\":1}";
const string OBS_DELETED_PAYLOAD = "{\"action\":\"delete\"}";
const string OBS_FORGED_PAYLOAD = "{\"action\":\"forged\"}";
const string OBS_UNSUPPORTED_PAYLOAD = "%PDF-1.4";
const string OBS_MALFORMED_PAYLOAD = "{\"action\":";

float obsLinksBeforeStart = 0;
boolean obsLifecycleDone = false;

@test:Config {groups: [OBS_GROUP]}
function testObservedSubscriberLifecycle() returns error? {
    obsLinksBeforeStart = obsLinksActive(OBS_TOPIC_TEMPLATE);
    Listener obsListener = check new (OBS_SUB_PORT, gracefulShutdownPeriod = 20);
    check obsListener.attach(obsSubscriber, "obs-sub");
    check obsListener.'start();

    // The subscription counts once the hub verified the intent
    test:assertTrue(obsWaitUntil(() => obsLinksActive(OBS_TOPIC_TEMPLATE) == obsLinksBeforeStart + 1.0),
            "the verified subscription is not active");
    test:assertEquals(obsOperations(OBS_HUB_PORT.toString(), OBS_TOPIC_TEMPLATE, "subscribe", "none").length(), 1,
            "the subscription request was not timed");

    map<string> traceHeaders = {"traceparent": OBS_TRACEPARENT, "ce-id": OBS_EVENT_ID};
    test:assertEquals(check obsNotify(obsSubscriberClient, OBS_ACCEPTED_PAYLOAD, "application/json",
            check obsSign(OBS_ACCEPTED_PAYLOAD), traceHeaders), 202);
    test:assertEquals(check obsNotify(obsSubscriberClient, OBS_DELETED_PAYLOAD, "application/json",
            check obsSign(OBS_DELETED_PAYLOAD)), 410);
    // A notification with a wrong signature is acknowledged and dropped
    test:assertEquals(check obsNotify(obsSubscriberClient, OBS_FORGED_PAYLOAD, "application/json",
            "sha256=0000"), 202);
    test:assertEquals(check obsNotify(obsSubscriberClient, OBS_UNSUPPORTED_PAYLOAD, "application/pdf",
            check obsSign(OBS_UNSUPPORTED_PAYLOAD)), 400);
    test:assertEquals(check obsNotify(obsSubscriberClient, OBS_MALFORMED_PAYLOAD, "application/json",
            check obsSign(OBS_MALFORMED_PAYLOAD)), 500);
    test:assertEquals(obsNotificationCount(), 2, "only the two valid notifications reach the handler");

    // The hub verifying the active subscription again renews the lease and does not add a link
    test:assertEquals(check obsVerify("subscribe"), 200);
    test:assertEquals(obsLinksActive(OBS_TOPIC_TEMPLATE), obsLinksBeforeStart + 1.0);

    // A denial takes the subscription down, and a later verification brings it up again
    http:Response denied = check obsSubscriberClient->get(string `?${HUB_MODE}=denied&${HUB_REASON}=obs-test`);
    test:assertEquals(denied.statusCode, 200);
    test:assertEquals(obsLinksActive(OBS_TOPIC_TEMPLATE), obsLinksBeforeStart);
    test:assertEquals(check obsVerify("subscribe"), 200);
    // The subscriber records the verification after it sends the response
    test:assertTrue(obsWaitUntil(() => obsLinksActive(OBS_TOPIC_TEMPLATE) == obsLinksBeforeStart + 1.0),
            "the verification after the denial does not bring the subscription up again");

    // The graceful stop unsubscribes, and the subscription ends once the hub verified the unsubscription
    check obsListener.gracefulStop();
    test:assertEquals(obsLinksActive(OBS_TOPIC_TEMPLATE), obsLinksBeforeStart,
            "the subscription is still active after the unsubscription");
    test:assertEquals(obsOperations(OBS_HUB_PORT.toString(), OBS_TOPIC_TEMPLATE, "unsubscribe", "none").length(), 1,
            "the unsubscription request was not timed");
    obsLifecycleDone = true;
}

@test:Config {groups: [OBS_GROUP], dependsOn: [testObservedSubscriberLifecycle]}
function testObservedNotificationCounts() {
    test:assertTrue(obsLifecycleDone);
    string template = OBS_TOPIC_TEMPLATE;
    test:assertEquals(obsEventCount(obsEventTags(template, "received", "success", "none", "none")), 5);
    test:assertEquals(obsEventCount(obsEventTags(template, "received", "skipped", "signature_invalid", "none")), 1);
    test:assertEquals(obsEventCount(obsEventTags(template, "received", "skipped", "validation_failed", "none")), 2);
    test:assertEquals(obsEventCount(obsEventTags(template, "settled", "accepted", "none", "onEventNotification")), 1);
    test:assertEquals(obsEventCount(obsEventTags(template, "settled", "rejected", "none", "onEventNotification")), 1);
    // The forged notification is acknowledged without a handler run
    test:assertEquals(obsEventCount(obsEventTags(template, "settled", "accepted", "none", "none")), 1);
    test:assertEquals(obsEventCount(obsEventTags(template, "settled", "rejected", "none", "none")), 1);
    test:assertEquals(obsEventCount(obsEventTags(template, "settled", "released", "none", "none")), 1);
    test:assertEquals(obsMetrics("event_total", obsServerTags(OBS_HUB_PORT.toString(), template))
            .reduce(function(int total, observe:Metric metric) returns int => total + <int>metric.value, 0), 13,
            "an unexpected event_total series was recorded");

    map<string> byteTags = obsServerTags(OBS_HUB_PORT.toString(), template);
    byteTags["direction"] = "inbound";
    int expectedBytes = OBS_ACCEPTED_PAYLOAD.toBytes().length() + OBS_DELETED_PAYLOAD.toBytes().length()
            + OBS_FORGED_PAYLOAD.toBytes().length() + OBS_UNSUPPORTED_PAYLOAD.toBytes().length()
            + OBS_MALFORMED_PAYLOAD.toBytes().length();
    test:assertEquals(<int>obsMetricValue("event_bytes_transferred_total", byteTags), expectedBytes);
}

@test:Config {groups: [OBS_GROUP], dependsOn: [testObservedSubscriberLifecycle]}
function testObservedNotificationWithoutHandler() returns error? {
    float linksBefore = obsLinksActive(OBS_NO_HANDLER_TOPIC);
    Listener noHandlerListener = check new (OBS_NO_HANDLER_SUB_PORT);
    check noHandlerListener.attach(obsNoHandlerSubscriber, "obs-sub");
    check noHandlerListener.'start();
    test:assertTrue(obsWaitUntil(() => obsLinksActive(OBS_NO_HANDLER_TOPIC) == linksBefore + 1.0),
            "the verified subscription is not active");

    string payload = "{\"action\":\"ignored\"}";
    test:assertEquals(check obsNotify(obsNoHandlerClient, payload, "application/json"), 501);
    test:assertEquals(obsEventCount(obsEventTags(OBS_NO_HANDLER_TOPIC, "received", "success", "none", "none")), 1);
    test:assertEquals(obsEventCount(obsEventTags(OBS_NO_HANDLER_TOPIC, "received", "skipped", "no_handler_matched",
            "none")), 1);
    // The settlement is recorded after the response is sent
    test:assertTrue(obsWaitUntil(() => obsEventCount(obsEventTags(OBS_NO_HANDLER_TOPIC, "settled", "released", "none",
            "none")) == 1), "the unhandled notification is not settled as released");
    map<string> byteTags = obsServerTags(OBS_HUB_PORT.toString(), OBS_NO_HANDLER_TOPIC);
    byteTags["direction"] = "inbound";
    test:assertEquals(<int>obsMetricValue("event_bytes_transferred_total", byteTags), payload.toBytes().length());

    // Stopping the listener without an unsubscription takes the subscription down
    check noHandlerListener.immediateStop();
    test:assertEquals(obsLinksActive(OBS_NO_HANDLER_TOPIC), linksBefore,
            "the subscription is still active after the listener stopped");
}

@test:Config {groups: [OBS_GROUP]}
function testObservedFailedSubscription() returns error? {
    Listener failedListener = check new (OBS_FAILED_SUB_PORT);
    check failedListener.attach(obsFailedSubscriber, "obs-sub");
    error? started = failedListener.'start();
    test:assertTrue(started is SubscriptionInitiationError, "the subscription to a hub that is down did not fail");
    string port = OBS_DOWN_HUB_PORT.toString();
    test:assertEquals(obsOperations(port, OBS_FAILED_TOPIC, "subscribe", "SubscriptionInitiationError").length(), 1,
            "the failed subscription request was not timed with its error type");
    test:assertEquals(obsOperations(port, OBS_FAILED_TOPIC, "subscribe", "none").length(), 0);
    check failedListener.detach(obsFailedSubscriber);
    check failedListener.immediateStop();
}

@test:Config {
    groups: [OBS_GROUP],
    dependsOn: [testObservedNotificationCounts, testObservedNotificationWithoutHandler, testObservedFailedSubscription,
        testObservedNotificationErrors, testObservedSubscriberWithoutTarget]
}
function testObservedMetricTags() {
    int checked = 0;
    foreach observe:Metric metric in observe:getAllMetrics() {
        string[]? allowed = OBS_ALLOWED_TAG_KEYS[metric.name];
        if allowed is () || metric.tags["module"] != "websub" {
            continue;
        }
        checked += 1;
        string[] keys = metric.tags.keys().sort();
        test:assertEquals(keys, allowed.clone().sort(), string `unexpected tag keys on ${metric.name}`);
        foreach string scoped in OBS_EVENT_SCOPED_TAGS {
            test:assertFalse(metric.tags.hasKey(scoped), string `${metric.name} carries ${scoped}`);
        }
    }
    test:assertTrue(checked > 0, "no event_* series was recorded");
}

// The finished span with the given id, among the spans of the subscribers above
function obsSpanById(string spanId) returns mockextension:Span? {
    foreach int i in 0 ..< 100 {
        foreach mockextension:Span span in mockextension:getFinishedSpans(string `ballerina_websub_svc_${i}`) {
            if span.spanId == spanId {
                return span;
            }
        }
    }
    return ();
}

// The handler spans: verification runs and notification deliveries of the subscribers above
function obsHandlerSpans(string template) returns mockextension:Span[] {
    mockextension:Span[] spans = [];
    foreach int i in 0 ..< 100 {
        foreach mockextension:Span span in mockextension:getFinishedSpans(string `ballerina_websub_svc_${i}`) {
            if span.tags["destination.name"] == template {
                spans.push(span);
            }
        }
    }
    return spans;
}

@test:Config {groups: [OBS_SPAN_GROUP], dependsOn: [testObservedSubscriberLifecycle]}
function testObservedHandlerSpans() {
    mockextension:Span[] spans = obsHandlerSpans(OBS_TOPIC_TEMPLATE);
    foreach mockextension:Span span in spans {
        test:assertEquals(span.tags["module"], "websub");
        test:assertEquals(span.tags["protocol"], "http_webhook");
        test:assertEquals(span.tags["type"], "listener");
        test:assertEquals(span.tags["server.address"], OBS_HUB_ADDRESS);
        test:assertEquals(span.tags["server.port"], OBS_HUB_PORT.toString());
        test:assertEquals(span.tags["destination.kind"], "topic");
        test:assertEquals(span.tags["destination.template"], OBS_TOPIC_TEMPLATE);
    }

    mockextension:Span[] deliveries = spans.filter(span => span.tags["handler.name"] == "onEventNotification");
    test:assertEquals(deliveries.length(), 2, "the two dispatched notifications have no handler span");
    mockextension:Span[] traced = deliveries.filter(span => span.tags["event.id"] == OBS_EVENT_ID);
    test:assertEquals(traced.length(), 1, "the CloudEvents id is not on the handler span");
    mockextension:Span delivery = traced[0];
    test:assertEquals(delivery.tags["event.type"], "notification");
    test:assertEquals(delivery.tags["event.size"], OBS_ACCEPTED_PAYLOAD.toBytes().length().toString());
    // The handler span is a child of the span of the delivery request
    test:assertTrue(delivery.parentId != "" && delivery.parentId != "0", "the handler span has no parent");
    test:assertNotEquals(delivery.parentId, delivery.spanId);
    // and not of the span in the hub's traceparent header
    test:assertNotEquals(delivery.parentId, OBS_TRACEPARENT_SPAN_ID,
            "the handler span is a child of the hub's span instead of the delivery request's span");
    mockextension:Span? request = obsSpanById(delivery.parentId);
    if request is () {
        test:assertFail("the parent of the handler span is not a finished span");
    }
    test:assertEquals(request.traceId, delivery.traceId, "the handler span is not in the delivery request's trace");
    // The parent is the HTTP server span of the POST that delivered the notification
    test:assertEquals(request.tags["span.kind"], "server");
    test:assertEquals(request.tags["protocol"], "http");
    test:assertEquals(request.tags["http.method"], "POST");
    test:assertEquals(request.tags["http.url"], "/obs-sub/");
    test:assertEquals(request.tags["http.status_code"], "202");

    mockextension:Span[] verifications = spans.filter(
            span => span.tags["handler.name"] == "onSubscriptionVerification");
    // The verification at the start, the hub's renewal and the one after the denial
    test:assertEquals(verifications.length(), 3);
    foreach mockextension:Span span in verifications {
        test:assertFalse(span.tags.hasKey("event.type"), "a verification run is not a notification");
        test:assertFalse(span.tags.hasKey("event.id"));
    }
}

const string OBS_ERROR_TOPIC = "obs-errors";
const string OBS_PANIC_PAYLOAD = "{\"action\":\"panic\"}";

// A subscriber whose handler panics on some notifications
SubscriberService obsErrorSubscriber = @SubscriberServiceConfig {
    target: [obsHubUrl, OBS_ERROR_TOPIC],
    leaseSeconds: 3600,
    secret: OBS_SECRET,
    unsubscribeOnShutdown: false
}
service object {
    isolated remote function onSubscriptionVerification(SubscriptionVerification msg)
            returns SubscriptionVerificationSuccess {
        log:printDebug("onSubscriptionVerification invoked ", verificationMessage = msg);
        return SUBSCRIPTION_VERIFICATION_SUCCESS;
    }

    isolated remote function onEventNotification(ContentDistributionMessage event) returns Acknowledgement {
        json content = <json>event.content;
        if content is map<json> && content["action"] == "panic" {
            panic error("the handler failed");
        }
        return ACKNOWLEDGEMENT;
    }
};

final http:Client obsErrorClient = check new (string `http://localhost:${OBS_ERROR_SUB_PORT}/obs-sub`);

@test:Config {groups: [OBS_GROUP]}
function testObservedNotificationErrors() returns error? {
    float linksBefore = obsLinksActive(OBS_ERROR_TOPIC);
    Listener errorListener = check new (OBS_ERROR_SUB_PORT);
    check errorListener.attach(obsErrorSubscriber, "obs-sub");
    check errorListener.'start();
    test:assertTrue(obsWaitUntil(() => obsLinksActive(OBS_ERROR_TOPIC) == linksBefore + 1.0),
            "the verified subscription is not active");

    // A signature made with an algorithm the subscriber does not support
    test:assertEquals(check obsNotify(obsErrorClient, OBS_ACCEPTED_PAYLOAD, "application/json", "md5=0000"), 500);
    // The handler panics: the hub still gets an acknowledgement
    test:assertEquals(check obsNotify(obsErrorClient, OBS_PANIC_PAYLOAD, "application/json",
            check obsSign(OBS_PANIC_PAYLOAD)), 202);
    // The subscriber handles the next notification after the panic
    test:assertEquals(check obsNotify(obsErrorClient, OBS_ACCEPTED_PAYLOAD, "application/json",
            check obsSign(OBS_ACCEPTED_PAYLOAD)), 202);

    string template = OBS_ERROR_TOPIC;
    test:assertEquals(obsEventCount(obsEventTags(template, "received", "success", "none", "none")), 3);
    test:assertEquals(obsEventCount(obsEventTags(template, "received", "skipped", "signature_invalid", "none")), 1);
    // The settlements are recorded after the responses are sent
    test:assertTrue(obsWaitUntil(() => obsEventCount(obsEventTags(template, "settled", "released", "none", "none")) == 1),
            "the notification with the unsupported signature is not settled as released");
    test:assertTrue(obsWaitUntil(() => obsEventCount(obsEventTags(template, "settled", "accepted", "none",
            "onEventNotification")) == 2), "the handled notifications are not settled as accepted");
    map<string> byteTags = obsServerTags(OBS_HUB_PORT.toString(), template);
    byteTags["direction"] = "inbound";
    test:assertEquals(<int>obsMetricValue("event_bytes_transferred_total", byteTags),
            OBS_ACCEPTED_PAYLOAD.toBytes().length() * 2 + OBS_PANIC_PAYLOAD.toBytes().length());

    check errorListener.immediateStop();
    test:assertEquals(obsLinksActive(OBS_ERROR_TOPIC), linksBefore);
}

// A subscriber without a hub to subscribe to, which still asks to unsubscribe on shutdown
SubscriberService obsNoTargetSubscriber = @SubscriberServiceConfig {
    unsubscribeOnShutdown: true
}
service object {
    isolated remote function onEventNotification(ContentDistributionMessage event) returns Acknowledgement {
        log:printDebug("onEventNotification invoked ", contentDistributionMessage = event);
        return ACKNOWLEDGEMENT;
    }
};

@test:Config {groups: [OBS_GROUP]}
function testObservedSubscriberWithoutTarget() returns error? {
    map<string> tags = obsServerTags("none", "none");
    tags["server.address"] = "none";
    int requestsBefore = obsMetrics("event_internal_operation_duration_seconds", tags).length();
    Listener noTargetListener = check new (OBS_NO_TARGET_SUB_PORT, gracefulShutdownPeriod = 1);
    check noTargetListener.attach(obsNoTargetSubscriber, "obs-sub");
    check noTargetListener.'start();
    check noTargetListener.gracefulStop();
    // Neither a subscription nor an unsubscription request was sent, so none was timed
    test:assertEquals(obsMetrics("event_internal_operation_duration_seconds", tags).length(), requestsBefore);
}
