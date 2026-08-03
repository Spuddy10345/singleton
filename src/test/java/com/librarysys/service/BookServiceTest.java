package com.librarysys.service;

import com.librarysys.exception.BusinessRuleException;
import com.librarysys.exception.EntityNotFoundException;
import com.librarysys.exception.ValidationException;
import com.librarysys.model.entity.Book;
import com.librarysys.model.entity.Loan;
import com.librarysys.testsupport.InMemoryBookDAO;
import com.librarysys.testsupport.InMemoryLoanDAO;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Nested;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.junit.jupiter.params.provider.ValueSource;

import java.time.LocalDate;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * Unit tests for the catalogue module - the CRUD operations behind the Add,
 * Update, Delete and Search buttons.
 *
 * <p><b>Test strategy.</b> These are true unit tests: the service under test is
 * constructed with in-memory implementations of {@code BookDAO} and
 * {@code LoanDAO}, so no MySQL server is involved. Each test follows
 * arrange-act-assert and states its input and expected outcome in the display
 * name, so the report of a run reads as a specification. The rules that need a
 * real database to be meaningful - transactions, row locks, constraint
 * enforcement - are covered separately by the integration tests.</p>
 *
 * <p>The Delete Record path is examined in the most depth, as the brief
 * requires: the happy path, the business rule that protects books on loan, the
 * missing-record case, and the effect on the stored data are all asserted.</p>
 */
@DisplayName("BookService (catalogue module)")
class BookServiceTest {

    private InMemoryBookDAO bookDAO;
    private InMemoryLoanDAO loanDAO;
    private BookService service;

    @BeforeEach
    void setUp() {
        bookDAO = new InMemoryBookDAO();
        loanDAO = new InMemoryLoanDAO(bookDAO);
        service = new BookService(bookDAO, loanDAO);
    }

    /** A valid book, used as the starting point for most tests. */
    private static Book validBook() {
        return new Book("978-0132350884", "Clean Code", "Robert C. Martin",
                "Software Engineering", 2008, 3, 3);
    }

    // ==================================================================
    //  ADD RECORD
    // ==================================================================

    @Nested
    @DisplayName("Add Record")
    class AddRecord {

        @Test
        @DisplayName("valid book -> saved, given an identifier, all copies on the shelf")
        void addsValidBook() {
            Book saved = service.addBook(validBook());

            assertTrue(saved.getBookId() > 0, "the database assigns the identifier");
            assertEquals(1, service.countTitles());
            assertEquals(3, saved.getAvailableCopies(),
                    "a brand new title has every copy available");
        }

        @Test
        @DisplayName("duplicate ISBN -> rejected with an explanation")
        void rejectsDuplicateIsbn() {
            service.addBook(validBook());

            Book duplicate = validBook();
            duplicate.setTitle("Clean Code (reprint)");

            BusinessRuleException error =
                    assertThrows(BusinessRuleException.class, () -> service.addBook(duplicate));

            assertTrue(error.getMessage().contains("already in the catalogue"));
            assertEquals(1, service.countTitles(), "nothing should have been written");
        }

        @ParameterizedTest(name = "[{index}] {0} is rejected")
        @DisplayName("missing required field -> ValidationException")
        @ValueSource(strings = {"title", "author", "category", "isbn"})
        void rejectsMissingRequiredFields(String missingField) {
            Book book = validBook();
            switch (missingField) {
                case "title" -> book.setTitle("  ");
                case "author" -> book.setAuthor("");
                case "category" -> book.setCategory(null);
                case "isbn" -> book.setIsbn("");
                default -> throw new IllegalArgumentException(missingField);
            }

            assertThrows(ValidationException.class, () -> service.addBook(book));
            assertEquals(0, service.countTitles());
        }

