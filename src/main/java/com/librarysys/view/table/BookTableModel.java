package com.librarysys.view.table;

import com.librarysys.model.entity.Book;

/** Presents the catalogue in the Books screen. */
public class BookTableModel extends AbstractEntityTableModel<Book> {

    private static final String[] COLUMNS = {
            "ID", "ISBN", "Title", "Author", "Category", "Year", "Available", "Total"
    };

    @Override
    protected String[] columnNames() {
        return COLUMNS;
    }

    @Override
    protected Object valueAt(Book book, int columnIndex) {
        return switch (columnIndex) {
            case 0 -> book.getBookId();
            case 1 -> book.getIsbn();
            case 2 -> book.getTitle();
            case 3 -> book.getAuthor();
            case 4 -> book.getCategory();
            case 5 -> book.getPublishedYear() == null ? "-" : book.getPublishedYear();
            case 6 -> book.getAvailableCopies();
            case 7 -> book.getTotalCopies();
            default -> "";
        };
    }

    /** Declared so the sorter orders identifiers and counts numerically, not as text. */
    @Override
    public Class<?> getColumnClass(int columnIndex) {
        return switch (columnIndex) {
            case 0, 6, 7 -> Integer.class;
            default -> String.class;
        };
    }
}
