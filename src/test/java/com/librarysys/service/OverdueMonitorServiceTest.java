package com.librarysys.service;

import com.librarysys.model.dao.BookDAO;
import com.librarysys.model.dao.LoanDAO;
import com.librarysys.model.dao.MemberDAO;
import com.librarysys.model.entity.Loan;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.junit.jupiter.MockitoExtension;

import java.time.LocalDate;
import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicInteger;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertSame;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

/**
 * Unit tests for the background overdue monitor.
 *
 * <p>These use Mockito to stand in for the DAO layer. A mock is the right tool
 * here because the tests are about <em>how the monitor uses</em> its collaborator
 * - that it queries active loans, orders them by urgency through its min-heap,
 * and notifies its listeners exactly once per scan - rather than about the data
 * itself. Stubbing the DAO also lets a failure be injected on demand, which is
 * awkward to arrange with a real database.</p>
 */
@ExtendWith(MockitoExtension.class)
@DisplayName("OverdueMonitorService (background monitor)")
class OverdueMonitorServiceTest {

    /** Builds an unreturned loan whose due date is {@code daysFromToday} away. */
    private static Loan loanDue(int loanId, long daysFromToday, String title) {
        Loan loan = new Loan(loanId, 1, LocalDate.now().minusDays(14), LocalDate.now().plusDays(daysFromToday));
        loan.setLoanId(loanId);
        loan.setBookTitle(title);
        return loan;
    }

    /** Wires a monitor over a stubbed DAO returning the supplied active loans. */
    private OverdueMonitorService monitorOver(List<Loan> activeLoans) {
        LoanDAO loanDAO = mock(LoanDAO.class);
        when(loanDAO.findActive()).thenReturn(activeLoans);

        LoanService loanService = new LoanService(
                loanDAO, mock(BookDAO.class), mock(MemberDAO.class), 14, 5);
        return new OverdueMonitorService(loanService, 60);
    }

    @Test
    @DisplayName("a scan counts overdue loans and those due within three days")
    void countsOverdueAndDueSoon() {
        OverdueMonitorService monitor = monitorOver(List.of(
                loanDue(1, -10, "Ten days late"),
                loanDue(2, -3, "Three days late"),
                loanDue(3, 1, "Due tomorrow"),
                loanDue(4, 3, "Due in three days"),
                loanDue(5, 30, "Plenty of time")));

        OverdueMonitorService.OverdueSnapshot snapshot = monitor.scanNow();

        assertEquals(2, snapshot.overdueCount());
        assertEquals(2, snapshot.dueSoonCount(), "due tomorrow and in three days");
        assertTrue(snapshot.hasOverdue());
    }

    @Test
    @DisplayName("the min-heap returns the most overdue loan first")
    void mostOverdueComesFirst() {
        OverdueMonitorService monitor = monitorOver(List.of(
                loanDue(1, -2, "Slightly late"),
                loanDue(2, -40, "Very late"),
                loanDue(3, -15, "Quite late")));

        List<Loan> mostOverdue = monitor.scanNow().mostOverdue();

        assertEquals(3, mostOverdue.size());
        assertEquals("Very late", mostOverdue.get(0).getBookTitle());
        assertEquals("Quite late", mostOverdue.get(1).getBookTitle());
        assertEquals("Slightly late", mostOverdue.get(2).getBookTitle());
    }

    @Test
    @DisplayName("the snapshot carries at most the five most urgent loans")
    void snapshotIsCappedAtFive() {
        List<Loan> manyOverdue = new ArrayList<>();
        for (int i = 1; i <= 12; i++) {
            manyOverdue.add(loanDue(i, -i, "Late " + i));
        }

        OverdueMonitorService.OverdueSnapshot snapshot = monitorOver(manyOverdue).scanNow();

        assertEquals(12, snapshot.overdueCount(), "every overdue loan is counted");
        assertEquals(5, snapshot.mostOverdue().size(), "but only five are carried for display");
        assertEquals("Late 12", snapshot.mostOverdue().get(0).getBookTitle());
    }

    @Test
    @DisplayName("nothing overdue -> an empty, well-formed snapshot")
    void handlesNothingOverdue() {
        OverdueMonitorService.OverdueSnapshot snapshot =
                monitorOver(List.of(loanDue(1, 10, "Fine"))).scanNow();

        assertEquals(0, snapshot.overdueCount());
        assertFalse(snapshot.hasOverdue());
        assertTrue(snapshot.mostOverdue().isEmpty());
    }

