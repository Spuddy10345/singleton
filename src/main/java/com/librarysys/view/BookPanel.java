package com.librarysys.view;

import com.librarysys.controller.BookController;
import com.librarysys.model.entity.Book;
import com.librarysys.util.Validator;
import com.librarysys.view.table.BookTableModel;

import javax.swing.JButton;
import javax.swing.JLabel;
import javax.swing.JPanel;
import javax.swing.JTable;
import javax.swing.JTextField;
import javax.swing.ListSelectionModel;
import javax.swing.SwingConstants;
import java.awt.BorderLayout;
import java.awt.Component;
import java.awt.Dimension;
import java.awt.FlowLayout;
import java.awt.GridBagConstraints;
import java.awt.GridBagLayout;
import java.awt.Insets;
import java.util.List;

/**
 * The Books screen: the catalogue list plus the four CRUD actions required by the
 * brief - Add Record, Update Record, Delete Record and Search Record.
 *
 * <p>This class is pure View. It contains no SQL and holds no DAO; every button
 * calls a method on {@link BookController}, which performs the work on a
 * background thread and calls back with either a result or a failure. The two
 * callbacks passed to each controller method are the only path back into the
 * screen, which keeps the layers cleanly separated.</p>
 */
public class BookPanel extends GlassPanel {

    private final BookController controller;

    private final BookTableModel tableModel = new BookTableModel();
    private final JTable table = new JTable(tableModel);

    private final JTextField searchField = UITheme.textField(24);
    private final JTextField isbnField = UITheme.textField(18);
    private final JTextField titleField = UITheme.textField(28);
    private final JTextField authorField = UITheme.textField(22);
    private final JTextField categoryField = UITheme.textField(18);
    private final JTextField yearField = UITheme.textField(8);
    private final JTextField copiesField = UITheme.textField(6);

    private final JButton addButton = UITheme.primaryButton("Add Record");
    private final JButton updateButton = UITheme.secondaryButton("Update Record");
    private final JButton deleteButton = UITheme.dangerButton("Delete Record");
    private final JButton clearButton = UITheme.secondaryButton("Clear Form");

    private final JLabel statusLabel = UITheme.caption("Ready.");

    /** The record currently loaded into the form, or {@code null} when adding. */
    private Integer selectedBookId;

    public BookPanel(BookController controller) {
        super(new BorderLayout(0, 12));
        this.controller = controller;
        setBorder(UITheme.padding(16, 16, 16, 16));

        add(buildSearchBar(), BorderLayout.NORTH);
        add(buildTable(), BorderLayout.CENTER);
        add(buildForm(), BorderLayout.SOUTH);

        wireActions();
        setFormMode(false);
        loadAll();
    }

    // ------------------------------------------------------------------
    // Layout
    // ------------------------------------------------------------------

    private JPanel buildSearchBar() {
        JPanel bar = new JPanel(new BorderLayout(10, 0));
        bar.setOpaque(false);

        JLabel heading = UITheme.heading("Catalogue");
        bar.add(heading, BorderLayout.WEST);

        JPanel controls = new JPanel(new FlowLayout(FlowLayout.RIGHT, 8, 0));
        controls.setOpaque(false);

        searchField.setToolTipText("Search by title, author, ISBN or category");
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

        // Identifiers and counts are narrow; titles need the room.
        UITheme.applyColumnWidths(table, 55, 140, 280, 180, 150, 60, 80, 60);

        return UITheme.scrollPane(table);
    }

    private JPanel buildForm() {
        JPanel form = new JPanel(new GridBagLayout());
        form.setOpaque(false);
        form.setBorder(UITheme.titledBorder("Book Details"));

        GridBagConstraints constraints = new GridBagConstraints();
        constraints.insets = new Insets(5, 6, 5, 6);
        constraints.anchor = GridBagConstraints.WEST;
        constraints.fill = GridBagConstraints.HORIZONTAL;

        addField(form, constraints, 0, 0, "ISBN *", isbnField, 1);
        addField(form, constraints, 2, 0, "Title *", titleField, 3);

        addField(form, constraints, 0, 1, "Author *", authorField, 1);
        addField(form, constraints, 2, 1, "Category *", categoryField, 1);
        addField(form, constraints, 4, 1, "Year", yearField, 1);

        addField(form, constraints, 0, 2, "Total copies *", copiesField, 1);

        // --- action row ---
        JPanel actions = new JPanel(new FlowLayout(FlowLayout.RIGHT, 8, 0));
        actions.setOpaque(false);
        actions.add(clearButton);
        actions.add(deleteButton);
        actions.add(updateButton);
        actions.add(addButton);

        constraints.gridx = 2;
        constraints.gridy = 2;
        constraints.gridwidth = 4;
        constraints.weightx = 1;
        form.add(actions, constraints);

        constraints.gridx = 0;
        constraints.gridy = 3;
        constraints.gridwidth = 6;
        statusLabel.setHorizontalAlignment(SwingConstants.LEFT);
        form.add(statusLabel, constraints);

        return form;
    }

