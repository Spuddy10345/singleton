package com.librarysys.model.dao;

import com.librarysys.model.entity.Book;

import java.util.Collection;
import java.util.List;
import java.util.Optional;

/**
 * Persistence contract for the catalogue.
 *
 * <p>The services depend on this interface, never on the MySQL class that
 * implements it. That is the Dependency Inversion Principle in practice: the
 * high-level {@code BookService} and the low-level {@code MySqlBookDAO} both
 * depend on this abstraction. It also makes the service unit-testable without a
 * database - the tests supply an in-memory implementation of this same
 * interface - and it means moving to a different RDBMS would add a class rather
 * than edit the business logic (Open/Closed Principle).</p>
 */
public interface BookDAO {

    List<Book> findAll();

    Optional<Book> findById(int bookId);

    Optional<Book> findByIsbn(String isbn);

    /** Case-insensitive substring match across title, author, ISBN and category. */
    List<Book> search(String keyword);

    /** Bulk fetch used by the search module to resolve identifiers returned by the Trie. */
    List<Book> findByIds(Collection<Integer> bookIds);

    /**
     * Inserts a new title.
     *
     * @return the generated primary key
     */
    int insert(Book book);

    /**
     * Updates an existing title.
     *
     * @return {@code true} if a row was changed
     */
    boolean update(Book book);

    /**
     * Deletes a title and, by cascade, its loan history.
     *
     * @return {@code true} if a row was removed
     */
    boolean delete(int bookId);

    long count();

    /** Number of distinct titles with at least one copy on the shelf. */
    long countAvailableTitles();

    /** Distinct categories, sorted, for the category drop-down. */
    List<String> findCategories();
}