        @ParameterizedTest(name = "[{index}] ISBN \"{0}\" is rejected")
        @DisplayName("malformed ISBN -> ValidationException")
        @ValueSource(strings = {"12345", "not-an-isbn", "978-013235088X4", "abcdefghij"})
        void rejectsMalformedIsbn(String isbn) {
            Book book = validBook();
            book.setIsbn(isbn);

            assertThrows(ValidationException.class, () -> service.addBook(book));
        }

        @ParameterizedTest(name = "[{index}] copies={0} -> {1}")
        @DisplayName("copy count is bounded")
        @CsvSource({"0, rejected", "-5, rejected", "1, accepted", "1000, accepted", "1001, rejected"})
        void copyCountIsValidated(int copies, String expectation) {
            Book book = validBook();
            book.setTotalCopies(copies);

            if ("rejected".equals(expectation)) {
                assertThrows(ValidationException.class, () -> service.addBook(book));
            } else {
                assertEquals(copies, service.addBook(book).getTotalCopies());
            }
        }

        @Test
        @DisplayName("surrounding whitespace is trimmed before saving")
        void trimsWhitespace() {
            Book book = validBook();
            book.setTitle("   Clean Code   ");
            book.setAuthor("  Robert C. Martin ");

            Book saved = service.addBook(book);

            assertEquals("Clean Code", saved.getTitle());
            assertEquals("Robert C. Martin", saved.getAuthor());
        }

        @Test
        @DisplayName("null book -> ValidationException rather than NullPointerException")
        void rejectsNull() {
            assertThrows(ValidationException.class, () -> service.addBook(null));
        }
    }

    // ==================================================================
    //  UPDATE RECORD
    // ==================================================================

    @Nested
    @DisplayName("Update Record")
    class UpdateRecord {

        @Test
        @DisplayName("changed details -> saved")
        void updatesExistingBook() {
            Book saved = service.addBook(validBook());
            saved.setTitle("Clean Code, Second Edition");
            saved.setTotalCopies(5);

            Book updated = service.updateBook(saved);

            assertEquals("Clean Code, Second Edition", service.findById(saved.getBookId()).getTitle());
            assertEquals(5, updated.getTotalCopies());
        }

        @Test
        @DisplayName("availability is recalculated, never taken from the form")
        void availabilityIsDerivedNotTrusted() {
            Book saved = service.addBook(validBook());          // 3 total, 3 available
            loanDAO.issue(saved.getBookId(), 1, LocalDate.now(), LocalDate.now().plusDays(14));

            // The form claims all 3 copies are on the shelf; one is actually out.
            saved.setAvailableCopies(3);
            saved.setTotalCopies(3);
            Book updated = service.updateBook(saved);

            assertEquals(2, updated.getAvailableCopies(),
                    "3 owned minus 1 on loan - the form's claim is ignored");
        }

        @Test
        @DisplayName("reducing copies below the number on loan -> rejected")
        void cannotReduceCopiesBelowLoanedOut() {
            Book saved = service.addBook(validBook());          // 3 copies
            loanDAO.issue(saved.getBookId(), 1, LocalDate.now(), LocalDate.now().plusDays(14));
            loanDAO.issue(saved.getBookId(), 2, LocalDate.now(), LocalDate.now().plusDays(14));

            saved.setTotalCopies(1);                            // but 2 are out

            BusinessRuleException error =
                    assertThrows(BusinessRuleException.class, () -> service.updateBook(saved));

            assertTrue(error.getMessage().contains("2 copies are currently on loan"));
        }

        @Test
        @DisplayName("taking an ISBN that belongs to another record -> rejected")
        void cannotStealAnotherBooksIsbn() {
            service.addBook(validBook());
            Book second = service.addBook(new Book("978-0134685991", "Effective Java",
                    "Joshua Bloch", "Programming", 2018, 2, 2));

            second.setIsbn("978-0132350884");                   // the first book's ISBN

            assertThrows(BusinessRuleException.class, () -> service.updateBook(second));
        }

