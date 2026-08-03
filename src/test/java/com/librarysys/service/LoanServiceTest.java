package com.librarysys.service;

import com.librarysys.exception.BusinessRuleException;
import com.librarysys.exception.EntityNotFoundException;
import com.librarysys.model.entity.Book;
import com.librarysys.model.entity.Loan;
import com.librarysys.model.entity.Member;
import com.librarysys.model.entity.MemberStatus;
import com.librarysys.testsupport.InMemoryBookDAO;
import com.librarysys.testsupport.InMemoryLoanDAO;
import com.librarysys.testsupport.InMemoryMemberDAO;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Nested;
import org.junit.jupiter.api.Test;

import java.time.LocalDate;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicInteger;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * Unit tests for the circulation module: the rules that decide whether a copy may
 * be issued, and what happens when it comes back.
 */
@DisplayName("LoanService (circulation module)")
class LoanServiceTest {

    private static final int LOAN_PERIOD_DAYS = 14;
    private static final int MAX_LOANS = 3;

    private InMemoryBookDAO bookDAO;
    private InMemoryMemberDAO memberDAO;
    private InMemoryLoanDAO loanDAO;
    private LoanService service;

    private Book book;
    private Member member;

    @BeforeEach
    void setUp() {
        bookDAO = new InMemoryBookDAO();
        memberDAO = new InMemoryMemberDAO();
        loanDAO = new InMemoryLoanDAO(bookDAO);
        service = new LoanService(loanDAO, bookDAO, memberDAO, LOAN_PERIOD_DAYS, MAX_LOANS);

        book = bookDAO.seed(new Book("978-0132350884", "Clean Code", "Robert C. Martin",
                "Software Engineering", 2008, 2, 2));
        member = memberDAO.seed(new Member("MEM-0001", "Alice Bennett",
                "alice@example.com", null, LocalDate.now().minusYears(1), MemberStatus.ACTIVE));
    }

    private Book seedBook(String isbn, String title, int copies) {
        return bookDAO.seed(new Book(isbn, title, "Author", "Category", 2020, copies, copies));
    }

    @Nested
    @DisplayName("Issuing a copy")
    class Issuing {

        @Test
        @DisplayName("available copy, active member -> issued with a due date 14 days out")
        void issuesCopy() {
            LocalDate today = LocalDate.of(2026, 8, 3);

            Loan loan = service.issueLoan(book.getBookId(), member.getMemberId(), today);

            assertTrue(loan.getLoanId() > 0);
            assertEquals(today, loan.getLoanDate());
            assertEquals(today.plusDays(LOAN_PERIOD_DAYS), loan.getDueDate());
            assertEquals("Clean Code", loan.getBookTitle());
            assertEquals(1, bookDAO.findById(book.getBookId()).orElseThrow().getAvailableCopies(),
                    "one of the two copies is now out");
        }

        @Test
        @DisplayName("no copies left -> refused")
        void refusesWhenNoCopiesAvailable() {
            Book single = seedBook("978-0000000001", "Only Copy", 1);
            Member second = memberDAO.seed(new Member("MEM-0002", "Bilal Ahmed",
                    "bilal@example.com", null, LocalDate.now(), MemberStatus.ACTIVE));

            service.issueLoan(single.getBookId(), member.getMemberId());

            BusinessRuleException error = assertThrows(BusinessRuleException.class,
                    () -> service.issueLoan(single.getBookId(), second.getMemberId()));

            assertTrue(error.getMessage().contains("currently on loan"));
        }

        @Test
        @DisplayName("suspended member -> refused before anything is written")
        void refusesSuspendedMember() {
            Member suspended = memberDAO.seed(new Member("MEM-0009", "Grace Williams",
                    "grace@example.com", null, LocalDate.now(), MemberStatus.SUSPENDED));

            BusinessRuleException error = assertThrows(BusinessRuleException.class,
                    () -> service.issueLoan(book.getBookId(), suspended.getMemberId()));

            assertTrue(error.getMessage().contains("suspended"));
            assertEquals(2, bookDAO.findById(book.getBookId()).orElseThrow().getAvailableCopies(),
                    "availability is untouched by a refused issue");
        }

