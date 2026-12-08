package com.netflix.analytics;

import com.netflix.analytics.config.DatabaseConfig;
import com.netflix.analytics.repository.ViewCountRepository;

import java.time.OffsetDateTime;

public class ViewCountTest {

    public static void main(String[] args)
            throws Exception {

        ViewCountRepository repository =
            new ViewCountRepository();

        OffsetDateTime hourBucket =
            OffsetDateTime.parse(
                "2026-12-07T10:00:00Z"
            );

        try {
            repository.incrementViewCount(
                "movie101", "IN", hourBucket, 0, 100
            );

            repository.incrementViewCount(
                "movie101", "IN", hourBucket, 0, 50
            );

            repository.incrementViewCount(
                "movie101", "IN", hourBucket, 1, 200
            );

            System.out.println(
                "View counts updated successfully"
            );

        } finally {
            DatabaseConfig.close();
        }
    }
}