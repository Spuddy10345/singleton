package com.librarysys.view.table;

import com.librarysys.model.entity.Loan;

import java.time.format.DateTimeFormatter;

/** Presents issued copies in the Loans screen. */
public class LoanTableModel extends AbstractEntityTableModel<Loan> {

    private static final String[] COLUMNS = {
            "Loan", "Title", "Member", "Issued", "Due", "Returned", "Status"
    };

    private static final DateTimeFormatter DATE = DateTimeFormatter.ofPattern("dd MMM yyyy");

    @Override
    protected String[] columnNames() {
        return COLUMNS;
    }

    @Override
    protected Object valueAt(Loan loan, int columnIndex) {
        return switch (columnIndex) {
            case 0 -> loan.getLoanId();
            case 1 -> loan.getBookTitle();
            case 2 -> loan.getMemberName();
            case 3 -> loan.getLoanDate() == null ? "-" : DATE.format(loan.getLoanDate());
            case 4 -> loan.getDueDate() == null ? "-" : DATE.format(loan.getDueDate());
            case 5 -> loan.getReturnDate() == null ? "-" : DATE.format(loan.getReturnDate());
            case 6 -> describeStatus(loan);
            default -> "";
        };
    }

    /** Overdue loans say how late they are, so the row speaks for itself. */
    private static String describeStatus(Loan loan) {
        if (loan.isReturned()) {
            return "Returned";
        }
        if (loan.isOverdue()) {
            long days = loan.getDaysOverdue();
            return "OVERDUE by " + days + (days == 1 ? " day" : " days");
        }
        long remaining = loan.getDaysRemaining();
        if (remaining == 0) {
            return "Due today";
        }
        return "Due in " + remaining + (remaining == 1 ? " day" : " days");
    }

    @Override
    public Class<?> getColumnClass(int columnIndex) {
        return columnIndex == 0 ? Integer.class : String.class;
    }
}
