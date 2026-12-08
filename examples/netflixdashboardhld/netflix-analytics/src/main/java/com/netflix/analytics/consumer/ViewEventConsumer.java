package com.netflix.analytics.consumer;

import com.netflix.analytics.config.DatabaseConfig;
import com.netflix.analytics.model.ViewEvent;
import com.netflix.analytics.repository.ViewCountRepository;
import com.fasterxml.jackson.databind.ObjectMapper;

import org.apache.kafka.clients.consumer.*;

import java.time.*;
import java.time.temporal.ChronoUnit;
import java.util.List;
import java.util.Properties;

public class ViewEventConsumer {

    public static void main(String[] args) throws Exception {

        Properties props = new Properties();

        props.put("bootstrap.servers", "localhost:9092");
        props.put("group.id", "view-count-service");

        props.put(
                "key.deserializer",
                "org.apache.kafka.common.serialization.StringDeserializer"
        );

        props.put(
                "value.deserializer",
                "org.apache.kafka.common.serialization.StringDeserializer"
        );

        props.put("enable.auto.commit", false);
        props.put("auto.offset.reset", "earliest");
        props.put("max.poll.records", 500);

        ObjectMapper mapper = new ObjectMapper();

        ViewCountRepository repository =
                new ViewCountRepository();

        try (KafkaConsumer<String, String> consumer =
                     new KafkaConsumer<>(props)) {

            consumer.subscribe(List.of("view-events"));

            System.out.println("Consumer started");

            while (true) {

                ConsumerRecords<String, String> records =
                        consumer.poll(Duration.ofMillis(500));

                if (records.isEmpty()) {
                    continue;
                }

                long start = System.currentTimeMillis();

                for (ConsumerRecord<String, String> record
                        : records) {

                    ViewEvent event = mapper.readValue(
                            record.value(),
                            ViewEvent.class
                    );

                    OffsetDateTime hourBucket =
                            Instant.ofEpochMilli(event.timestamp())
                                    .atOffset(ZoneOffset.UTC)
                                    .truncatedTo(ChronoUnit.HOURS);

                    repository.incrementViewCount(
                            event.contentId(),
                            event.country(),
                            hourBucket,
                            record.partition(),
                            1
                    );
                }

                // System.out.println("DB updates completed. Crashing before Kafka commit!" );
            
                // Runtime.getRuntime().halt(1);

                consumer.commitSync();

                System.out.printf(
                        "Processed %d events in %d ms%n",
                        records.count(),
                        System.currentTimeMillis() - start
                );
            }

        } finally {
            DatabaseConfig.close();
        }
    }
}