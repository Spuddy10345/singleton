package com.librarysys.view.table;

import javax.swing.table.AbstractTableModel;
import java.util.ArrayList;
import java.util.List;

/**
 * Shared behaviour for the three list views (books, members, loans).
 *
 * <p>Each of them needs the same things: hold a list of entities, replace that
 * list when data is reloaded, and map a view row back to the entity behind it so
 * the form can be populated. Writing that three times would be duplication, so it
 * lives here once and the subclasses declare only their columns and how to read a
 * cell - an application of DRY, and of the Template Method pattern.</p>
 *
 * <p>Tables are read-only: edits go through the form and the service layer so
 * that validation and business rules cannot be bypassed by typing into a cell.</p>
 *
 * @param <T> the entity type displayed
 */
public abstract class AbstractEntityTableModel<T> extends AbstractTableModel {

    private List<T> rows = new ArrayList<>();

    /** Column headings, left to right. */
    protected abstract String[] columnNames();

    /** Reads one cell from one entity. */
    protected abstract Object valueAt(T entity, int columnIndex);

    /** Replaces every row and refreshes the table. */
    public void setRows(List<T> newRows) {
        this.rows = newRows == null ? new ArrayList<>() : new ArrayList<>(newRows);
        fireTableDataChanged();
    }

    /** The entity displayed on the given <em>model</em> row. */
    public T getRow(int rowIndex) {
        if (rowIndex < 0 || rowIndex >= rows.size()) {
            return null;
        }
        return rows.get(rowIndex);
    }

    public List<T> getRows() {
        return List.copyOf(rows);
    }

    public boolean isEmpty() {
        return rows.isEmpty();
    }

    @Override
    public int getRowCount() {
        return rows.size();
    }

    @Override
    public int getColumnCount() {
        return columnNames().length;
    }

    @Override
    public String getColumnName(int columnIndex) {
        return columnNames()[columnIndex];
    }

    @Override
    public Object getValueAt(int rowIndex, int columnIndex) {
        T entity = getRow(rowIndex);
        return entity == null ? null : valueAt(entity, columnIndex);
    }

    @Override
    public boolean isCellEditable(int rowIndex, int columnIndex) {
        return false;
    }
}
