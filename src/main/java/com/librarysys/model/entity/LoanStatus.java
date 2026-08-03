package com.librarysys.model.entity;

/** Lifecycle state of a loan. Mirrors the {@code loans.status} ENUM column. */
public enum LoanStatus {

    ON_LOAN("On loan"),
    RETURNED("Returned");

    private final String label;

    LoanStatus(String label) {
        this.label = label;
    }

    public String getLabel() {
        return label;
    }

    public static LoanStatus fromDatabase(String value) {
        if (value == null) {
            return ON_LOAN;
        }
        return switch (value.trim().toUpperCase()) {
            case "RETURNED" -> RETURNED;
            default -> ON_LOAN;
        };
    }

    @Override
    public String toString() {
        return label;
    }
}
