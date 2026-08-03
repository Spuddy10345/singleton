package com.librarysys.testsupport;

import com.librarysys.model.dao.BookDAO;
import com.librarysys.model.entity.Book;

import java.util.ArrayList;
import java.util.Collection;
import java.util.Comparator;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.concurrent.atomic.AtomicInteger;

/**
 * A working {@link BookDAO} backed by a map instead of MySQL.
 *
 * <p>This class is the practical pay-off of programming to interfaces. Because
 * {@code BookService} was given a {@code BookDAO} rather than a
 * {@code MySqlBookDAO}, every business rule in the service can be unit tested at
 * memory speed, with no database running, no fixture data to reset and no risk of
 * one test seeing another's rows. Swapping this in is a one-line change in the
 * test's setup method.</p>
 */
public class InMemoryBookDAO implements BookDAO {

    private final Map<Integer, Book> books = new LinkedHashMap<>();
    private final AtomicInteger sequence = new AtomicInteger();

    /** Convenience for arranging a test: stores the book and assigns an identifier. */
    public Book seed(Book book) {
        int id = sequence.incrementAndGet();
        book.setBookId(id);
        books.put(id, copyOf(book));
        return book;
    }

    @Override
    public List<Book> findAll() {
        List<Book> all = new ArrayList<>();
        for (Book book : books.values()) {
            all.add(copyOf(book));
        }
        all.sort(Comparator.comparing(Book::getTitle, String.CASE_INSENSITIVE_ORDER));
        return all;
    }

    @Override
    public Optional<Book> findById(int bookId) {
        return Optional.ofNullable(books.get(bookId)).map(InMemoryBookDAO::copyOf);
    }

    @Override
    public Optional<Book> findByIsbn(String isbn) {
        return books.values().stream()
                .filter(book -> book.getIsbn() != null && book.getIsbn().equalsIgnoreCase(isbn))
                .findFirst()
                .map(InMemoryBookDAO::copyOf);
    }

    @Override
    public List<Book> search(String keyword) {
        String needle = keyword == null ? "" : keyword.toLowerCase();
        List<Book> matches = new ArrayList<>();
        for (Book book : books.values()) {
            String haystack = (book.getTitle() + " " + book.getAuthor() + " "
                    + book.getIsbn() + " " + book.getCategory()).toLowerCase();
            if (haystack.contains(needle)) {
                matches.add(copyOf(book));
            }
        }
        return matches;
    }

    @Override
    public List<Book> findByIds(Collection<Integer> bookIds) {
        List<Book> matches = new ArrayList<>();
        for (Integer id : bookIds) {
            Book book = books.get(id);
            if (book != null) {
                matches.add(copyOf(book));
            }
        }
        return matches;
    }

    @Override
    public int insert(Book book) {
        int id = sequence.incrementAndGet();
        Book stored = copyOf(book);
        stored.setBookId(id);
        books.put(id, stored);
        return id;
    }

    @Override
    public boolean update(Book book) {
        if (!books.containsKey(book.getBookId())) {
            return false;
        }
        books.put(book.getBookId(), copyOf(book));
        return true;
    }

    @Override
    public boolean delete(int bookId) {
        return books.remove(bookId) != null;
    }

    @Override
    public long count() {
        return books.size();
    }

    @Override
    public long countAvailableTitles() {
        return books.values().stream().filter(Book::isAvailable).count();
    }

    @Override
    public List<String> findCategories() {
        return books.values().stream()
                .map(Book::getCategory)
                .distinct()
                .sorted()
                .toList();
    }

    /** Direct access for assertions, bypassing the defensive copy. */
    public Book raw(int bookId) {
        return books.get(bookId);
    }

    /**
     * Copies on the way in and out, mirroring a real DAO: callers must not be
     * able to mutate stored state by holding on to a returned object.
     */
    private static Book copyOf(Book source) {
        Book copy = new Book(source.getIsbn(), source.getTitle(), source.getAuthor(),
                source.getCategory(), source.getPublishedYear(),
                source.getTotalCopies(), source.getAvailableCopies());
        copy.setBookId(source.getBookId());
        copy.setCreatedAt(source.getCreatedAt());
        return copy;
    }
}
