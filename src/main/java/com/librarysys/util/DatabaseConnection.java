package com.librarysys.util;

import com.librarysys.config.AppConfig;
import com.librarysys.exception.DataAccessException;
import com.zaxxer.hikari.HikariConfig;
import com.zaxxer.hikari.HikariDataSource;

import java.sql.Connection;
import java.sql.DatabaseMetaData;
import java.sql.SQLException;

/**
 * <h2>Singleton design pattern - the application's single point of database access.</h2>
 *
 * <p>A connection pool is exactly the kind of resource the Singleton pattern
 * exists for: it owns a bounded set of expensive, long-lived TCP connections and
 * the database enforces a hard limit on how many may exist. If each screen
 * created its own pool the application would exhaust {@code max_connections},
 * leak sockets when windows closed, and lose the shared statement cache. One
 * instance, created lazily and shared by every DAO, avoids all three.</p>
 *
 * <h3>How the pattern is implemented here</h3>
 * <ul>
 *   <li><b>Private constructor</b> - no other class can call {@code new DatabaseConnection()}.</li>
 *   <li><b>Initialisation-on-demand holder idiom</b> - the nested {@code Holder}
 *       class is not loaded until {@link #getInstance()} is first called, and the
 *       JVM's class-initialisation lock guarantees it happens exactly once, even
 *       when several threads race. This gives lazy initialisation and thread
 *       safety with no synchronisation cost on subsequent calls, unlike a
 *       {@code synchronized} accessor or hand-written double-checked locking.</li>
 *   <li><b>Reflection guard</b> - the constructor throws if it is invoked a
 *       second time, defeating {@code setAccessible(true)} attacks on the
 *       private constructor.</li>
 *   <li><b>Deserialisation/cloning</b> - the class is {@code final} and not
 *       {@code Serializable} or {@code Cloneable}, so neither route can be used
 *       to manufacture a second instance.</li>
 * </ul>
 *
 * <h3>Security</h3>
 * <ul>
 *   <li>Credentials come from {@link AppConfig} (environment or git-ignored
 *       properties file), never from a string literal in the source.</li>
 *   <li>The pool authenticates as {@code library_app}, an account holding only
 *       SELECT/INSERT/UPDATE/DELETE on the two library schemas - it cannot drop
 *       tables or grant privileges.</li>
 *   <li>Server-side prepared statements are enabled, so every DAO query sends
 *       parameters out-of-band instead of pasting them into SQL text. This is
 *       the structural defence against SQL injection.</li>
 *   <li>The password is read once into the pool's configuration; the accessor is
 *       not exposed anywhere in the application.</li>
 * </ul>
 */
public final class DatabaseConnection {

    /** Tripped by the first constructor call; guards against reflective instantiation. */
    private static volatile boolean instantiated = false;

    private static final class Holder {
        private static final DatabaseConnection INSTANCE = new DatabaseConnection();
    }

    private final HikariDataSource dataSource;

    private DatabaseConnection() {
        if (instantiated) {
            throw new IllegalStateException(
                    "DatabaseConnection is a Singleton - use DatabaseConnection.getInstance()");
        }
        instantiated = true;

        AppConfig config = AppConfig.getInstance();
        HikariConfig hikari = new HikariConfig();

        hikari.setJdbcUrl(config.getDbUrl());
        hikari.setUsername(config.getDbUser());
        hikari.setPassword(config.getDbPassword());
        hikari.setDriverClassName("com.mysql.cj.jdbc.Driver");

        hikari.setPoolName("library-pool");
        hikari.setMaximumPoolSize(config.getMaximumPoolSize());
        hikari.setMinimumIdle(config.getMinimumIdle());
        hikari.setConnectionTimeout(config.getConnectionTimeoutMs());
        hikari.setValidationTimeout(3_000);
        hikari.setIdleTimeout(600_000);
        hikari.setMaxLifetime(1_800_000);
        hikari.setAutoCommit(true);

        // Server-side prepared statements + statement cache: parameters are sent
        // separately from the SQL text, which is what makes injection impossible.
        hikari.addDataSourceProperty("useServerPrepStmts", "true");
        hikari.addDataSourceProperty("cachePrepStmts", "true");
        hikari.addDataSourceProperty("prepStmtCacheSize", "250");
        hikari.addDataSourceProperty("prepStmtCacheSqlLimit", "2048");
        // Reject multi-statement payloads such as "1; DROP TABLE books" outright.
        hikari.addDataSourceProperty("allowMultiQueries", "false");

        try {
            this.dataSource = new HikariDataSource(hikari);
        } catch (RuntimeException e) {
            throw new DataAccessException(
                    "Could not start the database connection pool. Check that MySQL is running "
                            + "(brew services start mysql) and that db.properties holds the correct "
                            + "credentials.", e);
        }
    }

    public static DatabaseConnection getInstance() {
        return Holder.INSTANCE;
    }

    /**
     * Borrows a pooled connection. The caller <em>must</em> close it - always in
     * a try-with-resources block - which returns it to the pool rather than
     * tearing down the underlying socket.
     *
     * @throws DataAccessException if no connection becomes available within the
     *                             configured timeout
     */
    public Connection getConnection() {
        try {
            return dataSource.getConnection();
        } catch (SQLException e) {
            throw new DataAccessException(
                    "Unable to obtain a database connection. The server may be down or the pool exhausted.", e);
        }
    }

    /** @return {@code true} if a live connection can be borrowed and validated right now. */
    public boolean isHealthy() {
        try (Connection connection = dataSource.getConnection()) {
            return connection.isValid(3);
        } catch (SQLException e) {
            return false;
        }
    }

    /** Human-readable server description for the status bar, e.g. "MySQL 9.7.1". */
    public String describeServer() {
        try (Connection connection = dataSource.getConnection()) {
            DatabaseMetaData metaData = connection.getMetaData();
            return metaData.getDatabaseProductName() + " " + metaData.getDatabaseProductVersion();
        } catch (SQLException e) {
            return "unavailable";
        }
    }

    /** Connections currently checked out by application threads. */
    public int getActiveConnections() {
        return dataSource.getHikariPoolMXBean().getActiveConnections();
    }

    public int getIdleConnections() {
        return dataSource.getHikariPoolMXBean().getIdleConnections();
    }

    public int getMaximumPoolSize() {
        return dataSource.getMaximumPoolSize();
    }

    /** Closes the pool on shutdown. Safe to call more than once. */
    public void shutdown() {
        if (!dataSource.isClosed()) {
            dataSource.close();
        }
    }
}
