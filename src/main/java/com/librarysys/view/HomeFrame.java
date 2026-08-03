package com.librarysys.view;

import com.librarysys.ApplicationContext;
import com.librarysys.util.DatabaseConnection;
import com.librarysys.util.TaskExecutor;

import javax.swing.BorderFactory;
import javax.swing.ImageIcon;
import javax.swing.JFrame;
import javax.swing.JLabel;
import javax.swing.JPanel;
import javax.swing.JTabbedPane;
import javax.swing.SwingUtilities;
import javax.swing.Timer;
import javax.swing.UIManager;
import java.awt.BorderLayout;
import java.awt.Dimension;
import java.awt.FlowLayout;
import java.awt.Image;
import java.awt.Toolkit;
import java.awt.event.WindowAdapter;
import java.awt.event.WindowEvent;
import java.net.URL;
import java.time.LocalTime;
import java.time.format.DateTimeFormatter;

/**
 * The application window - the homepage of the system.
 *
 * <p>Three things the brief asks for are set up here:</p>
 * <ol>
 *   <li><b>The window title</b> is set to the library's name, so the operating
 *       system's title bar and task switcher identify the application.</li>
 *   <li><b>The background image</b> is painted by {@link BackgroundPanel}, which
 *       is installed as the window's content pane; every screen is laid over it
 *       as a translucent card so the artwork stays visible.</li>
 *   <li><b>The five modules</b> - dashboard, catalogue, members, circulation and
 *       search - are presented as tabs of a single window.</li>
 * </ol>
 *
 * <p>The status bar along the foot reports the live state of the system: which
 * database server is connected, how many pooled connections are in use, how many
 * background tasks are running and how many loans are overdue. It is refreshed by
 * a Swing {@link Timer}, which fires on the event dispatch thread and is
 * therefore safe to read component state from.</p>
 */
public class HomeFrame extends JFrame {

    /** The library's name - shown in the title bar and the header. */
    public static final String LIBRARY_NAME = "Meridian Community Library";

    private static final String WINDOW_TITLE = LIBRARY_NAME + " - Management System";
    private static final DateTimeFormatter CLOCK = DateTimeFormatter.ofPattern("HH:mm:ss");

    private final ApplicationContext context;

    private final JLabel databaseStatusLabel = UITheme.caption("Connecting...");
    private final JLabel poolStatusLabel = UITheme.caption(" ");
    private final JLabel overdueStatusLabel = UITheme.caption(" ");
    private final JLabel clockLabel = UITheme.caption(" ");

    private final DashboardPanel dashboardPanel;
    private final BookPanel bookPanel;
    private final MemberPanel memberPanel;
    private final LoanPanel loanPanel;
    private final SearchPanel searchPanel;

    private final JTabbedPane tabs = new JTabbedPane();
    private Timer statusTimer;

    public HomeFrame(ApplicationContext context) {
        super(WINDOW_TITLE);
        this.context = context;

        // --- window basics ---
        setDefaultCloseOperation(JFrame.DO_NOTHING_ON_CLOSE);
        setMinimumSize(new Dimension(1120, 720));
        setPreferredSize(new Dimension(1360, 860));
        setIconImage(loadWindowIcon());

        // --- content pane: the background image ---
        BackgroundPanel background = new BackgroundPanel(new BorderLayout(0, 0));
        background.setBorder(UITheme.padding(0, 0, 0, 0));
        setContentPane(background);

        // --- screens ---
        dashboardPanel = new DashboardPanel(context.getDashboardController(),
                context.getOverdueMonitorService());
        bookPanel = new BookPanel(context.getBookController());
        memberPanel = new MemberPanel(context.getMemberController());
        loanPanel = new LoanPanel(context.getLoanController());
        searchPanel = new SearchPanel(context.getSearchController());

        background.add(buildHeader(), BorderLayout.NORTH);
        background.add(buildTabs(), BorderLayout.CENTER);
        background.add(buildStatusBar(), BorderLayout.SOUTH);

        if (!background.hasImage()) {
            databaseStatusLabel.setText("Background image not found - using a plain backdrop.");
        }

        installWindowClosingHandler();
        startStatusTimer();

        pack();
        setLocationRelativeTo(null);
    }

    // ------------------------------------------------------------------
    // Layout
    // ------------------------------------------------------------------

