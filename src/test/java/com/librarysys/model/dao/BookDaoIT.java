package com.librarysys.model.dao;

import com.librarysys.model.entity.Book;
import com.librarysys.testsupport.TestDatabase;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import java.util.List;
import java.util.Optional;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.junit.jupiter.api.Assumptions.assumeTrue;

/**
 * Integration test: the catalogue DAO against a real MySQL server.
 *
 * <p>Where {@code BookServiceTest} checks the business rules with the database
 * replaced by a fake, this test checks the half the fake cannot: that the SQL is
 * valid, that the mapping between columns and fields is right in both directions,
 * that generated keys come back, and that the parameterised statements behave as
 * claimed when confronted with hostile input.</p>
 *
 * <p>Runs against {@code library_test_db} via {@code mvn verify}. If no server is
 * reachable the tests are skipped rather than reported as failures, so the unit
 * suite still runs on a machine without MySQL installed.</p>
 */
@DisplayName("IT: MySqlBookDAO against a real database")
class BookDaoIT {

    private static BookDAO bookDAO;

    @BeforeAll
    static void checkDatabase() {
        assumeTrue(TestDatabase.isAvailable(),
                "MySQL is not running - skipping the integration tests");
        TestDatabase.assertUsingTestSchema();
        bookDAO = DAOFactory.getDefaultFactory().getBookDAO();
    }

    @BeforeEach
    void resetDatabase() {
        TestDatabase.reset();
    }

    private static Book sampleBook() {
        return new Book("978-0132350884", "Clean Code", "Robert C. Martin",
                "Software Engineering", 2008, 3, 3);
    }

    @Test
    @DisplayName("insert returns the generated key and the row can be read back intact")
    void insertAndReadBack() {
        int generatedId = bookDAO.insert(sampleBook());

        assertTrue(generatedId > 0, "MySQL should return an AUTO_INCREMENT key");

        Book loaded = bookDAO.findById(generatedId).orElseThrow();
        assertEquals("978-0132350884", loaded.getIsbn());
        assertEquals("Clean Code", loaded.getTitle());
        assertEquals("Robert C. Martin", loaded.getAuthor());
        assertEquals("Software Engineering", loaded.getCategory());
        assertEquals(2008, loaded.getPublishedYear());
        assertEquals(3, loaded.getTotalCopies());
        assertEquals(3, loaded.getAvailableCopies());
        assertNotNull(loaded.getCreatedAt(), "created_at is defaulted by the database");
    }

    @Test
    @DisplayName("a null publication year survives the round trip as null")
    void handlesNullableColumn() {
        Book book = sampleBook();
        book.setPublishedYear(null);

        int id = bookDAO.insert(book);

        assertEquals(null, bookDAO.findById(id).orElseThrow().getPublishedYear());
    }

    @Test
    @DisplayName("update writes every changed column")
    void updateChangesTheRow() {
        int id = bookDAO.insert(sampleBook());

        Book book = bookDAO.findById(id).orElseThrow();
        book.setTitle("Clean Code, Second Edition");
        book.setAuthor("Robert Cecil Martin");
        book.setCategory("Craftsmanship");
        book.setPublishedYear(2009);
        book.setTotalCopies(6);
        book.setAvailableCopies(6);

        assertTrue(bookDAO.update(book));

        Book reloaded = bookDAO.findById(id).orElseThrow();
        assertEquals("Clean Code, Second Edition", reloaded.getTitle());
        assertEquals("Robert Cecil Martin", reloaded.getAuthor());
        assertEquals("Craftsmanship", reloaded.getCategory());
        assertEquals(2009, reloaded.getPublishedYear());
        assertEquals(6, reloaded.getTotalCopies());
    }

    @Test
    @DisplayName("updating a row that does not exist reports no change")
    void updateOfMissingRowReturnsFalse() {
        Book ghost = sampleBook();
        ghost.setBookId(999_999);

        assertFalse(bookDAO.update(ghost));
    }

    @Test
    @DisplayName("delete removes the row; a second delete reports no change")
    void deleteRemovesTheRow() {
        int id = bookDAO.insert(sampleBook());
        assertEquals(1, TestDatabase.countRows("books"));

        assertTrue(bookDAO.delete(id));
        assertEquals(0, TestDatabase.countRows("books"));
        assertTrue(bookDAO.findById(id).isEmpty());

        assertFalse(bookDAO.delete(id), "the row has already gone");
    }

    @Test
    @DisplayName("findByIsbn locates a row by its unique key")
    void findByIsbn() {
        bookDAO.insert(sampleBook());

        Optional<Book> found = bookDAO.findByIsbn("978-0132350884");

        assertTrue(found.isPresent());
        assertEquals("Clean Code", found.get().getTitle());
        assertTrue(bookDAO.findByIsbn("000-0000000000").isEmpty());
    }

