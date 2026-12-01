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

import io.ballerina.runtime.observability.metrics.MetricId;
import io.ballerina.runtime.observability.metrics.MetricRegistry;
import io.ballerina.runtime.observability.metrics.PolledGauge;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.function.DoubleSupplier;
import java.util.function.Supplier;

/**
 * {@code LinkExpiryGauges} shares one {@code event_link_expiry_seconds} series between the subscribers whose tags
 * match, and removes the series when the last of them lets go.
 */
final class LinkExpiryGauges {

    private final Supplier<MetricRegistry> registry;
    private final Object lock = new Object();
    private final Map<MetricId, Series> seriesById = new HashMap<>();

    LinkExpiryGauges(Supplier<MetricRegistry> registry) {
        this.registry = registry;
    }

    Owner register(MetricId id, DoubleSupplier expirySeconds) {
        synchronized (lock) {
            Series shared = seriesById.get(id);
            if (shared == null) {
                MetricRegistry metricRegistry = registry.get();
                shared = new Series(id, metricRegistry);
                shared.gauge = metricRegistry.polledGauge(id, shared, Series::soonest);
                seriesById.put(id, shared);
            }
            Owner owner = new Owner(shared, expirySeconds);
            shared.owners.add(owner);
            return owner;
        }
    }

    void unregister(Owner owner) {
        synchronized (lock) {
            Series shared = owner.series;
            if (!shared.owners.remove(owner) || !shared.owners.isEmpty()) {
                return;
            }
            seriesById.remove(shared.id);
            shared.metricRegistry.unregister(shared.gauge);
        }
    }

    /**
     * One subscriber's hold on a shared series.
     */
    static final class Owner {
        private final Series series;
        private final DoubleSupplier expirySeconds;

        private Owner(Series series, DoubleSupplier expirySeconds) {
            this.series = series;
            this.expirySeconds = expirySeconds;
        }

        double seriesValue() {
            return series.soonest();
        }
    }

    private final class Series {
        private final MetricId id;
        private final MetricRegistry metricRegistry;
        private final List<Owner> owners = new ArrayList<>();
        private PolledGauge gauge;

        private Series(MetricId id, MetricRegistry metricRegistry) {
            this.id = id;
            this.metricRegistry = metricRegistry;
        }

        // The lease that lapses first, NaN when no owner has one
        private double soonest() {
            synchronized (lock) {
                double soonest = Double.NaN;
                for (Owner owner : owners) {
                    double value = owner.expirySeconds.getAsDouble();
                    if (!Double.isNaN(value) && (Double.isNaN(soonest) || value < soonest)) {
                        soonest = value;
                    }
                }
                return soonest;
            }
        }
    }
}
