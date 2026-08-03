package com.librarysys.datastructure;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Nested;
import org.junit.jupiter.api.Test;

import java.util.List;
import java.util.Set;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicInteger;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * Unit tests for the {@link Trie} used by the search module.
 *
 * <p>Structured as arrange-act-assert throughout. Each test name states the
 * input and the expected outcome, so a failure report reads as a specification
 * of the behaviour that broke.</p>
 */
@DisplayName("Trie (prefix index)")
class TrieTest {

    private Trie trie;

    @BeforeEach
    void setUp() {
        trie = new Trie();
    }

    @Nested
    @DisplayName("Indexing")
    class Indexing {

        @Test
        @DisplayName("a new Trie is empty")
        void emptyOnCreation() {
            assertTrue(trie.isEmpty());
            assertEquals(0, trie.getWordCount());
            assertEquals(1, trie.getNodeCount(), "only the root node exists");
        }

        @Test
        @DisplayName("inserting one word makes it findable and counts it once")
        void insertSingleWord() {
            trie.insert("algorithms", 7);

            assertTrue(trie.contains("algorithms"));
            assertEquals(1, trie.getWordCount());
            assertEquals(Set.of(7), trie.findIdsWithPrefix("algo"));
        }

        @Test
        @DisplayName("a phrase is indexed word by word, so any word finds the book")
        void insertPhraseIndexesEachWord() {
            trie.insertPhrase("Java Concurrency in Practice Brian Goetz", 5);

            // The point of word-by-word indexing: the user need not start at the title.
            assertEquals(Set.of(5), trie.findIdsWithPrefix("concurrency"));
            assertEquals(Set.of(5), trie.findIdsWithPrefix("practice"));
            assertEquals(Set.of(5), trie.findIdsWithPrefix("goetz"));
            assertEquals(6, trie.getWordCount(),
                    "java, concurrency, in, practice, brian, goetz");
        }

        @Test
        @DisplayName("the same word for two books returns both identifiers")
        void sharedPrefixReturnsAllIds() {
            trie.insertPhrase("Clean Code", 1);
            trie.insertPhrase("Clean Architecture", 2);

            assertEquals(Set.of(1, 2), trie.findIdsWithPrefix("clean"));
            assertEquals(Set.of(1), trie.findIdsWithPrefix("code"));
            assertEquals(Set.of(2), trie.findIdsWithPrefix("arch"));
        }

        @Test
        @DisplayName("re-inserting the same word does not double the word count")
        void duplicateInsertIsIdempotentForCount() {
            trie.insert("design", 1);
            trie.insert("design", 2);

            assertEquals(1, trie.getWordCount());
            assertEquals(Set.of(1, 2), trie.findIdsWithPrefix("design"));
        }

        @Test
        @DisplayName("blank and null input is ignored rather than throwing")
        void blankInputIgnored() {
            trie.insert(null, 1);
            trie.insert("", 1);
            trie.insert("   ", 1);
            trie.insertPhrase(null, 1);

            assertTrue(trie.isEmpty());
        }
    }

    @Nested
    @DisplayName("Searching")
    class Searching {

        @BeforeEach
        void seedCatalogue() {
            trie.insertPhrase("Clean Code Robert Martin", 1);
            trie.insertPhrase("Clean Architecture Robert Martin", 2);
            trie.insertPhrase("Design Patterns Erich Gamma", 3);
            trie.insertPhrase("Introduction to Algorithms Thomas Cormen", 4);
        }

        @Test
        @DisplayName("an unknown prefix returns an empty set, not null")
        void unknownPrefixReturnsEmpty() {
            assertTrue(trie.findIdsWithPrefix("zzzz").isEmpty());
            assertTrue(trie.findIdsWithPrefix("quantum").isEmpty());
        }

        @Test
        @DisplayName("search is case-insensitive")
        void caseInsensitive() {
            assertEquals(trie.findIdsWithPrefix("clean"), trie.findIdsWithPrefix("CLEAN"));
            assertEquals(Set.of(1, 2), trie.findIdsWithPrefix("ClEaN"));
        }

        @Test
        @DisplayName("punctuation is stripped, so O'Reilly matches oreilly")
        void punctuationIsNormalised() {
            trie.insert("O'Reilly", 9);

            assertTrue(trie.contains("oreilly"));
            assertEquals(Set.of(9), trie.findIdsWithPrefix("o're"));
        }

