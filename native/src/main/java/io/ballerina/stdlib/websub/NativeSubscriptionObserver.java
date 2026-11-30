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

import io.ballerina.runtime.api.values.BObject;
import io.ballerina.runtime.api.values.BString;
import io.ballerina.stdlib.websub.observability.WebSubEventObserver;
import io.ballerina.stdlib.websub.observability.WebSubTracingUtil;

import java.util.Objects;

import static io.ballerina.stdlib.websub.Constants.SERVICE_REGISTRY;

/**
 * {@code NativeSubscriptionObserver} reports the activity of a subscriber service to its {@link WebSubEventObserver}.
 */
public final class NativeSubscriptionObserver {

    private static final String NATIVE_DATA_KEY = "WEBSUB_EVENT_OBSERVER";

    private NativeSubscriptionObserver() {
    }

    static void attach(BObject subscriberService, BObject httpService) {
        WebSubEventObserver observer = WebSubEventObserver.create();
        httpService.addNativeData(NATIVE_DATA_KEY, observer);
        subscriberService.addNativeData(NATIVE_DATA_KEY, observer);
    }

    static WebSubEventObserver observerOf(BObject service) {
        Object observer = service == null ? null : service.getNativeData(NATIVE_DATA_KEY);
        return observer instanceof WebSubEventObserver webSubEventObserver ? webSubEventObserver : null;
    }

    public static void observeTarget(BObject httpService, BString hub, BString topic) {
        WebSubEventObserver observer = observerOf(httpService);
        if (observer != null) {
            observer.target(value(hub), value(topic));
        }
    }

    public static void observeReceived(BObject httpService, BObject request, Object payload) {
        WebSubEventObserver observer = observerOf(httpService);
        if (observer != null) {
            long size = payload instanceof BString text ? WebSubTracingUtil.eventSize(request, text) : 0;
            observer.received(size);
        }
    }

    public static void observeDiscarded(BObject httpService, BString reason) {
        WebSubEventObserver observer = observerOf(httpService);
        if (observer != null) {
            observer.discarded(value(reason));
        }
    }

    public static void observeSettled(BObject httpService, long statusCode, boolean dispatched) {
        WebSubEventObserver observer = observerOf(httpService);
        if (observer != null) {
            observer.settled((int) statusCode, dispatched);
        }
    }

    public static void observeSubscriptionRequest(BObject httpService, BString operation, long startNanos,
                                                  Object error) {
        WebSubEventObserver observer = observerOf(httpService);
        if (observer != null) {
            observer.subscriptionRequest(value(operation), startNanos, error);
        }
    }

    public static void subscriptionVerified(BObject httpService, Object leaseSeconds) {
        WebSubEventObserver observer = observerOf(httpService);
        if (observer != null) {
            observer.verified(parseLeaseSeconds(leaseSeconds));
        }
    }

    public static void subscriptionDenied(BObject httpService) {
        WebSubEventObserver observer = observerOf(httpService);
        if (observer != null) {
            observer.ended();
        }
    }

    public static void unsubscriptionVerified(BObject httpService) {
        WebSubEventObserver observer = observerOf(httpService);
        if (observer != null) {
            observer.ended();
        }
    }

    static void closed(BObject httpService) {
        WebSubEventObserver observer = observerOf(httpService);
        if (observer != null) {
            observer.closed();
        }
    }

    public static void stopSubscriptions(BObject websubListener) {
        Object serviceRegistry = websubListener.getNativeData(SERVICE_REGISTRY);
        if (Objects.isNull(serviceRegistry)) {
            return;
        }
        for (BObject httpService : ((ServiceRegistry) serviceRegistry).getAttachedServices()) {
            closed(httpService);
        }
    }

    static Long parseLeaseSeconds(Object leaseSeconds) {
        if (!(leaseSeconds instanceof BString text)) {
            return null;
        }
        try {
            long seconds = Long.parseLong(text.getValue().trim());
            return seconds >= 0 ? seconds : null;
        } catch (NumberFormatException e) {
            return null;
        }
    }

    private static String value(BString text) {
        return text == null ? null : text.getValue();
    }
}
