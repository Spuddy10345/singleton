package com.librarysys.exception;

import java.util.ArrayList;
import java.util.Collections;
import java.util.List;

/**
 * Thrown when user-supplied input fails validation before it reaches the
 * database - an empty title, a malformed ISBN, a negative copy count.
 *
 * <p>Carries every problem found rather than only the first, so the librarian
 * can correct the whole form in one pass.</p>
 */
public class ValidationException extends LibraryException {

    private final List<String> errors;

    public ValidationException(String message) {
        super(message);
        this.errors = List.of(message);
    }

    public ValidationException(List<String> errors) {
        super(String.join(System.lineSeparator(), errors));
        this.errors = Collections.unmodifiableList(new ArrayList<>(errors));
    }

    public List<String> getErrors() {
        return errors;
    }

    @Override
    public String getTitle() {
        return "Invalid Data";
    }
}