        @Test
        @DisplayName("member already at the borrowing limit -> refused")
        void enforcesBorrowingLimit() {
            for (int i = 1; i <= MAX_LOANS; i++) {
                Book extra = seedBook("978-000000000" + i, "Title " + i, 1);
                service.issueLoan(extra.getBookId(), member.getMemberId());
            }

            BusinessRuleException error = assertThrows(BusinessRuleException.class,
                    () -> service.issueLoan(book.getBookId(), member.getMemberId()));

            assertTrue(error.getMessage().contains("limit of " + MAX_LOANS));
        }

        @Test
        @DisplayName("member already holding this title -> refused")
        void refusesSecondCopyOfSameTitle() {
            service.issueLoan(book.getBookId(), member.getMemberId());

            BusinessRuleException error = assertThrows(BusinessRuleException.class,
                    () -> service.issueLoan(book.getBookId(), member.getMemberId()));

            assertTrue(error.getMessage().contains("already holding"));
        }

        @Test
        @DisplayName("unknown member or title -> EntityNotFoundException")
        void rejectsUnknownEntities() {
            assertThrows(EntityNotFoundException.class,
                    () -> service.issueLoan(book.getBookId(), 999));
            assertThrows(EntityNotFoundException.class,
                    () -> service.issueLoan(999, member.getMemberId()));
        }
    }

    @Nested
    @DisplayName("Recording a return")
    class Returning {

        @Test
        @DisplayName("open loan -> closed, and the copy goes back on the shelf")
        void recordsReturn() {
            Loan issued = service.issueLoan(book.getBookId(), member.getMemberId());
            LocalDate returnDate = LocalDate.now();

            Loan returned = service.returnLoan(issued.getLoanId(), returnDate);

            assertTrue(returned.isReturned());
            assertEquals(returnDate, returned.getReturnDate());
            assertEquals(2, bookDAO.findById(book.getBookId()).orElseThrow().getAvailableCopies());
        }

        @Test
        @DisplayName("already returned -> refused, and stock is not credited twice")
        void refusesDoubleReturn() {
            Loan issued = service.issueLoan(book.getBookId(), member.getMemberId());
            service.returnLoan(issued.getLoanId());

            BusinessRuleException error = assertThrows(BusinessRuleException.class,
                    () -> service.returnLoan(issued.getLoanId()));

            assertTrue(error.getMessage().contains("already returned"));
            assertEquals(2, bookDAO.findById(book.getBookId()).orElseThrow().getAvailableCopies(),
                    "the shelf count must not exceed the copies owned");
        }

        @Test
        @DisplayName("unknown loan -> EntityNotFoundException")
        void rejectsUnknownLoan() {
            assertThrows(EntityNotFoundException.class, () -> service.returnLoan(4242));
        }

        @Test
        @DisplayName("returning frees the title for the next borrower")
        void returnReleasesTheTitle() {
            Book single = seedBook("978-0000000042", "Only Copy", 1);
            Member second = memberDAO.seed(new Member("MEM-0002", "Bilal Ahmed",
                    "bilal@example.com", null, LocalDate.now(), MemberStatus.ACTIVE));

            Loan first = service.issueLoan(single.getBookId(), member.getMemberId());
            assertThrows(BusinessRuleException.class,
                    () -> service.issueLoan(single.getBookId(), second.getMemberId()));

            service.returnLoan(first.getLoanId());

            assertTrue(service.issueLoan(single.getBookId(), second.getMemberId()).getLoanId() > 0);
        }
    }

    @Nested
    @DisplayName("Overdue reporting")
    class Overdue {

        @Test
        @DisplayName("a loan past its due date is reported as overdue, with the day count")
        void identifiesOverdueLoans() {
            LocalDate thirtyDaysAgo = LocalDate.now().minusDays(30);
            service.issueLoan(book.getBookId(), member.getMemberId(), thirtyDaysAgo);

            var overdue = service.findOverdue();

            assertEquals(1, overdue.size());
            assertEquals(16, overdue.get(0).getDaysOverdue(),
                    "issued 30 days ago on a 14-day loan");
        }

