package com.librarysys.view;

import com.librarysys.exception.LibraryException;
import com.librarysys.exception.ValidationException;

import javax.swing.JOptionPane;
import java.awt.Component;

/**
 * One place where failures and confirmations are turned into dialogs.
 *
 * <p>The controllers hand any {@link Throwable} to {@link #showError}, which
 * decides what the user should see. Application exceptions - the ones the system
 * anticipated - carry their own heading and a message written for a librarian,
 * so they are shown as-is. Anything else is an unanticipated defect: the user
 * gets a neutral apology and the stack trace goes to the console for
 * diagnosis, rather than a raw Java exception name appearing on screen.</p>
 */
public final class Dialogs {

    private Dialogs() {
    }

    /** Reports a failure, choosing the wording from the exception type. */
    public static void showError(Component parent, Throwable error) {
        Throwable cause = unwrap(error);

        if (cause instanceof ValidationException validation) {
            showMessage(parent, validation.getTitle(),
                    buildBulletList(validation.getErrors()), JOptionPane.WARNING_MESSAGE);
            return;
        }

        if (cause instanceof LibraryException known) {
            showMessage(parent, known.getTitle(), known.getMessage(), JOptionPane.WARNING_MESSAGE);
            return;
        }

        // Unexpected: log the full detail, show the user something calm.
        System.err.println("[error] unexpected failure: " + cause);
        cause.printStackTrace();
        showMessage(parent, "Unexpected Error",
                "Something went wrong that the application did not anticipate.\n\n"
                        + describe(cause) + "\n\n"
                        + "The technical detail has been written to the console.",
                JOptionPane.ERROR_MESSAGE);
    }

    public static void showInfo(Component parent, String title, String message) {
        showMessage(parent, title, message, JOptionPane.INFORMATION_MESSAGE);
    }

    public static void showSuccess(Component parent, String message) {
        showMessage(parent, "Done", message, JOptionPane.INFORMATION_MESSAGE);
    }

    /** Asks the user to confirm a destructive action. Defaults to "No". */
    public static boolean confirm(Component parent, String title, String question) {
        int choice = JOptionPane.showOptionDialog(
                parent, question, title,
                JOptionPane.YES_NO_OPTION, JOptionPane.QUESTION_MESSAGE, null,
                new Object[]{"Yes", "No"}, "No");
        return choice == JOptionPane.YES_OPTION;
    }

    private static void showMessage(Component parent, String title, String message, int type) {
        JOptionPane.showMessageDialog(parent, message, title, type);
    }

    private static String buildBulletList(java.util.List<String> items) {
        if (items.size() == 1) {
            return items.get(0);
        }
        StringBuilder builder = new StringBuilder("Please correct the following:\n\n");
        for (String item : items) {
            builder.append("  •  ").append(item).append('\n');
        }
        return builder.toString();
    }

    /**
     * Background work is delivered wrapped in the executor's own exception types;
     * the message a user needs is on the cause.
     */
    private static Throwable unwrap(Throwable error) {
        Throwable current = error;
        while (current != null
                && !(current instanceof LibraryException)
                && current.getCause() != null
                && current.getCause() != current) {
            current = current.getCause();
        }
        return current == null ? error : current;
    }

    private static String describe(Throwable error) {
        String message = error.getMessage();
        return message == null || message.isBlank()
                ? error.getClass().getSimpleName()
                : error.getClass().getSimpleName() + ": " + message;
    }
}
