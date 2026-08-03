package com.librarysys.view;

import javax.swing.BorderFactory;
import javax.swing.JButton;
import javax.swing.JComboBox;
import javax.swing.JLabel;
import javax.swing.JScrollPane;
import javax.swing.JTable;
import javax.swing.JTextField;
import javax.swing.SwingConstants;
import javax.swing.border.Border;
import javax.swing.table.JTableHeader;
import java.awt.Color;
import java.awt.Cursor;
import java.awt.Dimension;
import java.awt.Font;
import java.awt.Graphics;
import java.awt.Graphics2D;
import java.awt.RenderingHints;
import java.awt.event.MouseAdapter;
import java.awt.event.MouseEvent;

/**
 * Single source of truth for the look of the interface.
 *
 * <p>Every colour, font and component style used by the five screens is defined
 * here once. Without it each panel would repeat its own {@code setBackground} and
 * {@code setFont} calls and the application would drift out of visual
 * consistency as it grew - a straightforward application of the DRY principle to
 * the presentation layer. Restyling the whole application means editing this one
 * class.</p>
 */
public final class UITheme {

    // ---- Palette -----------------------------------------------------
    /**
     * Translucent charcoal laid over the background artwork. The alpha is chosen
     * to keep the bookshelves visible while giving white text enough contrast to
     * meet a comfortable reading ratio.
     */
    public static final Color OVERLAY = new Color(11, 17, 32, 150);
    public static final Color PANEL = new Color(20, 29, 48, 212);
    public static final Color CARD = new Color(28, 39, 61, 225);
    /** Alternate table row, one shade lighter, to help the eye track across a wide row. */
    public static final Color CARD_ALT = new Color(34, 46, 71, 225);
    public static final Color FIELD = new Color(38, 50, 74);
    public static final Color BORDER = new Color(62, 78, 108);

    public static final Color TEXT = new Color(0xF2F5FA);
    public static final Color TEXT_MUTED = new Color(0xA7B4C9);

    public static final Color ACCENT = new Color(0xE0A33E);
    public static final Color ACCENT_DARK = new Color(0xC2882A);
    public static final Color SUCCESS = new Color(0x3FA46A);
    public static final Color DANGER = new Color(0xC4483F);
    public static final Color WARNING = new Color(0xD9812B);
    public static final Color INFO = new Color(0x4A83C4);

    // ---- Typography --------------------------------------------------
    private static final String FAMILY = pickFamily();

    public static final Font TITLE = new Font(FAMILY, Font.BOLD, 26);
    public static final Font SUBTITLE = new Font(FAMILY, Font.PLAIN, 14);
    public static final Font HEADING = new Font(FAMILY, Font.BOLD, 16);
    public static final Font BODY = new Font(FAMILY, Font.PLAIN, 13);
    public static final Font BODY_BOLD = new Font(FAMILY, Font.BOLD, 13);
    public static final Font SMALL = new Font(FAMILY, Font.PLAIN, 11);
    public static final Font MONO = new Font(Font.MONOSPACED, Font.PLAIN, 12);
    public static final Font STAT = new Font(FAMILY, Font.BOLD, 30);

    private UITheme() {
    }

    /** Prefers the platform UI font, falling back to a font that always exists. */
    private static String pickFamily() {
        String[] preferred = {"SF Pro Text", "Helvetica Neue", "Segoe UI", "Dialog"};
        java.util.List<String> available = java.util.Arrays.asList(
                java.awt.GraphicsEnvironment.getLocalGraphicsEnvironment()
                        .getAvailableFontFamilyNames());
        for (String family : preferred) {
            if (available.contains(family)) {
                return family;
            }
        }
        return Font.SANS_SERIF;
    }

    // ------------------------------------------------------------------
    // Component factories
    // ------------------------------------------------------------------

