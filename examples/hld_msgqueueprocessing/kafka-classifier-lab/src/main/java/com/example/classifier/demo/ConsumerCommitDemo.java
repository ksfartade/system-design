package com.example.classifier.demo;

import com.example.classifier.config.KafkaConfig;

import org.apache.kafka.clients.consumer.*;
import org.apache.kafka.common.KafkaException;
import org.apache.kafka.common.TopicPartition;

import java.time.Duration;
import java.util.*;
import java.util.concurrent.atomic.AtomicBoolean;

/**
 * Run from 2 terminals:  worker-1 (stale, waits for ENTER)  and  worker-2.
 * Checks if worker-1 can commit offsets for a partition it lost.
 */
public class ConsumerCommitDemo {

    private static final String TOPIC = "classifier-commit-test";

    public static void main(String[] args) {

        String worker = args.length > 0 ? args[0] : "worker-1";

        try (KafkaConsumer<String, String> consumer =
                     new KafkaConsumer<>(props())) {

            consumer.subscribe(List.of(TOPIC), listener(worker));

            if (worker.equals("worker-1")) {
                runStaleWorker(worker, consumer);
            } else {
                runNormalWorker(worker, consumer);
            }
        }
    }

    // worker-2: poll -> commit immediately
    private static void runNormalWorker(
            String worker, KafkaConsumer<String, String> consumer) {

        while (true) {
            ConsumerRecords<String, String> records =
                    consumer.poll(Duration.ofMillis(500));

            if (records.isEmpty()) continue;

            print(worker, records);
            consumer.commitSync();
            System.out.println(worker + " committed: " + nextOffsets(records));
        }
    }

    // worker-1: consume, hold the commit until ENTER
    private static void runStaleWorker(
            String worker, KafkaConsumer<String, String> consumer) {

        Map<TopicPartition, OffsetAndMetadata> pending = new HashMap<>();

        // 1. consume what is available, but do not commit
        for (int i = 0; i < 5; i++) {
            ConsumerRecords<String, String> records =
                    consumer.poll(Duration.ofSeconds(1));
            print(worker, records);
            pending.putAll(nextOffsets(records));
        }
        System.out.println(worker + " NOT committed yet: " + pending);

        // 2. wait for ENTER; keep polling (paused) so the rebalance can finish
        AtomicBoolean enterPressed = new AtomicBoolean(false);
        Thread input = new Thread(() -> {
            new Scanner(System.in).nextLine();
            enterPressed.set(true);
        });
        input.setDaemon(true);
        input.start();

        consumer.pause(consumer.assignment());
        System.out.println(">>> Start worker-2, then press ENTER to commit");

        while (!enterPressed.get()) {
            consumer.poll(Duration.ofMillis(500));
        }

        // 3. stale commit, one partition at a time
        printCommitted(consumer, pending.keySet(), "BEFORE");
        pending.forEach((tp, offset) -> tryCommit(worker, consumer, tp, offset));
        printCommitted(consumer, pending.keySet(), "AFTER");
    }

    private static void tryCommit(
            String worker, KafkaConsumer<String, String> consumer,
            TopicPartition tp, OffsetAndMetadata offset) {

        String owned = consumer.assignment().contains(tp)
                ? "STILL OWNED" : "LOST";
        String label = worker + " commit " + tp + " -> "
                + offset.offset() + " [" + owned + "]: ";
        try {
            consumer.commitSync(Map.of(tp, offset));
            System.out.println(label + "SUCCESS");
        } catch (KafkaException e) {
            System.out.println(label + "FAILED "
                    + e.getClass().getSimpleName() + ": " + e.getMessage());
        }
    }

    // ---------------- helpers ----------------

    private static Properties props() {
        Properties props = new Properties();
        props.put("bootstrap.servers", KafkaConfig.BOOTSTRAP_SERVERS);
        props.put("group.id", "commit-demo-group");
        props.put("key.deserializer",
                "org.apache.kafka.common.serialization.StringDeserializer");
        props.put("value.deserializer",
                "org.apache.kafka.common.serialization.StringDeserializer");
        props.put("enable.auto.commit", false);
        props.put("auto.offset.reset", "earliest");
        props.put("partition.assignment.strategy",
                "org.apache.kafka.clients.consumer.CooperativeStickyAssignor");
        return props;
    }

    private static ConsumerRebalanceListener listener(String worker) {
        return new ConsumerRebalanceListener() {
            public void onPartitionsRevoked(Collection<TopicPartition> p) {
                System.out.println(worker + " REVOKED: " + p);
            }
            public void onPartitionsAssigned(Collection<TopicPartition> p) {
                System.out.println(worker + " ASSIGNED: " + p);
            }
        };
    }

    private static Map<TopicPartition, OffsetAndMetadata> nextOffsets(
            ConsumerRecords<String, String> records) {

        Map<TopicPartition, OffsetAndMetadata> offsets = new HashMap<>();
        for (TopicPartition tp : records.partitions()) {
            offsets.put(tp, new OffsetAndMetadata(
                    records.records(tp).getLast().offset() + 1));
        }
        return offsets;
    }

    private static void print(
            String worker, ConsumerRecords<String, String> records) {

        records.forEach(r -> System.out.println(worker + " consumed: p="
                + r.partition() + " offset=" + r.offset()
                + " value=" + r.value()));
    }

    private static void printCommitted(
            KafkaConsumer<String, String> consumer,
            Set<TopicPartition> partitions, String when) {

        consumer.committed(partitions).forEach((tp, o) ->
                System.out.println("Committed " + when + " " + tp + " = "
                        + (o == null ? "none" : o.offset())));
    }
}
