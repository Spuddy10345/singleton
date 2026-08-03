package com.librarysys.model.entity;

import java.time.LocalDateTime;
import java.util.Objects;

/**
 * A catalogue title. {@code totalCopies} is how many the library owns;
 * {@code availableCopies} is how many are on the shelf right now.
 *
 * <p>Part of the Model in the MVC architecture: a plain data holder with no
 * knowledge of JDBC or Swing, which is what allows the same object to be used
 * by the DAO layer, the service layer and the table models in the view.</p>
 */
public class Book {

    private int bookId;
    private String isbn;
    private String title;
    private String author;
    private String category;
    private Integer publishedYear;
    private int totalCopies;
    private int availableCopies;
    private LocalDateTime createdAt;

    public Book() {
    }

    /** Constructor for a new, unsaved title (identifier assigned by the database). */
    public Book(String isbn, String title, String author, String category,
                Integer publishedYear, int totalCopies, int availableCopies) {
        this.isbn = isbn;
        this.title = title;
        this.author = author;
        this.category = category;
        this.publishedYear = publishedYear;
        this.totalCopies = totalCopies;
        this.availableCopies = availableCopies;
    }

    public int getBookId() {
        return bookId;
    }

    public void setBookId(int bookId) {
        this.bookId = bookId;
    }

    public String getIsbn() {
        return isbn;
    }

    public void setIsbn(String isbn) {
        this.isbn = isbn;
    }

    public String getTitle() {
        return title;
    }

    public void setTitle(String title) {
        this.title = title;
    }

    public String getAuthor() {
        return author;
    }

    public void setAuthor(String author) {
        this.author = author;
    }

    public String getCategory() {
        return category;
    }

    public void setCategory(String category) {
        this.category = category;
    }

    public Integer getPublishedYear() {
        return publishedYear;
    }

    public void setPublishedYear(Integer publishedYear) {
        this.publishedYear = publishedYear;
    }

    public int getTotalCopies() {
        return totalCopies;
    }

    public void setTotalCopies(int totalCopies) {
        this.totalCopies = totalCopies;
    }

    public int getAvailableCopies() {
        return availableCopies;
    }

    public void setAvailableCopies(int availableCopies) {
        this.availableCopies = availableCopies;
    }

    public LocalDateTime getCreatedAt() {
        return createdAt;
    }

    public void setCreatedAt(LocalDateTime createdAt) {
        this.createdAt = createdAt;
    }

    /** True when at least one copy can be issued. */
    public boolean isAvailable() {
        return availableCopies > 0;
    }

    /** How many copies are currently out on loan. */
    public int getCopiesOnLoan() {
        return totalCopies - availableCopies;
    }

    /** Text fed into the search index: title and author are both searchable. */
    public String getSearchableText() {
        return (title == null ? "" : title) + " " + (author == null ? "" : author);
    }

    @Override
    public boolean equals(Object other) {
        if (this == other) {
            return true;
        }
        if (!(other instanceof Book book)) {
            return false;
        }
        // Identity is the database key for saved rows, ISBN for unsaved ones.
        if (bookId != 0 && book.bookId != 0) {
            return bookId == book.bookId;
        }
        return Objects.equals(isbn, book.isbn);
    }

    @Override
    public int hashCode() {
        return bookId != 0 ? Integer.hashCode(bookId) : Objects.hashCode(isbn);
    }

    @Override
    public String toString() {
        return title + " - " + author;
    }
}
