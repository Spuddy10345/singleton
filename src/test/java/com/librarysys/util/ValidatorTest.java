package com.librarysys.util;

import com.librarysys.exception.ValidationException;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Nested;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;

import java.time.LocalDate;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * Unit tests for the shared validation rules.
 *
 * <p>These rules are written once and reused by all three services, so a defect
 * here would surface in every form in the application - which is exactly why they
 * are tested independently of any service.</p>
 */
@DisplayName("Validator (shared input rules)")
class ValidatorTest {

    @Nested
    @DisplayName("Accumulating errors")
    class Accumulating {

        @Test
        @DisplayName("a form with three problems reports all three, not just the first")
        void reportsEveryProblem() {
            Validator.Collector collector = Validator.collector()
                    .requireText("", "Title", 255)
                    .requireEmail("nonsense")
                    .requireRange(0, 1, 10, "Copies");

            assertTrue(collector.hasErrors());
            assertEquals(3, collector.getErrors().size());

            ValidationException error =
                    assertThrows(ValidationException.class, collector::throwIfInvalid);
            assertEquals(3, error.getErrors().size());
        }

        @Test
        @DisplayName("a valid form throws nothing")
        void validFormPasses() {
            Validator.Collector collector = Validator.collector()
                    .requireText("Clean Code", "Title", 255)
                    .requireEmail("alice@example.com")
                    .requireRange(3, 1, 10, "Copies");

            assertFalse(collector.hasErrors());
            collector.throwIfInvalid();
        }

        @Test
        @DisplayName("text longer than the column limit is rejected")
        void rejectsOverlongText() {
            String tooLong = "x".repeat(256);

            assertTrue(Validator.collector().requireText(tooLong, "Title", 255).hasErrors());
            assertFalse(Validator.collector().requireText("x".repeat(255), "Title", 255).hasErrors());
        }
    }

    @Nested
    @DisplayName("ISBN")
    class Isbn {

        @ParameterizedTest(name = "[{index}] \"{0}\" is accepted")
        @ValueSource(strings = {
                "978-0132350884",     // 13 digits, hyphenated
                "9780132350884",      // 13 digits, plain
                "0132350882",         // 10 digits
                "0-13-235088-2",      // 10 digits, hyphenated
                "043942089X"          // 10 digits ending in the X check character
        })
        void acceptsValidIsbns(String isbn) {
            assertFalse(Validator.collector().requireIsbn(isbn).hasErrors(), isbn);
        }

        @ParameterizedTest(name = "[{index}] \"{0}\" is rejected")
        @ValueSource(strings = {"", "   ", "12345", "abcdefghij", "97801323508845", "978-013235088"})
        void rejectsInvalidIsbns(String isbn) {
            assertTrue(Validator.collector().requireIsbn(isbn).hasErrors(), isbn);
        }
    }

    @Nested
    @DisplayName("Email")
    class Email {

        @ParameterizedTest(name = "[{index}] \"{0}\" is accepted")
        @ValueSource(strings = {
                "alice@example.com",
                "alice.bennett@example.co.uk",
                "alice+library@example.com",
                "a_b-c%d@sub.domain.org"
        })
        void acceptsValidAddresses(String email) {
            assertFalse(Validator.collector().requireEmail(email).hasErrors(), email);
        }

        @ParameterizedTest(name = "[{index}] \"{0}\" is rejected")
        @ValueSource(strings = {"plain", "no-at-sign.com", "@example.com", "alice@", "alice@domain"})
        void rejectsInvalidAddresses(String email) {
            assertTrue(Validator.collector().requireEmail(email).hasErrors(), email);
        }
    }

    @Nested
    @DisplayName("Optional fields")
    class OptionalFields {

        @Test
        @DisplayName("an absent phone number is fine; a nonsensical one is not")
        void phoneIsOptionalButValidated() {
            assertFalse(Validator.collector().optionalPhone(null).hasErrors());
            assertFalse(Validator.collector().optionalPhone("   ").hasErrors());
            assertFalse(Validator.collector().optionalPhone("07700 900101").hasErrors());
            assertFalse(Validator.collector().optionalPhone("+44 29 2041 6070").hasErrors());

            assertTrue(Validator.collector().optionalPhone("telephone").hasErrors());
            assertTrue(Validator.collector().optionalPhone("123").hasErrors());
        }

        @Test
        @DisplayName("publication year must be plausible")
        void yearIsBounded() {
            assertFalse(Validator.collector().optionalYear(null).hasErrors());
            assertFalse(Validator.collector().optionalYear(2008).hasErrors());
            assertFalse(Validator.collector().optionalYear(1450).hasErrors());

            assertTrue(Validator.collector().optionalYear(1200).hasErrors());
            assertTrue(Validator.collector().optionalYear(3000).hasErrors());
        }

        @Test
        @DisplayName("a date cannot be in the future")
        void datesCannotBeInTheFuture() {
            assertFalse(Validator.collector()
                    .requireNotFuture(LocalDate.now(), "Join date").hasErrors());
            assertTrue(Validator.collector()
                    .requireNotFuture(LocalDate.now().plusDays(1), "Join date").hasErrors());
            assertTrue(Validator.collector()
                    .requireNotFuture(null, "Join date").hasErrors());
        }
    }

    @Nested
    @DisplayName("Parsing helpers")
    class Parsing {

        @Test
        @DisplayName("blank input becomes null, whitespace is trimmed")
        void trimHelpers() {
            assertNull(Validator.trimToNull("   "));
            assertNull(Validator.trimToNull(null));
            assertEquals("value", Validator.trimToNull("  value  "));
            assertEquals("", Validator.trimToEmpty(null));
        }

        @Test
        @DisplayName("a whole number parses; junk raises a readable error")
        void parsesNumbers() {
            assertEquals(42, Validator.parseRequiredInt(" 42 ", "Copies"));
            assertEquals(Integer.valueOf(2008), Validator.parseOptionalInt("2008", "Year"));
            assertNull(Validator.parseOptionalInt("  ", "Year"));

            ValidationException error = assertThrows(ValidationException.class,
                    () -> Validator.parseRequiredInt("three", "Total copies"));
            assertTrue(error.getMessage().contains("Total copies must be a whole number"));

            assertThrows(ValidationException.class,
                    () -> Validator.parseRequiredInt("", "Total copies"));
        }
    }
}
