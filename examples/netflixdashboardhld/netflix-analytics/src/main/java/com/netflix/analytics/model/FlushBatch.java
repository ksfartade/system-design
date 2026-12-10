package com.netflix.analytics.model;

import org.apache.kafka.common.TopicPartition;

import java.util.List;
import java.util.Map;

public record FlushBatch(
        Map<AggregationKey, Long> counters,
        Map<AggregationKey, List<Long>> eventOffsets,
        Map<TopicPartition, Long> firstOffsets,
        Map<TopicPartition, Long> nextOffsets,
        long eventCount
) {}