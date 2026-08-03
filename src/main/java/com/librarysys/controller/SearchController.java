package com.librarysys.controller;

import com.librarysys.model.entity.Book;
import com.librarysys.service.RecommendationService;
import com.librarysys.service.SearchService;
import com.librarysys.util.TaskExecutor;

import java.util.List;
import java.util.Objects;
import java.util.function.Consumer;

/**
 * Controller for the Search screen, which is where the two advanced data
 * structures surface: the {@link SearchService} Trie answers prefix queries, and
 * the {@link RecommendationService} graph answers "readers also borrowed".
 *
 * <p>Prefix lookups are served entirely from memory, so
 * {@link #searchByPrefix} is fast enough to run on every keystroke.
 * Recommendations resolve their results against the database and so are
 * dispatched to a background thread like any other query.</p>
 */
public class SearchController {

    private final SearchService searchService;
    private final RecommendationService recommendationService;
    private final TaskExecutor executor = TaskExecutor.getInstance();

    public SearchController(SearchService searchService, RecommendationService recommendationService) {
        this.searchService = Objects.requireNonNull(searchService, "searchService");
        this.recommendationService = Objects.requireNonNull(recommendationService, "recommendationService");
    }

    /**
     * Prefix search, answered from the in-memory Trie.
     *
     * <p>Returns synchronously: the lookup is O(length of the prefix) and touches
     * no database, so dispatching it to another thread would cost more than the
     * search itself.</p>
     */
    public List<Book> searchByPrefix(String prefix) {
        return searchService.searchByPrefix(prefix);
    }

    /** Autocomplete suggestions for what the user has typed so far. */
    public List<String> suggest(String prefix, int limit) {
        return searchService.suggest(prefix, limit);
    }

    /** Rebuilds the prefix index in the background. */
    public void rebuildIndex(Consumer<Integer> onSuccess, Consumer<Throwable> onError) {
        executor.runAsync(searchService::rebuildIndex, onSuccess, onError);
    }

    /** "Readers who borrowed this also borrowed..." - a depth-two graph traversal. */
    public void recommendFor(int bookId, int limit,
                             Consumer<List<RecommendationService.Suggestion>> onSuccess,
                             Consumer<Throwable> onError) {
        executor.runAsync(() -> recommendationService.recommendFor(bookId, limit), onSuccess, onError);
    }

    /** Statistics describing both structures, shown at the foot of the Search screen. */
    public String describeStructures() {
        return "Trie: " + searchService.getIndexedWordCount() + " words / "
                + searchService.getIndexNodeCount() + " nodes over "
                + searchService.getIndexedTitleCount() + " titles"
                + "   |   Graph: " + recommendationService.getVertexCount() + " titles / "
                + recommendationService.getEdgeCount() + " co-borrowing links";
    }

    public boolean isIndexBuilt() {
        return searchService.isIndexBuilt();
    }
}