    @Test
    @DisplayName("a loan with no due date is skipped rather than crashing the scan")
    void toleratesMissingDueDate() {
        Loan incomplete = new Loan();
        incomplete.setLoanId(9);

        OverdueMonitorService.OverdueSnapshot snapshot =
                monitorOver(List.of(incomplete, loanDue(1, -5, "Late"))).scanNow();

        assertEquals(1, snapshot.overdueCount());
    }

    @Test
    @DisplayName("every registered listener is notified once per scan")
    void notifiesListeners() throws Exception {
        OverdueMonitorService monitor = monitorOver(List.of(loanDue(1, -5, "Late")));

        CountDownLatch notified = new CountDownLatch(2);
        AtomicInteger firstCount = new AtomicInteger();
        monitor.addListener(snapshot -> {
            firstCount.set(snapshot.overdueCount());
            notified.countDown();
        });
        monitor.addListener(snapshot -> notified.countDown());

        monitor.scanNow();

        assertTrue(notified.await(2, TimeUnit.SECONDS), "both listeners should have been called");
        assertEquals(1, firstCount.get());
    }

    @Test
    @DisplayName("a removed listener stops being notified")
    void removedListenerIsNotNotified() {
        OverdueMonitorService monitor = monitorOver(List.of(loanDue(1, -5, "Late")));

        AtomicInteger calls = new AtomicInteger();
        OverdueMonitorService.OverdueListener listener = snapshot -> calls.incrementAndGet();

        monitor.addListener(listener);
        monitor.scanNow();
        monitor.removeListener(listener);
        monitor.scanNow();

        assertEquals(1, calls.get());
    }

    @Test
    @DisplayName("a listener that throws does not stop the others being notified")
    void oneFailingListenerDoesNotBlockTheRest() {
        OverdueMonitorService monitor = monitorOver(List.of(loanDue(1, -5, "Late")));

        AtomicInteger healthyCalls = new AtomicInteger();
        monitor.addListener(snapshot -> {
            throw new IllegalStateException("this screen is broken");
        });
        monitor.addListener(snapshot -> healthyCalls.incrementAndGet());

        monitor.scanNow();

        assertEquals(1, healthyCalls.get());
    }

    @Test
    @DisplayName("a database failure leaves the previous snapshot in place")
    void failedScanKeepsLastGoodSnapshot() {
        LoanDAO loanDAO = mock(LoanDAO.class);
        when(loanDAO.findActive())
                .thenReturn(List.of(loanDue(1, -5, "Late")))
                .thenThrow(new com.librarysys.exception.DataAccessException("connection lost"));

        LoanService loanService = new LoanService(
                loanDAO, mock(BookDAO.class), mock(MemberDAO.class), 14, 5);
        OverdueMonitorService monitor = new OverdueMonitorService(loanService, 60);

        OverdueMonitorService.OverdueSnapshot good = monitor.scanNow();
        OverdueMonitorService.OverdueSnapshot afterFailure = monitor.scanNow();

        assertEquals(1, good.overdueCount());
        assertSame(good, afterFailure, "the failed scan returns the last good snapshot");
        assertSame(good, monitor.getLatestSnapshot());
        verify(loanDAO, times(2)).findActive();
    }

    @Test
    @DisplayName("the DAO is queried exactly once per scan")
    void queriesTheDaoOncePerScan() {
        LoanDAO loanDAO = mock(LoanDAO.class);
        when(loanDAO.findActive()).thenReturn(List.of());
        LoanService loanService = new LoanService(
                loanDAO, mock(BookDAO.class), mock(MemberDAO.class), 14, 5);
        OverdueMonitorService monitor = new OverdueMonitorService(loanService, 60);

        monitor.scanNow();
        monitor.scanNow();
        monitor.scanNow();

        verify(loanDAO, times(3)).findActive();
        verify(loanDAO, times(0)).findOverdue(any());
    }

    @Test
    @DisplayName("the scan interval is never allowed below five seconds")
    void scanIntervalHasAFloor() {
        LoanService loanService = new LoanService(
                mock(LoanDAO.class), mock(BookDAO.class), mock(MemberDAO.class), 14, 5);

        assertEquals(5, new OverdueMonitorService(loanService, 1).getScanIntervalSeconds());
        assertEquals(60, new OverdueMonitorService(loanService, 60).getScanIntervalSeconds());
    }
}
