package com.example.classifier.producer;
import org.apache.kafka.clients.producer.*;

import com.example.classifier.config.KafkaConfig;

import java.util.Properties;

public class EventProducer {

    public static void main(String[] args) throws Exception {

        Properties props = new Properties();

        props.put("bootstrap.servers", KafkaConfig.BOOTSTRAP_SERVERS);
        props.put("key.serializer",
                "org.apache.kafka.common.serialization.StringSerializer");
        props.put("value.serializer",
                "org.apache.kafka.common.serialization.StringSerializer");

        props.put("acks", "all");
        props.put("enable.idempotence", true);

        try (KafkaProducer<String, String> producer =
                     new KafkaProducer<>(props)) {

            for (int i = 1; i <= 5; i++) {

                String eventId = "read-commited-consumption-test-" + i;
                String eventType = i % 2 == 0 ? "PAYMENT" : "ORDER";

                String message = eventId + "," + eventType;

                ProducerRecord<String, String> record =
                        new ProducerRecord<>(
                                KafkaConfig.TXN_INPUT_TOPIC,
                                eventId,
                                message
                        );

                RecordMetadata metadata = producer.send(record).get();

                System.out.println(
                        "Published: " + message +
                        " | Partition: " + metadata.partition() +
                        " | Offset: " + metadata.offset()
                );
            }
        }
    }
}