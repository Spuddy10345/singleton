package com.librarysys.model.dao;

import com.librarysys.model.entity.Loan;

import java.time.LocalDate;
import java.util.List;
import java.util.Map;
import java.util.Optional;

/** Persistence contract for issuing, returning and reporting on loans. */
public interface LoanDAO {

    List<Loan> findAll();

    /** Loans that have not been returned, earliest due date first. */
    List<Loan> findActive();

    /** Active loans whose due date fell before {@code asOf}. */
    List<Loan> findOverdue(LocalDate asOf);

    List<Loan> findByMember(int memberId);

    Optional<Loan> findById(int loanId);

    /**
     * Issues a copy in a single database transaction: the availability check,
     * the decrement of {@code available_copies} and the insert of the loan row
     * either all succeed or all roll back.
     *
     * <p>The implementation takes a {@code SELECT ... FOR UPDATE} row lock on the
     * book before testing availability, so two librarians issuing the last copy
     * at the same moment cannot both succeed.</p>
     *
     * @return the generated loan identifier
     */
    int issue(int bookId, int memberId, LocalDate loanDate, LocalDate dueDate);

    /**
     * Records a return in a single transaction: stamps {@code return_date},
     * flips the status and increments {@code available_copies}.
     *
     * @return {@code true} if the loan was open and has now been closed
     */
    boolean markReturned(int loanId, LocalDate returnDate);

    int countActiveByMember(int memberId);

    /** True when this member already holds an unreturned copy of this title. */
    boolean hasActiveLoan(int bookId, int memberId);

    /** True when any copy of this title is currently out. */
    boolean hasActiveLoansForBook(int bookId);

    long countActive();

    long countOverdue(LocalDate asOf);

    /**
     * Complete borrowing history as an adjacency map of member identifier to the
     * identifiers of every title they have borrowed. This is the raw input from
     * which the co-borrowing graph is projected.
     */
    Map<Integer, List<Integer>> findBorrowingHistory();
}
