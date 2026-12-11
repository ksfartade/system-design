package com.example.classifier.worker;

import com.example.classifier.config.KafkaConfig;
import com.example.classifier.service.CpuIntensiveClassifier;

import org.apache.kafka.clients.consumer.*;
import org.apache.kafka.clients.producer.*;
import org.apache.kafka.common.TopicPartition;

import java.time.Duration;
import java.util.*;
import java.util.concurrent.*;

public class ParallelTransactionalWorker {

    private static final int BATCH_SIZE = 100;
    private static final int TOTAL_MESSAGES = 10_000;

    public static void main(String[] args) throws Exception {

        int threadCount = args.length > 0
                ? Integer.parseInt(args[0])
                : 4;

        String runId = UUID.randomUUID().toString();

        ThreadPoolExecutor executor = new ThreadPoolExecutor(
                threadCount,
                threadCount,
                0L,
                TimeUnit.MILLISECONDS,
                new ArrayBlockingQueue<>(BATCH_SIZE),
                new ThreadPoolExecutor.AbortPolicy()
        );

        Properties consumerProps = new Properties();

        consumerProps.put("bootstrap.servers",
                KafkaConfig.BOOTSTRAP_SERVERS);

        consumerProps.put("group.id",
                "parallel-group-" + runId);

        consumerProps.put("key.deserializer",
                "org.apache.kafka.common.serialization.StringDeserializer");

        consumerProps.put("value.deserializer",
                "org.apache.kafka.common.serialization.StringDeserializer");

        consumerProps.put("enable.auto.commit", false);
        consumerProps.put("auto.offset.reset", "earliest");
        consumerProps.put("isolation.level", "read_committed");
        consumerProps.put("max.poll.records", BATCH_SIZE);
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
                "parallel-txn-" + runId);

        producerProps.put("linger.ms", 5);
        producerProps.put("batch.size", 65536);

        long processedMessages = 0;
        long benchmarkStart = 0;
        long totalClassificationTime = 0;
        long totalTransactionTime = 0;
        long totalBatches = 0;

        try (
            KafkaConsumer<String, String> consumer =
                    new KafkaConsumer<>(consumerProps);

            KafkaProducer<String, String> producer =
                    new KafkaProducer<>(producerProps)
        ) {

            producer.initTransactions();

            consumer.subscribe(
                    List.of("classifier-parallel-input")
            );

            while (processedMessages < TOTAL_MESSAGES) {

                ConsumerRecords<String, String> records =
                        consumer.poll(Duration.ofMillis(500));

                if (records.isEmpty()) {
                    continue;
                }

                if (benchmarkStart == 0) {
                    benchmarkStart = System.nanoTime();
                }

                ConsumerGroupMetadata groupMetadata =
                        consumer.groupMetadata();

                Map<TopicPartition, OffsetAndMetadata> offsets =
                        new HashMap<>();

                List<Callable<ProducerRecord<String, String>>> tasks =
                        new ArrayList<>();

                // STEP 1: Prepare classification tasks.

                for (ConsumerRecord<String, String> record : records) {

                    tasks.add(() -> {

                        String result =
                                CpuIntensiveClassifier.classify(
                                        record.value()
                                );

                        return new ProducerRecord<>(
                                "classifier-parallel-output",
                                record.key(),
                                result
                        );
                    });

                    TopicPartition tp = new TopicPartition(
                            record.topic(),
                            record.partition()
                    );

                    offsets.put(
                            tp,
                            new OffsetAndMetadata(record.offset() + 1)
                    );
                }

                // STEP 2: Execute classifications in parallel.

                long classificationStart = System.nanoTime();

                List<Future<ProducerRecord<String, String>>> futures =
                        executor.invokeAll(
                                tasks,
                                30,
                                TimeUnit.SECONDS
                        );

                // STEP 3: Verify that every task succeeded.

                List<ProducerRecord<String, String>> results =
                        new ArrayList<>();

                for (var future : futures) {
                    results.add(future.get());
                }

                totalClassificationTime +=
                        System.nanoTime() - classificationStart;

                // STEP 4: Start transaction only after classification.

                long transactionStart = System.nanoTime();

                producer.beginTransaction();

                for (var result : results) {
                    producer.send(result);
                }

                producer.sendOffsetsToTransaction(
                        offsets,
                        groupMetadata
                );

                producer.commitTransaction();

                totalTransactionTime +=
                        System.nanoTime() - transactionStart;

                totalBatches++;
                processedMessages += records.count();

                if (totalBatches % 20 == 0) {

                    System.out.println(
                            "Processed: " + processedMessages
                    );
                }
            }

            double elapsedSeconds =
                    (System.nanoTime() - benchmarkStart)
                            / 1_000_000_000.0;

            System.out.println("\n===== BENCHMARK =====");

            System.out.println("Threads: " + threadCount);

            System.out.println("Processed: " + processedMessages);

            System.out.printf(
                    "Throughput: %.2f msg/sec%n",
                    processedMessages / elapsedSeconds
            );

            System.out.printf(
                    "Avg classification time: %.2f ms/batch%n",
                    totalClassificationTime / 1_000_000.0
                            / totalBatches
            );

            System.out.printf(
                    "Avg transaction time: %.2f ms/batch%n",
                    totalTransactionTime / 1_000_000.0
                            / totalBatches
            );

        } finally {
            executor.shutdownNow();
        }
    }
}