        @Test
        @DisplayName("keeping its own ISBN is allowed")
        void keepingOwnIsbnIsFine() {
            Book saved = service.addBook(validBook());
            saved.setAuthor("Robert Cecil Martin");

            assertEquals("Robert Cecil Martin", service.updateBook(saved).getAuthor());
        }

        @Test
        @DisplayName("record deleted by someone else -> EntityNotFoundException")
        void rejectsUpdateOfMissingRecord() {
            Book ghost = validBook();
            ghost.setBookId(999);

            assertThrows(EntityNotFoundException.class, () -> service.updateBook(ghost));
        }
    }

    // ==================================================================
    //  DELETE RECORD  (examined in depth, as the brief requires)
    // ==================================================================

    @Nested
    @DisplayName("Delete Record")
    class DeleteRecord {

        @Test
        @DisplayName("existing book with no copies out -> removed from the catalogue")
        void deletesBookWithNoActiveLoans() {
            // Arrange: one title, nothing on loan.
            Book saved = service.addBook(validBook());
            assertEquals(1, service.countTitles());

            // Act
            service.deleteBook(saved.getBookId());

            // Assert: gone from the catalogue, and no longer retrievable.
            assertEquals(0, service.countTitles());
            assertThrows(EntityNotFoundException.class, () -> service.findById(saved.getBookId()));
        }

        @Test
        @DisplayName("book with a copy on loan -> refused, and the record survives")
        void refusesToDeleteBookOnLoan() {
            // Arrange: a title with one copy issued.
            Book saved = service.addBook(validBook());
            loanDAO.issue(saved.getBookId(), 1, LocalDate.now(), LocalDate.now().plusDays(14));

            // Act + Assert
            BusinessRuleException error = assertThrows(BusinessRuleException.class,
                    () -> service.deleteBook(saved.getBookId()));

            assertTrue(error.getMessage().contains("cannot be deleted while copies are on loan"));
            assertTrue(error.getMessage().contains("Clean Code"),
                    "the message names the title so the librarian knows which record");
            assertEquals(1, service.countTitles(), "the record must survive a refused delete");
        }

        @Test
        @DisplayName("book whose copies have all been returned -> deletable again")
        void deletableOnceEverythingIsReturned() {
            Book saved = service.addBook(validBook());
            int loanId = loanDAO.issue(saved.getBookId(), 1,
                    LocalDate.now(), LocalDate.now().plusDays(14));

            assertThrows(BusinessRuleException.class, () -> service.deleteBook(saved.getBookId()));

            loanDAO.markReturned(loanId, LocalDate.now());
            service.deleteBook(saved.getBookId());

            assertEquals(0, service.countTitles());
        }

        @Test
        @DisplayName("unknown identifier -> EntityNotFoundException naming the record")
        void rejectsDeleteOfMissingRecord() {
            EntityNotFoundException error =
                    assertThrows(EntityNotFoundException.class, () -> service.deleteBook(4242));

            assertTrue(error.getMessage().contains("4242"));
        }

        @Test
        @DisplayName("deleting one title leaves the others untouched")
        void deleteIsTargeted() {
            Book first = service.addBook(validBook());
            service.addBook(new Book("978-0134685991", "Effective Java", "Joshua Bloch",
                    "Programming", 2018, 2, 2));

            service.deleteBook(first.getBookId());

            assertEquals(1, service.countTitles());
            assertEquals("Effective Java", service.findAll().get(0).getTitle());
        }

        @Test
        @DisplayName("deleting the same record twice -> the second attempt is rejected")
        void secondDeleteIsRejected() {
            Book saved = service.addBook(validBook());
            service.deleteBook(saved.getBookId());

            assertThrows(EntityNotFoundException.class, () -> service.deleteBook(saved.getBookId()));
        }
    }

    // ==================================================================
    //  SEARCH RECORD
    // ==================================================================

    @Nested
    @DisplayName("Search Record")
    class SearchRecord {

