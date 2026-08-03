package com.librarysys.model.entity;

/** Borrowing eligibility of a member. Mirrors the {@code members.status} ENUM column. */
public enum MemberStatus {

    ACTIVE("Active"),
    SUSPENDED("Suspended");

    private final String label;

    MemberStatus(String label) {
        this.label = label;
    }

    public String getLabel() {
        return label;
    }

    /** Tolerant parser for values read back from the database. */
    public static MemberStatus fromDatabase(String value) {
        if (value == null) {
            return ACTIVE;
        }
        return switch (value.trim().toUpperCase()) {
            case "SUSPENDED" -> SUSPENDED;
            default -> ACTIVE;
        };
    }

    @Override
    public String toString() {
        return label;
    }
}
