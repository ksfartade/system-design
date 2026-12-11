package com.example.classifier.worker;

import com.example.classifier.config.KafkaConfig;
import com.example.classifier.service.CpuIntensiveClassifier;

import org.apache.kafka.clients.consumer.*;
import org.apache.kafka.clients.producer.*;
import org.apache.kafka.common.TopicPartition;

import java.time.Duration;
import java.util.*;
import java.util.concurrent.*;

public class AsyncTransactionalWorker {

    private static final int THREADS = 4;

    private static final int POLL_SIZE = 100;

    private static final int BUFFER_CAPACITY = 1000;

    private static final int HIGH_WATERMARK = 800;

    private static final int LOW_WATERMARK = 400;

    private static final int TXN_BATCH_SIZE = 100;

    private static final long MAX_BATCH_WAIT_MS = 50;

    private static final int TOTAL_MESSAGES = 10_000;

    public static void main(String[] args) throws Exception {

        String runId = UUID.randomUUID().toString();

        ThreadPoolExecutor executor = new ThreadPoolExecutor(
                THREADS,
                THREADS,
                0L,
                TimeUnit.MILLISECONDS,
                new ArrayBlockingQueue<>(BUFFER_CAPACITY),
                new ThreadPoolExecutor.AbortPolicy());

        Map<TopicPartition, TreeMap<Long, TaskState>> partitionStates = new HashMap<>();

        Properties consumerProps = new Properties();

        consumerProps.put("bootstrap.servers",
                KafkaConfig.BOOTSTRAP_SERVERS);

        consumerProps.put("group.id",
                "async-worker-" + runId);

        consumerProps.put("key.deserializer",
                "org.apache.kafka.common.serialization.StringDeserializer");

        consumerProps.put("value.deserializer",
                "org.apache.kafka.common.serialization.StringDeserializer");

        consumerProps.put("enable.auto.commit", false);
        consumerProps.put("auto.offset.reset", "earliest");
        consumerProps.put("isolation.level", "read_committed");

        consumerProps.put("max.poll.records", POLL_SIZE);
        consumerProps.put("max.poll.interval.ms", 300000);

        Properties producerProps = new Properties();

        producerProps.put("bootstrap.servers",
                KafkaConfig.BOOTSTRAP_SERVERS);

        producerProps.put("key.serializer",
                "org.apache.kafka.common.serialization.StringSerializer");

        producerProps.put("value.serializer",
                "org.apache.kafka.common.serialization.StringSerializer");

        producerProps.put("acks", "all");
        producerProps.put("enable.idempotence", true);

        producerProps.put("transactional.id",
                "async-txn-" + runId);

        producerProps.put("linger.ms", 5);
        producerProps.put("batch.size", 65536);

        long committedMessages = 0;

        long benchmarkStart = 0;

        long lastFlush = System.nanoTime();

        long pauseCount = 0;
        long resumeCount = 0;

        int maxOutstanding = 0;

        try (
                KafkaConsumer<String, String> consumer = new KafkaConsumer<>(consumerProps);

                KafkaProducer<String, String> producer = new KafkaProducer<>(producerProps)) {

            producer.initTransactions();

            // Conservative strategy for this lab:
            // terminate on any rebalance with pending work.
            consumer.subscribe(
                    List.of("classifier-parallel-input"),
                    new ConsumerRebalanceListener() {

                        @Override
                        public void onPartitionsRevoked(
                                Collection<TopicPartition> partitions) {

                            if (!partitionStates.isEmpty()) {
                                throw new IllegalStateException(
                                        "Rebalance with pending tasks");
                            }
                        }

                        @Override
                        public void onPartitionsAssigned(
                                Collection<TopicPartition> partitions) {

                            System.out.println(
                                    "Assigned: " + partitions);
                        }

                        @Override
                        public void onPartitionsLost(
                                Collection<TopicPartition> partitions) {

                            if (!partitionStates.isEmpty()) {
                                throw new IllegalStateException(
                                        "Partition ownership lost");
                            }
                        }
                    });

            boolean paused = false;

            while (committedMessages < TOTAL_MESSAGES) {

                // STEP 1: Check outstanding records.

                int outstanding = countOutstanding(
                        partitionStates);

                // STEP 2: Apply backpressure.

                if (!paused && outstanding >= HIGH_WATERMARK) {

                    consumer.pause(consumer.assignment());

                    paused = true;
                    pauseCount++;

                    System.out.println(
                            "PAUSED | Outstanding: " + outstanding);

                } else if (paused
                        && outstanding <= LOW_WATERMARK) {

                    consumer.resume(consumer.assignment());

                    paused = false;
                    resumeCount++;

                    System.out.println(
                            "RESUMED | Outstanding: " + outstanding);
                }

                // STEP 3: Keep polling even when paused.

                ConsumerRecords<String, String> records = consumer.poll(Duration.ofMillis(5));

                if (!records.isEmpty() && benchmarkStart == 0) {

                    benchmarkStart = System.nanoTime();
                }

                // STEP 4: Submit classification tasks.

                for (ConsumerRecord<String, String> record : records) {

                    TopicPartition tp = new TopicPartition(
                            record.topic(),
                            record.partition());

                    Future<ProducerRecord<String, String>> future = executor.submit(() -> {

                        String result = CpuIntensiveClassifier.classify(
                                record.value());

                        return new ProducerRecord<>(
                                "classifier-parallel-output",
                                record.key(),
                                result);
                    });

                    TaskState task = new TaskState(
                            record.offset(),
                            future);

                    partitionStates
                            .computeIfAbsent(tp, k -> new TreeMap<>())
                            .put(record.offset(), task);
                }

                maxOutstanding = Math.max(
                        maxOutstanding,
                        countOutstanding(partitionStates));

                // STEP 5: Find completed contiguous prefixes.

                Map<TopicPartition, List<TaskState>> ready = new HashMap<>();

                int readyCount = 0;

                for (var entry : partitionStates.entrySet()) {

                    List<TaskState> completed = new ArrayList<>();

                    for (TaskState task : entry.getValue().values()) {

                        if (readyCount >= TXN_BATCH_SIZE) {
                            break;
                        }

                        if (!task.isCompleted()) {
                            break;
                        }

                        completed.add(task);
                        readyCount++;
                    }

                    if (!completed.isEmpty()) {

                        ready.put(
                                entry.getKey(),
                                completed);
                    }

                    if (readyCount >= TXN_BATCH_SIZE) {
                        break;
                    }
                }

                long elapsedMs = TimeUnit.NANOSECONDS.toMillis(
                        System.nanoTime() - lastFlush);

                // STEP 6: Flush by size OR time.

                boolean shouldFlush = readyCount >= TXN_BATCH_SIZE
                        || (readyCount > 0
                                && elapsedMs >= MAX_BATCH_WAIT_MS);

                if (!shouldFlush) {
                    continue;
                }

                // Validate all results before opening transaction.

                List<ProducerRecord<String, String>> outputs = new ArrayList<>();

                Map<TopicPartition, OffsetAndMetadata> offsets = new HashMap<>();

                for (var entry : ready.entrySet()) {

                    for (TaskState task : entry.getValue()) {

                        outputs.add(task.getFuture().get());

                        offsets.put(
                                entry.getKey(),
                                new OffsetAndMetadata(
                                        task.getOffset() + 1));
                    }
                }

                // STEP 7: Transactional publishing.

                producer.beginTransaction();

                for (var output : outputs) {

                    producer.send(output);
                }

                producer.sendOffsetsToTransaction(
                        offsets,
                        consumer.groupMetadata());

                producer.commitTransaction();

                // STEP 8: Remove only committed tasks.

                for (var entry : ready.entrySet()) {

                    TreeMap<Long, TaskState> tasks = partitionStates.get(entry.getKey());

                    for (TaskState task : entry.getValue()) {

                        tasks.remove(task.getOffset());
                    }

                    if (tasks.isEmpty()) {
                        partitionStates.remove(entry.getKey());
                    }
                }

                committedMessages += readyCount;

                lastFlush = System.nanoTime();
            }

            double seconds = (System.nanoTime() - benchmarkStart)
                    / 1_000_000_000.0;

            System.out.println("\n===== ASYNC BENCHMARK =====");

            System.out.println(
                    "Committed messages: " + committedMessages);

            System.out.printf(
                    "Throughput: %.2f msg/sec%n",
                    committedMessages / seconds);

            System.out.println("Pause count: " + pauseCount);

            System.out.println("Resume count: " + resumeCount);

            System.out.println(
                    "Maximum outstanding: " + maxOutstanding);

        } finally {

            executor.shutdownNow();
        }
    }

    private static int countOutstanding(
            Map<TopicPartition, TreeMap<Long, TaskState>> states) {

        return states.values()
                .stream()
                .mapToInt(Map::size)
                .sum();
    }
}