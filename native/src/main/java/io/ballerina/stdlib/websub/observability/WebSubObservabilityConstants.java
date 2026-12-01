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

/**
 * {@code WebSubObservabilityConstants} holds the metric names, tag keys and tag values of the subscriber.
 */
final class WebSubObservabilityConstants {

    static final String[] METRIC_EVENTS = {"event_total", "Events finishing each stage of their lifecycle"};
    static final String[] METRIC_EVENT_BYTES_TRANSFERRED = {
            "event_bytes_transferred_total", "Total payload bytes moved"};
    static final String[] METRIC_INTERNAL_OPERATION_DURATION = {
            "event_internal_operation_duration_seconds", "Time taken by calls the connector makes on its own"};
    static final String[] METRIC_LINKS_ACTIVE = {
            "event_links_active", "Verified WebSub subscriptions whose lease has not run out"};
    static final String[] METRIC_LINK_TRANSITIONS = {
            "event_link_transitions_total", "Expiries of WebSub subscriptions whose lease ran out"};
    static final String[] METRIC_LINK_EXPIRY = {
            "event_link_expiry_seconds", "Seconds until the verified lease of a WebSub subscription runs out"};

    static final String TAG_ERROR_TYPE = "error.type";
    static final String TAG_SERVER_ADDRESS = "server.address";
    static final String TAG_SERVER_PORT = "server.port";

    static final String TAG_MODULE = "module";
    static final String TAG_PROTOCOL = "protocol";
    static final String TAG_TYPE = "type";
    static final String TAG_DIRECTION = "direction";
    static final String TAG_INSTANCE_URL = "host";

    static final String TAG_DESTINATION_TEMPLATE = "destination.template";
    static final String TAG_DESTINATION_KIND = "destination.kind";
    static final String TAG_DESTINATION_NAME = "destination.name";
    static final String TAG_CONSUMER_GROUP = "consumer.group";
    static final String TAG_DESTINATION_PARTITION = "destination.partition";

    static final String TAG_EVENT_STAGE = "event.stage";
    static final String TAG_EVENT_OUTCOME = "event.outcome";
    static final String TAG_EVENT_OUTCOME_REASON = "event.outcome_reason";
    static final String TAG_HANDLER_NAME = "handler.name";
    static final String TAG_EVENT_TYPE = "event.type";
    static final String TAG_EVENT_BACKFILL = "event.backfill";
    static final String TAG_LINK_KIND = "link.kind";
    static final String TAG_LINK_TRANSITION = "link.transition";
    static final String TAG_OPERATION_TYPE = "operation.type";

    static final String TAG_EVENT_ID = "event.id";
    static final String TAG_EVENT_SIZE = "event.size";
    static final String TAG_EVENT_CONTENT_TYPE = "event.content_type";

    static final String NONE = "none";
    static final String OTHER_ERROR = "_OTHER";

    static final String MODULE_WEBSUB = "websub";
    // The transport vocabulary of the standard has no WebSub entry: content distribution is a webhook over HTTP
    static final String PROTOCOL_HTTP_WEBHOOK = "http_webhook";
    static final String TYPE_LISTENER = "listener";
    static final String DESTINATION_KIND_TOPIC = "topic";
    static final String EVENT_TYPE_NOTIFICATION = "notification";
    static final String HANDLER_ON_EVENT_NOTIFICATION = "onEventNotification";

    static final String DIRECTION_INBOUND = "inbound";

    static final String STAGE_RECEIVED = "received";
    static final String STAGE_SETTLED = "settled";

    static final String OUTCOME_SUCCESS = "success";
    static final String OUTCOME_SKIPPED = "skipped";
    static final String OUTCOME_ACCEPTED = "accepted";
    static final String OUTCOME_REJECTED = "rejected";
    static final String OUTCOME_RELEASED = "released";

    static final String LINK_SUBSCRIPTION = "subscription";
    static final String TRANSITION_EXPIRED = "expired";

    static final String PORT_HTTP = "80";
    static final String PORT_HTTPS = "443";

    // WebSub gives a notification no id; a hub that follows the CloudEvents HTTP binding sends one in this header
    static final String HEADER_CLOUDEVENTS_ID = "ce-id";
    static final String HEADER_CONTENT_TYPE = "content-type";

    private WebSubObservabilityConstants() {
    }
}
