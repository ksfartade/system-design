package com.netflix.analytics.repository;

import com.netflix.analytics.config.DatabaseConfig;
import com.netflix.analytics.model.AggregationKey;
import com.netflix.analytics.model.FlushBatch;
import java.util.Map;

import java.sql.Connection;
import java.sql.PreparedStatement;
import java.sql.SQLException;
import java.time.OffsetDateTime;
import org.apache.kafka.common.TopicPartition;
import java.util.*;

public class ViewCountRepository {
    public static class RetryableFlushException extends SQLException {

        public RetryableFlushException(Throwable cause) {
            super(cause);
        }
    }

    public void flushBatch(
            FlushBatch batch,
            boolean simulateFailure) throws SQLException {

        try (Connection connection = DatabaseConfig.getConnection()) {

            connection.setAutoCommit(false);

            try (PreparedStatement statement = connection.prepareStatement(UPSERT_SQL)) {

                try {
                    for (Map.Entry<AggregationKey, Long> entry : batch.counters().entrySet()) {

                        AggregationKey key = entry.getKey();

                        statement.setString(1, key.contentId());
                        statement.setString(2, key.country());
                        statement.setObject(3, key.hourBucket());
                        statement.setInt(4, key.partitionId());
                        statement.setLong(5, entry.getValue());

                        statement.addBatch();
                    }

                    statement.executeBatch();

                    // Failure injection for our practical
                    if (simulateFailure) {
                        throw new SQLException(
                                "Simulated failure before commit");
                    }

                } catch (SQLException | RuntimeException e) {

                    connection.rollback();

                    // Retry is safe because rollback succeeded
                    throw new RetryableFlushException(e);
                }

                try {
                    System.out.println("Simulating database delay of 3 seconds...");
                    Thread.sleep(10000);
                } catch (InterruptedException e) {
                    Thread.currentThread().interrupt();
                    connection.rollback();
                    throw new SQLException("Flush interrupted", e);
                }

                connection.commit();
            }
        }
    }

    
    private static final String UPSERT_SQL = """
            INSERT INTO view_metrics (
                content_id,
                country,
                hour_bucket,
                partition_id,
                view_count
            )
            VALUES (?, ?, ?, ?, ?)
            ON CONFLICT (
                content_id,
                country,
                hour_bucket,
                partition_id
            )
            DO UPDATE SET
                view_count =
                    view_metrics.view_count
                    + EXCLUDED.view_count,
                updated_at = NOW()
            """;

    public void incrementViewCount(
            String contentId,
            String country,
            OffsetDateTime hourBucket,
            int partitionId,
            long count) throws SQLException {

        try (
                Connection connection = DatabaseConfig.getConnection();

                PreparedStatement statement = connection.prepareStatement(UPSERT_SQL)) {
            statement.setString(1, contentId);
            statement.setString(2, country);
            statement.setObject(3, hourBucket);
            statement.setInt(4, partitionId);
            statement.setLong(5, count);

            statement.executeUpdate();
        }
    }

    public void lockedIncrementViewCount(
            String contentId,
            String country,
            OffsetDateTime hourBucket,
            int partitionId) throws SQLException {

        String selectSql = """
                SELECT view_count
                FROM view_metrics
                WHERE content_id = ?
                AND country = ?
                AND hour_bucket = ?
                AND partition_id = ?
                FOR UPDATE
                """;

        String updateSql = """
                UPDATE view_metrics
                SET view_count = ?
                WHERE content_id = ?
                  AND country = ?
                  AND hour_bucket = ?
                  AND partition_id = ?
                """;

        try (Connection connection = DatabaseConfig.getConnection()) {

            long currentCount;
            connection.setAutoCommit(false);

            try {

                try (PreparedStatement select = connection.prepareStatement(selectSql)) {

                    select.setString(1, contentId);
                    select.setString(2, country);
                    select.setObject(3, hourBucket);
                    select.setInt(4, partitionId);

                    try (var result = select.executeQuery()) {

                        if (!result.next()) {
                            throw new SQLException(
                                    "Metric row not found");
                        }

                        currentCount = result.getLong(1);
                    }
                }

                try (PreparedStatement update = connection.prepareStatement(updateSql)) {

                    update.setLong(1, currentCount + 1);
                    update.setString(2, contentId);
                    update.setString(3, country);
                    update.setObject(4, hourBucket);
                    update.setInt(5, partitionId);

                    update.executeUpdate();
                }

                connection.commit();
            } catch (SQLException | RuntimeException e) {

                connection.rollback();
                throw e;
            }
        }
    }
}