        @BeforeEach
        void seedCatalogue() {
            service.addBook(validBook());
            service.addBook(new Book("978-0134685991", "Effective Java", "Joshua Bloch",
                    "Programming", 2018, 2, 2));
            service.addBook(new Book("978-1617294945", "Java Concurrency in Practice",
                    "Brian Goetz", "Programming", 2006, 1, 1));
        }

        @Test
        @DisplayName("a word in the title -> matching books")
        void findsByTitle() {
            assertEquals(2, service.search("Java").size());
        }

        @Test
        @DisplayName("an author's name -> that author's books")
        void findsByAuthor() {
            assertEquals(1, service.search("Goetz").size());
        }

        @Test
        @DisplayName("search is case-insensitive")
        void caseInsensitive() {
            assertEquals(service.search("java").size(), service.search("JAVA").size());
        }

        @Test
        @DisplayName("no match -> an empty list, not an error")
        void noMatchReturnsEmptyList() {
            assertTrue(service.search("quantum chromodynamics").isEmpty());
        }

        @Test
        @DisplayName("a blank search shows the whole catalogue")
        void blankSearchReturnsEverything() {
            assertEquals(3, service.search("").size());
            assertEquals(3, service.search("   ").size());
            assertEquals(3, service.search(null).size());
        }

        @Test
        @DisplayName("an SQL injection attempt is treated as ordinary text")
        void injectionAttemptIsJustText() {
            // The in-memory DAO cannot be injected into, but this asserts the
            // contract the MySQL DAO must also honour: the string is a search
            // term, never a fragment of a query. BookDaoIT proves it against the
            // real database.
            assertTrue(service.search("'; DROP TABLE books; --").isEmpty());
            assertEquals(3, service.countTitles(), "the catalogue is untouched");
        }
    }

    // ==================================================================
    //  READ
    // ==================================================================

    @Nested
    @DisplayName("Reading the catalogue")
    class Reading {

        @Test
        @DisplayName("findById on a missing record -> EntityNotFoundException")
        void findByIdRejectsMissingRecord() {
            assertThrows(EntityNotFoundException.class, () -> service.findById(1));
        }

        @Test
        @DisplayName("counts distinguish titles from titles with copies free")
        void countsAreDistinct() {
            Book saved = service.addBook(new Book("978-0134685991", "Effective Java",
                    "Joshua Bloch", "Programming", 2018, 1, 1));
            loanDAO.issue(saved.getBookId(), 1, LocalDate.now(), LocalDate.now().plusDays(14));

            assertEquals(1, service.countTitles());
            assertEquals(0, service.countAvailableTitles(), "its only copy is out");
        }

        @Test
        @DisplayName("categories come back distinct and sorted")
        void categoriesAreDistinctAndSorted() {
            service.addBook(validBook());
            service.addBook(new Book("978-0134685991", "Effective Java", "Joshua Bloch",
                    "Programming", 2018, 1, 1));
            service.addBook(new Book("978-1617294945", "Java Concurrency in Practice",
                    "Brian Goetz", "Programming", 2006, 1, 1));

            assertEquals(java.util.List.of("Programming", "Software Engineering"),
                    service.findCategories());
        }
    }

    // ==================================================================
    //  Cross-cutting: the loan fixture used above behaves as expected
    // ==================================================================

    @Test
    @DisplayName("issuing a copy reduces availability, returning it restores availability")
    void loanFixtureAffectsAvailability() {
        Book saved = service.addBook(validBook());

        int loanId = loanDAO.issue(saved.getBookId(), 1, LocalDate.now(), LocalDate.now().plusDays(14));
        assertEquals(2, service.findById(saved.getBookId()).getAvailableCopies());

        assertTrue(loanDAO.markReturned(loanId, LocalDate.now()));
        assertEquals(3, service.findById(saved.getBookId()).getAvailableCopies());

        Loan loan = loanDAO.findById(loanId).orElseThrow();
        assertTrue(loan.isReturned());
        assertFalse(loan.isOverdue());
    }
}
