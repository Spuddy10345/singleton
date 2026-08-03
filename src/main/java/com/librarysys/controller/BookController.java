package com.librarysys.controller;

import com.librarysys.model.entity.Book;
import com.librarysys.service.BookService;
import com.librarysys.service.SearchService;
import com.librarysys.util.TaskExecutor;

import java.util.List;
import java.util.Objects;
import java.util.function.Consumer;

/**
 * Controller for the Books screen - the <b>C</b> of Model-View-Controller.
 *
 * <p>The view knows nothing about persistence: {@code BookPanel} holds no DAO,
 * writes no SQL and does not know that MySQL exists. It collects what the user
 * typed, calls a method here, and renders whatever comes back. This class
 * translates that request into a call on {@link BookService} (the Model's
 * business rules), and returns the result to the callback the view supplied.</p>
 *
 * <p>Every method runs its work on a background thread through
 * {@link TaskExecutor} and delivers the outcome on the event dispatch thread, so
 * a slow query can never freeze the interface. The controller itself creates no
 * Swing components - that separation is what keeps the business logic testable
 * and the view replaceable.</p>
 *
 * <p>After any change to the catalogue the prefix search index is rebuilt in the
 * same background task, so the Search screen can never show a title that was just
 * deleted.</p>
 */
public class BookController {

    private final BookService bookService;
    private final SearchService searchService;
    private final TaskExecutor executor = TaskExecutor.getInstance();

    public BookController(BookService bookService, SearchService searchService) {
        this.bookService = Objects.requireNonNull(bookService, "bookService");
        this.searchService = Objects.requireNonNull(searchService, "searchService");
    }

    /** Loads the whole catalogue. */
    public void loadAll(Consumer<List<Book>> onSuccess, Consumer<Throwable> onError) {
        executor.runAsync(bookService::findAll, onSuccess, onError);
    }

    /** Substring search across title, author, ISBN and category (the Search Record button). */
    public void search(String keyword, Consumer<List<Book>> onSuccess, Consumer<Throwable> onError) {
        executor.runAsync(() -> bookService.search(keyword), onSuccess, onError);
    }

    /** Adds a title (the Add Record button), then refreshes the search index. */
    public void addBook(Book book, Consumer<Book> onSuccess, Consumer<Throwable> onError) {
        executor.runAsync(() -> {
            Book saved = bookService.addBook(book);
            searchService.rebuildIndex();
            return saved;
        }, onSuccess, onError);
    }

    /** Updates a title (the Update Record button), then refreshes the search index. */
    public void updateBook(Book book, Consumer<Book> onSuccess, Consumer<Throwable> onError) {
        executor.runAsync(() -> {
            Book saved = bookService.updateBook(book);
            searchService.rebuildIndex();
            return saved;
        }, onSuccess, onError);
    }

    /** Deletes a title (the Delete Record button), then refreshes the search index. */
    public void deleteBook(int bookId, Runnable onSuccess, Consumer<Throwable> onError) {
        executor.runAsync(() -> {
            bookService.deleteBook(bookId);
            searchService.rebuildIndex();
            return null;
        }, ignored -> onSuccess.run(), onError);
    }

    /** Loads the distinct categories used by the catalogue, for the drop-down. */
    public void loadCategories(Consumer<List<String>> onSuccess, Consumer<Throwable> onError) {
        executor.runAsync(bookService::findCategories, onSuccess, onError);
    }
}