    /** A flat, rounded button that lightens on hover. */
    public static JButton button(String text, Color fill) {
        JButton button = new JButton(text) {
            @Override
            protected void paintComponent(Graphics graphics) {
                Graphics2D g = (Graphics2D) graphics.create();
                g.setRenderingHint(RenderingHints.KEY_ANTIALIASING, RenderingHints.VALUE_ANTIALIAS_ON);
                Color background = getModel().isPressed() ? fill.darker()
                        : getModel().isRollover() ? fill.brighter() : fill;
                if (!isEnabled()) {
                    background = new Color(fill.getRed(), fill.getGreen(), fill.getBlue(), 90);
                }
                g.setColor(background);
                g.fillRoundRect(0, 0, getWidth(), getHeight(), 10, 10);
                g.dispose();
                super.paintComponent(graphics);
            }
        };
        button.setFont(BODY_BOLD);
        button.setForeground(Color.WHITE);
        button.setContentAreaFilled(false);
        button.setFocusPainted(false);
        button.setBorder(BorderFactory.createEmptyBorder(9, 18, 9, 18));
        button.setCursor(Cursor.getPredefinedCursor(Cursor.HAND_CURSOR));
        button.addMouseListener(new MouseAdapter() {
            @Override
            public void mouseEntered(MouseEvent event) {
                button.repaint();
            }

            @Override
            public void mouseExited(MouseEvent event) {
                button.repaint();
            }
        });
        return button;
    }

    public static JButton primaryButton(String text) {
        JButton button = button(text, ACCENT);
        button.setForeground(new Color(0x1A1206));
        return button;
    }

    public static JButton secondaryButton(String text) {
        return button(text, new Color(0x3A4C6E));
    }

    public static JButton dangerButton(String text) {
        return button(text, DANGER);
    }

    public static JButton successButton(String text) {
        return button(text, SUCCESS);
    }

    /** A label in the standard body style. */
    public static JLabel label(String text) {
        JLabel label = new JLabel(text);
        label.setFont(BODY);
        label.setForeground(TEXT);
        return label;
    }

    /** A dimmer label, used for field captions and hints. */
    public static JLabel caption(String text) {
        JLabel label = new JLabel(text);
        label.setFont(SMALL);
        label.setForeground(TEXT_MUTED);
        return label;
    }

    public static JLabel heading(String text) {
        JLabel label = new JLabel(text);
        label.setFont(HEADING);
        label.setForeground(TEXT);
        return label;
    }

    public static JTextField textField(int columns) {
        JTextField field = new JTextField(columns);
        styleField(field);
        return field;
    }

    public static void styleField(JTextField field) {
        field.setFont(BODY);
        field.setBackground(FIELD);
        field.setForeground(TEXT);
        field.setCaretColor(ACCENT);
        field.setBorder(BorderFactory.createCompoundBorder(
                BorderFactory.createLineBorder(BORDER, 1, true),
                BorderFactory.createEmptyBorder(6, 9, 6, 9)));
    }

    public static <T> JComboBox<T> comboBox(T[] items) {
        JComboBox<T> combo = new JComboBox<>(items);
        combo.setFont(BODY);
        combo.setBackground(FIELD);
        combo.setForeground(TEXT);
        combo.setBorder(BorderFactory.createLineBorder(BORDER, 1, true));

        // The macOS look and feel paints the closed combo with its own colours
        // and ignores setForeground, which left light text on a light button.
        // Supplying a renderer puts both the closed value and the popup rows
        // under the application's control.
        combo.setRenderer(new javax.swing.DefaultListCellRenderer() {
            @Override
            public java.awt.Component getListCellRendererComponent(
                    javax.swing.JList<?> list, Object value, int index,
                    boolean isSelected, boolean cellHasFocus) {

                super.getListCellRendererComponent(list, value, index, isSelected, cellHasFocus);
                setFont(BODY);
                setOpaque(true);
                setBorder(BorderFactory.createEmptyBorder(3, 8, 3, 8));
                setBackground(isSelected ? new Color(0x2E4A6C) : FIELD);
                setForeground(isSelected ? Color.WHITE : TEXT);
                return this;
            }
        });
        return combo;
    }

