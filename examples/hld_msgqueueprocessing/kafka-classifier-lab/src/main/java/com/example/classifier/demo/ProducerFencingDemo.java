package com.example.classifier.demo;

import com.example.classifier.config.KafkaConfig;
import org.apache.kafka.clients.producer.*;
import org.apache.kafka.common.errors.ProducerFencedException;
import org.apache.kafka.common.errors.InvalidProducerEpochException;

import java.util.Properties;
import java.util.Scanner;

public class ProducerFencingDemo {

    public static void main(String[] args) throws Exception {

        String workerName = args.length > 0
                ? args[0] : "worker-1";

        Properties props = new Properties();

        props.put("bootstrap.servers",
                KafkaConfig.BOOTSTRAP_SERVERS);

        props.put("key.serializer",
                "org.apache.kafka.common.serialization.StringSerializer");

        props.put("value.serializer",
                "org.apache.kafka.common.serialization.StringSerializer");

        props.put("acks", "all");
        props.put("enable.idempotence", true);

        // Deliberately identical for both workers
        props.put("transactional.id", "fencing-worker");

        props.put("transaction.timeout.ms", 300000);

        try (
            KafkaProducer<String, String> producer =
                    new KafkaProducer<>(props)
        ) {

            Scanner scanner = new Scanner(System.in);

            producer.initTransactions();

            System.out.println(workerName + ": Initialized");

            producer.beginTransaction();

            producer.send(
                    new ProducerRecord<>(
                            "classifier-fencing-test",
                            workerName,
                            "Message from " + workerName
                    )
            ).get();

            System.out.println(workerName + ": Published message");

            System.out.println("Press ENTER to commit transaction");

            scanner.nextLine();

            System.out.println(workerName + ": Attempting commit");

            producer.commitTransaction();

            System.out.println(workerName + ": Commit successful");

        } catch (ProducerFencedException |
                 InvalidProducerEpochException e) {

            System.out.println(workerName + ": PRODUCER FENCED");

            System.out.println(e.getMessage());
        }
    }
}