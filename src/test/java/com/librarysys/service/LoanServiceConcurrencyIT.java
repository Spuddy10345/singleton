package com.librarysys.service;

import com.librarysys.exception.BusinessRuleException;
import com.librarysys.model.dao.BookDAO;
import com.librarysys.model.dao.DAOFactory;
import com.librarysys.model.dao.LoanDAO;
import com.librarysys.model.dao.MemberDAO;
import com.librarysys.model.entity.Book;
import com.librarysys.model.entity.Member;
import com.librarysys.model.entity.MemberStatus;
import com.librarysys.testsupport.TestDatabase;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import java.time.LocalDate;
import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicInteger;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.junit.jupiter.api.Assumptions.assumeTrue;

/**
 * Integration test for the concurrency requirement: several librarians issuing
 * the same copy at the same instant.
 *
 * <p>The unit test of the same scenario proves the service's own locking is
 * sound, but it uses an in-memory DAO whose {@code issue} method is simply
 * {@code synchronized}. This test removes that safety net and puts the real
 * question to the real database: does the transaction plus
 * {@code SELECT ... FOR UPDATE} row lock in {@code MySqlLoanDAO} actually prevent
 * a title being issued more times than the library owns copies?</p>
 *
 * <p>The invariant asserted is the one that matters to a library:
 * {@code available_copies} must never fall below zero, and the number of open
 * loans must never exceed the number of copies owned.</p>
 */
@DisplayName("IT: concurrent issuing against a real database")
class LoanServiceConcurrencyIT {

    private static final int LOAN_PERIOD_DAYS = 14;
    private static final int MAX_LOANS_PER_MEMBER = 5;

    private static BookDAO bookDAO;
    private static MemberDAO memberDAO;
    private static LoanDAO loanDAO;
    private static LoanService loanService;

    @BeforeAll
    static void checkDatabase() {
        assumeTrue(TestDatabase.isAvailable(),
                "MySQL is not running - skipping the integration tests");
        TestDatabase.assertUsingTestSchema();

        DAOFactory factory = DAOFactory.getDefaultFactory();
        bookDAO = factory.getBookDAO();
        memberDAO = factory.getMemberDAO();
        loanDAO = factory.getLoanDAO();
        loanService = new LoanService(loanDAO, bookDAO, memberDAO,
                LOAN_PERIOD_DAYS, MAX_LOANS_PER_MEMBER);
    }

    @BeforeEach
    void resetDatabase() {
        TestDatabase.reset();
    }

    /** Inserts a title with the given number of copies and returns its identifier. */
    private int insertBook(String isbn, String title, int copies) {
        return bookDAO.insert(new Book(isbn, title, "Author", "Category", 2020, copies, copies));
    }

    /** Registers {@code count} borrowers and returns their identifiers. */
    private List<Integer> insertMembers(int count) {
        List<Integer> ids = new ArrayList<>(count);
        for (int i = 0; i < count; i++) {
            ids.add(memberDAO.insert(new Member(
                    String.format("MEM-C%03d", i),
                    "Borrower " + i,
                    "borrower" + i + "@example.com",
                    null, LocalDate.now(), MemberStatus.ACTIVE)));
        }
        return ids;
    }

    @Test
    @DisplayName("20 threads race for the last copy -> exactly one loan is recorded")
    void onlyOneBorrowerGetsTheSingleCopy() throws Exception {
        // Arrange: one title, one copy, twenty borrowers ready to go.
        int bookId = insertBook("978-0000000001", "The Only Copy", 1);
        List<Integer> memberIds = insertMembers(20);

        ExecutorService pool = Executors.newFixedThreadPool(20);
        CountDownLatch startTogether = new CountDownLatch(1);
        CountDownLatch finished = new CountDownLatch(memberIds.size());
        AtomicInteger issued = new AtomicInteger();
        AtomicInteger refused = new AtomicInteger();
        List<Throwable> unexpected = java.util.Collections.synchronizedList(new ArrayList<>());

        // Act: every thread blocks on the latch, then attempts the issue at once.
        for (Integer memberId : memberIds) {
            pool.execute(() -> {
                try {
                    startTogether.await();
                    loanService.issueLoan(bookId, memberId);
                    issued.incrementAndGet();
                } catch (BusinessRuleException e) {
                    refused.incrementAndGet();
                } catch (InterruptedException e) {
                    Thread.currentThread().interrupt();
                } catch (Throwable t) {
                    unexpected.add(t);
                } finally {
                    finished.countDown();
                }
            });
        }
        startTogether.countDown();
        assertTrue(finished.await(60, TimeUnit.SECONDS), "threads did not finish in time");
        pool.shutdownNow();

        // Assert: the database, not just the service, tells the truth.
        assertTrue(unexpected.isEmpty(), "unexpected failures: " + unexpected);
        assertEquals(1, issued.get(), "exactly one borrower may hold the only copy");
        assertEquals(19, refused.get(), "the other nineteen are cleanly refused");
        assertEquals(1, TestDatabase.countRows("loans"), "one loan row exists");
        assertEquals(0, TestDatabase.availableCopies(bookId),
                "availability reached zero and stopped there");
        assertEquals(1, loanDAO.countActive());
    }

