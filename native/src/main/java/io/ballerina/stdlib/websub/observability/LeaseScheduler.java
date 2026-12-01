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

import java.util.concurrent.Executors;
import java.util.concurrent.ScheduledExecutorService;
import java.util.concurrent.ScheduledFuture;
import java.util.concurrent.ScheduledThreadPoolExecutor;
import java.util.concurrent.TimeUnit;

/**
 * {@code LeaseScheduler} runs the lease expiry checks of every subscriber on one daemon thread.
 */
final class LeaseScheduler {

    private LeaseScheduler() {
    }

    private static final class Holder {
        private static final ScheduledExecutorService EXECUTOR = create();

        private static ScheduledExecutorService create() {
            ScheduledThreadPoolExecutor executor = new ScheduledThreadPoolExecutor(1, runnable -> {
                Thread thread = Executors.defaultThreadFactory().newThread(runnable);
                thread.setName("websub-lease-scheduler");
                thread.setDaemon(true);
                return thread;
            });
            // A cancelled expiry check must not keep the subscriber reachable until its time comes
            executor.setRemoveOnCancelPolicy(true);
            return executor;
        }
    }

    static ScheduledFuture<?> schedule(Runnable task, long delayMillis) {
        return Holder.EXECUTOR.schedule(task, Math.max(0, delayMillis), TimeUnit.MILLISECONDS);
    }

    static void cancel(ScheduledFuture<?> future) {
        if (future != null) {
            future.cancel(false);
        }
    }
}
