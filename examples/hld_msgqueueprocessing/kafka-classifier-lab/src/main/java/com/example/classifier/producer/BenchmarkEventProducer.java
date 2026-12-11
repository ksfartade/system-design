package com.example.classifier.producer;

import com.example.classifier.config.KafkaConfig;
import org.apache.kafka.clients.producer.*;

import java.util.Properties;

public class BenchmarkEventProducer {

    private static String EVENT_ID = "benchmark-event-";

    public static void main(String[] args) {

        int totalMessages = 100_000;

        Properties props = new Properties();

        props.put("bootstrap.servers",
                KafkaConfig.BOOTSTRAP_SERVERS);

        props.put("key.serializer",
                "org.apache.kafka.common.serialization.StringSerializer");

        props.put("value.serializer",
                "org.apache.kafka.common.serialization.StringSerializer");

        props.put("acks", "all");
        props.put("enable.idempotence", true);
        props.put("linger.ms", 5);
        props.put("batch.size", 65536);

        try (KafkaProducer<String, String> producer =
                     new KafkaProducer<>(props)) {

            long start = System.nanoTime();

            for (int i = 1; i <= totalMessages; i++) {

                String eventId = EVENT_ID + i;

                String eventType =
                        i % 2 == 0 ? "PAYMENT" : "ORDER";

                String message = eventId + "," + eventType;

                producer.send(
                        new ProducerRecord<>(
                                KafkaConfig.BENCHMARK_INPUT_TOPIC,
                                eventId,
                                message
                        ),
                        (metadata, exception) -> {
                            if (exception != null) {
                                exception.printStackTrace();
                            }
                        }
                );
            }

            producer.flush();

            double seconds =
                    (System.nanoTime() - start) / 1_000_000_000.0;

            System.out.println("Attempted messages: " + totalMessages);
            System.out.println("Time taken: " + seconds + " seconds");
            System.out.println("Attempted throughput: "
                    + totalMessages / seconds + " msg/sec");
        }
    }
}