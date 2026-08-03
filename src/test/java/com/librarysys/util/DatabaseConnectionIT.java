package com.librarysys.util;

import com.librarysys.testsupport.TestDatabase;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import java.sql.Connection;
import java.sql.PreparedStatement;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.sql.Statement;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicInteger;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertSame;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.junit.jupiter.api.Assumptions.assumeTrue;

/**
 * Integration test for the Singleton connection pool and the security measures
 * applied to the connection itself.
 *
 * <p>Three claims made in the design are checked here against the running
 * server: that only one instance of the pool can exist, that it survives
 * concurrent use by many threads, and that the account the application connects
 * with really is restricted to reading and writing data.</p>
 */
@DisplayName("IT: DatabaseConnection (Singleton pool and connection security)")
class DatabaseConnectionIT {

    @BeforeAll
    static void checkDatabase() {
        assumeTrue(TestDatabase.isAvailable(),
                "MySQL is not running - skipping the integration tests");
        TestDatabase.assertUsingTestSchema();
    }

    @Test
    @DisplayName("getInstance always returns the same object")
    void singletonReturnsOneInstance() {
        DatabaseConnection first = DatabaseConnection.getInstance();
        DatabaseConnection second = DatabaseConnection.getInstance();

        assertSame(first, second, "the Singleton must hand back one shared pool");
    }

    @Test
    @DisplayName("the private constructor cannot be used to make a second instance")
    void reflectionCannotCreateASecondInstance() throws Exception {
        DatabaseConnection.getInstance();   // ensure the first instance exists

        var constructor = DatabaseConnection.class.getDeclaredConstructor();
        constructor.setAccessible(true);

        // The guard inside the constructor turns the reflective call into a
        // failure, so the Singleton holds even against setAccessible(true).
        var error = assertThrows(java.lang.reflect.InvocationTargetException.class,
                constructor::newInstance);

        assertTrue(error.getCause() instanceof IllegalStateException);
        assertTrue(error.getCause().getMessage().contains("Singleton"));
    }

    @Test
    @DisplayName("the pool reports a healthy connection and identifies the server")
    void poolIsHealthy() {
        DatabaseConnection connection = DatabaseConnection.getInstance();

        assertTrue(connection.isHealthy());
        assertTrue(connection.describeServer().toLowerCase().contains("mysql"),
                "expected a MySQL server, got: " + connection.describeServer());
        assertTrue(connection.getMaximumPoolSize() > 0);
    }

    @Test
    @DisplayName("connections are returned to the pool rather than leaked")
    void connectionsAreRecycled() throws SQLException {
        DatabaseConnection pool = DatabaseConnection.getInstance();

        // Borrow and release far more times than the pool's maximum size. If
        // close() were leaking rather than returning connections, this would
        // exhaust the pool and time out.
        for (int i = 0; i < pool.getMaximumPoolSize() * 4; i++) {
            try (Connection connection = pool.getConnection()) {
                assertTrue(connection.isValid(2));
            }
        }

        assertEquals(0, pool.getActiveConnections(),
                "every borrowed connection has been handed back");
    }

    @Test
    @DisplayName("many threads can query at once without error")
    void supportsConcurrentQueries() throws Exception {
        int threads = 16;
        int queriesPerThread = 15;

        ExecutorService pool = Executors.newFixedThreadPool(threads);
        CountDownLatch startTogether = new CountDownLatch(1);
        CountDownLatch finished = new CountDownLatch(threads);
        AtomicInteger successes = new AtomicInteger();
        List<Throwable> failures = Collections.synchronizedList(new ArrayList<>());

        for (int i = 0; i < threads; i++) {
            pool.execute(() -> {
                try {
                    startTogether.await();
                    for (int q = 0; q < queriesPerThread; q++) {
                        try (Connection connection = DatabaseConnection.getInstance().getConnection();
                             PreparedStatement statement =
                                     connection.prepareStatement("SELECT COUNT(*) FROM books");
                             ResultSet resultSet = statement.executeQuery()) {
                            if (resultSet.next()) {
                                successes.incrementAndGet();
                            }
                        }
                    }
                } catch (Throwable t) {
                    failures.add(t);
                } finally {
                    finished.countDown();
                }
            });
        }

        startTogether.countDown();
        assertTrue(finished.await(60, TimeUnit.SECONDS), "threads did not finish in time");
        pool.shutdownNow();

        assertTrue(failures.isEmpty(), "concurrent queries failed: " + failures);
        assertEquals(threads * queriesPerThread, successes.get());
    }

    @Test
    @DisplayName("the application account can read and write data")
    void applicationAccountCanPerformDml() throws SQLException {
        TestDatabase.reset();

        try (Connection connection = DatabaseConnection.getInstance().getConnection();
             PreparedStatement insert = connection.prepareStatement(
                     "INSERT INTO books (isbn, title, author, category, total_copies, available_copies) "
                             + "VALUES (?, ?, ?, ?, ?, ?)")) {
            insert.setString(1, "978-0000000777");
            insert.setString(2, "Privilege Check");
            insert.setString(3, "Tester");
            insert.setString(4, "Testing");
            insert.setInt(5, 1);
            insert.setInt(6, 1);

            assertEquals(1, insert.executeUpdate());
        }

        assertEquals(1, TestDatabase.countRows("books"));
        TestDatabase.reset();
    }

    @Test
    @DisplayName("the application account is refused DDL - it cannot drop a table")
    void applicationAccountCannotPerformDdl() {
        // The least-privilege grant is the point: even if an attacker reached
        // arbitrary SQL execution, this account holds no DROP privilege, so the
        // schema cannot be destroyed.
        SQLException error = assertThrows(SQLException.class, () -> {
            try (Connection connection = DatabaseConnection.getInstance().getConnection();
                 Statement statement = connection.createStatement()) {
                statement.executeUpdate("DROP TABLE books");
            }
        });

        assertTrue(error.getMessage().toLowerCase().contains("denied"),
                "expected a permission error, got: " + error.getMessage());
        assertTrue(TestDatabase.isAvailable(), "the schema survived the attempt");
    }

    @Test
    @DisplayName("the application account cannot grant itself further privileges")
    void applicationAccountCannotGrant() {
        assertThrows(SQLException.class, () -> {
            try (Connection connection = DatabaseConnection.getInstance().getConnection();
                 Statement statement = connection.createStatement()) {
                statement.executeUpdate("GRANT ALL ON *.* TO 'library_app'@'localhost'");
            }
        });
    }

    @Test
    @DisplayName("stacked statements are rejected, so injected commands cannot run")
    void multipleStatementsAreRejected() {
        // allowMultiQueries is off, so even a payload that escaped a query could
        // not append a second command to it.
        assertThrows(SQLException.class, () -> {
            try (Connection connection = DatabaseConnection.getInstance().getConnection();
                 Statement statement = connection.createStatement()) {
                statement.execute("SELECT 1; DROP TABLE books");
            }
        });

        assertFalse(DatabaseConnection.getInstance().getActiveConnections() < 0);
    }
}
