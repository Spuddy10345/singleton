package com.librarysys.service;

import com.librarysys.model.entity.Loan;
import com.librarysys.util.TaskExecutor;

import java.time.LocalDate;
import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.Objects;
import java.util.PriorityQueue;
import java.util.concurrent.CopyOnWriteArrayList;
import java.util.concurrent.ScheduledFuture;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicReference;

/**
 * Background monitor for overdue loans - the application's recurring concurrent
 * task.
 *
 * <p>A librarian should not have to press "refresh" to discover that a book has
 * become overdue. A scheduled task on the shared {@link TaskExecutor} re-scans
 * the loans table at a configurable interval, entirely off the event dispatch
 * thread, and publishes a snapshot to whichever screens are listening. The
 * interface stays responsive throughout: the scan competes for a pooled
 * connection like any other query and never blocks the user.</p>
 *
 * <h3>Data structure: a binary min-heap</h3>
 * <p>The status bar and dashboard only ever show the few <em>most</em> overdue
 * loans, not all of them. Sorting the whole result set to show three rows costs
 * O(n log n); pushing every loan into a {@link PriorityQueue} - a binary
 * min-heap ordered by due date - and polling k times costs O(n + k log n), and
 * the heap keeps the earliest due date at the root for free. It is the natural
 * structure for "give me the k most urgent items" and complements the Trie and
 * the graph used elsewhere.</p>
 *
 * <h3>Thread safety</h3>
 * <p>The most recent snapshot is held in an {@link AtomicReference} so a reader
 * on the event dispatch thread always sees a complete, internally consistent
 * object. Listeners live in a {@link CopyOnWriteArrayList} so screens can
 * register and deregister while a scan is in flight. Listeners are invoked on the
 * scheduler thread - a Swing listener must therefore marshal back to the EDT,
 * which the views do.</p>
 */
public class OverdueMonitorService {

    /** The result of one scan. Immutable, so it can be shared across threads freely. */
    public record OverdueSnapshot(int overdueCount,
                                  int dueSoonCount,
                                  List<Loan> mostOverdue,
                                  LocalDateTime scannedAt) {

        public static OverdueSnapshot empty() {
            return new OverdueSnapshot(0, 0, List.of(), LocalDateTime.now());
        }

        public boolean hasOverdue() {
            return overdueCount > 0;
        }
    }

    /** Notified after every scan. Implementations must not block. */
    @FunctionalInterface
    public interface OverdueListener {
        void onScanCompleted(OverdueSnapshot snapshot);
    }

    /** A loan due within this many days counts as "due soon". */
    private static final int DUE_SOON_DAYS = 3;

    /** How many of the most urgent loans the snapshot carries. */
    private static final int TOP_N = 5;

    private final LoanService loanService;
    private final int scanIntervalSeconds;
    private final List<OverdueListener> listeners = new CopyOnWriteArrayList<>();
    private final AtomicReference<OverdueSnapshot> latest =
            new AtomicReference<>(OverdueSnapshot.empty());

    private volatile ScheduledFuture<?> scheduledScan;

    public OverdueMonitorService(LoanService loanService, int scanIntervalSeconds) {
        this.loanService = Objects.requireNonNull(loanService, "loanService");
        this.scanIntervalSeconds = Math.max(5, scanIntervalSeconds);
    }

    /** Starts the recurring scan. The first runs almost immediately. */
    public synchronized void start() {
        if (scheduledScan != null && !scheduledScan.isCancelled()) {
            return;
        }
        scheduledScan = TaskExecutor.getInstance().scheduleAtFixedRate(
                this::scanNow, 2, scanIntervalSeconds, TimeUnit.SECONDS);
    }

    /** Stops the recurring scan; called when the window closes. */
    public synchronized void stop() {
        if (scheduledScan != null) {
            scheduledScan.cancel(false);
            scheduledScan = null;
        }
    }

    public boolean isRunning() {
        ScheduledFuture<?> current = scheduledScan;
        return current != null && !current.isCancelled();
    }

    /**
     * Performs one scan immediately, on the calling thread.
     *
     * <p>Called by the scheduler, and directly by the "Refresh" action. Failures
     * are contained: a scan that cannot reach the database logs and returns the
     * previous snapshot rather than killing the schedule.</p>
     */
    public OverdueSnapshot scanNow() {
        try {
            LocalDate today = LocalDate.now();
            List<Loan> active = loanService.findActive();

            // Min-heap ordered by due date: the root is always the most overdue.
            PriorityQueue<Loan> byUrgency =
                    new PriorityQueue<>(Comparator.comparing(Loan::getDueDate));

            int overdue = 0;
            int dueSoon = 0;
            for (Loan loan : active) {
                if (loan.getDueDate() == null) {
                    continue;
                }
                if (loan.isOverdueOn(today)) {
                    overdue++;
                    byUrgency.offer(loan);
                } else if (!loan.getDueDate().isAfter(today.plusDays(DUE_SOON_DAYS))) {
                    dueSoon++;
                }
            }

            List<Loan> mostOverdue = new ArrayList<>(Math.min(TOP_N, byUrgency.size()));
            for (int i = 0; i < TOP_N && !byUrgency.isEmpty(); i++) {
                mostOverdue.add(byUrgency.poll());
            }

            OverdueSnapshot snapshot =
                    new OverdueSnapshot(overdue, dueSoon, List.copyOf(mostOverdue), LocalDateTime.now());
            latest.set(snapshot);
            notifyListeners(snapshot);
            return snapshot;

        } catch (RuntimeException e) {
            // Never let a failed scan cancel the schedule.
            System.err.println("[overdue-monitor] scan failed: " + e.getMessage());
            return latest.get();
        }
    }

    public OverdueSnapshot getLatestSnapshot() {
        return latest.get();
    }

    public void addListener(OverdueListener listener) {
        if (listener != null) {
            listeners.add(listener);
        }
    }

    public void removeListener(OverdueListener listener) {
        listeners.remove(listener);
    }

    public int getScanIntervalSeconds() {
        return scanIntervalSeconds;
    }

    private void notifyListeners(OverdueSnapshot snapshot) {
        for (OverdueListener listener : listeners) {
            try {
                listener.onScanCompleted(snapshot);
            } catch (RuntimeException e) {
                // One misbehaving screen must not stop the others being updated.
                System.err.println("[overdue-monitor] listener failed: " + e.getMessage());
            }
        }
    }
}
