package com.librarysys.model.dao.mysql;

import com.librarysys.exception.DataAccessException;
import com.librarysys.util.DatabaseConnection;

import java.sql.Connection;
import java.sql.PreparedStatement;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.sql.SQLIntegrityConstraintViolationException;
import java.sql.Statement;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.List;
import java.util.Optional;

/**
 * Shared JDBC plumbing for the MySQL DAOs.
 *
 * <p>Every query in this application follows the same four steps: borrow a
 * pooled connection, prepare a statement, bind parameters, map rows. Writing
 * that out in each of the ~30 DAO methods would be thirty chances to forget a
 * {@code close()} or to reach for string concatenation under time pressure.
 * Instead the sequence lives here once - the DRY principle - and each DAO method
 * supplies only the SQL, a {@link StatementBinder} and a {@link RowMapper}.</p>
 *
 * <p>Two guarantees follow from centralising it:</p>
 * <ul>
 *   <li><b>No resource leaks.</b> Connections, statements and result sets are all
 *       closed by try-with-resources, even when a query throws.</li>
 *   <li><b>No SQL injection.</b> The helpers only accept a fixed SQL string plus
 *       bound parameters. There is no code path in the application that can build
 *       a query by concatenating user input.</li>
 * </ul>
 *
 * <p>Checked {@link SQLException}s are translated into the unchecked
 * {@link DataAccessException} here, so JDBC types never appear above the model
 * layer.</p>
 */
abstract class AbstractMySqlDAO {

    /** Borrows a connection from the shared Singleton pool. */
    protected Connection connection() {
        return DatabaseConnection.getInstance().getConnection();
    }

    /** Runs a SELECT and maps every row. */
    protected <T> List<T> queryList(String sql, StatementBinder binder, RowMapper<T> mapper, String description) {
        try (Connection connection = connection();
             PreparedStatement statement = connection.prepareStatement(sql)) {
            binder.bind(statement);
            try (ResultSet resultSet = statement.executeQuery()) {
                List<T> results = new ArrayList<>();
                while (resultSet.next()) {
                    results.add(mapper.map(resultSet));
                }
                return results;
            }
        } catch (SQLException e) {
            throw translate(e, description);
        }
    }

    /** Runs a SELECT expected to match at most one row. */
    protected <T> Optional<T> querySingle(String sql, StatementBinder binder, RowMapper<T> mapper, String description) {
        try (Connection connection = connection();
             PreparedStatement statement = connection.prepareStatement(sql)) {
            binder.bind(statement);
            try (ResultSet resultSet = statement.executeQuery()) {
                return resultSet.next() ? Optional.ofNullable(mapper.map(resultSet)) : Optional.empty();
            }
        } catch (SQLException e) {
            throw translate(e, description);
        }
    }

    /** Runs a SELECT COUNT(...) and returns the single numeric result. */
    protected long queryCount(String sql, StatementBinder binder, String description) {
        return querySingle(sql, binder, resultSet -> resultSet.getLong(1), description).orElse(0L);
    }

    /** Runs an INSERT/UPDATE/DELETE and returns the number of affected rows. */
    protected int executeUpdate(String sql, StatementBinder binder, String description) {
        try (Connection connection = connection();
             PreparedStatement statement = connection.prepareStatement(sql)) {
            binder.bind(statement);
            return statement.executeUpdate();
        } catch (SQLException e) {
            throw translate(e, description);
        }
    }

    /** Runs an INSERT and returns the generated primary key. */
    protected int executeInsert(String sql, StatementBinder binder, String description) {
        try (Connection connection = connection();
             PreparedStatement statement =
                     connection.prepareStatement(sql, Statement.RETURN_GENERATED_KEYS)) {
            binder.bind(statement);
            statement.executeUpdate();
            try (ResultSet keys = statement.getGeneratedKeys()) {
                if (keys.next()) {
                    return keys.getInt(1);
                }
                throw new DataAccessException("The database did not return an identifier when " + description + ".");
            }
        } catch (SQLException e) {
            throw translate(e, description);
        }
    }

    /**
     * Builds a {@code (?, ?, ?)} placeholder list of the requested size.
     *
     * <p>Only the <em>count</em> of placeholders is derived from the input; the
     * values themselves are still bound, so an {@code IN} clause remains
     * injection-proof.</p>
     */
    protected static String placeholders(int count) {
        return String.join(", ", java.util.Collections.nCopies(count, "?"));
    }

    // ------------------------------------------------------------------
    // Null-safe column readers
    // ------------------------------------------------------------------

    protected static Integer getNullableInt(ResultSet resultSet, String column) throws SQLException {
        int value = resultSet.getInt(column);
        return resultSet.wasNull() ? null : value;
    }

    protected static LocalDate getNullableDate(ResultSet resultSet, String column) throws SQLException {
        java.sql.Date value = resultSet.getDate(column);
        return value == null ? null : value.toLocalDate();
    }

    protected static java.sql.Date toSqlDate(LocalDate date) {
        return date == null ? null : java.sql.Date.valueOf(date);
    }

    // ------------------------------------------------------------------
    // Exception translation
    // ------------------------------------------------------------------

    /**
     * Converts a JDBC failure into a {@link DataAccessException} whose message a
     * librarian can act on, while keeping the original exception as the cause for
     * the log.
     */
    protected DataAccessException translate(SQLException e, String description) {
        String message;
        if (e instanceof SQLIntegrityConstraintViolationException) {
            message = "The database rejected this change while " + description
                    + ": it would break a uniqueness or relationship rule (" + e.getMessage() + ").";
        } else if ("08S01".equals(e.getSQLState()) || "08003".equals(e.getSQLState())) {
            message = "The connection to the database was lost while " + description
                    + ". Check that the MySQL server is still running and try again.";
        } else {
            message = "Database error while " + description + ": " + e.getMessage();
        }
        return new DataAccessException(message, e);
    }
}