        @Test
        @DisplayName("a loan within its period is not overdue")
        void currentLoansAreNotOverdue() {
            service.issueLoan(book.getBookId(), member.getMemberId());

            assertTrue(service.findOverdue().isEmpty());
            assertEquals(1, service.countActive());
        }

        @Test
        @DisplayName("a returned loan is never overdue, however late it was")
        void returnedLoansAreNeverOverdue() {
            Loan issued = service.issueLoan(book.getBookId(), member.getMemberId(),
                    LocalDate.now().minusDays(60));
            service.returnLoan(issued.getLoanId());

            assertTrue(service.findOverdue().isEmpty());
            assertEquals(0, service.countActive());
            assertFalse(service.findById(issued.getLoanId()).isOverdue());
        }
    }

    @Nested
    @DisplayName("Concurrent issuing")
    class Concurrency {

        @Test
        @DisplayName("20 threads racing for the last copy -> exactly one succeeds")
        void onlyOneThreadGetsTheLastCopy() throws Exception {
            // The scenario the striped lock and the database transaction exist for:
            // several counter terminals issuing the same title at the same instant.
            Book single = seedBook("978-0000000099", "The Last Copy", 1);

            int threads = 20;
            ExecutorService pool = Executors.newFixedThreadPool(threads);
            CountDownLatch startTogether = new CountDownLatch(1);
            CountDownLatch finished = new CountDownLatch(threads);
            AtomicInteger succeeded = new AtomicInteger();
            AtomicInteger refused = new AtomicInteger();

            for (int i = 0; i < threads; i++) {
                Member borrower = memberDAO.seed(new Member("MEM-C" + i, "Borrower " + i,
                        "borrower" + i + "@example.com", null, LocalDate.now(), MemberStatus.ACTIVE));
                pool.execute(() -> {
                    try {
                        startTogether.await();
                        service.issueLoan(single.getBookId(), borrower.getMemberId());
                        succeeded.incrementAndGet();
                    } catch (BusinessRuleException e) {
                        refused.incrementAndGet();
                    } catch (InterruptedException e) {
                        Thread.currentThread().interrupt();
                    } finally {
                        finished.countDown();
                    }
                });
            }

            startTogether.countDown();
            assertTrue(finished.await(30, TimeUnit.SECONDS), "threads did not finish in time");
            pool.shutdownNow();

            assertEquals(1, succeeded.get(), "exactly one borrower may hold the only copy");
            assertEquals(threads - 1, refused.get(), "every other request is cleanly refused");
            assertEquals(0, bookDAO.findById(single.getBookId()).orElseThrow().getAvailableCopies(),
                    "availability must never go negative");
            assertEquals(1, service.countActive());
        }

        @Test
        @DisplayName("threads issuing different titles do not block one another")
        void differentTitlesAreIndependent() throws Exception {
            int threads = 12;
            ExecutorService pool = Executors.newFixedThreadPool(threads);
            CountDownLatch finished = new CountDownLatch(threads);
            AtomicInteger succeeded = new AtomicInteger();

            for (int i = 0; i < threads; i++) {
                Book distinct = seedBook("978-100000" + String.format("%04d", i), "Title " + i, 1);
                Member borrower = memberDAO.seed(new Member("MEM-D" + i, "Borrower " + i,
                        "d" + i + "@example.com", null, LocalDate.now(), MemberStatus.ACTIVE));
                pool.execute(() -> {
                    try {
                        service.issueLoan(distinct.getBookId(), borrower.getMemberId());
                        succeeded.incrementAndGet();
                    } catch (RuntimeException ignored) {
                        // counted by the assertion below
                    } finally {
                        finished.countDown();
                    }
                });
            }

            assertTrue(finished.await(30, TimeUnit.SECONDS));
            pool.shutdownNow();

            assertEquals(threads, succeeded.get(),
                    "each title has its own lock, so none of these compete");
        }
    }
}
