package com.librarysys.service;

import com.librarysys.model.entity.Book;
import com.librarysys.testsupport.InMemoryBookDAO;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * Unit tests for the search module: the service that maintains the Trie index and
 * answers prefix queries from it.
 */
@DisplayName("SearchService (search module)")
class SearchServiceTest {

    private InMemoryBookDAO bookDAO;
    private SearchService service;

    @BeforeEach
    void setUp() {
        bookDAO = new InMemoryBookDAO();
        service = new SearchService(bookDAO);

        bookDAO.seed(new Book("978-0132350884", "Clean Code", "Robert C. Martin",
                "Software Engineering", 2008, 3, 3));
        bookDAO.seed(new Book("978-0134494166", "Clean Architecture", "Robert C. Martin",
                "Software Engineering", 2017, 2, 2));
        bookDAO.seed(new Book("978-1617294945", "Java Concurrency in Practice", "Brian Goetz",
                "Programming", 2006, 1, 1));
    }

    @Test
    @DisplayName("before the first build the index is empty and reports so")
    void indexStartsEmpty() {
        assertFalse(service.isIndexBuilt());
        assertEquals(0, service.getIndexedTitleCount());
        assertTrue(service.searchByPrefix("clean").isEmpty());
    }

    @Test
    @DisplayName("rebuilding indexes every title and both of its searchable fields")
    void rebuildIndexesEverything() {
        int indexed = service.rebuildIndex();

        assertEquals(3, indexed);
        assertEquals(3, service.getIndexedTitleCount());
        assertTrue(service.isIndexBuilt());
        assertTrue(service.getIndexedWordCount() > 0);
        assertTrue(service.getIndexNodeCount() > service.getIndexedWordCount(),
                "a Trie has at least one node per character, so more nodes than words");
    }

    @Test
    @DisplayName("a shared prefix returns every matching title, sorted")
    void prefixReturnsAllMatchesSorted() {
        service.rebuildIndex();

        List<Book> matches = service.searchByPrefix("clean");

        assertEquals(2, matches.size());
        assertEquals("Clean Architecture", matches.get(0).getTitle(), "results are alphabetical");
        assertEquals("Clean Code", matches.get(1).getTitle());
    }

    @Test
    @DisplayName("an author's surname finds their books")
    void searchesAuthorsToo() {
        service.rebuildIndex();

        List<Book> matches = service.searchByPrefix("goetz");

        assertEquals(1, matches.size());
        assertEquals("Java Concurrency in Practice", matches.get(0).getTitle());
    }

    @Test
    @DisplayName("a word from the middle of a title still matches")
    void matchesAnyWordOfTheTitle() {
        service.rebuildIndex();

        assertEquals(1, service.searchByPrefix("concurrency").size());
        assertEquals(1, service.searchByPrefix("practice").size());
    }

    @Test
    @DisplayName("an unknown prefix returns nothing")
    void unknownPrefixReturnsNothing() {
        service.rebuildIndex();

        assertTrue(service.searchByPrefix("zzz").isEmpty());
    }

    @Test
    @DisplayName("a blank query returns nothing rather than the whole catalogue")
    void blankQueryReturnsNothing() {
        service.rebuildIndex();

        assertTrue(service.searchByPrefix("").isEmpty());
        assertTrue(service.searchByPrefix("   ").isEmpty());
        assertTrue(service.searchByPrefix(null).isEmpty());
    }

    @Test
    @DisplayName("autocomplete offers the indexed words behind a prefix")
    void suggestsCompletions() {
        service.rebuildIndex();

        List<String> suggestions = service.suggest("c", 10);

        assertTrue(suggestions.contains("clean"));
        assertTrue(suggestions.contains("code"));
        assertTrue(suggestions.size() <= 10);
    }

    @Test
    @DisplayName("a deleted title disappears from the index once it is rebuilt")
    void rebuildReflectsDeletions() {
        service.rebuildIndex();
        assertEquals(2, service.searchByPrefix("clean").size());

        // Simulate the catalogue screen deleting a record, then reindexing.
        Book toRemove = bookDAO.findByIsbn("978-0132350884").orElseThrow();
        bookDAO.delete(toRemove.getBookId());
        service.rebuildIndex();

        List<Book> matches = service.searchByPrefix("clean");
        assertEquals(1, matches.size());
        assertEquals("Clean Architecture", matches.get(0).getTitle());
    }

    @Test
    @DisplayName("a newly added title becomes searchable after a rebuild")
    void rebuildReflectsAdditions() {
        service.rebuildIndex();
        assertTrue(service.searchByPrefix("refactoring").isEmpty());

        bookDAO.seed(new Book("978-0201485677", "Refactoring", "Martin Fowler",
                "Software Engineering", 1999, 2, 2));
        service.rebuildIndex();

        assertEquals(1, service.searchByPrefix("refactoring").size());
    }

    @Test
    @DisplayName("the indexed snapshot answers lookups without touching the DAO")
    void snapshotServesLookups() {
        service.rebuildIndex();
        Book indexed = service.getIndexedBook(1);

        assertEquals("Clean Code", indexed.getTitle());
    }
}
