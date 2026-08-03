package com.librarysys.controller;

import com.librarysys.model.entity.Book;
import com.librarysys.model.entity.Loan;
import com.librarysys.model.entity.Member;
import com.librarysys.service.BookService;
import com.librarysys.service.LoanService;
import com.librarysys.service.MemberService;
import com.librarysys.service.RecommendationService;
import com.librarysys.util.TaskExecutor;

import java.util.List;
import java.util.Objects;
import java.util.function.Consumer;

/**
 * Controller for the Loans screen.
 *
 * <p>Issuing and returning both change the borrowing history, so each one
 * rebuilds the co-borrowing graph in the same background task - keeping the
 * recommendations on the Search screen in step with reality without ever
 * blocking the event dispatch thread.</p>
 */
public class LoanController {

    private final LoanService loanService;
    private final BookService bookService;
    private final MemberService memberService;
    private final RecommendationService recommendationService;
    private final TaskExecutor executor = TaskExecutor.getInstance();

    public LoanController(LoanService loanService,
                          BookService bookService,
                          MemberService memberService,
                          RecommendationService recommendationService) {
        this.loanService = Objects.requireNonNull(loanService, "loanService");
        this.bookService = Objects.requireNonNull(bookService, "bookService");
        this.memberService = Objects.requireNonNull(memberService, "memberService");
        this.recommendationService = Objects.requireNonNull(recommendationService, "recommendationService");
    }

    public void loadActive(Consumer<List<Loan>> onSuccess, Consumer<Throwable> onError) {
        executor.runAsync(loanService::findActive, onSuccess, onError);
    }

    public void loadOverdue(Consumer<List<Loan>> onSuccess, Consumer<Throwable> onError) {
        executor.runAsync(loanService::findOverdue, onSuccess, onError);
    }

    public void loadHistory(Consumer<List<Loan>> onSuccess, Consumer<Throwable> onError) {
        executor.runAsync(loanService::findAll, onSuccess, onError);
    }

    /** Populates the "issue to" pickers. */
    public void loadAvailableBooks(Consumer<List<Book>> onSuccess, Consumer<Throwable> onError) {
        executor.runAsync(() -> bookService.findAll().stream().filter(Book::isAvailable).toList(),
                onSuccess, onError);
    }

    public void loadMembers(Consumer<List<Member>> onSuccess, Consumer<Throwable> onError) {
        executor.runAsync(memberService::findAll, onSuccess, onError);
    }

    /** Issues a copy, then refreshes the recommendation graph. */
    public void issueLoan(int bookId, int memberId, Consumer<Loan> onSuccess, Consumer<Throwable> onError) {
        executor.runAsync(() -> {
            Loan loan = loanService.issueLoan(bookId, memberId);
            recommendationService.rebuildGraph();
            return loan;
        }, onSuccess, onError);
    }

    /** Records a return, then refreshes the recommendation graph. */
    public void returnLoan(int loanId, Consumer<Loan> onSuccess, Consumer<Throwable> onError) {
        executor.runAsync(() -> {
            Loan loan = loanService.returnLoan(loanId);
            recommendationService.rebuildGraph();
            return loan;
        }, onSuccess, onError);
    }
}
