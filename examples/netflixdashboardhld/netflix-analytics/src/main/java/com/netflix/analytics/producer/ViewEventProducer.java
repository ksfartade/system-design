package com.netflix.analytics.producer;

import com.netflix.analytics.model.ViewEvent;
import com.fasterxml.jackson.databind.ObjectMapper;
import org.apache.kafka.clients.producer.*;

import java.util.Properties;
import java.util.UUID;

public class ViewEventProducer {

    private static final String TOPIC = "view-events-buffered";

    public static void main(String[] args) throws Exception {

        Properties props = new Properties();

        props.put("bootstrap.servers", "localhost:9092");

        props.put(
                "key.serializer",
                "org.apache.kafka.common.serialization.StringSerializer"
        );

        props.put(
                "value.serializer",
                "org.apache.kafka.common.serialization.StringSerializer"
        );

        props.put("acks", "all");
        props.put("enable.idempotence", true);

        ObjectMapper mapper = new ObjectMapper();

        int totalEvents = args.length > 0
                ? Integer.parseInt(args[0])
                : 10_000;

        try (KafkaProducer<String, String> producer =
                     new KafkaProducer<>(props)) {

            long start = System.currentTimeMillis();
            long timestamp = System.currentTimeMillis();

            for (int i = 0; i < totalEvents; i++) {

                ViewEvent event = new ViewEvent(
                        UUID.randomUUID().toString(),
                        "user_" + (i % 1000),
                        "buffered_movie_" + (i % 10),
                        "IN",
                        timestamp
                );

                ProducerRecord<String, String> record =
                        new ProducerRecord<>(
                                TOPIC,
                                event.userId(),
                                mapper.writeValueAsString(event)
                        );

                producer.send(record, (metadata, error) -> {
                    if (error != null) {
                        error.printStackTrace();
                    }
                });
            }

            producer.flush();

            System.out.println(
                    "Events submitted: " + totalEvents
            );

            System.out.println(
                    "Duration: "
                    + (System.currentTimeMillis() - start)
                    + " ms"
            );
        }
    }
}