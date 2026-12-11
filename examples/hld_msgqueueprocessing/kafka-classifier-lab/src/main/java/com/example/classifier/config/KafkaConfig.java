package com.example.classifier.config;

public class KafkaConfig {

        public static final String BOOTSTRAP_SERVERS = "localhost:9092";

        public static final String INPUT_TOPIC = "classifier-input";

        public static final String OUTPUT_TOPIC = "classifier-output";

        public static final String GROUP_ID = "classifier-worker-group";

        public static final String TXN_INPUT_TOPIC = "classifier-txn-input";

        public static final String TXN_OUTPUT_TOPIC = "classifier-txn-output";

        public static final String TXN_GROUP_ID = "classifier-txn-group";

        public static final String BENCHMARK_INPUT_TOPIC = "classifier-benchmark-input";

        public static final String BENCHMARK_OUTPUT_TOPIC = "classifier-benchmark-output";
}