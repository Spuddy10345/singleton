package com.librarysys.tools;

import com.librarysys.ApplicationContext;
import com.librarysys.view.HomeFrame;

import javax.imageio.ImageIO;
import javax.swing.JFrame;
import javax.swing.JTabbedPane;
import javax.swing.JTextField;
import javax.swing.SwingUtilities;
import java.awt.Component;
import java.awt.Container;
import java.awt.image.BufferedImage;
import java.io.File;
import java.nio.file.Path;

/**
 * Documentation tool: boots the real application and renders each screen to a PNG.
 *
 * <p>Run with:</p>
 * <pre>{@code mvn -q test-compile exec:java -Dexec.classpathScope=test \
 *     -Dexec.mainClass=com.librarysys.tools.ScreenshotCapture}</pre>
 *
 * <p>Images are written to {@code docs/screenshots/}. The frame is rendered with
 * {@link Component#printAll}, which draws the live component tree straight into
 * an image rather than photographing the display, so the output is
 * pixel-accurate, free of the desktop behind it, and needs no screen-recording
 * permission.</p>
 *
 * <p>It doubles as a start-up smoke test: it exercises the real database, the
 * real connection pool and every screen, and reports a non-zero exit code if any
 * of them fails to build.</p>
 */
public final class ScreenshotCapture {

    private static final Path OUTPUT_DIRECTORY = Path.of("docs", "screenshots");

    /** Time allowed for the background loads behind each screen to complete. */
    private static final long SETTLE_MILLIS = 2_500;

    private ScreenshotCapture() {
    }

    public static void main(String[] args) throws Exception {
        startWatchdog();

        File directory = OUTPUT_DIRECTORY.toFile();
        if (!directory.exists() && !directory.mkdirs()) {
            throw new IllegalStateException("Could not create " + directory);
        }

        System.out.println("[capture] starting the application...");
        HomeFrame.applyLookAndFeel();

        ApplicationContext context = new ApplicationContext();
        final HomeFrame[] holder = new HomeFrame[1];

        SwingUtilities.invokeAndWait(() -> {
            HomeFrame frame = new HomeFrame(context);
            frame.setSize(1360, 860);
            frame.setVisible(true);
            frame.warmUp();
            holder[0] = frame;
        });

        HomeFrame frame = holder[0];
        Thread.sleep(SETTLE_MILLIS * 2);

        JTabbedPane tabs = findTabbedPane(frame);
        if (tabs == null) {
            throw new IllegalStateException("No tabbed pane found in the frame");
        }

        for (int index = 0; index < tabs.getTabCount(); index++) {
            final int tabIndex = index;
            String title = tabs.getTitleAt(index);

            SwingUtilities.invokeAndWait(() -> tabs.setSelectedIndex(tabIndex));
            Thread.sleep(SETTLE_MILLIS);

            // Put the screen into a state worth photographing: a record loaded
            // into the edit form, a search actually performed, and so on.
            prepare(title, tabs.getComponentAt(index));
            Thread.sleep(SETTLE_MILLIS);

            String name = String.format("%02d-%s", index + 1,
                    title.toLowerCase().replace(' ', '-'));
            capture(frame, name);
        }

        // Finish on the first tab, which is the screen used as the "homepage" figure.
        SwingUtilities.invokeAndWait(() -> tabs.setSelectedIndex(0));
        Thread.sleep(SETTLE_MILLIS);
        capture(frame, "00-homepage");

        System.out.println("[capture] done - images written to " + OUTPUT_DIRECTORY.toAbsolutePath());
        context.shutdown();
        System.exit(0);
    }

    /**
     * Drives a screen into a representative state before it is photographed, so
     * the figures in the report show the features working rather than an empty
     * form.
     */
    private static void prepare(String tabTitle, Component screen) throws Exception {
        switch (tabTitle) {
            case "Catalogue", "Members" -> selectFirstRow(screen);

            case "Circulation" -> selectFirstRow(screen);

            case "Search" -> {
                // Type a prefix, let the Trie answer, then select a result so the
                // co-borrowing recommendations are populated too.
                JTextField field = find(screen, JTextField.class);
                if (field != null) {
                    SwingUtilities.invokeAndWait(() -> field.setText("clean"));
                    Thread.sleep(800);
                }
                selectFirstRow(screen);
            }

            default -> { /* the dashboard needs no preparation */ }
        }
    }

    private static void selectFirstRow(Component screen) throws Exception {
        javax.swing.JTable table = find(screen, javax.swing.JTable.class);
        if (table == null) {
            return;
        }
        SwingUtilities.invokeAndWait(() -> {
            if (table.getRowCount() > 0) {
                table.setRowSelectionInterval(0, 0);
            }
        });
    }

    /** Depth-first search for the first component of a given type. */
    private static <T extends Component> T find(Component root, Class<T> type) {
        if (type.isInstance(root)) {
            return type.cast(root);
        }
        if (root instanceof Container container) {
            for (Component child : container.getComponents()) {
                T found = find(child, type);
                if (found != null) {
                    return found;
                }
            }
        }
        return null;
    }

    /** Renders the live window into an image and writes it to disk. */
    private static void capture(JFrame frame, String name) throws Exception {
        BufferedImage image = new BufferedImage(
                frame.getWidth(), frame.getHeight(), BufferedImage.TYPE_INT_ARGB);

        SwingUtilities.invokeAndWait(() -> {
            var graphics = image.createGraphics();
            frame.printAll(graphics);
            graphics.dispose();
        });

        File output = OUTPUT_DIRECTORY.resolve(name + ".png").toFile();
        ImageIO.write(image, "png", output);
        System.out.println("[capture] " + output.getPath()
                + " (" + output.length() / 1024 + " KB)");
    }

    /**
     * Aborts the run if it stalls - most likely on a modal dialog waiting for a
     * click that a headless capture run will never receive - and prints every
     * thread's stack so the blockage can be identified.
     */
    private static void startWatchdog() {
        Thread watchdog = new Thread(() -> {
            try {
                Thread.sleep(120_000);
            } catch (InterruptedException e) {
                Thread.currentThread().interrupt();
                return;
            }
            System.err.println("[capture] TIMED OUT - dumping thread stacks");
            Thread.getAllStackTraces().forEach((thread, stack) -> {
                System.err.println("--- " + thread.getName() + " (" + thread.getState() + ")");
                for (StackTraceElement frame : stack) {
                    System.err.println("      at " + frame);
                }
            });
            System.err.flush();
            Runtime.getRuntime().halt(2);
        }, "capture-watchdog");
        watchdog.setDaemon(true);
        watchdog.start();
    }

    private static JTabbedPane findTabbedPane(Container container) {
        for (Component child : container.getComponents()) {
            if (child instanceof JTabbedPane tabbedPane) {
                return tabbedPane;
            }
            if (child instanceof Container nested) {
                JTabbedPane found = findTabbedPane(nested);
                if (found != null) {
                    return found;
                }
            }
        }
        return null;
    }
}
