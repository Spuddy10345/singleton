package com.librarysys.exception;

/**
 * Thrown when a request is well-formed but breaks a library rule: issuing a book
 * with no available copies, lending to a suspended member, exceeding the loan
 * limit, or deleting a title that is still out on loan.
 */
public class BusinessRuleException extends LibraryException {

    public BusinessRuleException(String message) {
        super(message);
    }

    @Override
    public String getTitle() {
        return "Operation Not Allowed";
    }
}