    /** Applies the dark table styling used by every list in the application. */
    public static void styleTable(JTable table) {
        table.setFont(BODY);
        table.setForeground(TEXT);
        table.setBackground(CARD);
        table.setRowHeight(28);
        table.setShowGrid(false);
        table.setIntercellSpacing(new Dimension(0, 0));
        table.setSelectionBackground(new Color(0x2E4A6C));
        table.setSelectionForeground(Color.WHITE);
        table.setFillsViewportHeight(true);
        table.setAutoCreateRowSorter(true);
        table.setOpaque(false);

        // Cells are padded and striped here rather than in each screen, so every
        // table in the application reads the same way.
        table.setDefaultRenderer(Object.class, new PaddedCellRenderer(SwingConstants.LEFT));
        table.setDefaultRenderer(Integer.class, new PaddedCellRenderer(SwingConstants.RIGHT));

        JTableHeader header = table.getTableHeader();
        header.setFont(BODY_BOLD);
        header.setBackground(new Color(0x22304C));
        header.setForeground(TEXT_MUTED);
        header.setBorder(BorderFactory.createMatteBorder(0, 0, 1, 0, BORDER));
        header.setReorderingAllowed(false);
        header.setPreferredSize(new Dimension(header.getPreferredSize().width, 32));
    }

    /**
     * Sets preferred column widths, and caps the narrow ones so that identifier
     * and count columns cannot stretch into the text beside them when the table
     * is resized.
     */
    public static void applyColumnWidths(JTable table, int... widths) {
        for (int column = 0; column < widths.length && column < table.getColumnCount(); column++) {
            javax.swing.table.TableColumn tableColumn = table.getColumnModel().getColumn(column);
            tableColumn.setPreferredWidth(widths[column]);
            if (widths[column] <= 90) {
                tableColumn.setMaxWidth(widths[column] + 30);
                tableColumn.setMinWidth(Math.min(48, widths[column]));
            }
        }
    }

    /** Wraps a table in a scroll pane styled to match. */
    public static JScrollPane scrollPane(java.awt.Component content) {
        JScrollPane scrollPane = new JScrollPane(content);
        scrollPane.setBorder(BorderFactory.createLineBorder(BORDER, 1, true));
        scrollPane.getViewport().setBackground(CARD);
        scrollPane.setBackground(CARD);
        scrollPane.getVerticalScrollBar().setUnitIncrement(16);
        return scrollPane;
    }

    /** A titled border in the application palette. */
    public static Border titledBorder(String title) {
        return BorderFactory.createCompoundBorder(
                BorderFactory.createTitledBorder(
                        BorderFactory.createLineBorder(BORDER, 1, true),
                        title,
                        javax.swing.border.TitledBorder.LEFT,
                        javax.swing.border.TitledBorder.TOP,
                        BODY_BOLD,
                        TEXT_MUTED),
                BorderFactory.createEmptyBorder(10, 12, 12, 12));
    }

    public static Border padding(int top, int left, int bottom, int right) {
        return BorderFactory.createEmptyBorder(top, left, bottom, right);
    }

    /**
     * Table cell renderer that adds breathing room either side of the text and
     * stripes alternate rows.
     *
     * <p>Without the padding, a right-aligned identifier sits flush against the
     * next column and the two values read as one - which is exactly what the
     * first build of the interface looked like.</p>
     */
    private static final class PaddedCellRenderer extends javax.swing.table.DefaultTableCellRenderer {

        private PaddedCellRenderer(int alignment) {
            setHorizontalAlignment(alignment);
        }

        @Override
        public java.awt.Component getTableCellRendererComponent(
                JTable table, Object value, boolean isSelected, boolean hasFocus,
                int row, int column) {

            super.getTableCellRendererComponent(table, value, isSelected, hasFocus, row, column);
            setBorder(BorderFactory.createEmptyBorder(0, 10, 0, 10));
            setFont(BODY);

            if (isSelected) {
                setBackground(table.getSelectionBackground());
                setForeground(Color.WHITE);
            } else {
                setBackground(row % 2 == 0 ? CARD : CARD_ALT);
                setForeground(TEXT);
            }
            // An overdue row states its own urgency, so colour it accordingly.
            if (value instanceof String text && text.startsWith("OVERDUE") && !isSelected) {
                setForeground(DANGER);
            }
            return this;
        }
    }
}
