package com.example.classifier.worker;

import com.example.classifier.config.KafkaConfig;
import com.example.classifier.service.ClassificationService;

import org.apache.kafka.clients.consumer.*;
import org.apache.kafka.clients.producer.*;
import org.apache.kafka.common.TopicPartition;

import java.time.Duration;
import java.util.List;
import java.util.Map;
import java.util.Properties;

public class TransactionalWorker {

    private static final boolean SIMULATE_CRASH = true;

    public static void main(String[] args) throws Exception {

        Properties consumerProps = new Properties();

        consumerProps.put("bootstrap.servers",
                KafkaConfig.BOOTSTRAP_SERVERS);
        consumerProps.put("group.id",
                KafkaConfig.TXN_GROUP_ID);

        consumerProps.put("key.deserializer",
                "org.apache.kafka.common.serialization.StringDeserializer");
        consumerProps.put("value.deserializer",
                "org.apache.kafka.common.serialization.StringDeserializer");

        consumerProps.put("enable.auto.commit", false);
        consumerProps.put("auto.offset.reset", "earliest");
        consumerProps.put("max.poll.records", 1);
        consumerProps.put("isolation.level", "read_committed");

        Properties producerProps = new Properties();

        producerProps.put("bootstrap.servers",
                KafkaConfig.BOOTSTRAP_SERVERS);

        producerProps.put("key.serializer",
                "org.apache.kafka.common.serialization.StringSerializer");
        producerProps.put("value.serializer",
                "org.apache.kafka.common.serialization.StringSerializer");

        producerProps.put("acks", "all");
        producerProps.put("enable.idempotence", true);

        // Important transaction configurations
        producerProps.put("transactional.id",
                "classifier-worker-1");

        producerProps.put("transaction.timeout.ms", 60000);

        try (
                KafkaConsumer<String, String> consumer = new KafkaConsumer<>(consumerProps);

                KafkaProducer<String, String> producer = new KafkaProducer<>(producerProps)) {

            producer.initTransactions();

            consumer.subscribe(
                    List.of(KafkaConfig.TXN_INPUT_TOPIC));

            while (true) {
                System.out.println("Transactional consumer listening...");

                ConsumerRecords<String, String> records = consumer.poll(Duration.ofMillis(500));

                for (ConsumerRecord<String, String> record : records) {

                    System.out.println(
                            "Consumed: " + record.value() +
                                    " | Partition: " + record.partition() +
                                    " | Offset: " + record.offset());

                    String result = ClassificationService.classify(
                            record.value());

                    // STEP 1: Begin transaction
                    producer.beginTransaction();

                    // STEP 2: Publish result
                    producer.send(
                            new ProducerRecord<>(
                                    KafkaConfig.TXN_OUTPUT_TOPIC,
                                    record.key(),
                                    result))
                            .get();

                    System.out.println(
                    "Published within transaction: " + result);

                    System.out.println("Please validaet before crashing...");
                    // Give us time to inspect Kafka's state
                    Thread.sleep(1000);

                    if (SIMULATE_CRASH) {
                    System.out.println("Crashing before transaction commit...");
                    Runtime.getRuntime().halt(1);
                    }

                    // STEP 4: Include source offset
                    producer.sendOffsetsToTransaction(
                            Map.of(
                                    new TopicPartition(
                                            record.topic(),
                                            record.partition()),
                                    new OffsetAndMetadata(
                                            record.offset() + 1)),
                            consumer.groupMetadata());

                    // STEP 5: Commit transaction
                    producer.commitTransaction();

                    // System.out.println("Please validaet before crashing...");
                    // // Give us time to inspect Kafka's state
                    // // Thread.sleep(20000);

                    // if (SIMULATE_CRASH) {
                    //     System.out.println("Crashing before transaction commit...");
                    //     Runtime.getRuntime().halt(1);
                    // }
                    System.out.println(
                            "Transaction committed successfully");
                }
            }
        }
    }
}