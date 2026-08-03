package com.librarysys.service;

import com.librarysys.exception.BusinessRuleException;
import com.librarysys.exception.EntityNotFoundException;
import com.librarysys.model.dao.BookDAO;
import com.librarysys.model.dao.LoanDAO;
import com.librarysys.model.entity.Book;
import com.librarysys.util.Validator;

import java.util.List;
import java.util.Objects;
import java.util.Optional;

/**
 * Catalogue module: the business rules governing books.
 *
 * <p>Sits between the controllers and the DAOs so that no rule lives in a button
 * handler. The class has one responsibility - the catalogue - which is the Single
 * Responsibility Principle; membership rules live in {@link MemberService} and
 * circulation rules in {@link LoanService}.</p>
 *
 * <p>Its dependencies are the {@link BookDAO} and {@link LoanDAO}
 * <em>interfaces</em>, supplied through the constructor. Because it never names a
 * concrete MySQL class (Dependency Inversion Principle), the unit tests exercise
 * every rule below against in-memory fakes, with no database running.</p>
 */
public class BookService {

    private final BookDAO bookDAO;
    private final LoanDAO loanDAO;

    public BookService(BookDAO bookDAO, LoanDAO loanDAO) {
        this.bookDAO = Objects.requireNonNull(bookDAO, "bookDAO");
        this.loanDAO = Objects.requireNonNull(loanDAO, "loanDAO");
    }

    // ------------------------------------------------------------------
    // Read
    // ------------------------------------------------------------------

    public List<Book> findAll() {
        return bookDAO.findAll();
    }

    /** @throws EntityNotFoundException if the title has been deleted */
    public Book findById(int bookId) {
        return bookDAO.findById(bookId)
                .orElseThrow(() -> new EntityNotFoundException("Book", bookId));
    }

    /** Substring search across title, author, ISBN and category. */
    public List<Book> search(String keyword) {
        if (keyword == null || keyword.isBlank()) {
            return findAll();
        }
        return bookDAO.search(keyword.trim());
    }

    public List<String> findCategories() {
        return bookDAO.findCategories();
    }

    public long countTitles() {
        return bookDAO.count();
    }

    public long countAvailableTitles() {
        return bookDAO.countAvailableTitles();
    }

    // ------------------------------------------------------------------
    // Create
    // ------------------------------------------------------------------

    /**
     * Adds a title to the catalogue.
     *
     * <p>Rules: all required fields present and well-formed; the ISBN must not
     * already exist; a new title starts with every copy on the shelf.</p>
     *
     * @return the saved book, carrying the identifier assigned by the database
     */
    public Book addBook(Book book) {
        validate(book);

        String isbn = book.getIsbn().trim();
        if (bookDAO.findByIsbn(isbn).isPresent()) {
            throw new BusinessRuleException(
                    "A book with ISBN " + isbn + " is already in the catalogue. "
                            + "Increase its copy count instead of adding a duplicate record.");
        }

        book.setIsbn(isbn);
        book.setTitle(book.getTitle().trim());
        book.setAuthor(book.getAuthor().trim());
        book.setCategory(book.getCategory().trim());
        book.setAvailableCopies(book.getTotalCopies());

        int generatedId = bookDAO.insert(book);
        book.setBookId(generatedId);
        return book;
    }

    // ------------------------------------------------------------------
    // Update
    // ------------------------------------------------------------------

    /**
     * Updates an existing title.
     *
     * <p>Rules: the record must still exist; the ISBN must stay unique across
     * <em>other</em> rows; and the total number of copies can never drop below
     * the number currently out on loan. Availability is recalculated rather than
     * trusted from the form, so the shelf count cannot be corrupted by editing.</p>
     */
    public Book updateBook(Book book) {
        validate(book);

        Book existing = bookDAO.findById(book.getBookId())
                .orElseThrow(() -> new EntityNotFoundException("Book", book.getBookId()));

        String isbn = book.getIsbn().trim();
        Optional<Book> byIsbn = bookDAO.findByIsbn(isbn);
        if (byIsbn.isPresent() && byIsbn.get().getBookId() != book.getBookId()) {
            throw new BusinessRuleException(
                    "ISBN " + isbn + " already belongs to '" + byIsbn.get().getTitle() + "'.");
        }

        int copiesOnLoan = existing.getCopiesOnLoan();
        if (book.getTotalCopies() < copiesOnLoan) {
            throw new BusinessRuleException(
                    "Cannot reduce the copy count to " + book.getTotalCopies() + ": "
                            + copiesOnLoan + " " + (copiesOnLoan == 1 ? "copy is" : "copies are")
                            + " currently on loan.");
        }

        book.setIsbn(isbn);
        book.setTitle(book.getTitle().trim());
        book.setAuthor(book.getAuthor().trim());
        book.setCategory(book.getCategory().trim());
        // Derived, never taken from the form: what is on the shelf is what the
        // library owns minus what is out.
        book.setAvailableCopies(book.getTotalCopies() - copiesOnLoan);

        if (!bookDAO.update(book)) {
            throw new EntityNotFoundException("Book", book.getBookId());
        }
        return book;
    }

    // ------------------------------------------------------------------
    // Delete
    // ------------------------------------------------------------------

    /**
     * Removes a title from the catalogue.
     *
     * <p>Refused while any copy is out on loan - deleting it would erase the
     * record of a book a member is still holding.</p>
     */
    public void deleteBook(int bookId) {
        Book book = bookDAO.findById(bookId)
                .orElseThrow(() -> new EntityNotFoundException("Book", bookId));

        if (loanDAO.hasActiveLoansForBook(bookId)) {
            throw new BusinessRuleException(
                    "'" + book.getTitle() + "' cannot be deleted while copies are on loan. "
                            + "Record the returns first.");
        }

        if (!bookDAO.delete(bookId)) {
            throw new EntityNotFoundException("Book", bookId);
        }
    }

    // ------------------------------------------------------------------
    // Validation (shared by add and update - DRY)
    // ------------------------------------------------------------------

    private void validate(Book book) {
        if (book == null) {
            throw new com.librarysys.exception.ValidationException("No book details were supplied.");
        }
        Validator.collector()
                .requireIsbn(book.getIsbn())
                .requireText(book.getTitle(), "Title", 255)
                .requireText(book.getAuthor(), "Author", 150)
                .requireText(book.getCategory(), "Category", 80)
                .optionalYear(book.getPublishedYear())
                .requireRange(book.getTotalCopies(), 1, 1000, "Total copies")
                .throwIfInvalid();
    }
}
