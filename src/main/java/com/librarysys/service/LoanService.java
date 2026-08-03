package com.librarysys.service;

import com.librarysys.config.AppConfig;
import com.librarysys.exception.BusinessRuleException;
import com.librarysys.exception.EntityNotFoundException;
import com.librarysys.model.dao.BookDAO;
import com.librarysys.model.dao.LoanDAO;
import com.librarysys.model.dao.MemberDAO;
import com.librarysys.model.entity.Book;
import com.librarysys.model.entity.Loan;
import com.librarysys.model.entity.Member;

import java.time.LocalDate;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.locks.ReentrantLock;

/**
 * Circulation module: issuing and returning copies.
 *
 * <h3>Concurrency</h3>
 * <p>This is the part of the system where simultaneous use actually matters. Two
 * members of counter staff can click "Issue" on the last copy of the same title
 * in the same second, and the naive sequence (read availability, decide, write)
 * would let both succeed.</p>
 *
 * <p>The system defends that in two layers:</p>
 * <ol>
 *   <li><b>Database transaction with a {@code SELECT ... FOR UPDATE} row lock</b>
 *       inside {@code MySqlLoanDAO.issue} - the authoritative guard. It holds
 *       even if the application is running as several processes on several
 *       machines, because the lock lives in the database.</li>
 *   <li><b>Per-title striped locks in this class</b> - the {@code bookLocks} map
 *       below. Threads competing for the <em>same</em> title serialise in memory
 *       before they ever reach the database, so the losing thread is rejected by
 *       the cheap in-process check instead of occupying a pooled connection while
 *       it waits on InnoDB. Threads working on <em>different</em> titles take
 *       different locks and never block each other, which a single
 *       {@code synchronized} method would not achieve.</li>
 * </ol>
 *
 * <p>Layer 2 is an optimisation; layer 1 is correctness. Removing the striped
 * lock would leave the system correct but slower under contention, which is why
 * {@code LoanServiceConcurrencyIT} asserts the invariant against the database
 * rather than against this class alone.</p>
 */
public class LoanService {

    private final LoanDAO loanDAO;
    private final BookDAO bookDAO;
    private final MemberDAO memberDAO;
    private final int loanPeriodDays;
    private final int maxLoansPerMember;

    /**
     * One lock per title. A striped scheme: contention is limited to staff
     * issuing the same book, never across the whole catalogue.
     */
    private final ConcurrentHashMap<Integer, ReentrantLock> bookLocks = new ConcurrentHashMap<>();

    public LoanService(LoanDAO loanDAO, BookDAO bookDAO, MemberDAO memberDAO,
                       int loanPeriodDays, int maxLoansPerMember) {
        this.loanDAO = Objects.requireNonNull(loanDAO, "loanDAO");
        this.bookDAO = Objects.requireNonNull(bookDAO, "bookDAO");
        this.memberDAO = Objects.requireNonNull(memberDAO, "memberDAO");
        this.loanPeriodDays = loanPeriodDays;
        this.maxLoansPerMember = maxLoansPerMember;
    }

    /** Builds a service using the loan period and borrowing limit from configuration. */
    public LoanService(LoanDAO loanDAO, BookDAO bookDAO, MemberDAO memberDAO) {
        this(loanDAO, bookDAO, memberDAO,
                AppConfig.getInstance().getLoanPeriodDays(),
                AppConfig.getInstance().getMaxLoansPerMember());
    }

    // ------------------------------------------------------------------
    // Issue
    // ------------------------------------------------------------------

    /**
     * Issues one copy of a title to a member.
     *
     * <p>Rules, checked in this order: the member exists and is not suspended;
     * they are below the borrowing limit; they are not already holding this
     * title; the title exists and has a copy on the shelf.</p>
     *
     * @return the created loan, including the due date
     * @throws BusinessRuleException   if any rule above is broken
     * @throws EntityNotFoundException if the book or member has been deleted
     */
    public Loan issueLoan(int bookId, int memberId) {
        return issueLoan(bookId, memberId, LocalDate.now());
    }

