package com.example.classifier.service;

public class CpuIntensiveClassifier {

    public static String classify(String message) {

        long start = System.nanoTime();

        long value = message.hashCode();

        // Simulate approximately 2 ms of computation.
        while (System.nanoTime() - start < 2_000_000) {

            value = value * 31 + 17;
        }

        return ClassificationService.classify(message)
                + ",checksum=" + value;
    }
}