    @Test
    @DisplayName("search matches across title, author, ISBN and category")
    void searchMatchesEveryIndexedField() {
        bookDAO.insert(sampleBook());
        bookDAO.insert(new Book("978-0134685991", "Effective Java", "Joshua Bloch",
                "Programming", 2018, 2, 2));

        assertEquals(1, bookDAO.search("Clean").size(), "by title");
        assertEquals(1, bookDAO.search("Bloch").size(), "by author");
        assertEquals(1, bookDAO.search("978-0134685991").size(), "by ISBN");
        assertEquals(1, bookDAO.search("Programming").size(), "by category");
        assertEquals(2, bookDAO.search("").size(), "an empty term matches everything");
    }

    @Test
    @DisplayName("SQL injection in a search term is treated as literal text")
    void searchIsInjectionProof() {
        bookDAO.insert(sampleBook());
        bookDAO.insert(new Book("978-0134685991", "Effective Java", "Joshua Bloch",
                "Programming", 2018, 2, 2));
        long before = TestDatabase.countRows("books");

        // Each of these would be catastrophic if the term were concatenated into
        // the SQL text. Because it is bound as a parameter, MySQL treats it as a
        // string to compare against - so the queries simply find nothing.
        List<String> attacks = List.of(
                "'; DROP TABLE books; --",
                "' OR '1'='1",
                "' OR 1=1 --",
                "1'; DELETE FROM books WHERE '1'='1",
                "\\'; DROP TABLE books; --");

        for (String attack : attacks) {
            List<Book> results = bookDAO.search(attack);
            assertTrue(results.isEmpty(), "no title contains the literal text: " + attack);
        }

        assertEquals(before, TestDatabase.countRows("books"),
                "the table is intact - nothing was dropped or deleted");
        assertEquals(2, bookDAO.findAll().size());
    }

    @Test
    @DisplayName("an injection attempt stored as data comes back as the same text")
    void hostileTextIsStoredAndReturnedVerbatim() {
        String hostileTitle = "Bobby Tables'); DROP TABLE books; --";
        Book book = sampleBook();
        book.setTitle(hostileTitle);

        int id = bookDAO.insert(book);

        assertEquals(hostileTitle, bookDAO.findById(id).orElseThrow().getTitle(),
                "stored verbatim, executed never");
        assertEquals(1, TestDatabase.countRows("books"));
    }

    @Test
    @DisplayName("findByIds resolves a batch in one query, and copes with an empty batch")
    void findByIdsResolvesBatches() {
        int first = bookDAO.insert(sampleBook());
        int second = bookDAO.insert(new Book("978-0134685991", "Effective Java", "Joshua Bloch",
                "Programming", 2018, 2, 2));

        assertEquals(2, bookDAO.findByIds(List.of(first, second)).size());
        assertEquals(1, bookDAO.findByIds(List.of(first, 999_999)).size());
        assertTrue(bookDAO.findByIds(List.of()).isEmpty());
    }

    @Test
    @DisplayName("counts and category listing reflect the stored rows")
    void aggregatesAreCorrect() {
        bookDAO.insert(sampleBook());
        Book unavailable = new Book("978-0134685991", "Effective Java", "Joshua Bloch",
                "Programming", 2018, 1, 0);
        bookDAO.insert(unavailable);

        assertEquals(2, bookDAO.count());
        assertEquals(1, bookDAO.countAvailableTitles(), "one title has no copies free");
        assertEquals(List.of("Programming", "Software Engineering"), bookDAO.findCategories());
    }

    @Test
    @DisplayName("findAll returns the catalogue ordered by title")
    void findAllIsOrdered() {
        bookDAO.insert(sampleBook());                       // Clean Code
        bookDAO.insert(new Book("978-0134685991", "Effective Java", "Joshua Bloch",
                "Programming", 2018, 2, 2));
        bookDAO.insert(new Book("978-0201485677", "Algorithms", "Robert Sedgewick",
                "Algorithms", 2011, 2, 2));

        List<String> titles = bookDAO.findAll().stream().map(Book::getTitle).toList();

        assertEquals(List.of("Algorithms", "Clean Code", "Effective Java"), titles);
    }

    @Test
    @DisplayName("a duplicate ISBN is rejected by the database's unique key")
    void uniqueConstraintIsEnforcedByTheDatabase() {
        bookDAO.insert(sampleBook());

        // Defence in depth: the service checks this first, but the constraint is
        // what guarantees it even if a rule were bypassed.
        com.librarysys.exception.DataAccessException error =
                org.junit.jupiter.api.Assertions.assertThrows(
                        com.librarysys.exception.DataAccessException.class,
                        () -> bookDAO.insert(sampleBook()));

        assertTrue(error.getMessage().contains("uniqueness"));
        assertEquals(1, TestDatabase.countRows("books"));
    }
}
