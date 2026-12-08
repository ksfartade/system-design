package com.netflix.analytics.model;

import java.time.OffsetDateTime;

public record AggregationKey(
        String contentId,
        String country,
        OffsetDateTime hourBucket,
        int partitionId
) {}