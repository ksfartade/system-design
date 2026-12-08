package com.netflix.analytics.model;

public record ViewEvent(
        String eventId,
        String userId,
        String contentId,
        String country,
        long timestamp
) {}