package com.librarysys.util;

import com.librarysys.exception.ValidationException;

import java.time.LocalDate;
import java.time.Year;
import java.util.ArrayList;
import java.util.List;
import java.util.regex.Pattern;

/**
 * Reusable input-validation rules.
 *
 * <p>Applies the DRY principle: the rule for "a title must be present and no
 * longer than 255 characters" is written once here and reused by the book
 * service, the member service and the loan service, instead of being duplicated
 * (and drifting) inside each screen. Errors are accumulated by a
 * {@link Collector} so a form is reported in full rather than one field at a time.</p>
 *
 * <p>Validation is a first line of defence, not the only one: the same
 * constraints are also declared in the database schema, and every query is
 * parameterised, so rejecting bad input here is about giving useful feedback
 * rather than about preventing injection.</p>
 */
public final class Validator {

    private static final Pattern EMAIL =
            Pattern.compile("^[A-Za-z0-9._%+-]+@[A-Za-z0-9.-]+\\.[A-Za-z]{2,}$");

    /** 10 or 13 digits, optionally separated by hyphens or spaces. */
    private static final Pattern ISBN =
            Pattern.compile("^(?:\\d[ -]?){9}[\\dXx]$|^(?:\\d[ -]?){12}\\d$");

    private static final Pattern PHONE =
            Pattern.compile("^[+()\\d][ ()+\\d-]{5,29}$");

    private Validator() {
    }

    /**
     * Accumulates validation failures so that every problem with a form can be
     * reported in a single dialog.
     */
    public static final class Collector {
        private final List<String> errors = new ArrayList<>();

        public Collector requireText(String value, String fieldName, int maxLength) {
            if (value == null || value.isBlank()) {
                errors.add(fieldName + " is required.");
            } else if (value.trim().length() > maxLength) {
                errors.add(fieldName + " must be " + maxLength + " characters or fewer.");
            }
            return this;
        }

        public Collector requireEmail(String value) {
            if (value == null || value.isBlank()) {
                errors.add("Email address is required.");
            } else if (!EMAIL.matcher(value.trim()).matches()) {
                errors.add("'" + value.trim() + "' is not a valid email address.");
            }
            return this;
        }

        public Collector requireIsbn(String value) {
            if (value == null || value.isBlank()) {
                errors.add("ISBN is required.");
            } else if (!ISBN.matcher(value.trim()).matches()) {
                errors.add("ISBN must be 10 or 13 digits, e.g. 978-0132350884.");
            }
            return this;
        }

        public Collector optionalPhone(String value) {
            if (value != null && !value.isBlank() && !PHONE.matcher(value.trim()).matches()) {
                errors.add("'" + value.trim() + "' is not a valid telephone number.");
            }
            return this;
        }

        public Collector requireRange(int value, int min, int max, String fieldName) {
            if (value < min || value > max) {
                errors.add(fieldName + " must be between " + min + " and " + max + ".");
            }
            return this;
        }

        public Collector optionalYear(Integer year) {
            if (year != null) {
                int currentYear = Year.now().getValue();
                if (year < 1450 || year > currentYear + 1) {
                    errors.add("Publication year must be between 1450 and " + (currentYear + 1) + ".");
                }
            }
            return this;
        }

        public Collector requireNotFuture(LocalDate date, String fieldName) {
            if (date == null) {
                errors.add(fieldName + " is required.");
            } else if (date.isAfter(LocalDate.now())) {
                errors.add(fieldName + " cannot be in the future.");
            }
            return this;
        }

        public Collector require(boolean condition, String message) {
            if (!condition) {
                errors.add(message);
            }
            return this;
        }

        public boolean hasErrors() {
            return !errors.isEmpty();
        }

        public List<String> getErrors() {
            return List.copyOf(errors);
        }

        /** Throws a {@link ValidationException} carrying every failure found, if any. */
        public void throwIfInvalid() {
            if (hasErrors()) {
                throw new ValidationException(errors);
            }
        }
    }

    public static Collector collector() {
        return new Collector();
    }

    /** Trims a value and converts blank input to {@code null} for nullable columns. */
    public static String trimToNull(String value) {
        if (value == null) {
            return null;
        }
        String trimmed = value.trim();
        return trimmed.isEmpty() ? null : trimmed;
    }

    /** Trims a value, treating {@code null} as an empty string. */
    public static String trimToEmpty(String value) {
        return value == null ? "" : value.trim();
    }

    /** Parses an optional whole number, throwing a friendly error for junk input. */
    public static Integer parseOptionalInt(String value, String fieldName) {
        String trimmed = trimToNull(value);
        if (trimmed == null) {
            return null;
        }
        try {
            return Integer.valueOf(trimmed);
        } catch (NumberFormatException e) {
            throw new ValidationException(fieldName + " must be a whole number, but was '" + trimmed + "'.");
        }
    }

    /** Parses a required whole number. */
    public static int parseRequiredInt(String value, String fieldName) {
        Integer parsed = parseOptionalInt(value, fieldName);
        if (parsed == null) {
            throw new ValidationException(fieldName + " is required.");
        }
        return parsed;
    }
}
