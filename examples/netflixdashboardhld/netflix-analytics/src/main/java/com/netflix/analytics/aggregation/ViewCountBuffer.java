package com.netflix.analytics.aggregation;

import com.netflix.analytics.model.AggregationKey;
import com.netflix.analytics.model.FlushBatch;
import org.apache.kafka.common.TopicPartition;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

public class ViewCountBuffer {

    private Map<AggregationKey, Long> counters =
            new HashMap<>();
            
    private Map<AggregationKey, List<Long>> eventOffsets =
        new HashMap<>();

    private Map<TopicPartition, Long> nextOffsets =
            new HashMap<>();

    private Map<TopicPartition, Long> firstOffsets =
        new HashMap<>();

    private long eventCount = 0;

    public synchronized void add(
            AggregationKey key,
            TopicPartition partition,
            long offset
    ) {
        counters.merge(key, 1L, Long::sum);
        eventOffsets
        .computeIfAbsent(
                key,
                k -> new ArrayList<>()
        )
        .add(offset);

        nextOffsets.merge(
                partition,
                offset + 1,
                Math::max
        );

        firstOffsets.putIfAbsent(partition, offset);

        eventCount++;
    }

    public synchronized FlushBatch freeze() {

        if (eventCount == 0) {
            return null;
        }

        FlushBatch batch = new FlushBatch(
                counters,
                eventOffsets,
                firstOffsets,
                nextOffsets,
                eventCount
        );

        // Swap references  
        counters = new HashMap<>();
        eventOffsets = new HashMap<>();
        firstOffsets = new HashMap<>();
        nextOffsets = new HashMap<>();
        eventCount = 0;

        return batch;
    }

    public synchronized long size() {
        return eventCount;
    }
}