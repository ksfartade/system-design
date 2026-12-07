package com.netflix.analytics;

import com.netflix.analytics.config.DatabaseConfig;

import java.sql.Connection;
import java.sql.PreparedStatement;
import java.sql.ResultSet;

public class DatabaseTest {

    public static void main(String[] args)
            throws Exception {

        try (
            Connection connection =
                DatabaseConfig.getConnection();

            PreparedStatement statement =
                connection.prepareStatement(
                    "SELECT current_database(), current_user"
                );

            ResultSet result = statement.executeQuery()
        ) {
            if (result.next()) {
                System.out.println(
                    "Database: " + result.getString(1)
                );

                System.out.println(
                    "User: " + result.getString(2)
                );
            }

        } finally {
            DatabaseConfig.close();
        }
    }
}