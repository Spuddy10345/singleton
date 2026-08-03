package com.librarysys.service;

import com.librarysys.datastructure.Trie;
import com.librarysys.model.dao.BookDAO;
import com.librarysys.model.entity.Book;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Set;
import java.util.concurrent.atomic.AtomicLong;

/**
 * Search module - the first of the two modules built on an advanced data structure.
 *
 * <p>Holds an in-memory {@link Trie} over every title and author in the
 * catalogue. Because a Trie answers a prefix query in time proportional to the
 * length of the prefix rather than the size of the catalogue, the search box can
 * respond on every keystroke without a database round trip per character.</p>
 *
 * <p>The index is a cache, so it must be rebuilt whenever the catalogue changes.
 * {@link #rebuildIndex()} is called at start-up and after every add, update or
 * delete, always on a background thread. A snapshot of the books is kept
 * alongside the Trie so that results can be rendered without going back to the
 * database.</p>
 */
public class SearchService {

    private final BookDAO bookDAO;
    private final Trie index = new Trie();

    /** Identifier to book, refreshed with the index so lookups need no query. */
    private volatile Map<Integer, Book> snapshot = Map.of();
    private final AtomicLong lastRebuildMillis = new AtomicLong();
    private volatile long lastRebuildDurationMs;

    public SearchService(BookDAO bookDAO) {
        this.bookDAO = Objects.requireNonNull(bookDAO, "bookDAO");
    }

    /**
     * Rebuilds the prefix index from the catalogue.
     *
     * <p>Safe to call from a background thread while searches are running: the
     * Trie guards itself with a read/write lock, and the snapshot reference is
     * {@code volatile} so readers see either the old map or the new one, never a
     * partially populated one.</p>
     *
     * @return the number of titles indexed
     */
    public int rebuildIndex() {
        long start = System.nanoTime();
        List<Book> books = bookDAO.findAll();

        Map<Integer, Book> fresh = new LinkedHashMap<>(books.size());
        index.clear();
        for (Book book : books) {
            fresh.put(book.getBookId(), book);
            // Title and author are indexed word by word, so "practice" finds
            // "Java Concurrency in Practice".
            index.insertPhrase(book.getSearchableText(), book.getBookId());
        }
        snapshot = Map.copyOf(fresh);

        lastRebuildDurationMs = (System.nanoTime() - start) / 1_000_000;
        lastRebuildMillis.set(System.currentTimeMillis());
        return books.size();
    }

    /**
     * Finds every title with a word beginning with {@code prefix}.
     *
     * <p>Cost is O(p) in the Trie plus the cost of sorting the matches, where p
     * is the length of the prefix - the catalogue size does not enter into the
     * lookup at all.</p>
     *
     * @return matching books, alphabetically by title
     */
    public List<Book> searchByPrefix(String prefix) {
        if (prefix == null || prefix.isBlank()) {
            return List.of();
        }
        Set<Integer> ids = index.findIdsWithPrefix(prefix.trim());
        if (ids.isEmpty()) {
            return List.of();
        }
        Map<Integer, Book> current = snapshot;
        List<Book> matches = new ArrayList<>(ids.size());
        for (Integer id : ids) {
            Book book = current.get(id);
            if (book != null) {
                matches.add(book);
            }
        }
        matches.sort(Comparator.comparing(Book::getTitle, String.CASE_INSENSITIVE_ORDER));
        return matches;
    }

    /**
     * Autocomplete suggestions for the words already indexed.
     *
     * @param prefix what the user has typed so far
     * @param limit  maximum number of suggestions to offer
     */
    public List<String> suggest(String prefix, int limit) {
        return index.suggest(prefix, limit);
    }

    /** Looks a title up in the snapshot without touching the database. */
    public Book getIndexedBook(int bookId) {
        return snapshot.get(bookId);
    }

    /** Number of titles currently indexed. */
    public int getIndexedTitleCount() {
        return snapshot.size();
    }

    /** Distinct words in the prefix index. */
    public int getIndexedWordCount() {
        return index.getWordCount();
    }

    /** Nodes in the Trie - shown in the search screen to make the structure visible. */
    public int getIndexNodeCount() {
        return index.getNodeCount();
    }

    public long getLastRebuildDurationMs() {
        return lastRebuildDurationMs;
    }

    public boolean isIndexBuilt() {
        return lastRebuildMillis.get() > 0;
    }

    /** Exposed for the unit tests, which assert on the structure directly. */
    Trie getIndex() {
        return index;
    }
}
