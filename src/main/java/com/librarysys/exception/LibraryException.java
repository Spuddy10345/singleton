package com.librarysys.exception;

/**
 * Root of the application's exception hierarchy.
 *
 * <p>Every failure the application can anticipate is expressed as a subclass of
 * this type, which lets the presentation layer handle errors in one place: the
 * controllers catch {@code LibraryException} and translate it into a message the
 * librarian can act on, while anything that is <em>not</em> a
 * {@code LibraryException} is treated as a genuine defect and routed to the
 * global uncaught-exception handler.</p>
 *
 * <p>The hierarchy is unchecked. Low-level {@link java.sql.SQLException}s are
 * caught at the DAO boundary and re-thrown as {@link DataAccessException}, so
 * persistence details never leak into the service, controller or view layers -
 * an application of the Dependency Inversion Principle.</p>
 */
public abstract class LibraryException extends RuntimeException {

    protected LibraryException(String message) {
        super(message);
    }

    protected LibraryException(String message, Throwable cause) {
        super(message, cause);
    }

    /**
     * Short heading shown in the error dialog, e.g. "Invalid Data".
     */
    public abstract String getTitle();
}
