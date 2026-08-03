package com.librarysys.exception;

/**
 * Thrown when the database cannot be reached, or a statement fails for a reason
 * the application cannot resolve (connection lost, constraint violation that is
 * not already covered by a business rule, driver error).
 *
 * <p>Always wraps the originating {@link java.sql.SQLException} as its cause so
 * that the technical detail is preserved in the log while the user sees a plain
 * English message.</p>
 */
public class DataAccessException extends LibraryException {

    public DataAccessException(String message) {
        super(message);
    }

    public DataAccessException(String message, Throwable cause) {
        super(message, cause);
    }

    @Override
    public String getTitle() {
        return "Database Error";
    }
}
