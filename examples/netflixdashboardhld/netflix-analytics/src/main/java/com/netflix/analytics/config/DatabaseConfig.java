package com.netflix.analytics.config;

import com.zaxxer.hikari.HikariConfig;
import com.zaxxer.hikari.HikariDataSource;

import java.sql.Connection;
import java.sql.SQLException;

public class DatabaseConfig {

    private static final HikariDataSource dataSource;

    static {
        HikariConfig config = new HikariConfig();

        config.setJdbcUrl(
            System.getenv().getOrDefault(
                "DB_URL",
                "jdbc:postgresql://localhost:15432/netflix_analytics"
            )
        );

        config.setUsername("lab");
        config.setPassword(System.getenv("DB_PASSWORD"));

        config.setMaximumPoolSize(5);
        config.setMinimumIdle(2);
        config.setConnectionTimeout(5000);
        config.setIdleTimeout(60000);
        config.setPoolName("NetflixAnalyticsPool");

        dataSource = new HikariDataSource(config);
    }

    public static Connection getConnection()
            throws SQLException {
        return dataSource.getConnection();
    }

    public static void close() {
        dataSource.close();
    }
}