    /** Adds a caption/field pair at a grid position. Keeps the form code short (DRY). */
    private void addField(JPanel form, GridBagConstraints constraints,
                          int gridX, int gridY, String caption, JTextField field, int span) {
        constraints.gridx = gridX;
        constraints.gridy = gridY;
        constraints.gridwidth = 1;
        constraints.weightx = 0;
        form.add(UITheme.caption(caption), constraints);

        constraints.gridx = gridX + 1;
        constraints.gridwidth = span;
        constraints.weightx = span;
        field.setPreferredSize(new Dimension(field.getPreferredSize().width, 30));
        form.add(field, constraints);
    }

    // ------------------------------------------------------------------
    // Actions
    // ------------------------------------------------------------------

    private void wireActions() {
        addButton.addActionListener(event -> performAdd());
        updateButton.addActionListener(event -> performUpdate());
        deleteButton.addActionListener(event -> performDelete());
        clearButton.addActionListener(event -> clearForm());
    }

    /** Read: loads every title. */
    public void loadAll() {
        setStatus("Loading catalogue...");
        controller.loadAll(books -> {
            tableModel.setRows(books);
            setStatus(books.size() + " titles in the catalogue.");
        }, this::reportError);
    }

    /** Search Record: substring match across title, author, ISBN and category. */
    private void performSearch() {
        String keyword = searchField.getText();
        setStatus("Searching...");
        controller.search(keyword, books -> {
            tableModel.setRows(books);
            clearSelection();
            if (books.isEmpty()) {
                setStatus("No titles match '" + keyword.trim() + "'.");
            } else {
                setStatus(books.size() + " " + (books.size() == 1 ? "match" : "matches")
                        + " for '" + keyword.trim() + "'.");
            }
        }, this::reportError);
    }

    /** Add Record: inserts a new title. */
    private void performAdd() {
        Book book;
        try {
            book = readForm();
        } catch (RuntimeException e) {
            reportError(e);
            return;
        }
        book.setBookId(0);

        setStatus("Saving...");
        controller.addBook(book, saved -> {
            setStatus("Added '" + saved.getTitle() + "' (id " + saved.getBookId() + ").");
            clearForm();
            loadAll();
        }, this::reportError);
    }

    /** Update Record: saves changes to the selected title. */
    private void performUpdate() {
        if (selectedBookId == null) {
            Dialogs.showInfo(this, "Nothing Selected",
                    "Select a title in the list before choosing Update Record.");
            return;
        }
        Book book;
        try {
            book = readForm();
        } catch (RuntimeException e) {
            reportError(e);
            return;
        }
        book.setBookId(selectedBookId);

        setStatus("Saving...");
        controller.updateBook(book, saved -> {
            setStatus("Updated '" + saved.getTitle() + "'.");
            loadAll();
        }, this::reportError);
    }

    /** Delete Record: removes the selected title after confirmation. */
    private void performDelete() {
        if (selectedBookId == null) {
            Dialogs.showInfo(this, "Nothing Selected",
                    "Select a title in the list before choosing Delete Record.");
            return;
        }
        String title = titleField.getText().trim();
        boolean confirmed = Dialogs.confirm(this, "Delete Record",
                "Permanently delete '" + title + "' from the catalogue?\n"
                        + "Its loan history will be removed with it.");
        if (!confirmed) {
            setStatus("Delete cancelled.");
            return;
        }

        int bookId = selectedBookId;
        setStatus("Deleting...");
        controller.deleteBook(bookId, () -> {
            setStatus("Deleted '" + title + "'.");
            clearForm();
            loadAll();
        }, this::reportError);
    }

    // ------------------------------------------------------------------
    // Form handling
    // ------------------------------------------------------------------

    /** Builds a {@link Book} from the form. Field-level parsing errors surface here. */
    private Book readForm() {
        Book book = new Book();
        book.setIsbn(isbnField.getText().trim());
        book.setTitle(titleField.getText().trim());
        book.setAuthor(authorField.getText().trim());
        book.setCategory(categoryField.getText().trim());
        book.setPublishedYear(Validator.parseOptionalInt(yearField.getText(), "Publication year"));
        book.setTotalCopies(Validator.parseRequiredInt(copiesField.getText(), "Total copies"));
        return book;
    }

    private void onRowSelected() {
        int viewRow = table.getSelectedRow();
        if (viewRow < 0) {
            return;
        }
        Book book = tableModel.getRow(table.convertRowIndexToModel(viewRow));
        if (book == null) {
            return;
        }
        selectedBookId = book.getBookId();
        isbnField.setText(book.getIsbn());
        titleField.setText(book.getTitle());
        authorField.setText(book.getAuthor());
        categoryField.setText(book.getCategory());
        yearField.setText(book.getPublishedYear() == null ? "" : String.valueOf(book.getPublishedYear()));
        copiesField.setText(String.valueOf(book.getTotalCopies()));
        setFormMode(true);
        setStatus("Editing '" + book.getTitle() + "' - "
                + book.getAvailableCopies() + " of " + book.getTotalCopies() + " on the shelf.");
    }

    private void clearForm() {
        clearSelection();
        isbnField.setText("");
        titleField.setText("");
        authorField.setText("");
        categoryField.setText("");
        yearField.setText("");
        copiesField.setText("1");
        isbnField.requestFocusInWindow();
        setStatus("Form cleared - ready to add a new title.");
    }

    private void clearSelection() {
        selectedBookId = null;
        table.clearSelection();
        setFormMode(false);
    }

    /** Update and Delete only make sense once a record is selected. */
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