    private JPanel buildHeader() {
        JPanel header = new JPanel(new BorderLayout());
        header.setOpaque(false);
        header.setBorder(UITheme.padding(18, 22, 10, 22));

        JPanel titleStack = new JPanel();
        titleStack.setLayout(new javax.swing.BoxLayout(titleStack, javax.swing.BoxLayout.Y_AXIS));
        titleStack.setOpaque(false);

        JLabel title = new JLabel(LIBRARY_NAME);
        title.setFont(UITheme.TITLE);
        title.setForeground(UITheme.TEXT);

        JLabel subtitle = new JLabel("Catalogue, membership and circulation management");
        subtitle.setFont(UITheme.SUBTITLE);
        subtitle.setForeground(UITheme.TEXT_MUTED);

        titleStack.add(title);
        titleStack.add(subtitle);
        header.add(titleStack, BorderLayout.WEST);

        JPanel right = new JPanel(new FlowLayout(FlowLayout.RIGHT, 12, 6));
        right.setOpaque(false);
        right.add(databaseStatusLabel);
        header.add(right, BorderLayout.EAST);

        return header;
    }

    private JTabbedPane buildTabs() {
        tabs.setOpaque(false);
        tabs.setFont(UITheme.BODY_BOLD);
        tabs.setForeground(UITheme.TEXT);
        tabs.setBackground(new java.awt.Color(0, 0, 0, 0));
        tabs.setBorder(UITheme.padding(0, 16, 0, 16));

        tabs.addTab("Dashboard", dashboardPanel);
        tabs.addTab("Catalogue", bookPanel);
        tabs.addTab("Members", memberPanel);
        tabs.addTab("Circulation", loanPanel);
        tabs.addTab("Search", searchPanel);

        // The platform look and feel draws the selected tab as a light pill, on
        // which white text would be invisible. Supplying our own label for each
        // tab lets the colour follow the selection.
        for (int index = 0; index < tabs.getTabCount(); index++) {
            JLabel tabLabel = new JLabel(tabs.getTitleAt(index));
            tabLabel.setFont(UITheme.BODY_BOLD);
            tabLabel.setBorder(UITheme.padding(4, 10, 4, 10));
            tabs.setTabComponentAt(index, tabLabel);
        }
        tabs.addChangeListener(event -> updateTabLabelColours());
        updateTabLabelColours();

        // Refresh a screen when it is opened, so it never shows stale data.
        tabs.addChangeListener(event -> {
            java.awt.Component selected = tabs.getSelectedComponent();
            if (selected == dashboardPanel) {
                dashboardPanel.onShown();
            } else if (selected == bookPanel) {
                bookPanel.loadAll();
            } else if (selected == memberPanel) {
                memberPanel.loadAll();
            } else if (selected == loanPanel) {
                loanPanel.refreshPickers();
                loanPanel.reload();
            } else if (selected == searchPanel) {
                searchPanel.onShown();
            }
        });

        return tabs;
    }

    /** Dark text on the selected (light) tab, muted light text on the rest. */
    private void updateTabLabelColours() {
        for (int index = 0; index < tabs.getTabCount(); index++) {
            java.awt.Component component = tabs.getTabComponentAt(index);
            if (component instanceof JLabel label) {
                boolean selected = index == tabs.getSelectedIndex();
                label.setForeground(selected ? new java.awt.Color(0x14203A) : UITheme.TEXT);
            }
        }
    }

    private JPanel buildStatusBar() {
        JPanel bar = new JPanel(new BorderLayout());
        bar.setOpaque(false);
        bar.setBorder(BorderFactory.createCompoundBorder(
                BorderFactory.createMatteBorder(1, 0, 0, 0, UITheme.BORDER),
                UITheme.padding(8, 22, 10, 22)));

        JPanel left = new JPanel(new FlowLayout(FlowLayout.LEFT, 18, 0));
        left.setOpaque(false);
        left.add(poolStatusLabel);
        left.add(overdueStatusLabel);

        JPanel right = new JPanel(new FlowLayout(FlowLayout.RIGHT, 18, 0));
        right.setOpaque(false);
        right.add(clockLabel);

        bar.add(left, BorderLayout.WEST);
        bar.add(right, BorderLayout.EAST);
        return bar;
    }

    // ------------------------------------------------------------------
    // Lifecycle
    // ------------------------------------------------------------------

