package com.librarysys.model.entity;

import java.time.LocalDate;
import java.time.temporal.ChronoUnit;
import java.util.Objects;

/**
 * One issued copy: which title went to which member, when it is due, and whether
 * it has come back.
 *
 * <p>{@code bookTitle} and {@code memberName} are denormalised display fields
 * populated by the JOIN in {@code MySqlLoanDAO}. Carrying them on the entity lets
 * the loans table render a readable row without the view issuing a query per
 * line (the "N+1 selects" problem).</p>
 */
public class Loan {

    private int loanId;
    private int bookId;
    private int memberId;
    private LocalDate loanDate;
    private LocalDate dueDate;
    private LocalDate returnDate;
    private LoanStatus status = LoanStatus.ON_LOAN;

    // Populated by joins for display only; not persisted on this row.
    private String bookTitle;
    private String memberName;

    public Loan() {
    }

    public Loan(int bookId, int memberId, LocalDate loanDate, LocalDate dueDate) {
        this.bookId = bookId;
        this.memberId = memberId;
        this.loanDate = loanDate;
        this.dueDate = dueDate;
        this.status = LoanStatus.ON_LOAN;
    }

    public int getLoanId() {
        return loanId;
    }

    public void setLoanId(int loanId) {
        this.loanId = loanId;
    }

    public int getBookId() {
        return bookId;
    }

    public void setBookId(int bookId) {
        this.bookId = bookId;
    }

    public int getMemberId() {
        return memberId;
    }

    public void setMemberId(int memberId) {
        this.memberId = memberId;
    }

    public LocalDate getLoanDate() {
        return loanDate;
    }

    public void setLoanDate(LocalDate loanDate) {
        this.loanDate = loanDate;
    }

    public LocalDate getDueDate() {
        return dueDate;
    }

    public void setDueDate(LocalDate dueDate) {
        this.dueDate = dueDate;
    }

    public LocalDate getReturnDate() {
        return returnDate;
    }

    public void setReturnDate(LocalDate returnDate) {
        this.returnDate = returnDate;
    }

    public LoanStatus getStatus() {
        return status;
    }

    public void setStatus(LoanStatus status) {
        this.status = status;
    }

    public String getBookTitle() {
        return bookTitle;
    }

    public void setBookTitle(String bookTitle) {
        this.bookTitle = bookTitle;
    }

    public String getMemberName() {
        return memberName;
    }

    public void setMemberName(String memberName) {
        this.memberName = memberName;
    }

    public boolean isReturned() {
        return status == LoanStatus.RETURNED;
    }

    /** True when the copy is still out and the due date has passed. */
    public boolean isOverdue() {
        return isOverdueOn(LocalDate.now());
    }

    /** Testable form of {@link #isOverdue()} that does not depend on the system clock. */
    public boolean isOverdueOn(LocalDate today) {
        return !isReturned() && dueDate != null && dueDate.isBefore(today);
    }

    /** Days past the due date; 0 when not overdue. */
    public long getDaysOverdue() {
        return getDaysOverdueOn(LocalDate.now());
    }

    public long getDaysOverdueOn(LocalDate today) {
        if (!isOverdueOn(today)) {
            return 0;
        }
        return ChronoUnit.DAYS.between(dueDate, today);
    }

    /** Days remaining before the due date; negative once overdue. */
    public long getDaysRemaining() {
        if (isReturned() || dueDate == null) {
            return 0;
        }
        return ChronoUnit.DAYS.between(LocalDate.now(), dueDate);
    }

    @Override
    public boolean equals(Object other) {
        if (this == other) {
            return true;
        }
        if (!(other instanceof Loan loan)) {
            return false;
        }
        return loanId == loan.loanId;
    }

    @Override
    public int hashCode() {
        return Objects.hashCode(loanId);
    }

    @Override
    public String toString() {
        return "Loan#" + loanId + " book=" + bookId + " member=" + memberId + " due=" + dueDate;
    }
}
