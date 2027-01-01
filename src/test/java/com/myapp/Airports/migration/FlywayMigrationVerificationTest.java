package com.myapp.Airports.migration;

import org.flywaydb.core.Flyway;
import org.junit.jupiter.api.Assumptions;
import org.junit.jupiter.api.Test;

import java.sql.Connection;
import java.sql.DriverManager;
import java.sql.ResultSet;
import java.sql.Statement;

import static org.junit.jupiter.api.Assertions.assertTrue;

/** Verifies the PostgreSQL migration chain against a minimal legacy schema. */
class FlywayMigrationVerificationTest {

    @Test
    void migrationsCreateExpectedIntegrityObjects() throws Exception {
        String url = System.getenv("MIGRATION_DB_URL");
        Assumptions.assumeTrue(url != null && !url.isBlank(),
                "Set MIGRATION_DB_URL to run the PostgreSQL migration verification");

        String user = System.getenv().getOrDefault("MIGRATION_DB_USER", "postgres");
        String password = System.getenv().getOrDefault("MIGRATION_DB_PASSWORD", "postgres");

        try (Connection connection = DriverManager.getConnection(url, user, password);
             Statement statement = connection.createStatement()) {
            statement.execute("DROP SCHEMA IF EXISTS bookings CASCADE");
            statement.execute("CREATE SCHEMA bookings");
            statement.execute("CREATE TABLE bookings.bookings ("
                    + "book_ref varchar(6) PRIMARY KEY,"
                    + "book_date timestamp NOT NULL,"
                    + "total_amount numeric(10,2) NOT NULL)");
            statement.execute("CREATE TABLE bookings.tickets ("
                    + "ticket_no varchar(13) PRIMARY KEY,"
                    + "book_ref varchar(6) NOT NULL,"
                    + "CONSTRAINT tickets_book_ref_fkey FOREIGN KEY (book_ref) "
                    + "REFERENCES bookings.bookings(book_ref))");
            statement.execute("CREATE TABLE bookings.flights (flight_id integer PRIMARY KEY)");
            statement.execute("CREATE TABLE bookings.ticket_flights ("
                    + "ticket_no varchar(13) NOT NULL,"
                    + "flight_id integer NOT NULL,"
                    + "seat_no varchar(4))");
        }

        Flyway.configure()
                .dataSource(url, user, password)
                .locations("classpath:db/migration")
                .load()
                .migrate();

        try (Connection connection = DriverManager.getConnection(url, user, password);
             Statement statement = connection.createStatement()) {
            assertTrue(hasColumn(connection, "bookings", "version"));
            assertTrue(hasColumn(connection, "flights", "version"));
            assertTrue(hasIndex(connection, "ticket_flights_flight_seat_key"));
        }
    }

    private boolean hasColumn(Connection connection, String table, String column) throws Exception {
        try (var statement = connection.prepareStatement(
                "SELECT 1 FROM information_schema.columns "
                        + "WHERE table_schema = 'bookings' AND table_name = ? AND column_name = ?")) {
            statement.setString(1, table);
            statement.setString(2, column);
            try (ResultSet result = statement.executeQuery()) {
                return result.next();
            }
        }
    }

    private boolean hasIndex(Connection connection, String indexName) throws Exception {
        try (var statement = connection.prepareStatement(
                "SELECT 1 FROM pg_indexes WHERE schemaname = 'bookings' AND indexname = ?")) {
            statement.setString(1, indexName);
            try (ResultSet result = statement.executeQuery()) {
                return result.next();
            }
        }
    }
}
