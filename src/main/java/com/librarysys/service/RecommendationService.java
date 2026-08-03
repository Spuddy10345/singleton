package com.librarysys.service;

import com.librarysys.datastructure.BookGraph;
import com.librarysys.model.dao.BookDAO;
import com.librarysys.model.dao.LoanDAO;
import com.librarysys.model.entity.Book;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Objects;

/**
 * Recommendation module - the second of the two modules built on an advanced
 * data structure.
 *
 * <p>Projects the loan history into a {@link BookGraph} whose vertices are titles
 * and whose edges record how many members borrowed a given pair together, then
 * answers "readers who borrowed this also borrowed..." with a breadth-first
 * search of depth two from the selected title.</p>
 *
 * <p>The graph is derived data, rebuilt in the background at start-up and after
 * each issue or return, in exactly the way the search index is.</p>
 */
public class RecommendationService {

    /** A suggestion resolved to a full book record, ready for display. */
    public record Suggestion(Book book, double score, int hops, String reason) {
    }

    private final LoanDAO loanDAO;
    private final BookDAO bookDAO;

    private volatile BookGraph graph = new BookGraph();
    private volatile long lastRebuildDurationMs;

    public RecommendationService(LoanDAO loanDAO, BookDAO bookDAO) {
        this.loanDAO = Objects.requireNonNull(loanDAO, "loanDAO");
        this.bookDAO = Objects.requireNonNull(bookDAO, "bookDAO");
    }

    /**
     * Rebuilds the co-borrowing graph from the complete loan history.
     *
     * <p>The new graph is constructed first and only then swapped into the
     * {@code volatile} field, so a concurrent recommendation query reads either
     * the previous graph or the new one - never one under construction.</p>
     *
     * @return the number of titles in the rebuilt graph
     */
    public int rebuildGraph() {
        long start = System.nanoTime();
        Map<Integer, List<Integer>> history = loanDAO.findBorrowingHistory();
        BookGraph rebuilt = BookGraph.fromBorrowingHistory(history);
        this.graph = rebuilt;
        lastRebuildDurationMs = (System.nanoTime() - start) / 1_000_000;
        return rebuilt.getVertexCount();
    }

    /**
     * Suggests titles related to the one supplied.
     *
     * @param bookId the title being viewed
     * @param limit  maximum number of suggestions
     * @return suggestions strongest first; empty when the title has never been
     *         borrowed alongside anything else
     */
    public List<Suggestion> recommendFor(int bookId, int limit) {
        List<BookGraph.Recommendation> raw = graph.recommend(bookId, limit);
        if (raw.isEmpty()) {
            return List.of();
        }

        // One bulk query resolves every identifier, rather than one query each.
        List<Integer> ids = raw.stream().map(BookGraph.Recommendation::bookId).toList();
        Map<Integer, Book> byId = new java.util.HashMap<>();
        for (Book book : bookDAO.findByIds(ids)) {
            byId.put(book.getBookId(), book);
        }

        List<Suggestion> suggestions = new ArrayList<>(raw.size());
        for (BookGraph.Recommendation recommendation : raw) {
            Book book = byId.get(recommendation.bookId());
            if (book != null) {
                suggestions.add(new Suggestion(
                        book, recommendation.score(), recommendation.hops(), recommendation.getReason()));
            }
        }
        return suggestions;
    }

    /** The shortest chain of co-borrowings linking two titles, resolved to books. */
    public List<Book> explainConnection(int fromBookId, int toBookId) {
        List<Integer> path = graph.findPath(fromBookId, toBookId);
        if (path.isEmpty()) {
            return List.of();
        }
        Map<Integer, Book> byId = new java.util.HashMap<>();
        for (Book book : bookDAO.findByIds(path)) {
            byId.put(book.getBookId(), book);
        }
        List<Book> chain = new ArrayList<>(path.size());
        for (Integer id : path) {
            Book book = byId.get(id);
            if (book != null) {
                chain.add(book);
            }
        }
        return chain;
    }

    public int getVertexCount() {
        return graph.getVertexCount();
    }

    public int getEdgeCount() {
        return graph.getEdgeCount();
    }

    public int degreeOf(int bookId) {
        return graph.degreeOf(bookId);
    }

    public long getLastRebuildDurationMs() {
        return lastRebuildDurationMs;
    }

    /** Exposed for the unit tests, which assert on the graph directly. */
    BookGraph getGraph() {
        return graph;
    }
}
