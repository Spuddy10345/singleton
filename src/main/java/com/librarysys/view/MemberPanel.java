package com.librarysys.view;

import com.librarysys.controller.MemberController;
import com.librarysys.exception.ValidationException;
import com.librarysys.model.entity.Member;
import com.librarysys.model.entity.MemberStatus;
import com.librarysys.view.table.MemberTableModel;

import javax.swing.JButton;
import javax.swing.JComboBox;
import javax.swing.JLabel;
import javax.swing.JPanel;
import javax.swing.JTable;
import javax.swing.JTextField;
import javax.swing.ListSelectionModel;
import java.awt.BorderLayout;
import java.awt.Component;
import java.awt.Dimension;
import java.awt.FlowLayout;
import java.awt.GridBagConstraints;
import java.awt.GridBagLayout;
import java.awt.Insets;
import java.time.LocalDate;
import java.time.format.DateTimeParseException;

/**
 * The Members screen: registration, amendment, removal and search for borrowers.
 *
 * <p>Structurally identical to {@link BookPanel} - view only, all work delegated
 * to {@link MemberController} - which keeps the two screens consistent for anyone
 * reading or maintaining the code.</p>
 */
public class MemberPanel extends GlassPanel {

    private final MemberController controller;

    private final MemberTableModel tableModel = new MemberTableModel();
    private final JTable table = new JTable(tableModel);

    private final JTextField searchField = UITheme.textField(24);
    private final JTextField membershipField = UITheme.textField(14);
    private final JTextField nameField = UITheme.textField(24);
    private final JTextField emailField = UITheme.textField(26);
    private final JTextField phoneField = UITheme.textField(16);
    private final JTextField joinDateField = UITheme.textField(12);
    private final JComboBox<MemberStatus> statusCombo = UITheme.comboBox(MemberStatus.values());

    private final JButton addButton = UITheme.primaryButton("Add Record");
    private final JButton updateButton = UITheme.secondaryButton("Update Record");
    private final JButton deleteButton = UITheme.dangerButton("Delete Record");
    private final JButton clearButton = UITheme.secondaryButton("Clear Form");

    private final JLabel statusLabel = UITheme.caption("Ready.");

    private Integer selectedMemberId;

    public MemberPanel(MemberController controller) {
        super(new BorderLayout(0, 12));
        this.controller = controller;
        setBorder(UITheme.padding(16, 16, 16, 16));

        add(buildSearchBar(), BorderLayout.NORTH);
        add(buildTable(), BorderLayout.CENTER);
        add(buildForm(), BorderLayout.SOUTH);

        addButton.addActionListener(event -> performAdd());
        updateButton.addActionListener(event -> performUpdate());
        deleteButton.addActionListener(event -> performDelete());
        clearButton.addActionListener(event -> clearForm());

        setFormMode(false);
        loadAll();
    }

    private JPanel buildSearchBar() {
        JPanel bar = new JPanel(new BorderLayout(10, 0));
        bar.setOpaque(false);
        bar.add(UITheme.heading("Members"), BorderLayout.WEST);

        JPanel controls = new JPanel(new FlowLayout(FlowLayout.RIGHT, 8, 0));
        controls.setOpaque(false);

        searchField.setToolTipText("Search by name, membership number or email address");
        JButton searchButton = UITheme.primaryButton("Search Record");
        JButton showAllButton = UITheme.secondaryButton("Show All");

        searchButton.addActionListener(event -> performSearch());
        searchField.addActionListener(event -> performSearch());
        showAllButton.addActionListener(event -> {
            searchField.setText("");
            loadAll();
        });

        controls.add(UITheme.caption("Find:"));
        controls.add(searchField);
        controls.add(searchButton);
        controls.add(showAllButton);
        bar.add(controls, BorderLayout.EAST);
        return bar;
    }

    private Component buildTable() {
        UITheme.styleTable(table);
        table.setSelectionMode(ListSelectionModel.SINGLE_SELECTION);
        table.getSelectionModel().addListSelectionListener(event -> {
            if (!event.getValueIsAdjusting()) {
                onRowSelected();
            }
        });

        UITheme.applyColumnWidths(table, 55, 140, 210, 260, 150, 130, 110);
        return UITheme.scrollPane(table);
    }

    private JPanel buildForm() {
        JPanel form = new JPanel(new GridBagLayout());
        form.setOpaque(false);
        form.setBorder(UITheme.titledBorder("Member Details"));

        GridBagConstraints constraints = new GridBagConstraints();
        constraints.insets = new Insets(5, 6, 5, 6);
        constraints.anchor = GridBagConstraints.WEST;
        constraints.fill = GridBagConstraints.HORIZONTAL;

        addField(form, constraints, 0, 0, "Membership no. *", membershipField);
        addField(form, constraints, 2, 0, "Full name *", nameField);
        addField(form, constraints, 4, 0, "Email *", emailField);

        addField(form, constraints, 0, 1, "Phone", phoneField);
        addField(form, constraints, 2, 1, "Joined (yyyy-mm-dd)", joinDateField);

        constraints.gridx = 4;
        constraints.gridy = 1;
        constraints.gridwidth = 1;
        constraints.weightx = 0;
        form.add(UITheme.caption("Status"), constraints);
        constraints.gridx = 5;
        constraints.weightx = 1;
        form.add(statusCombo, constraints);

        JPanel actions = new JPanel(new FlowLayout(FlowLayout.RIGHT, 8, 0));
        actions.setOpaque(false);
        actions.add(clearButton);
        actions.add(deleteButton);
        actions.add(updateButton);
        actions.add(addButton);

        constraints.gridx = 2;
        constraints.gridy = 2;
        constraints.gridwidth = 4;
        form.add(actions, constraints);

        constraints.gridx = 0;
        constraints.gridy = 3;
        constraints.gridwidth = 6;
        form.add(statusLabel, constraints);
        return form;
    }

