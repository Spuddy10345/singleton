package com.librarysys.controller;

import com.librarysys.model.entity.Loan;
import com.librarysys.service.BookService;
import com.librarysys.service.LoanService;
import com.librarysys.service.MemberService;
import com.librarysys.util.TaskExecutor;

import java.util.List;
import java.util.Objects;
import java.util.function.Consumer;

/**
 * Controller for the dashboard.
 *
 * <p>Gathers the six headline figures in a single background task. Issuing them
 * as one unit matters: six separate asynchronous calls would each borrow a
 * connection and could return in any order, briefly showing a set of numbers that
 * never existed together.</p>
 */
public class DashboardController {

    /** The figures shown across the top of the dashboard. */
    public record Statistics(long titles,
                             long availableTitles,
                             long members,
                             long activeMembers,
                             long activeLoans,
                             long overdueLoans) {
    }

    private final BookService bookService;
    private final MemberService memberService;
    private final LoanService loanService;
    private final TaskExecutor executor = TaskExecutor.getInstance();

    public DashboardController(BookService bookService,
                               MemberService memberService,
                               LoanService loanService) {
        this.bookService = Objects.requireNonNull(bookService, "bookService");
        this.memberService = Objects.requireNonNull(memberService, "memberService");
        this.loanService = Objects.requireNonNull(loanService, "loanService");
    }

    public void loadStatistics(Consumer<Statistics> onSuccess, Consumer<Throwable> onError) {
        executor.runAsync(() -> new Statistics(
                bookService.countTitles(),
                bookService.countAvailableTitles(),
                memberService.countMembers(),
                memberService.countActiveMembers(),
                loanService.countActive(),
                loanService.countOverdue()
        ), onSuccess, onError);
    }

    /** The loans that are past their due date, most overdue first. */
    public void loadOverdue(Consumer<List<Loan>> onSuccess, Consumer<Throwable> onError) {
        executor.runAsync(loanService::findOverdue, onSuccess, onError);
    }
}
