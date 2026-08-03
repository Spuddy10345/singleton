package com.librarysys.view;

import com.librarysys.controller.LoanController;
import com.librarysys.model.entity.Book;
import com.librarysys.model.entity.Loan;
import com.librarysys.model.entity.Member;
import com.librarysys.view.table.LoanTableModel;

import javax.swing.DefaultComboBoxModel;
import javax.swing.JButton;
import javax.swing.JComboBox;
import javax.swing.JLabel;
import javax.swing.JPanel;
import javax.swing.JTable;
import javax.swing.ListSelectionModel;
import java.awt.BorderLayout;
import java.awt.Component;
import java.awt.FlowLayout;
import java.util.List;

/**
 * The Loans screen: issuing copies, recording returns, and reviewing what is out.
 *
 * <p>The issue action is the one place in the interface where two members of
 * staff can genuinely collide, so the outcome is reported precisely: if a
 * concurrent transaction took the last copy first, the service throws and the
 * message explains exactly that rather than silently failing.</p>
 */
public class LoanPanel extends GlassPanel {

    /** Which set of loans the table is showing. */
    private enum View { ACTIVE, OVERDUE, ALL }

    private final LoanController controller;

    private final LoanTableModel tableModel = new LoanTableModel();
    private final JTable table = new JTable(tableModel);

    private final JComboBox<Book> bookCombo = UITheme.comboBox(new Book[0]);
    private final JComboBox<Member> memberCombo = UITheme.comboBox(new Member[0]);

    private final JButton issueButton = UITheme.primaryButton("Issue Loan");
    private final JButton returnButton = UITheme.successButton("Record Return");

    private final JButton activeButton = UITheme.secondaryButton("On Loan");
    private final JButton overdueButton = UITheme.secondaryButton("Overdue");
    private final JButton allButton = UITheme.secondaryButton("Full History");

    private final JLabel statusLabel = UITheme.caption("Ready.");

    private View currentView = View.ACTIVE;
    private Integer selectedLoanId;

    public LoanPanel(LoanController controller) {
        super(new BorderLayout(0, 12));
        this.controller = controller;
        setBorder(UITheme.padding(16, 16, 16, 16));

        add(buildIssueBar(), BorderLayout.NORTH);
        add(buildTable(), BorderLayout.CENTER);
        add(buildFooter(), BorderLayout.SOUTH);

        issueButton.addActionListener(event -> performIssue());
        returnButton.addActionListener(event -> performReturn());
        activeButton.addActionListener(event -> show(View.ACTIVE));
        overdueButton.addActionListener(event -> show(View.OVERDUE));
        allButton.addActionListener(event -> show(View.ALL));

        returnButton.setEnabled(false);
        refreshPickers();
        show(View.ACTIVE);
    }

    private JPanel buildIssueBar() {
        JPanel wrapper = new JPanel(new BorderLayout(10, 8));
        wrapper.setOpaque(false);
        wrapper.add(UITheme.heading("Circulation"), BorderLayout.NORTH);

        JPanel bar = new JPanel(new FlowLayout(FlowLayout.LEFT, 8, 4));
        bar.setOpaque(false);
        bar.setBorder(UITheme.titledBorder("Issue a Copy"));

        bookCombo.setPreferredSize(new java.awt.Dimension(340, 30));
        memberCombo.setPreferredSize(new java.awt.Dimension(240, 30));

        bar.add(UITheme.caption("Title:"));
        bar.add(bookCombo);
        bar.add(UITheme.caption("Member:"));
        bar.add(memberCombo);
        bar.add(issueButton);

        JButton refreshButton = UITheme.secondaryButton("Refresh Lists");
        refreshButton.addActionListener(event -> {
            refreshPickers();
            reload();
        });
        bar.add(refreshButton);

        wrapper.add(bar, BorderLayout.CENTER);
        return wrapper;
    }

    private Component buildTable() {
        UITheme.styleTable(table);
        table.setSelectionMode(ListSelectionModel.SINGLE_SELECTION);
        table.getSelectionModel().addListSelectionListener(event -> {
            if (event.getValueIsAdjusting()) {
                return;
            }
            int viewRow = table.getSelectedRow();
            Loan loan = viewRow < 0 ? null : tableModel.getRow(table.convertRowIndexToModel(viewRow));
            if (loan == null) {
                selectedLoanId = null;
                returnButton.setEnabled(false);
                return;
            }
            selectedLoanId = loan.getLoanId();
            // Only an open loan can be returned.
            returnButton.setEnabled(!loan.isReturned());
            statusLabel.setText(loan.isReturned()
                    ? "'" + loan.getBookTitle() + "' was returned on " + loan.getReturnDate() + "."
                    : "'" + loan.getBookTitle() + "' is with " + loan.getMemberName()
                            + ", due " + loan.getDueDate() + ".");
        });

        UITheme.applyColumnWidths(table, 60, 300, 190, 130, 130, 130, 170);
        return UITheme.scrollPane(table);
    }

