package com.netflix.analytics.consumer;

import com.netflix.analytics.aggregation.ViewCountBuffer;
import com.netflix.analytics.config.DatabaseConfig;
import com.netflix.analytics.model.*;
import com.netflix.analytics.repository.ViewCountRepository;
import com.netflix.analytics.worker.FlushWorker;
import com.fasterxml.jackson.databind.ObjectMapper;

import org.apache.kafka.clients.consumer.*;
import org.apache.kafka.common.TopicPartition;

import java.time.*;
import java.time.temporal.ChronoUnit;
import java.util.*;
import java.util.concurrent.*;
import java.util.concurrent.atomic.AtomicReference;
import com.netflix.analytics.repository.OffsetRepository;

public class BufferedViewEventConsumer {

    private static final int MAX_BUFFER_EVENTS = 10_000;

    public static void main(String[] args) throws Exception {

        Properties props = new Properties();

        props.put("bootstrap.servers", "localhost:9092");
        // props.put("group.id", "buffered-view-service");
        props.put("group.id", "partial-view-service");
        props.put("auto.offset.reset", "none");
        props.put("enable.auto.commit", false);
        // props.put("auto.offset.reset", "earliest");
        props.put("max.poll.records", 500);

        props.put("key.deserializer",
                "org.apache.kafka.common.serialization.StringDeserializer");

        props.put("value.deserializer",
                "org.apache.kafka.common.serialization.StringDeserializer");

        ObjectMapper mapper = new ObjectMapper();

        ViewCountBuffer buffer = new ViewCountBuffer();

        ViewCountRepository repository = new ViewCountRepository();

        BlockingQueue<FlushBatch> completedBatches = new LinkedBlockingQueue<>();

        AtomicReference<Throwable> fatalError = new AtomicReference<>();

        FlushWorker worker = new FlushWorker(
                buffer,
                repository,
                completedBatches,
                fatalError);

        ScheduledExecutorService scheduler = Executors.newSingleThreadScheduledExecutor();

        // Enable this later for our failure test
        // worker.failNextFlush();

        scheduler.scheduleWithFixedDelay(
                worker,
                5,
                5,
                TimeUnit.SECONDS);

        try (KafkaConsumer<String, String> consumer = new KafkaConsumer<>(props)) {

            OffsetRepository offsetRepository = new OffsetRepository();

            System.out.println("BUffered event consumer started....");
            consumer.subscribe(List.of("view-events-partial"),
                    new ConsumerRebalanceListener() {

                        @Override
                        public void onPartitionsRevoked(
                                Collection<TopicPartition> partitions) {
                            System.out.println(
                                    "Partitions revoked: " + partitions);
                        }

                        @Override
                        public void onPartitionsAssigned(
                                Collection<TopicPartition> partitions) {

                            Map<TopicPartition, Long> beginningOffsets = consumer.beginningOffsets(partitions);

                            Map<TopicPartition, Long> endOffsets = consumer.endOffsets(partitions);

                            for (TopicPartition partition : partitions) {

                                try {
                                    long checkpoint = offsetRepository.initializeAndGet(
                                            "partial-view-service",
                                            partition,
                                            beginningOffsets.get(partition));

                                    if (checkpoint < beginningOffsets.get(partition)
                                            || checkpoint > endOffsets.get(partition)) {
                                        throw new IllegalStateException(
                                                "Checkpoint outside available range");
                                    }

                                    consumer.seek(partition, checkpoint);

                                    System.out.printf(
                                            "[RECOVERY] %s -> offset %d%n",
                                            partition,
                                            checkpoint);

                                } catch (Exception e) {

                                    throw new IllegalStateException(
                                            "Checkpoint recovery failed", e);
                                }
                            }
                        }
                    });
            while (true) {
                // System.out.println("Listening to the events...");

                if (fatalError.get() != null) {
                    throw new IllegalStateException(
                            "Flush worker failed",
                            fatalError.get());
                }

                // Commit only successfully flushed offsets
                FlushBatch completed;

                while ((completed = completedBatches.poll()) != null) {

                    Map<TopicPartition, OffsetAndMetadata> offsets = new HashMap<>();

                    completed.nextOffsets().forEach(
                            (partition, offset) -> offsets.put(
                                    partition,
                                    new OffsetAndMetadata(offset)));

                    consumer.commitSync(offsets);

                    System.out.println(
                            "[KAFKA COMMIT] " + offsets);
                }

                // Basic backpressure
                if (buffer.size() >= MAX_BUFFER_EVENTS) {

                    consumer.pause(consumer.assignment());

                } else {

                    consumer.resume(consumer.paused());
                }

                ConsumerRecords<String, String> records = consumer.poll(Duration.ofMillis(200));

                if (!records.isEmpty()) {
                    System.out.println(
                            "[CONSUMER] Active buffer: "
                                    + buffer.size());
                }

                for (ConsumerRecord<String, String> record : records) {

                    ViewEvent event = mapper.readValue(
                            record.value(),
                            ViewEvent.class);

                    OffsetDateTime hourBucket = Instant.ofEpochMilli(event.timestamp())
                            .atOffset(ZoneOffset.UTC)
                            .truncatedTo(ChronoUnit.HOURS);

                    AggregationKey key = new AggregationKey(
                            event.contentId(),
                            event.country(),
                            hourBucket,
                            record.partition());

                    TopicPartition partition = new TopicPartition(
                            record.topic(),
                            record.partition());

                    buffer.add(
                            key,
                            partition,
                            record.offset());
                }
            }

        } finally {

            scheduler.shutdown();

            if (!scheduler.awaitTermination(
                    30, TimeUnit.SECONDS)) {
                scheduler.shutdownNow();
            }

            DatabaseConfig.close();
        }
    }
}