    @Test
    @DisplayName("30 threads competing for 5 copies -> exactly 5 loans, availability zero")
    void issuesExactlyTheNumberOfCopiesAvailable() throws Exception {
        int copies = 5;
        int contenders = 30;
        int bookId = insertBook("978-0000000005", "Five Copies", copies);
        List<Integer> memberIds = insertMembers(contenders);

        ExecutorService pool = Executors.newFixedThreadPool(contenders);
        CountDownLatch startTogether = new CountDownLatch(1);
        CountDownLatch finished = new CountDownLatch(contenders);
        AtomicInteger issued = new AtomicInteger();

        for (Integer memberId : memberIds) {
            pool.execute(() -> {
                try {
                    startTogether.await();
                    loanService.issueLoan(bookId, memberId);
                    issued.incrementAndGet();
                } catch (BusinessRuleException e) {
                    // expected once the copies run out
                } catch (InterruptedException e) {
                    Thread.currentThread().interrupt();
                } finally {
                    finished.countDown();
                }
            });
        }
        startTogether.countDown();
        assertTrue(finished.await(60, TimeUnit.SECONDS));
        pool.shutdownNow();

        assertEquals(copies, issued.get(), "never more loans than copies owned");
        assertEquals(copies, TestDatabase.countRows("loans"));
        assertEquals(0, TestDatabase.availableCopies(bookId));
    }

    @Test
    @DisplayName("concurrent issue and return of the same title leaves the stock count correct")
    void interleavedIssueAndReturnKeepsStockConsistent() throws Exception {
        int copies = 3;
        int bookId = insertBook("978-0000000003", "Three Copies", copies);
        List<Integer> memberIds = insertMembers(3);

        // Each borrower repeatedly takes the title out and gives it back.
        int rounds = 8;
        ExecutorService pool = Executors.newFixedThreadPool(memberIds.size());
        CountDownLatch finished = new CountDownLatch(memberIds.size());
        List<Throwable> unexpected = java.util.Collections.synchronizedList(new ArrayList<>());

        for (Integer memberId : memberIds) {
            pool.execute(() -> {
                try {
                    for (int round = 0; round < rounds; round++) {
                        try {
                            var loan = loanService.issueLoan(bookId, memberId);
                            loanService.returnLoan(loan.getLoanId());
                        } catch (BusinessRuleException e) {
                            // A copy was momentarily unavailable - legitimate.
                        }
                    }
                } catch (Throwable t) {
                    unexpected.add(t);
                } finally {
                    finished.countDown();
                }
            });
        }
        assertTrue(finished.await(90, TimeUnit.SECONDS), "threads did not finish in time");
        pool.shutdownNow();

        assertTrue(unexpected.isEmpty(), "unexpected failures: " + unexpected);
        assertEquals(0, loanDAO.countActive(), "everything was handed back");
        assertEquals(copies, TestDatabase.availableCopies(bookId),
                "the shelf count returns exactly to the number of copies owned");
    }

    @Test
    @DisplayName("a return recorded twice credits stock only once")
    void doubleReturnIsIdempotentAtTheDatabase() {
        int bookId = insertBook("978-0000000009", "Single Copy", 1);
        int memberId = insertMembers(1).get(0);

        var loan = loanService.issueLoan(bookId, memberId);
        assertEquals(0, TestDatabase.availableCopies(bookId));

        assertTrue(loanDAO.markReturned(loan.getLoanId(), LocalDate.now()));
        assertEquals(1, TestDatabase.availableCopies(bookId));

        // The second call finds the loan already closed and changes nothing.
        assertTrue(!loanDAO.markReturned(loan.getLoanId(), LocalDate.now()));
        assertEquals(1, TestDatabase.availableCopies(bookId),
                "stock must never exceed the copies owned");
    }

    @Test
    @DisplayName("a refused issue rolls back completely, leaving no partial loan")
    void refusedIssueLeavesNoTrace() {
        int bookId = insertBook("978-0000000011", "Single Copy", 1);
        List<Integer> memberIds = insertMembers(2);

        loanService.issueLoan(bookId, memberIds.get(0));

        org.junit.jupiter.api.Assertions.assertThrows(BusinessRuleException.class,
                () -> loanService.issueLoan(bookId, memberIds.get(1)));

        assertEquals(1, TestDatabase.countRows("loans"), "no second loan row was written");
        assertEquals(0, TestDatabase.availableCopies(bookId),
                "the failed attempt did not decrement the count again");
    }
}
