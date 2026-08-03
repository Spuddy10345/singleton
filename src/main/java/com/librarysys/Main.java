package com.librarysys;

import com.librarysys.exception.LibraryException;
import com.librarysys.util.DatabaseConnection;
import com.librarysys.view.Dialogs;
import com.librarysys.view.HomeFrame;

import javax.swing.JOptionPane;
import javax.swing.SwingUtilities;

/**
 * Application entry point.
 *
 * <p>Start-up runs in a deliberate order:</p>
 * <ol>
 *   <li>install a last-resort handler for any exception that escapes, so a defect
 *       produces a dialog and a logged stack trace rather than a silently dead
 *       window;</li>
 *   <li>apply the look and feel <em>before</em> any component is created;</li>
 *   <li>verify the database is reachable and fail fast with an explanation if it
 *       is not - there is nothing useful the application can do without it;</li>
 *   <li>build the object graph and show the window on the event dispatch
 *       thread;</li>
 *   <li>build the search index and co-borrowing graph in the background, so the
 *       window appears immediately.</li>
 * </ol>
 */
public final class Main {

    private Main() {
    }

    public static void main(String[] args) {
        installGlobalExceptionHandler();

        SwingUtilities.invokeLater(() -> {
            HomeFrame.applyLookAndFeel();

            if (!verifyDatabase()) {
                System.exit(1);
                return;
            }

            try {
                ApplicationContext context = new ApplicationContext();
                HomeFrame.launch(context);
            } catch (LibraryException e) {
                JOptionPane.showMessageDialog(null,
                        e.getMessage(), e.getTitle(), JOptionPane.ERROR_MESSAGE);
                System.exit(1);
            }
        });
    }

    /**
     * Confirms the database is reachable before the interface is built.
     *
     * <p>Failing here, with an explanation of how to fix it, is far better than
     * opening a window in which every button reports the same connection error.</p>
     */
    private static boolean verifyDatabase() {
        try {
            DatabaseConnection connection = DatabaseConnection.getInstance();
            if (connection.isHealthy()) {
                System.out.println("[startup] connected to " + connection.describeServer());
                return true;
            }
            showStartupFailure("The database did not respond.\n\n"
                    + "Check that MySQL is running:\n"
                    + "    brew services start mysql");
            return false;

        } catch (LibraryException e) {
            showStartupFailure(e.getMessage() + "\n\n"
                    + "If this is a first run, set the database up with:\n"
                    + "    ./db/setup.sh");
            return false;
        }
    }

    private static void showStartupFailure(String message) {
        System.err.println("[startup] " + message);
        JOptionPane.showMessageDialog(null, message,
                "Cannot Start " + HomeFrame.LIBRARY_NAME, JOptionPane.ERROR_MESSAGE);
    }

    /**
     * Catches anything that escapes an event handler or a worker thread.
     *
     * <p>Since Java 7 the event dispatch thread routes uncaught exceptions to the
     * default handler, so this single registration covers the interface and the
     * background pools alike - the outermost layer of the application's exception
     * handling strategy.</p>
     */
    private static void installGlobalExceptionHandler() {
        Thread.setDefaultUncaughtExceptionHandler((thread, error) -> {
            System.err.println("[uncaught] on thread '" + thread.getName() + "'");
            error.printStackTrace();
            SwingUtilities.invokeLater(() -> Dialogs.showError(null, error));
        });
    }
}
