package com.netflix.analytics.repository;

import com.netflix.analytics.config.DatabaseConfig;
import org.apache.kafka.common.TopicPartition;

import java.sql.*;

public class OffsetRepository {

    public long initializeAndGet(
            String group,
            TopicPartition partition,
            long initialOffset
    ) throws SQLException {

        String insertSql = """
            INSERT INTO consumer_checkpoints (
                consumer_group,
                topic,
                partition_id,
                next_offset
            )
            VALUES (?, ?, ?, ?)
            ON CONFLICT DO NOTHING
            """;

        String selectSql = """
            SELECT next_offset
            FROM consumer_checkpoints
            WHERE consumer_group = ?
              AND topic = ?
              AND partition_id = ?
            """;

        try (Connection connection =
                     DatabaseConfig.getConnection()) {

            try (PreparedStatement stmt =
                         connection.prepareStatement(insertSql)) {

                stmt.setString(1, group);
                stmt.setString(2, partition.topic());
                stmt.setInt(3, partition.partition());
                stmt.setLong(4, initialOffset);

                stmt.executeUpdate();
            }

            try (PreparedStatement stmt =
                         connection.prepareStatement(selectSql)) {

                stmt.setString(1, group);
                stmt.setString(2, partition.topic());
                stmt.setInt(3, partition.partition());

                try (ResultSet rs = stmt.executeQuery()) {

                    if (!rs.next()) {
                        throw new SQLException(
                                "Checkpoint not found"
                        );
                    }

                    return rs.getLong("next_offset");
                }
            }
        }
    }
}