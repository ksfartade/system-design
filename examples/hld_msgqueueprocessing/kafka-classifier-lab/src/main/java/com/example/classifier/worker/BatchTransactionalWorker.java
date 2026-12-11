package com.example.classifier.worker;

import com.example.classifier.config.KafkaConfig;
import com.example.classifier.service.ClassificationService;

import org.apache.kafka.clients.consumer.*;
import org.apache.kafka.clients.producer.*;
import org.apache.kafka.common.TopicPartition;

import java.time.Duration;
import java.util.*;

public class BatchTransactionalWorker {

    public static void main(String[] args) throws Exception {

        int batchSize = args.length > 0
                ? Integer.parseInt(args[0])
                : 100;

        int totalMessages = 10_000;
        String runId = UUID.randomUUID().toString();

        Properties consumerProps = new Properties();

        consumerProps.put("bootstrap.servers",
                KafkaConfig.BOOTSTRAP_SERVERS);

        consumerProps.put("group.id",
                "benchmark-" + batchSize + "-" + runId);

        consumerProps.put("key.deserializer",
                "org.apache.kafka.common.serialization.StringDeserializer");

        consumerProps.put("value.deserializer",
                "org.apache.kafka.common.serialization.StringDeserializer");

        consumerProps.put("enable.auto.commit", false);
        consumerProps.put("auto.offset.reset", "earliest");
        consumerProps.put("isolation.level", "read_committed");

        consumerProps.put("max.poll.records", batchSize);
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
                "benchmark-txn-" + batchSize + "-" + runId);

        producerProps.put("transaction.timeout.ms", 60000);

        producerProps.put("linger.ms", 5);
        producerProps.put("batch.size", 65536);

        List<Long> transactionDurations = new ArrayList<>();

        long processedMessages = 0;
        long transactionCount = 0;
        long benchmarkStart = 0;

        try (
            KafkaConsumer<String, String> consumer =
                    new KafkaConsumer<>(consumerProps);

            KafkaProducer<String, String> producer =
                    new KafkaProducer<>(producerProps)
        ) {

            producer.initTransactions();

            consumer.subscribe(
                    List.of(KafkaConfig.BENCHMARK_INPUT_TOPIC)
            );

            while (processedMessages < totalMessages) {

                ConsumerRecords<String, String> records =
                        consumer.poll(Duration.ofMillis(500));

                if (records.isEmpty()) {
                    continue;
                }

                if (benchmarkStart == 0) {
                    benchmarkStart = System.nanoTime();
                }

                Map<TopicPartition, OffsetAndMetadata> offsets =
                        new HashMap<>();

                List<ProducerRecord<String, String>> results =
                        new ArrayList<>();

                // STEP 1: Classify all records before starting
                // the transaction.
                for (ConsumerRecord<String, String> record : records) {

                    String result =
                            ClassificationService.classify(record.value());

                    results.add(
                            new ProducerRecord<>(
                                    KafkaConfig.BENCHMARK_OUTPUT_TOPIC,
                                    record.key(),
                                    result
                            )
                    );

                    TopicPartition partition = new TopicPartition(
                            record.topic(),
                            record.partition()
                    );

                    offsets.put(
                            partition,
                            new OffsetAndMetadata(record.offset() + 1)
                    );
                }

                // STEP 2: Start transaction
                long txnStart = System.nanoTime();

                producer.beginTransaction();

                // STEP 3: Publish all classified results
                for (ProducerRecord<String, String> result : results) {
                    producer.send(result);
                }

                // STEP 4: Register offsets of all partitions
                producer.sendOffsetsToTransaction(
                        offsets,
                        consumer.groupMetadata()
                );

                // STEP 5: Commit the whole batch
                producer.commitTransaction();

                long txnDuration = System.nanoTime() - txnStart;

                transactionDurations.add(txnDuration);

                processedMessages += records.count();
                transactionCount++;

                if (transactionCount % 1000 == 0) {
                    System.out.println(
                            "Processed: " + processedMessages
                    );
                }
            }

            double elapsedSeconds =
                    (System.nanoTime() - benchmarkStart)
                            / 1_000_000_000.0;

            Collections.sort(transactionDurations);

            double averageTxnMs = transactionDurations.stream()
                    .mapToLong(Long::longValue)
                    .average()
                    .orElse(0) / 1_000_000.0;

            int p99Index = (int) Math.ceil(
                    transactionDurations.size() * 0.99
            ) - 1;

            double p99TxnMs =
                    transactionDurations.get(p99Index)
                            / 1_000_000.0;

            System.out.println("\n===== BENCHMARK RESULTS =====");

            System.out.println("Max batch size: " + batchSize);

            System.out.println("Processed messages: "
                    + processedMessages);

            System.out.println("Total transactions: "
                    + transactionCount);

            System.out.println("Average batch size: "
                    + (double) processedMessages / transactionCount);

            System.out.printf("Total time: %.2f seconds%n",
                    elapsedSeconds);

            System.out.printf("Throughput: %.2f msg/sec%n",
                    processedMessages / elapsedSeconds);

            System.out.printf("Average transaction: %.2f ms%n",
                    averageTxnMs);

            System.out.printf("P99 transaction: %.2f ms%n",
                    p99TxnMs);
        }
    }
}