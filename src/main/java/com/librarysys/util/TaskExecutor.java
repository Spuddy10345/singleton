package com.librarysys.util;

import javax.swing.SwingUtilities;
import java.util.concurrent.Executors;
import java.util.concurrent.ScheduledExecutorService;
import java.util.concurrent.ThreadFactory;
import java.util.concurrent.ThreadPoolExecutor;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.function.Consumer;
import java.util.function.Supplier;

/**
 * Application-wide concurrency service (Singleton).
 *
 * <p>Swing is single-threaded: every component must be created and mutated on
 * the Event Dispatch Thread (EDT). Running a database query on the EDT freezes
 * the whole interface until the query returns. This class enforces the correct
 * split:</p>
 *
 * <pre>{@code
 * TaskExecutor.getInstance().runAsync(
 *         () -> bookService.findAll(),     // worker thread  - blocking JDBC call
 *         books -> table.setBooks(books),  // EDT            - update components
 *         error -> showError(error));      // EDT            - report failure
 * }</pre>
 *
 * <p>Two pools are maintained. A bounded fixed pool serves user-initiated work,
 * so a burst of clicks cannot spawn unbounded threads or exhaust the JDBC
 * connection pool; a small scheduled pool drives recurring background jobs such
 * as the overdue-loan monitor. Both use daemon threads, so an unfinished task
 * can never prevent the JVM from exiting.</p>
 */
public final class TaskExecutor {

    private static final class Holder {
        private static final TaskExecutor INSTANCE = new TaskExecutor();
    }

    private final ThreadPoolExecutor workerPool;
    private final ScheduledExecutorService scheduler;
    private final AtomicInteger activeTasks = new AtomicInteger();

    private TaskExecutor() {
        ThreadFactory workerFactory = namedDaemonFactory("library-worker-");
        int poolSize = Math.max(4, Runtime.getRuntime().availableProcessors());
        this.workerPool = (ThreadPoolExecutor) Executors.newFixedThreadPool(poolSize, workerFactory);
        this.scheduler = Executors.newScheduledThreadPool(2, namedDaemonFactory("library-scheduler-"));
    }

    public static TaskExecutor getInstance() {
        return Holder.INSTANCE;
    }

    /**
     * Runs {@code work} on a background thread and delivers the outcome on the EDT.
     *
     * <p>Exceptions are not allowed to escape onto the worker thread, where they
     * would be lost: anything thrown by {@code work} is captured and passed to
     * {@code onError}, again on the EDT, so the user always finds out what
     * happened.</p>
     *
     * @param work      blocking computation, executed off the EDT
     * @param onSuccess consumes the result, executed on the EDT
     * @param onError   consumes the failure, executed on the EDT
     */
    public <T> void runAsync(Supplier<T> work, Consumer<T> onSuccess, Consumer<Throwable> onError) {
        activeTasks.incrementAndGet();
        workerPool.execute(() -> {
            try {
                T result = work.get();
                SwingUtilities.invokeLater(() -> onSuccess.accept(result));
            } catch (Throwable t) {
                SwingUtilities.invokeLater(() -> onError.accept(t));
            } finally {
                activeTasks.decrementAndGet();
            }
        });
    }

    /** Fire-and-forget variant for work with no result, e.g. rebuilding a search index. */
    public void runAsync(Runnable work, Consumer<Throwable> onError) {
        runAsync(() -> {
            work.run();
            return null;
        }, ignored -> { }, onError);
    }

    /** Schedules a repeating background job (used by the overdue monitor). */
    public java.util.concurrent.ScheduledFuture<?> scheduleAtFixedRate(
            Runnable task, long initialDelay, long period, TimeUnit unit) {
        return scheduler.scheduleAtFixedRate(() -> {
            try {
                task.run();
            } catch (Throwable t) {
                // A scheduled task that throws is silently cancelled by the
                // executor, so failures are swallowed here deliberately after
                // being reported, keeping the schedule alive.
                System.err.println("[scheduler] background task failed: " + t.getMessage());
            }
        }, initialDelay, period, unit);
    }

    /** Number of user-initiated tasks currently queued or running (shown in the status bar). */
    public int getActiveTaskCount() {
        return activeTasks.get();
    }

    public int getPoolSize() {
        return workerPool.getCorePoolSize();
    }

    /** Orderly shutdown: stop accepting work, then give running tasks a moment to finish. */
    public void shutdown() {
        workerPool.shutdown();
        scheduler.shutdownNow();
        try {
            if (!workerPool.awaitTermination(3, TimeUnit.SECONDS)) {
                workerPool.shutdownNow();
            }
        } catch (InterruptedException e) {
            workerPool.shutdownNow();
            Thread.currentThread().interrupt();
        }
    }

    private static ThreadFactory namedDaemonFactory(String prefix) {
        AtomicInteger counter = new AtomicInteger(1);
        return runnable -> {
            Thread thread = new Thread(runnable, prefix + counter.getAndIncrement());
            thread.setDaemon(true);
            return thread;
        };
    }
}