    private JPanel buildFooter() {
        JPanel footer = new JPanel(new BorderLayout(10, 6));
        footer.setOpaque(false);

        JPanel filters = new JPanel(new FlowLayout(FlowLayout.LEFT, 8, 0));
        filters.setOpaque(false);
        filters.add(UITheme.caption("Show:"));
        filters.add(activeButton);
        filters.add(overdueButton);
        filters.add(allButton);

        JPanel actions = new JPanel(new FlowLayout(FlowLayout.RIGHT, 8, 0));
        actions.setOpaque(false);
        actions.add(returnButton);

        footer.add(filters, BorderLayout.WEST);
        footer.add(actions, BorderLayout.EAST);
        footer.add(statusLabel, BorderLayout.SOUTH);
        return footer;
    }

    // ------------------------------------------------------------------
    // Actions
    // ------------------------------------------------------------------

    /** Reloads the pickers with titles that have a copy free and with all members. */
    public void refreshPickers() {
        controller.loadAvailableBooks(books -> {
            bookCombo.setModel(new DefaultComboBoxModel<>(books.toArray(new Book[0])));
            if (books.isEmpty()) {
                statusLabel.setText("Every copy in the library is currently on loan.");
            }
        }, this::reportError);

        controller.loadMembers(members -> memberCombo.setModel(
                new DefaultComboBoxModel<>(members.toArray(new Member[0]))), this::reportError);
    }

    private void show(View view) {
        currentView = view;
        reload();
    }

    /** Reloads the table for the current filter. */
    public void reload() {
        selectedLoanId = null;
        returnButton.setEnabled(false);
        statusLabel.setText("Loading...");

        switch (currentView) {
            case ACTIVE -> controller.loadActive(loans -> {
                tableModel.setRows(loans);
                statusLabel.setText(loans.size() + " " + (loans.size() == 1 ? "copy is" : "copies are")
                        + " currently on loan.");
            }, this::reportError);

            case OVERDUE -> controller.loadOverdue(loans -> {
                tableModel.setRows(loans);
                statusLabel.setText(loans.isEmpty()
                        ? "Nothing is overdue."
                        : loans.size() + " overdue " + (loans.size() == 1 ? "loan" : "loans") + ".");
            }, this::reportError);

            case ALL -> controller.loadHistory(loans -> {
                tableModel.setRows(loans);
                statusLabel.setText(loans.size() + " loans in the full history.");
            }, this::reportError);
        }
    }

    private void performIssue() {
        Book book = (Book) bookCombo.getSelectedItem();
        Member member = (Member) memberCombo.getSelectedItem();

        if (book == null || member == null) {
            Dialogs.showInfo(this, "Cannot Issue",
                    "Choose both a title and a member before issuing a copy.");
            return;
        }

        issueButton.setEnabled(false);
        statusLabel.setText("Issuing...");
        controller.issueLoan(book.getBookId(), member.getMemberId(), loan -> {
            issueButton.setEnabled(true);
            statusLabel.setText("Issued '" + loan.getBookTitle() + "' to " + loan.getMemberName()
                    + " - due back " + loan.getDueDate() + ".");
            refreshPickers();
            reload();
        }, error -> {
            issueButton.setEnabled(true);
            reportError(error);
        });
    }

    private void performReturn() {
        if (selectedLoanId == null) {
            Dialogs.showInfo(this, "Nothing Selected",
                    "Select a loan in the list before recording a return.");
            return;
        }

        int loanId = selectedLoanId;
        returnButton.setEnabled(false);
        statusLabel.setText("Recording return...");
        controller.returnLoan(loanId, loan -> {
            statusLabel.setText("'" + loan.getBookTitle() + "' returned"
                    + (loan.getDaysOverdue() > 0 ? " (" + loan.getDaysOverdue() + " days late)" : "") + ".");
            refreshPickers();
            reload();
        }, error -> {
            returnButton.setEnabled(true);
            reportError(error);
        });
    }

    private void reportError(Throwable error) {
        statusLabel.setText("Action failed.");
        Dialogs.showError(this, error);
    }
}
