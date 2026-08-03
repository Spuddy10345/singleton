package com.librarysys.exception;

/**
 * Thrown when an operation targets a record that no longer exists - for example
 * updating a book that another librarian deleted a moment earlier.
 */
public class EntityNotFoundException extends LibraryException {

    public EntityNotFoundException(String entity, Object id) {
        super(entity + " with id " + id + " no longer exists. It may have been deleted by another user.");
    }

    public EntityNotFoundException(String message) {
        super(message);
    }

    @Override
    public String getTitle() {
        return "Record Not Found";
    }
}
