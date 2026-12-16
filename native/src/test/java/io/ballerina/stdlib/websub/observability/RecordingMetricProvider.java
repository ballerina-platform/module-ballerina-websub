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

import io.ballerina.runtime.observability.metrics.Counter;
import io.ballerina.runtime.observability.metrics.DefaultMetricRegistry;
import io.ballerina.runtime.observability.metrics.Gauge;
import io.ballerina.runtime.observability.metrics.MetricId;
import io.ballerina.runtime.observability.metrics.MetricRegistry;
import io.ballerina.runtime.observability.metrics.Snapshot;
import io.ballerina.runtime.observability.metrics.StatisticConfig;
import io.ballerina.runtime.observability.metrics.Tag;
import io.ballerina.runtime.observability.metrics.noop.NoOpMetricProvider;

import java.util.HashMap;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;
import java.util.stream.Stream;

/**
 * A metric provider that keeps the values it is given, so tests can read what was recorded. While it is installed,
 * it is the provider of the default registry. It extends the no-op provider because the runtime replaces the default
 * registry only while that registry has a no-op provider.
 */
public final class RecordingMetricProvider extends NoOpMetricProvider implements AutoCloseable {

    private final Map<MetricId, RecordedCounter> counters = new ConcurrentHashMap<>();
    private final Map<MetricId, RecordedGauge> gauges = new ConcurrentHashMap<>();
    private final MetricRegistry previous;

    private RecordingMetricProvider() {
        previous = DefaultMetricRegistry.getInstance();
    }

    /**
     * Installs a new recording provider as the provider of the default registry until it is closed.
     *
     * @return the installed provider
     */
    public static RecordingMetricProvider install() {
        RecordingMetricProvider provider = new RecordingMetricProvider();
        DefaultMetricRegistry.setInstance(new MetricRegistry(provider));
        return provider;
    }

    @Override
    public void close() {
        DefaultMetricRegistry.setInstance(previous);
    }

    /**
     * Sums the counters of a metric whose tags include the given tags.
     *
     * @param name the metric name
     * @param tags the tags a series must have
     * @return the sum of the matching counters
     */
    public long counter(String name, Map<String, String> tags) {
        return counters.entrySet().stream().filter(entry -> matches(entry.getKey(), name, tags))
                .mapToLong(entry -> entry.getValue().getValue()).sum();
    }

    /**
     * Sums the gauges of a metric whose tags include the given tags.
     *
     * @param name the metric name
     * @param tags the tags a series must have
     * @return the sum of the matching gauges
     */
    public double gauge(String name, Map<String, String> tags) {
        return gauges.entrySet().stream().filter(entry -> matches(entry.getKey(), name, tags))
                .mapToDouble(entry -> entry.getValue().getValue()).sum();
    }

    /**
     * Returns the number of series of a metric whose tags include the given tags.
     *
     * @param name the metric name
     * @param tags the tags a series must have
     * @return the number of matching series
     */
    public long series(String name, Map<String, String> tags) {
        return counters.keySet().stream().filter(id -> matches(id, name, tags)).count()
                + gauges.keySet().stream().filter(id -> matches(id, name, tags)).count();
    }

    /**
     * Returns the tags of the only series of a metric.
     *
     * @param name the metric name
     * @return the tags of the series
     */
    public Map<String, String> onlyTags(String name) {
        MetricId[] ids = Stream.concat(counters.keySet().stream(), gauges.keySet().stream())
                .filter(id -> id.getName().equals(name)).toArray(MetricId[]::new);
        if (ids.length != 1) {
            throw new AssertionError(ids.length + " series of " + name);
        }
        Map<String, String> tags = new HashMap<>();
        for (Tag tag : ids[0].getTags()) {
            tags.put(tag.getKey(), tag.getValue());
        }
        return tags;
    }

    private static boolean matches(MetricId id, String name, Map<String, String> tags) {
        if (!id.getName().equals(name)) {
            return false;
        }
        for (Map.Entry<String, String> tag : tags.entrySet()) {
            if (!id.getTags().contains(Tag.of(tag.getKey(), tag.getValue()))) {
                return false;
            }
        }
        return true;
    }

    @Override
    public Counter newCounter(MetricId metricId) {
        return counters.computeIfAbsent(metricId, RecordedCounter::new);
    }

    @Override
    public Gauge newGauge(MetricId metricId, StatisticConfig... statisticConfigs) {
        return gauges.computeIfAbsent(metricId, id -> new RecordedGauge(id, statisticConfigs));
    }

    private static final class RecordedCounter implements Counter {
        private final MetricId id;
        private long value;

        private RecordedCounter(MetricId id) {
            this.id = id;
        }

        @Override
        public MetricId getId() {
            return id;
        }

        @Override
        public synchronized void reset() {
            value = 0;
        }

        @Override
        public synchronized void increment(long amount) {
            value += amount;
        }

        @Override
        public synchronized long getValue() {
            return value;
        }

        @Override
        public synchronized long getValueThenReset() {
            long current = value;
            value = 0;
            return current;
        }
    }

    private static final class RecordedGauge implements Gauge {
        private final MetricId id;
        private final StatisticConfig[] statisticConfigs;
        private double value;
        private long count;
        private double sum;

        private RecordedGauge(MetricId id, StatisticConfig[] statisticConfigs) {
            this.id = id;
            this.statisticConfigs = statisticConfigs.clone();
        }

        @Override
        public MetricId getId() {
            return id;
        }

        @Override
        public synchronized void increment(double amount) {
            record(value + amount);
        }

        @Override
        public synchronized void decrement(double amount) {
            record(value - amount);
        }

        @Override
        public synchronized void setValue(double newValue) {
            record(newValue);
        }

        private void record(double newValue) {
            value = newValue;
            count++;
            sum += newValue;
        }

        @Override
        public synchronized double getValue() {
            return value;
        }

        @Override
        public synchronized long getCount() {
            return count;
        }

        @Override
        public synchronized double getSum() {
            return sum;
        }

        @Override
        public Snapshot[] getSnapshots() {
            return new Snapshot[0];
        }

        @Override
        public StatisticConfig[] getStatisticsConfig() {
            return statisticConfigs.clone();
        }
    }
}
