package com.netflix.analytics.repository;

import com.netflix.analytics.config.DatabaseConfig;
import com.netflix.analytics.model.AggregationKey;
import com.netflix.analytics.model.FlushBatch;
import java.util.Map;

import java.sql.Connection;
import java.sql.PreparedStatement;
import java.sql.ResultSet;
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

    private void crashAt(String point) {

        if (point.equals(
                System.getProperty("crash.point"))) {

            System.out.println(
                    "[SIMULATED CRASH] " + point);

            Runtime.getRuntime().halt(1);
        }
    }

    private void executeDurableTransaction(
            FlushBatch batch,
            String consumerGroup,
            boolean simulateFailure) throws SQLException {

        String lockCheckpointSql = """
                SELECT next_offset
                FROM consumer_checkpoints
                WHERE consumer_group = ?
                  AND topic = ?
                  AND partition_id = ?
                FOR UPDATE
                """;

        String updateCheckpointSql = """
                UPDATE consumer_checkpoints
                SET next_offset = ?,
                    updated_at = NOW()
                WHERE consumer_group = ?
                  AND topic = ?
                  AND partition_id = ?
                """;

        try (Connection connection = DatabaseConfig.getConnection()) {

            connection.setAutoCommit(false);

            try (
                    PreparedStatement checkpointStmt = connection.prepareStatement(
                            lockCheckpointSql);

                    PreparedStatement metricStmt = connection.prepareStatement(
                            UPSERT_SQL);

                    PreparedStatement offsetStmt = connection.prepareStatement(
                            updateCheckpointSql)) {

                Set<Integer> partitionsToApply = new HashSet<>();

                // Consistent lock acquisition order
                List<TopicPartition> partitions = new ArrayList<>(
                        batch.nextOffsets().keySet());

                partitions.sort(
                        Comparator.comparing(TopicPartition::topic)
                                .thenComparingInt(
                                        TopicPartition::partition));

                // Step 1: Validate durable checkpoints
                for (TopicPartition partition : partitions) {

                    checkpointStmt.setString(
                            1, consumerGroup);
                    checkpointStmt.setString(
                            2, partition.topic());
                    checkpointStmt.setInt(
                            3, partition.partition());

                    long persistedOffset;

                    try (ResultSet rs = checkpointStmt.executeQuery()) {

                        if (!rs.next()) {
                            throw new IllegalStateException(
                                    "Checkpoint missing");
                        }

                        persistedOffset = rs.getLong(1);
                    }

                    long firstOffset = batch.firstOffsets().get(partition);

                    long nextOffset = batch.nextOffsets().get(partition);

                    if (persistedOffset >= nextOffset) {

                        System.out.println(
                                "[REPLAY SKIPPED] " + partition);

                        continue;
                    }

                    if (persistedOffset > firstOffset) {

                        throw new IllegalStateException(
                                "Partially overlapping batch: "
                                        + partition);
                    }

                    partitionsToApply.add(
                            partition.partition());
                }

                // Step 2: Apply only unprocessed increments
                for (Map.Entry<AggregationKey, Long> entry : batch.counters().entrySet()) {

                    AggregationKey key = entry.getKey();

                    if (!partitionsToApply.contains(
                            key.partitionId())) {
                        continue;
                    }

                    metricStmt.setString(1, key.contentId());
                    metricStmt.setString(2, key.country());
                    metricStmt.setObject(3, key.hourBucket());
                    metricStmt.setInt(4, key.partitionId());
                    metricStmt.setLong(5, entry.getValue());

                    metricStmt.addBatch();
                }

                metricStmt.executeBatch();

                // Crash injection point 1
                crashAt("BEFORE_CHECKPOINT");

                // Step 3: Update partition checkpoints
                for (TopicPartition partition : partitions) {

                    if (!partitionsToApply.contains(
                            partition.partition())) {
                        continue;
                    }

                    offsetStmt.setLong(
                            1, batch.nextOffsets().get(partition));
                    offsetStmt.setString(2, consumerGroup);
                    offsetStmt.setString(3, partition.topic());
                    offsetStmt.setInt(4, partition.partition());

                    offsetStmt.addBatch();
                }

                offsetStmt.executeBatch();

                if (simulateFailure) {
                    throw new SQLException(
                            "Simulated failure before commit");
                }

                // Crash injection point 2
                crashAt("BEFORE_DB_COMMIT");

                // Step 4: Atomically commit both
                connection.commit();

            } catch (SQLException | RuntimeException e) {

                try {
                    connection.rollback();
                } catch (SQLException rollbackError) {
                    e.addSuppressed(rollbackError);
                }

                throw e;
            }

            // Crash injection point 3
            crashAt("AFTER_DB_COMMIT");
        }
    }

    public void flushDurably(
            FlushBatch batch,
            String consumerGroup,
            boolean simulateFailure) throws SQLException {

        try {
            executeDurableTransaction(
                    batch,
                    consumerGroup,
                    simulateFailure);
        } catch (SQLException e) {

            // Safe to retry because the next attempt
            // checks durable checkpoints again.
            throw new RetryableFlushException(e);
        }
    }

    private long getLastProcessedOffset(
            Connection connection,
            AggregationKey key) throws SQLException {

        String sql = """
                SELECT last_processed_offset
                FROM view_metrics
                WHERE content_id = ?
                  AND country = ?
                  AND hour_bucket = ?
                  AND partition_id = ?
                """;

        try (PreparedStatement stmt = connection.prepareStatement(sql)) {

            stmt.setString(1, key.contentId());
            stmt.setString(2, key.country());
            stmt.setObject(3, key.hourBucket());
            stmt.setInt(4, key.partitionId());

            try (ResultSet rs = stmt.executeQuery()) {
                return rs.next() ? rs.getLong(1) : -1;
            }
        }
    }

    public void applyMetricWithCAS(
            AggregationKey key,
            List<Long> offsets) throws SQLException {

        try (Connection connection = DatabaseConfig.getConnection()) {

            for (int attempt = 0; attempt < 10; attempt++) {

                long previousOffset = getLastProcessedOffset(
                        connection, key);

                long increment = 0;
                long maxOffset = previousOffset;

                for (long offset : offsets) {

                    if (offset > previousOffset) {

                        increment++;

                        maxOffset = Math.max(
                                maxOffset, offset);
                    }
                }

                if (increment == 0) {

                    System.out.println(
                            "[ALREADY PROCESSED] " + key);

                    return;
                }

                try (PreparedStatement stmt = connection.prepareStatement(
                        CAS_UPSERT_SQL)) {

                    stmt.setString(1, key.contentId());
                    stmt.setString(2, key.country());
                    stmt.setObject(3, key.hourBucket());
                    stmt.setInt(4, key.partitionId());

                    stmt.setLong(5, increment);
                    stmt.setLong(6, maxOffset);
                    stmt.setLong(7, previousOffset);

                    int updatedRows = stmt.executeUpdate();

                    if (updatedRows == 1) {
                        return;
                    }

                    System.out.println(
                            "[CAS CONFLICT] Retrying " + key);
                }
            }

            throw new SQLException(
                    "CAS retry limit exceeded");
        }
    }

    public void flushPartially(
            FlushBatch batch,
            String consumerGroup) throws SQLException {

        try {

            int processedRows = 0;

            for (var entry : batch.eventOffsets().entrySet()) {

                applyMetricWithCAS(
                        entry.getKey(),
                        entry.getValue());

                processedRows++;

                if (processedRows == 5 &&
                        Boolean.getBoolean("crash.partial")) {

                    System.out.println(
                            "[CRASH] Five metric rows persisted");

                    Runtime.getRuntime().halt(1);
                }
            }

            // All metric rows are now durable.
            // Advance partition checkpoints only.
            FlushBatch checkpointOnly = new FlushBatch(
                    Map.of(),
                    Map.of(),
                    batch.firstOffsets(),
                    batch.nextOffsets(),
                    batch.eventCount());

            flushDurably(
                    checkpointOnly,
                    consumerGroup,
                    false);

        } catch (SQLException e) {

            throw new RetryableFlushException(e);
        }
    }

    private static final String CAS_UPSERT_SQL = """
                INSERT INTO view_metrics (
                    content_id,
                    country,
                    hour_bucket,
                    partition_id,
                    view_count,
                    last_processed_offset
                )
                VALUES (?, ?, ?, ?, ?, ?)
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

                    last_processed_offset =
                        EXCLUDED.last_processed_offset,

                    updated_at = NOW()

                WHERE view_metrics.last_processed_offset = ?
            """;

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
