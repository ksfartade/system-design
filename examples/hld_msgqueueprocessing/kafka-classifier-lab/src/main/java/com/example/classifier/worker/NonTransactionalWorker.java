package com.example.classifier.worker;
import org.apache.kafka.clients.consumer.*;
import org.apache.kafka.clients.producer.*;
import org.apache.kafka.common.TopicPartition;

import com.example.classifier.config.KafkaConfig;

import java.time.Duration;
import java.util.List;
import java.util.Map;
import java.util.Properties;

public class NonTransactionalWorker {

    private static final boolean SIMULATE_CRASH = false;

    public static void main(String[] args) throws Exception {

        Properties consumerProps = new Properties();

        consumerProps.put("bootstrap.servers",
                KafkaConfig.BOOTSTRAP_SERVERS);
        consumerProps.put("group.id", KafkaConfig.GROUP_ID);
        consumerProps.put("key.deserializer",
                "org.apache.kafka.common.serialization.StringDeserializer");
        consumerProps.put("value.deserializer",
                "org.apache.kafka.common.serialization.StringDeserializer");

        consumerProps.put("isolation.level", "read_committed");   // default is read_uncommitted

        consumerProps.put("enable.auto.commit", false);
        consumerProps.put("auto.offset.reset", "earliest");
        consumerProps.put("max.poll.records", 1);

        Properties producerProps = new Properties();

        producerProps.put("bootstrap.servers",
                KafkaConfig.BOOTSTRAP_SERVERS);
        producerProps.put("key.serializer",
                "org.apache.kafka.common.serialization.StringSerializer");
        producerProps.put("value.serializer",
                "org.apache.kafka.common.serialization.StringSerializer");

        producerProps.put("acks", "all");
        producerProps.put("enable.idempotence", true);

        try (
                KafkaConsumer<String, String> consumer =
                        new KafkaConsumer<>(consumerProps);

                KafkaProducer<String, String> producer =
                        new KafkaProducer<>(producerProps)
        ) {

            consumer.subscribe(List.of(KafkaConfig.TXN_OUTPUT_TOPIC));

            while (true) {
                System.out.println("Consumer started...");

                ConsumerRecords<String, String> records =
                        consumer.poll(Duration.ofMillis(500));

                for (ConsumerRecord<String, String> record : records) {

                    System.out.println(
                            "Consumed Key:: " + record.key() + 
                            "Consumed value: " + record.value() +
                            " | Partition: " + record.partition() +
                            " | Offset: " + record.offset()
                    );

                //     // Step 1: Classify
                //     String result = classify(record.value());

                //     // Step 2: Publish to Queue B
                //     producer.send(
                //             new ProducerRecord<>(
                //                     KafkaConfig.OUTPUT_TOPIC,
                //                     record.key(),
                //                     result
                //             )
                //     ).get();

                //     System.out.println("Successfully published: " + result);

                    // Step 3: Simulate unexpected process crash
                    if (SIMULATE_CRASH) {
                        System.out.println("Simulating worker crash...");
                        Runtime.getRuntime().halt(1);
                    }

                    Thread.sleep(1000);

                    // Step 4: Commit Queue A offset
                    consumer.commitSync(
                            Map.of(
                                    new TopicPartition(
                                            record.topic(),
                                            record.partition()
                                    ),
                                    new OffsetAndMetadata(
                                            record.offset() + 1
                                    )
                            )
                    );

                    System.out.println("Offset committed successfully");
                }
            }
        }
    }

    private static String classify(String message) {

        String eventType = message.split(",")[1];

        String category = switch (eventType) {
            case "ORDER" -> "ORDER_EVENT";
            case "PAYMENT" -> "PAYMENT_EVENT";
            default -> "UNKNOWN_EVENT";
        };

        return message + "," + category;
    }
}