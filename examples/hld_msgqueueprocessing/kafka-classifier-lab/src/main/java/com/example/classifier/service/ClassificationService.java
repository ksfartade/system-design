package com.example.classifier.service;

public class ClassificationService {

    public static String classify(String message) {

        String eventType = message.split(",")[1];

        String category = switch (eventType) {
            case "ORDER" -> "ORDER_EVENT";
            case "PAYMENT" -> "PAYMENT_EVENT";
            default -> "UNKNOWN_EVENT";
        };

        return message + "," + category;
    }
}