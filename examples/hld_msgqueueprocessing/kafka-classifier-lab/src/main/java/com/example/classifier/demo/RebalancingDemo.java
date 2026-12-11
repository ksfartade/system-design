package com.example.classifier.demo;

import com.example.classifier.config.KafkaConfig;

import org.apache.kafka.clients.consumer.*;
import org.apache.kafka.clients.producer.*;
import org.apache.kafka.common.TopicPartition;

import java.time.Duration;
import java.util.List;
import java.util.Map;
import java.util.Properties;
import java.util.Scanner;

public class RebalancingDemo {

    public static void main(String[] args) throws Exception {

        String worker = args.length > 0
                ? args[0] : "worker-1";

        boolean slowWorker = worker.equals("worker-1");

        Properties consumerProps = new Properties();

        consumerProps.put("bootstrap.servers",
                KafkaConfig.BOOTSTRAP_SERVERS);

        // Same consumer group for both workers
        consumerProps.put("group.id", "rebalance-demo-group");

        consumerProps.put("key.deserializer",
                "org.apache.kafka.common.serialization.StringDeserializer");
        consumerProps.put("value.deserializer",
                "org.apache.kafka.common.serialization.StringDeserializer");

        consumerProps.put("enable.auto.commit", false);
        consumerProps.put("auto.offset.reset", "earliest");
        consumerProps.put("max.poll.records", 1);
        consumerProps.put("isolation.level", "read_committed");

        // Force Worker 1 to lose membership after 15 seconds
        consumerProps.put("max.poll.interval.ms",
                slowWorker ? 15000 : 300000);

        Properties producerProps = new Properties();

        producerProps.put("bootstrap.servers",
                KafkaConfig.BOOTSTRAP_SERVERS);

        producerProps.put("key.serializer",
                "org.apache.kafka.common.serialization.StringSerializer");
        producerProps.put("value.serializer",
                "org.apache.kafka.common.serialization.StringSerializer");

        producerProps.put("enable.idempotence", true);
        producerProps.put("acks", "all");

        // IMPORTANT: Different transactional IDs
        producerProps.put("transactional.id",
                "rebalance-txn-" + worker);

        producerProps.put("transaction.timeout.ms", 180000);

        try (
            KafkaConsumer<String, String> consumer =
                    new KafkaConsumer<>(consumerProps);

            KafkaProducer<String, String> producer =
                    new KafkaProducer<>(producerProps)
        ) {

            producer.initTransactions();

            consumer.subscribe(
                List.of("classifier-rebalance-input")
            );

            Scanner scanner = new Scanner(System.in);

            while (true) {

                ConsumerRecords<String, String> records =
                        consumer.poll(Duration.ofMillis(500));

                for (ConsumerRecord<String, String> record : records) {

                    // Capture ownership metadata BEFORE processing
                    ConsumerGroupMetadata groupMetadata =
                            consumer.groupMetadata();

                    System.out.println(worker + " consumed: "
                            + record.value());

                    System.out.println("Group metadata: "
                            + groupMetadata);

                    producer.beginTransaction();

                    producer.send(
                        new ProducerRecord<>(
                            "classifier-rebalance-output",
                            record.key(),
                            record.value() + ",processed-by-" + worker
                        )
                    ).get();

                    System.out.println(worker + " published output");

                    if (slowWorker) {

                        System.out.println(
                            "Waiting without calling poll()"
                        );

                        System.out.println(
                            "Press ENTER after Worker 2 commits"
                        );

                        scanner.nextLine();
                    }

                    try {

                        producer.sendOffsetsToTransaction(
                            Map.of(
                                new TopicPartition(
                                    record.topic(),
                                    record.partition()
                                ),
                                new OffsetAndMetadata(
                                    record.offset() + 1
                                )
                            ),
                            groupMetadata
                        );

                    } catch (CommitFailedException e) {

                        System.out.println(
                            "STALE CONSUMER: Offset commit rejected"
                        );

                        System.out.println(e.getMessage());

                        producer.abortTransaction();

                        System.out.println(
                            "Transaction explicitly aborted"
                        );

                        // Exit instead of continuing with stale offsets
                        return;
                    }

                    producer.commitTransaction();

                    System.out.println(
                        worker + " committed successfully"
                    );
                }
            }
        }
    }
}