    /**
     * Builds the search index and co-borrowing graph in the background, then
     * starts the overdue monitor. Called once the window is on screen so the user
     * sees the interface immediately.
     */
    public void warmUp() {
        databaseStatusLabel.setText("Building search index...");
        context.warmUp(
                () -> {
                    databaseStatusLabel.setText("Connected: "
                            + DatabaseConnection.getInstance().describeServer());
                    searchPanel.updateStructureStats();
                    dashboardPanel.refresh();
                },
                error -> {
                    databaseStatusLabel.setText("Start-up problem - see the message.");
                    Dialogs.showError(this, error);
                });
    }

    /** Refreshes the live figures in the status bar once a second. */
    private void startStatusTimer() {
        statusTimer = new Timer(1000, event -> {
            DatabaseConnection pool = DatabaseConnection.getInstance();
            poolStatusLabel.setText("Pool: " + pool.getActiveConnections() + " active / "
                    + pool.getIdleConnections() + " idle of " + pool.getMaximumPoolSize()
                    + "   |   Background tasks: " + TaskExecutor.getInstance().getActiveTaskCount());

            var snapshot = context.getOverdueMonitorService().getLatestSnapshot();
            overdueStatusLabel.setText("Overdue: " + snapshot.overdueCount()
                    + "   |   Due soon: " + snapshot.dueSoonCount());
            overdueStatusLabel.setForeground(
                    snapshot.hasOverdue() ? UITheme.WARNING : UITheme.TEXT_MUTED);

            clockLabel.setText(CLOCK.format(LocalTime.now()));
        });
        statusTimer.start();
    }

    /** Confirms, then shuts the pools and the monitor down in order. */
    private void installWindowClosingHandler() {
        addWindowListener(new WindowAdapter() {
            @Override
            public void windowClosing(WindowEvent event) {
                if (!Dialogs.confirm(HomeFrame.this, "Close " + LIBRARY_NAME,
                        "Close the management system?")) {
                    return;
                }
                if (statusTimer != null) {
                    statusTimer.stop();
                }
                dashboardPanel.dispose();
                context.shutdown();
                dispose();
                System.exit(0);
            }
        });
    }

    /** Uses the background artwork as the window icon, when it is available. */
    private static Image loadWindowIcon() {
        URL resource = HomeFrame.class.getClassLoader()
                .getResource("images/library_background.png");
        if (resource != null) {
            return new ImageIcon(resource).getImage();
        }
        // A blank icon is better than a crash if the asset is missing.
        return Toolkit.getDefaultToolkit().createImage(new byte[0]);
    }

    /** Applies the platform look and feel, then the application's dark palette. */
    public static void applyLookAndFeel() {
        try {
            UIManager.setLookAndFeel(UIManager.getSystemLookAndFeelClassName());
        } catch (Exception e) {
            System.err.println("[view] falling back to the default look and feel: " + e.getMessage());
        }

        UIManager.put("Panel.background", UITheme.PANEL);
        UIManager.put("OptionPane.background", UITheme.PANEL);
        UIManager.put("OptionPane.messageForeground", UITheme.TEXT);
        UIManager.put("TabbedPane.selected", UITheme.CARD);
        UIManager.put("TabbedPane.contentAreaColor", UITheme.CARD);
        UIManager.put("TabbedPane.foreground", UITheme.TEXT);
        UIManager.put("ToolTip.background", UITheme.CARD);
        UIManager.put("ToolTip.foreground", UITheme.TEXT);
        UIManager.put("Table.background", UITheme.CARD);
        UIManager.put("Table.foreground", UITheme.TEXT);
        UIManager.put("TitledBorder.titleColor", UITheme.TEXT_MUTED);
        UIManager.put("ComboBox.background", UITheme.FIELD);
        UIManager.put("ComboBox.foreground", UITheme.TEXT);
        UIManager.put("ComboBox.selectionBackground", new java.awt.Color(0x2E4A6C));
        UIManager.put("ComboBox.selectionForeground", java.awt.Color.WHITE);
    }

    /** Shows the window on the event dispatch thread and kicks off the warm-up. */
    public static HomeFrame launch(ApplicationContext context) {
        HomeFrame frame = new HomeFrame(context);
        frame.setVisible(true);
        SwingUtilities.invokeLater(frame::warmUp);
        return frame;
    }
}
