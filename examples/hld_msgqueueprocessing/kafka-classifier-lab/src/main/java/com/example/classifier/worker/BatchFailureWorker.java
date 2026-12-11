package com.example.classifier.worker;

import com.example.classifier.config.KafkaConfig;
import com.example.classifier.service.ClassificationService;

import org.apache.kafka.clients.consumer.*;
import org.apache.kafka.clients.producer.*;
import org.apache.kafka.common.TopicPartition;

import java.time.Duration;
import java.util.*;

public class BatchFailureWorker {

    public static void main(String[] args) throws Exception {

        String mode = args.length > 0
                ? args[0]
                : "ABORT_SEEK";

        boolean failureTriggered = false;

        Properties consumerProps = new Properties();

        consumerProps.put("bootstrap.servers",
                KafkaConfig.BOOTSTRAP_SERVERS);

        consumerProps.put("group.id", "batch-failure-group");

        consumerProps.put("key.deserializer",
                "org.apache.kafka.common.serialization.StringDeserializer");

        consumerProps.put("value.deserializer",
                "org.apache.kafka.common.serialization.StringDeserializer");

        consumerProps.put("enable.auto.commit", false);
        consumerProps.put("auto.offset.reset", "earliest");
        consumerProps.put("isolation.level", "read_committed");
        consumerProps.put("max.poll.records", 10);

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
                "batch-failure-worker");

        try (
            KafkaConsumer<String, String> consumer =
                    new KafkaConsumer<>(consumerProps);

            KafkaProducer<String, String> producer =
                    new KafkaProducer<>(producerProps)
        ) {

            producer.initTransactions();

            consumer.subscribe(
                List.of("classifier-batch-failure-input")
            );

            while (true) {

                ConsumerRecords<String, String> records =
                        consumer.poll(Duration.ofMillis(500));

                if (records.isEmpty()) {
                    continue;
                }

                Map<TopicPartition, Long> startOffsets =
                        new HashMap<>();

                Map<TopicPartition, OffsetAndMetadata> endOffsets =
                        new HashMap<>();

                // Save the first offset of each partition.
                for (ConsumerRecord<String, String> record : records) {

                    TopicPartition tp = new TopicPartition(
                            record.topic(),
                            record.partition()
                    );

                    startOffsets.putIfAbsent(tp, record.offset());
                }

                System.out.println("Consumed batch: " + records.count());

                System.out.println("Start offsets: " + startOffsets);

                producer.beginTransaction();

                int published = 0;
                boolean aborted = false;

                for (ConsumerRecord<String, String> record : records) {

                    String result =
                            ClassificationService.classify(record.value());

                    producer.send(
                        new ProducerRecord<>(
                            "classifier-batch-failure-output",
                            record.key(),
                            result
                        )
                    ).get();

                    published++;

                    TopicPartition tp = new TopicPartition(
                            record.topic(),
                            record.partition()
                    );

                    endOffsets.put(
                        tp,
                        new OffsetAndMetadata(record.offset() + 1)
                    );

                    System.out.println("Published: " + record.value());

                    // Deliberately fail once.
                    if (!failureTriggered
                            && published == Math.max(1, records.count() / 2)
                            && !mode.equals("NORMAL")) {

                        failureTriggered = true;

                        System.out.println("Simulating batch failure");

                        if (mode.equals("CRASH")) {
                            Runtime.getRuntime().halt(1);
                        }

                        producer.abortTransaction();
                        aborted = true;

                        System.out.println("Transaction aborted");

                        for (TopicPartition partition
                                : startOffsets.keySet()) {

                            System.out.println(
                                "Position after abort: "
                                + consumer.position(partition)
                            );
                        }

                        if (mode.equals("ABORT_SEEK")) {

                            for (var entry : startOffsets.entrySet()) {

                                if (consumer.assignment()
                                        .contains(entry.getKey())) {

                                    consumer.seek(
                                        entry.getKey(),
                                        entry.getValue()
                                    );

                                    System.out.println(
                                        "Rewound partition: "
                                        + entry.getKey()
                                        + " to offset: "
                                        + entry.getValue()
                                    );
                                }
                            }
                        }

                        break;
                    }
                }

                if (aborted) {
                    continue;
                }

                producer.sendOffsetsToTransaction(
                    endOffsets,
                    consumer.groupMetadata()
                );

                producer.commitTransaction();

                System.out.println(
                    "Batch committed: " + published + " messages"
                );
            }
        }
    }
}