    private void addField(JPanel form, GridBagConstraints constraints,
                          int gridX, int gridY, String caption, JTextField field) {
        constraints.gridx = gridX;
        constraints.gridy = gridY;
        constraints.gridwidth = 1;
        constraints.weightx = 0;
        form.add(UITheme.caption(caption), constraints);

        constraints.gridx = gridX + 1;
        constraints.weightx = 1;
        field.setPreferredSize(new Dimension(field.getPreferredSize().width, 30));
        form.add(field, constraints);
    }

    // ------------------------------------------------------------------
    // Actions
    // ------------------------------------------------------------------

    public void loadAll() {
        setStatus("Loading members...");
        controller.loadAll(members -> {
            tableModel.setRows(members);
            setStatus(members.size() + " registered members.");
        }, this::reportError);
    }

    private void performSearch() {
        String keyword = searchField.getText();
        setStatus("Searching...");
        controller.search(keyword, members -> {
            tableModel.setRows(members);
            clearSelection();
            setStatus(members.isEmpty()
                    ? "No members match '" + keyword.trim() + "'."
                    : members.size() + " " + (members.size() == 1 ? "match" : "matches") + " found.");
        }, this::reportError);
    }

    private void performAdd() {
        Member member;
        try {
            member = readForm();
        } catch (RuntimeException e) {
            reportError(e);
            return;
        }
        member.setMemberId(0);

        setStatus("Saving...");
        controller.addMember(member, saved -> {
            setStatus("Registered " + saved.getFullName() + " (" + saved.getMembershipNo() + ").");
            clearForm();
            loadAll();
        }, this::reportError);
    }

    private void performUpdate() {
        if (selectedMemberId == null) {
            Dialogs.showInfo(this, "Nothing Selected",
                    "Select a member in the list before choosing Update Record.");
            return;
        }
        Member member;
        try {
            member = readForm();
        } catch (RuntimeException e) {
            reportError(e);
            return;
        }
        member.setMemberId(selectedMemberId);

        setStatus("Saving...");
        controller.updateMember(member, saved -> {
            setStatus("Updated " + saved.getFullName() + ".");
            loadAll();
        }, this::reportError);
    }

    private void performDelete() {
        if (selectedMemberId == null) {
            Dialogs.showInfo(this, "Nothing Selected",
                    "Select a member in the list before choosing Delete Record.");
            return;
        }
        String name = nameField.getText().trim();
        if (!Dialogs.confirm(this, "Delete Record",
                "Permanently remove " + name + " from the membership register?")) {
            setStatus("Delete cancelled.");
            return;
        }

        int memberId = selectedMemberId;
        setStatus("Deleting...");
        controller.deleteMember(memberId, () -> {
            setStatus("Removed " + name + ".");
            clearForm();
            loadAll();
        }, this::reportError);
    }

    // ------------------------------------------------------------------
    // Form handling
    // ------------------------------------------------------------------

    private Member readForm() {
        Member member = new Member();
        member.setMembershipNo(membershipField.getText().trim());
        member.setFullName(nameField.getText().trim());
        member.setEmail(emailField.getText().trim());
        member.setPhone(phoneField.getText().trim());
        member.setStatus((MemberStatus) statusCombo.getSelectedItem());

        String joinDate = joinDateField.getText().trim();
        if (joinDate.isEmpty()) {
            member.setJoinDate(LocalDate.now());
        } else {
            try {
                member.setJoinDate(LocalDate.parse(joinDate));
            } catch (DateTimeParseException e) {
                throw new ValidationException(
                        "Join date must be written as yyyy-mm-dd, for example " + LocalDate.now() + ".");
            }
        }
        return member;
    }

    private void onRowSelected() {
        int viewRow = table.getSelectedRow();
        if (viewRow < 0) {
            return;
        }
        Member member = tableModel.getRow(table.convertRowIndexToModel(viewRow));
        if (member == null) {
            return;
        }
        selectedMemberId = member.getMemberId();
        membershipField.setText(member.getMembershipNo());
        nameField.setText(member.getFullName());
        emailField.setText(member.getEmail());
        phoneField.setText(member.getPhone() == null ? "" : member.getPhone());
        joinDateField.setText(member.getJoinDate() == null ? "" : member.getJoinDate().toString());
        statusCombo.setSelectedItem(member.getStatus());
        setFormMode(true);
        setStatus("Editing " + member.getFullName() + ".");
    }

    private void clearForm() {
        clearSelection();
        nameField.setText("");
        emailField.setText("");
        phoneField.setText("");
        joinDateField.setText(LocalDate.now().toString());
        statusCombo.setSelectedItem(MemberStatus.ACTIVE);

        // Offer the next number in sequence so staff do not have to invent one.
        controller.suggestMembershipNumber(
                membershipField::setText,
                error -> membershipField.setText(""));
        setStatus("Form cleared - ready to register a new member.");
    }

    private void clearSelection() {
        selectedMemberId = null;
        table.clearSelection();
        setFormMode(false);
    }

    private void setFormMode(boolean recordSelected) {
        updateButton.setEnabled(recordSelected);
        deleteButton.setEnabled(recordSelected);
        addButton.setEnabled(!recordSelected);
    }

    private void setStatus(String message) {
        statusLabel.setText(message);
    }

    private void reportError(Throwable error) {
        setStatus("Action failed.");
        Dialogs.showError(this, error);
    }
}