        @Test
        @DisplayName("a prefix that is a whole word still matches longer words")
        void wholeWordPrefixMatchesLongerWords() {
            // "algorithm" is a prefix of the indexed word "algorithms"
            assertEquals(Set.of(4), trie.findIdsWithPrefix("algorithm"));
        }

        @Test
        @DisplayName("contains() is exact - a prefix alone is not a match")
        void containsRequiresWholeWord() {
            assertTrue(trie.contains("clean"));
            assertFalse(trie.contains("clea"), "a partial word is not an indexed word");
        }

        @Test
        @DisplayName("an empty prefix matches nothing, so the screen stays blank")
        void emptyPrefixMatchesNothing() {
            assertTrue(trie.findIdsWithPrefix("").isEmpty());
            assertTrue(trie.findIdsWithPrefix(null).isEmpty());
        }
    }

    @Nested
    @DisplayName("Autocomplete")
    class Autocomplete {

        @BeforeEach
        void seedWords() {
            trie.insert("clean", 1);
            trie.insert("cleaner", 2);
            trie.insert("cleanest", 3);
            trie.insert("clear", 4);
        }

        @Test
        @DisplayName("suggestions all start with the prefix, shortest first")
        void suggestionsAreOrderedByLength() {
            List<String> suggestions = trie.suggest("clea", 10);

            assertEquals(List.of("clean", "clear", "cleaner", "cleanest"), suggestions);
        }

        @Test
        @DisplayName("the limit caps how many suggestions come back")
        void limitIsRespected() {
            assertEquals(2, trie.suggest("clea", 2).size());
            assertTrue(trie.suggest("clea", 0).isEmpty());
        }

        @Test
        @DisplayName("an unknown prefix suggests nothing")
        void unknownPrefixSuggestsNothing() {
            assertTrue(trie.suggest("xyz", 5).isEmpty());
        }
    }

    @Nested
    @DisplayName("Lifecycle and concurrency")
    class Lifecycle {

        @Test
        @DisplayName("clear() empties the index ready for a rebuild")
        void clearResetsEverything() {
            trie.insertPhrase("Clean Code", 1);
            trie.clear();

            assertTrue(trie.isEmpty());
            assertEquals(1, trie.getNodeCount());
            assertTrue(trie.findIdsWithPrefix("clean").isEmpty());
        }

        @Test
        @DisplayName("concurrent readers and a writer never corrupt the index")
        void concurrentAccessIsSafe() throws Exception {
            // Mirrors production: the search box reads on the event dispatch
            // thread while a background thread rebuilds after a catalogue edit.
            int writers = 4;
            int readers = 8;
            int perWriter = 250;

            ExecutorService pool = Executors.newFixedThreadPool(writers + readers);
            CountDownLatch start = new CountDownLatch(1);
            CountDownLatch finished = new CountDownLatch(writers + readers);
            AtomicInteger failures = new AtomicInteger();

            for (int w = 0; w < writers; w++) {
                final int writerId = w;
                pool.execute(() -> {
                    try {
                        start.await();
                        for (int i = 0; i < perWriter; i++) {
                            trie.insert("book" + writerId + "x" + i, writerId * 1000 + i);
                        }
                    } catch (Exception e) {
                        failures.incrementAndGet();
                    } finally {
                        finished.countDown();
                    }
                });
            }

            for (int r = 0; r < readers; r++) {
                pool.execute(() -> {
                    try {
                        start.await();
                        for (int i = 0; i < perWriter; i++) {
                            trie.findIdsWithPrefix("book");
                            trie.suggest("book", 3);
                            trie.getWordCount();
                        }
                    } catch (Exception e) {
                        failures.incrementAndGet();
                    } finally {
                        finished.countDown();
                    }
                });
            }

            start.countDown();
            assertTrue(finished.await(30, TimeUnit.SECONDS), "threads did not finish in time");
            pool.shutdownNow();

            assertEquals(0, failures.get(), "no thread should have failed");
            assertEquals(writers * perWriter, trie.getWordCount(),
                    "every inserted word should be present exactly once");
        }
    }
}
