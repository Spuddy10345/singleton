package com.librarysys.view;

import com.librarysys.controller.DashboardController;
import com.librarysys.model.entity.Loan;
import com.librarysys.service.OverdueMonitorService;

import javax.swing.BorderFactory;
import javax.swing.JButton;
import javax.swing.JLabel;
import javax.swing.JPanel;
import javax.swing.JTable;
import javax.swing.SwingUtilities;
import java.awt.BorderLayout;
import java.awt.Component;
import java.awt.Dimension;
import java.awt.FlowLayout;
import java.awt.GridLayout;
import java.time.format.DateTimeFormatter;
import java.util.List;

/**
 * The landing screen: headline figures, and the loans that need attention.
 *
 * <p>Also the visible face of the background {@link OverdueMonitorService}. The
 * panel registers as a listener and refreshes whenever a scan completes, so the
 * overdue count updates on its own without the librarian pressing anything. The
 * listener is invoked on the scheduler thread, so it marshals back onto the event
 * dispatch thread with {@link SwingUtilities#invokeLater} before touching a
 * component - the rule that keeps Swing safe under concurrency.</p>
 */
public class DashboardPanel extends GlassPanel {

    private static final DateTimeFormatter TIME = DateTimeFormatter.ofPattern("HH:mm:ss");

    private final DashboardController controller;
    private final OverdueMonitorService overdueMonitor;

    private final StatTile titlesTile = new StatTile("Titles", UITheme.INFO);
    private final StatTile membersTile = new StatTile("Members", UITheme.INFO);
    private final StatTile onLoanTile = new StatTile("On Loan", UITheme.ACCENT);
    private final StatTile overdueTile = new StatTile("Overdue", UITheme.DANGER);

    private final com.librarysys.view.table.LoanTableModel overdueModel =
            new com.librarysys.view.table.LoanTableModel();
    private final JTable overdueTable = new JTable(overdueModel);

    private final JLabel monitorLabel = UITheme.caption("Overdue monitor starting...");

    private final OverdueMonitorService.OverdueListener listener = this::onScanCompleted;

    public DashboardPanel(DashboardController controller, OverdueMonitorService overdueMonitor) {
        super(new BorderLayout(0, 14));
        this.controller = controller;
        this.overdueMonitor = overdueMonitor;
        setBorder(UITheme.padding(16, 16, 16, 16));

        add(buildHeader(), BorderLayout.NORTH);
        add(buildOverdueSection(), BorderLayout.CENTER);

        overdueMonitor.addListener(listener);
        refresh();
    }

    private JPanel buildHeader() {
        JPanel header = new JPanel(new BorderLayout(0, 12));
        header.setOpaque(false);

        JPanel titleRow = new JPanel(new BorderLayout());
        titleRow.setOpaque(false);
        titleRow.add(UITheme.heading("Today at a Glance"), BorderLayout.WEST);

        JButton refreshButton = UITheme.secondaryButton("Refresh");
        refreshButton.addActionListener(event -> {
            refresh();
            // Force an immediate scan rather than waiting for the next tick.
            com.librarysys.util.TaskExecutor.getInstance()
                    .runAsync(overdueMonitor::scanNow, ignored -> { }, error -> { });
        });
        JPanel right = new JPanel(new FlowLayout(FlowLayout.RIGHT, 8, 0));
        right.setOpaque(false);
        right.add(refreshButton);
        titleRow.add(right, BorderLayout.EAST);

        JPanel tiles = new JPanel(new GridLayout(1, 4, 12, 0));
        tiles.setOpaque(false);
        tiles.add(titlesTile);
        tiles.add(membersTile);
        tiles.add(onLoanTile);
        tiles.add(overdueTile);

        header.add(titleRow, BorderLayout.NORTH);
        header.add(tiles, BorderLayout.CENTER);
        return header;
    }

    private JPanel buildOverdueSection() {
        JPanel section = new JPanel(new BorderLayout(0, 8));
        section.setOpaque(false);

        JPanel headingRow = new JPanel(new BorderLayout());
        headingRow.setOpaque(false);
        headingRow.add(UITheme.heading("Overdue Loans"), BorderLayout.WEST);
        headingRow.add(monitorLabel, BorderLayout.EAST);

        UITheme.styleTable(overdueTable);
        overdueTable.setPreferredScrollableViewportSize(new Dimension(600, 220));

        section.add(headingRow, BorderLayout.NORTH);
        section.add(UITheme.scrollPane(overdueTable), BorderLayout.CENTER);
        return section;
    }

    /** Reloads the figures and the overdue list. */
    public void refresh() {
        controller.loadStatistics(statistics -> {
            titlesTile.setValue(statistics.titles(),
                    statistics.availableTitles() + " with copies free");
            membersTile.setValue(statistics.members(),
                    statistics.activeMembers() + " active");
            onLoanTile.setValue(statistics.activeLoans(), "copies out");
            overdueTile.setValue(statistics.overdueLoans(),
                    statistics.overdueLoans() == 0 ? "all on time" : "need chasing");
        }, error -> Dialogs.showError(this, error));

        controller.loadOverdue(overdueModel::setRows, error -> Dialogs.showError(this, error));
    }

    /**
     * Called by the background monitor thread after each scan. Hops onto the
     * event dispatch thread before touching any component.
     */
    private void onScanCompleted(OverdueMonitorService.OverdueSnapshot snapshot) {
        SwingUtilities.invokeLater(() -> {
            overdueTile.setValue(snapshot.overdueCount(),
                    snapshot.dueSoonCount() + " due within 3 days");
            overdueModel.setRows(snapshot.mostOverdue().isEmpty()
                    ? List.of() : snapshot.mostOverdue());
            monitorLabel.setText("Monitor: last scan " + TIME.format(snapshot.scannedAt())
                    + ", every " + overdueMonitor.getScanIntervalSeconds() + "s"
                    + (snapshot.hasOverdue() ? "" : " - nothing overdue"));
        });
    }

    /** Detaches from the monitor when the window closes. */
    public void dispose() {
        overdueMonitor.removeListener(listener);
    }

    /** Ensures the full overdue list is shown again when the tab is opened. */
    public void onShown() {
        refresh();
    }

    /** A single headline figure with a caption beneath it. */
    private static final class StatTile extends GlassPanel {

        private final JLabel valueLabel = new JLabel("-");
        private final JLabel captionLabel;
        private final JLabel detailLabel = UITheme.caption(" ");

        private StatTile(String caption, java.awt.Color accent) {
            super(new BorderLayout(0, 2), UITheme.CARD, 12);
            setBorder(BorderFactory.createEmptyBorder(14, 16, 14, 16));

            captionLabel = UITheme.caption(caption.toUpperCase());
            captionLabel.setForeground(accent);

            valueLabel.setFont(UITheme.STAT);
            valueLabel.setForeground(UITheme.TEXT);

            JPanel stack = new JPanel();
            stack.setLayout(new javax.swing.BoxLayout(stack, javax.swing.BoxLayout.Y_AXIS));
            stack.setOpaque(false);
            captionLabel.setAlignmentX(Component.LEFT_ALIGNMENT);
            valueLabel.setAlignmentX(Component.LEFT_ALIGNMENT);
            detailLabel.setAlignmentX(Component.LEFT_ALIGNMENT);
            stack.add(captionLabel);
            stack.add(valueLabel);
            stack.add(detailLabel);

            add(stack, BorderLayout.CENTER);
        }

        private void setValue(long value, String detail) {
            valueLabel.setText(String.valueOf(value));
            detailLabel.setText(detail);
        }
    }
}