    /** Clock-injectable form of {@link #issueLoan(int, int)}, used by the tests. */
    public Loan issueLoan(int bookId, int memberId, LocalDate loanDate) {
        Member member = memberDAO.findById(memberId)
                .orElseThrow(() -> new EntityNotFoundException("Member", memberId));

        if (!member.isActive()) {
            throw new BusinessRuleException(
                    member.getFullName() + "'s membership is suspended and cannot borrow.");
        }

        Book book = bookDAO.findById(bookId)
                .orElseThrow(() -> new EntityNotFoundException("Book", bookId));

        // Serialise only the staff competing for this one title.
        ReentrantLock lock = bookLocks.computeIfAbsent(bookId, key -> new ReentrantLock());
        lock.lock();
        try {
            int held = loanDAO.countActiveByMember(memberId);
            if (held >= maxLoansPerMember) {
                throw new BusinessRuleException(
                        member.getFullName() + " already has " + held + " books on loan, which is the "
                                + "limit of " + maxLoansPerMember + ". A book must be returned first.");
            }

            if (loanDAO.hasActiveLoan(bookId, memberId)) {
                throw new BusinessRuleException(
                        member.getFullName() + " is already holding a copy of '" + book.getTitle() + "'.");
            }

            LocalDate dueDate = loanDate.plusDays(loanPeriodDays);

            // The DAO repeats the availability check inside its transaction while
            // holding the database row lock - that check, not this one, is what
            // makes the operation safe across processes.
            int loanId = loanDAO.issue(bookId, memberId, loanDate, dueDate);

            Loan loan = new Loan(bookId, memberId, loanDate, dueDate);
            loan.setLoanId(loanId);
            loan.setBookTitle(book.getTitle());
            loan.setMemberName(member.getFullName());
            return loan;
        } finally {
            lock.unlock();
        }
    }

    // ------------------------------------------------------------------
    // Return
    // ------------------------------------------------------------------

    /**
     * Records the return of a copy.
     *
     * @return the closed loan
     * @throws BusinessRuleException if the copy has already been returned
     */
    public Loan returnLoan(int loanId) {
        return returnLoan(loanId, LocalDate.now());
    }

    /** Clock-injectable form of {@link #returnLoan(int)}, used by the tests. */
    public Loan returnLoan(int loanId, LocalDate returnDate) {
        Loan loan = loanDAO.findById(loanId)
                .orElseThrow(() -> new EntityNotFoundException("Loan", loanId));

        if (loan.isReturned()) {
            throw new BusinessRuleException(
                    "'" + loan.getBookTitle() + "' was already returned on " + loan.getReturnDate() + ".");
        }

        if (!loanDAO.markReturned(loanId, returnDate)) {
            // Lost the race against another till: the copy came back a moment ago.
            throw new BusinessRuleException(
                    "'" + loan.getBookTitle() + "' has just been returned at another terminal.");
        }

        loan.setReturnDate(returnDate);
        loan.setStatus(com.librarysys.model.entity.LoanStatus.RETURNED);
        return loan;
    }

    // ------------------------------------------------------------------
    // Queries
    // ------------------------------------------------------------------

    public List<Loan> findAll() {
        return loanDAO.findAll();
    }

    public List<Loan> findActive() {
        return loanDAO.findActive();
    }

    public List<Loan> findOverdue() {
        return loanDAO.findOverdue(LocalDate.now());
    }

    public List<Loan> findOverdueAsOf(LocalDate asOf) {
        return loanDAO.findOverdue(asOf);
    }

    public List<Loan> findByMember(int memberId) {
        return loanDAO.findByMember(memberId);
    }

    public Loan findById(int loanId) {
        return loanDAO.findById(loanId)
                .orElseThrow(() -> new EntityNotFoundException("Loan", loanId));
    }

    public long countActive() {
        return loanDAO.countActive();
    }

    public long countOverdue() {
        return loanDAO.countOverdue(LocalDate.now());
    }

    /** Raw borrowing history, consumed by {@link RecommendationService} to build its graph. */
    public Map<Integer, List<Integer>> findBorrowingHistory() {
        return loanDAO.findBorrowingHistory();
    }

    public int getLoanPeriodDays() {
        return loanPeriodDays;
    }

    public int getMaxLoansPerMember() {
        return maxLoansPerMember;
    }
}
