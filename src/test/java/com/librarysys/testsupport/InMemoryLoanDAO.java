package com.librarysys.testsupport;

import com.librarysys.exception.BusinessRuleException;
import com.librarysys.exception.EntityNotFoundException;
import com.librarysys.model.dao.LoanDAO;
import com.librarysys.model.entity.Book;
import com.librarysys.model.entity.Loan;
import com.librarysys.model.entity.LoanStatus;

import java.time.LocalDate;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.concurrent.atomic.AtomicInteger;

/**
 * In-memory {@link LoanDAO}.
 *
 * <p>{@link #issue} is {@code synchronized} so that it reproduces the atomicity
 * the real DAO obtains from a database transaction and a row lock. That lets the
 * unit tests assert the same invariant - never more copies out than the library
 * owns - without a database, while the integration test proves it holds for the
 * genuine MySQL implementation.</p>
 */
public class InMemoryLoanDAO implements LoanDAO {

    private final Map<Integer, Loan> loans = new LinkedHashMap<>();
    private final AtomicInteger sequence = new AtomicInteger();
    private final InMemoryBookDAO bookDAO;

    public InMemoryLoanDAO(InMemoryBookDAO bookDAO) {
        this.bookDAO = bookDAO;
    }

    public Loan seed(Loan loan) {
        int id = sequence.incrementAndGet();
        loan.setLoanId(id);
        loans.put(id, loan);
        return loan;
    }

    @Override
    public List<Loan> findAll() {
        return new ArrayList<>(loans.values());
    }

    @Override
    public List<Loan> findActive() {
        return loans.values().stream()
                .filter(loan -> !loan.isReturned())
                .sorted(Comparator.comparing(Loan::getDueDate))
                .toList();
    }

    @Override
    public List<Loan> findOverdue(LocalDate asOf) {
        return loans.values().stream()
                .filter(loan -> loan.isOverdueOn(asOf))
                .sorted(Comparator.comparing(Loan::getDueDate))
                .toList();
    }

    @Override
    public List<Loan> findByMember(int memberId) {
        return loans.values().stream()
                .filter(loan -> loan.getMemberId() == memberId)
                .toList();
    }

    @Override
    public Optional<Loan> findById(int loanId) {
        return Optional.ofNullable(loans.get(loanId));
    }

    @Override
    public synchronized int issue(int bookId, int memberId, LocalDate loanDate, LocalDate dueDate) {
        Book book = bookDAO.raw(bookId);
        if (book == null) {
            throw new EntityNotFoundException("Book", bookId);
        }
        if (book.getAvailableCopies() <= 0) {
            throw new BusinessRuleException(
                    "All " + book.getTotalCopies() + " copies of this title are currently on loan.");
        }
        book.setAvailableCopies(book.getAvailableCopies() - 1);

        Loan loan = new Loan(bookId, memberId, loanDate, dueDate);
        loan.setBookTitle(book.getTitle());
        int id = sequence.incrementAndGet();
        loan.setLoanId(id);
        loans.put(id, loan);
        return id;
    }

    @Override
    public synchronized boolean markReturned(int loanId, LocalDate returnDate) {
        Loan loan = loans.get(loanId);
        if (loan == null) {
            throw new EntityNotFoundException("Loan", loanId);
        }
        if (loan.isReturned()) {
            return false;
        }
        loan.setReturnDate(returnDate);
        loan.setStatus(LoanStatus.RETURNED);

        Book book = bookDAO.raw(loan.getBookId());
        if (book != null) {
            book.setAvailableCopies(Math.min(book.getAvailableCopies() + 1, book.getTotalCopies()));
        }
        return true;
    }

    @Override
    public int countActiveByMember(int memberId) {
        return (int) loans.values().stream()
                .filter(loan -> loan.getMemberId() == memberId && !loan.isReturned())
                .count();
    }

    @Override
    public boolean hasActiveLoan(int bookId, int memberId) {
        return loans.values().stream().anyMatch(loan -> loan.getBookId() == bookId
                && loan.getMemberId() == memberId && !loan.isReturned());
    }

    @Override
    public boolean hasActiveLoansForBook(int bookId) {
        return loans.values().stream()
                .anyMatch(loan -> loan.getBookId() == bookId && !loan.isReturned());
    }

    @Override
    public long countActive() {
        return loans.values().stream().filter(loan -> !loan.isReturned()).count();
    }

    @Override
    public long countOverdue(LocalDate asOf) {
        return loans.values().stream().filter(loan -> loan.isOverdueOn(asOf)).count();
    }

    @Override
    public Map<Integer, List<Integer>> findBorrowingHistory() {
        Map<Integer, List<Integer>> history = new HashMap<>();
        for (Loan loan : loans.values()) {
            history.computeIfAbsent(loan.getMemberId(), key -> new ArrayList<>())
                    .add(loan.getBookId());
        }
        return history;
    }
}
