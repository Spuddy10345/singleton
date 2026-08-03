package com.librarysys.testsupport;

import com.librarysys.config.AppConfig;
import com.librarysys.util.DatabaseConnection;

import java.sql.Connection;
import java.sql.SQLException;
import java.sql.Statement;

/**
 * Fixture management for the integration tests.
 *
 * <p>Every integration test runs against {@code library_test_db}, a schema
 * separate from the demonstration database, and each test class empties it
 * before it runs. That gives the two properties an integration suite needs:
 * tests are independent of one another, and a failing run leaves no state that
 * could make the next run pass or fail for the wrong reason.</p>
 *
 * <p>Rows are removed with {@code DELETE} rather than {@code TRUNCATE} on
 * purpose: the application account deliberately holds no {@code DROP} privilege,
 * and {@code TRUNCATE} requires one. Needing {@code DELETE} here is a small piece
 * of evidence that the least-privilege grant really is in force.</p>
 */
public final class TestDatabase {

    private TestDatabase() {
    }

    /** True when a MySQL server is reachable, so tests can skip rather than fail. */
    public static boolean isAvailable() {
        try {
            return DatabaseConnection.getInstance().isHealthy();
        } catch (RuntimeException e) {
            return false;
        }
    }

    /** Confirms the tests are pointed at the test schema, never the live one. */
    public static void assertUsingTestSchema() {
        String url = AppConfig.getInstance().getDbUrl();
        if (!url.contains("library_test_db")) {
            throw new IllegalStateException(
                    "Integration tests must run against library_test_db but the configured URL is: "
                            + url + ". Run them with `mvn verify`, which sets library.db.url.");
        }
    }

    /** Empties every table, children first so foreign keys are respected. */
    public static void reset() {
        assertUsingTestSchema();
        try (Connection connection = DatabaseConnection.getInstance().getConnection();
             Statement statement = connection.createStatement()) {
            statement.executeUpdate("DELETE FROM loans");
            statement.executeUpdate("DELETE FROM members");
            statement.executeUpdate("DELETE FROM books");
        } catch (SQLException e) {
            throw new IllegalStateException("Could not reset the test database", e);
        }
    }

    /** Row count of a table, for assertions that go straight to the database. */
    public static long countRows(String table) {
        // The table name is supplied by the test code, never by a user, and is
        // checked against a fixed list before it reaches the statement.
        if (!java.util.Set.of("books", "members", "loans").contains(table)) {
            throw new IllegalArgumentException("Unknown table: " + table);
        }
        try (Connection connection = DatabaseConnection.getInstance().getConnection();
             Statement statement = connection.createStatement();
             var resultSet = statement.executeQuery("SELECT COUNT(*) FROM " + table)) {
            return resultSet.next() ? resultSet.getLong(1) : 0;
        } catch (SQLException e) {
            throw new IllegalStateException("Could not count rows in " + table, e);
        }
    }

    /** Reads {@code available_copies} straight from the table, bypassing the DAO. */
    public static int availableCopies(int bookId) {
        try (Connection connection = DatabaseConnection.getInstance().getConnection();
             var statement = connection.prepareStatement(
                     "SELECT available_copies FROM books WHERE book_id = ?")) {
            statement.setInt(1, bookId);
            try (var resultSet = statement.executeQuery()) {
                return resultSet.next() ? resultSet.getInt(1) : -1;
            }
        } catch (SQLException e) {
            throw new IllegalStateException("Could not read availability for book " + bookId, e);
        }
    }
}
