package com.librarysys.exception;

/**
 * Thrown at start-up when the application is misconfigured - a missing
 * {@code db.properties}, an unreadable credential file, or a non-numeric pool
 * setting. Fails fast, before the user interface is shown.
 */
public class ConfigurationException extends LibraryException {

    public ConfigurationException(String message) {
        super(message);
    }

    public ConfigurationException(String message, Throwable cause) {
        super(message, cause);
    }

    @Override
    public String getTitle() {
        return "Configuration Error";
    }
}
