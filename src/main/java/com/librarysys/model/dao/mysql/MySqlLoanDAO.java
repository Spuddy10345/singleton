package com.librarysys.model.dao.mysql;

import com.librarysys.exception.BusinessRuleException;
import com.librarysys.exception.DataAccessException;
import com.librarysys.exception.EntityNotFoundException;
import com.librarysys.model.dao.LoanDAO;
import com.librarysys.model.entity.Loan;
import com.librarysys.model.entity.LoanStatus;

import java.sql.Connection;
import java.sql.PreparedStatement;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.sql.Statement;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;

/**
 * MySQL implementation of {@link LoanDAO}.
 *
 * <p>This is the concurrency-critical DAO. Issuing a copy is not one statement
 * but three - check availability, decrement the stock count, insert the loan -
 * and a library has several counter staff working at once. Without protection,
 * two librarians issuing the last copy of a title at the same instant would both
 * read {@code available_copies = 1}, both pass the check, and both decrement,
 * leaving {@code -1} copies and two loans against one physical book.</p>
 *
 * <p>{@link #issue} prevents that with a database transaction plus a pessimistic
 * row lock:</p>
 *
 * <ol>
 *   <li>{@code setAutoCommit(false)} opens a transaction, so the three
 *       statements commit together or not at all (atomicity).</li>
 *   <li>{@code SELECT ... FOR UPDATE} takes an exclusive InnoDB lock on that
 *       book's row. A second transaction reaching the same statement blocks until
 *       the first commits, then re-reads the <em>updated</em> count and correctly
 *       finds no copies left.</li>
 *   <li>Any failure triggers {@code rollback()}, so a half-issued loan cannot
 *       survive.</li>
 * </ol>
 *
 * <p>{@code LoanServiceConcurrencyIT} demonstrates this: twenty threads race to
 * borrow a single-copy title and exactly one succeeds.</p>
 */
public class MySqlLoanDAO extends AbstractMySqlDAO implements LoanDAO {

    /** Loan columns plus the joined display fields. */
    private static final String SELECT_JOINED =
            "SELECT l.loan_id, l.book_id, l.member_id, l.loan_date, l.due_date, "
                    + "l.return_date, l.status, b.title AS book_title, m.full_name AS member_name "
                    + "FROM loans l "
                    + "JOIN books b   ON b.book_id   = l.book_id "
                    + "JOIN members m ON m.member_id = l.member_id ";

    private static final RowMapper<Loan> MAPPER = resultSet -> {
        Loan loan = new Loan();
        loan.setLoanId(resultSet.getInt("loan_id"));
        loan.setBookId(resultSet.getInt("book_id"));
        loan.setMemberId(resultSet.getInt("member_id"));
        loan.setLoanDate(getNullableDate(resultSet, "loan_date"));
        loan.setDueDate(getNullableDate(resultSet, "due_date"));
        loan.setReturnDate(getNullableDate(resultSet, "return_date"));
        loan.setStatus(LoanStatus.fromDatabase(resultSet.getString("status")));
        loan.setBookTitle(resultSet.getString("book_title"));
        loan.setMemberName(resultSet.getString("member_name"));
        return loan;
    };

    @Override
    public List<Loan> findAll() {
        return queryList(SELECT_JOINED + "ORDER BY l.loan_date DESC, l.loan_id DESC",
                StatementBinder.NONE, MAPPER, "loading loans");
    }

    @Override
    public List<Loan> findActive() {
        return queryList(SELECT_JOINED + "WHERE l.status = 'ON_LOAN' ORDER BY l.due_date",
                StatementBinder.NONE, MAPPER, "loading active loans");
    }

    @Override
    public List<Loan> findOverdue(LocalDate asOf) {
        return queryList(SELECT_JOINED + "WHERE l.status = 'ON_LOAN' AND l.due_date < ? ORDER BY l.due_date",
                statement -> statement.setDate(1, toSqlDate(asOf)),
                MAPPER, "loading overdue loans");
    }

    @Override
    public List<Loan> findByMember(int memberId) {
        return queryList(SELECT_JOINED + "WHERE l.member_id = ? ORDER BY l.loan_date DESC",
                statement -> statement.setInt(1, memberId),
                MAPPER, "loading the loan history for member " + memberId);
    }

    @Override
    public Optional<Loan> findById(int loanId) {
        return querySingle(SELECT_JOINED + "WHERE l.loan_id = ?",
                statement -> statement.setInt(1, loanId),
                MAPPER, "loading loan " + loanId);
    }

    // ------------------------------------------------------------------
    // Transactional operations
    // ------------------------------------------------------------------

    @Override
    public int issue(int bookId, int memberId, LocalDate loanDate, LocalDate dueDate) {
        Connection connection = null;
        try {
            connection = connection();
            connection.setAutoCommit(false);

            // (1) Exclusive row lock. Any concurrent transaction attempting the
            //     same SELECT ... FOR UPDATE on this book waits here.
            int available;
            int total;
            try (PreparedStatement lock = connection.prepareStatement(
                    "SELECT available_copies, total_copies FROM books WHERE book_id = ? FOR UPDATE")) {
                lock.setInt(1, bookId);
                try (ResultSet resultSet = lock.executeQuery()) {
                    if (!resultSet.next()) {
                        throw new EntityNotFoundException("Book", bookId);
                    }
                    available = resultSet.getInt("available_copies");
                    total = resultSet.getInt("total_copies");
                }
            }

            // (2) Availability is re-checked while holding the lock, so the value
            //     read here cannot be stale.
            if (available <= 0) {
                throw new BusinessRuleException(
                        "All " + total + " copies of this title are currently on loan.");
            }

            // (3) Decrement stock and record the loan inside the same transaction.
            try (PreparedStatement decrement = connection.prepareStatement(
                    "UPDATE books SET available_copies = available_copies - 1 WHERE book_id = ?")) {
                decrement.setInt(1, bookId);
                decrement.executeUpdate();
            }

            int loanId;
            try (PreparedStatement insert = connection.prepareStatement(
                    "INSERT INTO loans (book_id, member_id, loan_date, due_date, status) "
                            + "VALUES (?, ?, ?, ?, 'ON_LOAN')", Statement.RETURN_GENERATED_KEYS)) {
                insert.setInt(1, bookId);
                insert.setInt(2, memberId);
                insert.setDate(3, toSqlDate(loanDate));
                insert.setDate(4, toSqlDate(dueDate));
                insert.executeUpdate();
                try (ResultSet keys = insert.getGeneratedKeys()) {
                    if (!keys.next()) {
                        throw new DataAccessException("The database did not return a loan identifier.");
                    }
                    loanId = keys.getInt(1);
                }
            }

            connection.commit();
            return loanId;

        } catch (SQLException e) {
            rollbackQuietly(connection);
            throw translate(e, "issuing the loan");
        } catch (RuntimeException e) {
            // Business rule and not-found failures must also undo the transaction.
            rollbackQuietly(connection);
            throw e;
        } finally {
            closeQuietly(connection);
        }
    }

    @Override
    public boolean markReturned(int loanId, LocalDate returnDate) {
        Connection connection = null;
        try {
            connection = connection();
            connection.setAutoCommit(false);

            int bookId;
            String status;
            try (PreparedStatement lock = connection.prepareStatement(
                    "SELECT book_id, status FROM loans WHERE loan_id = ? FOR UPDATE")) {
                lock.setInt(1, loanId);
                try (ResultSet resultSet = lock.executeQuery()) {
                    if (!resultSet.next()) {
                        throw new EntityNotFoundException("Loan", loanId);
                    }
                    bookId = resultSet.getInt("book_id");
                    status = resultSet.getString("status");
                }
            }

            if (LoanStatus.RETURNED.name().equals(status)) {
                // Idempotent: a double click on "Return" must not credit stock twice.
                connection.rollback();
                return false;
            }

            try (PreparedStatement close = connection.prepareStatement(
                    "UPDATE loans SET return_date = ?, status = 'RETURNED' "
                            + "WHERE loan_id = ? AND status = 'ON_LOAN'")) {
                close.setDate(1, toSqlDate(returnDate));
                close.setInt(2, loanId);
                if (close.executeUpdate() == 0) {
                    connection.rollback();
                    return false;
                }
            }

            // LEAST(...) keeps available_copies within total_copies even if the
            // catalogue was edited while the copy was out.
            try (PreparedStatement restock = connection.prepareStatement(
                    "UPDATE books SET available_copies = LEAST(available_copies + 1, total_copies) "
                            + "WHERE book_id = ?")) {
                restock.setInt(1, bookId);
                restock.executeUpdate();
            }

            connection.commit();
            return true;

        } catch (SQLException e) {
            rollbackQuietly(connection);
            throw translate(e, "recording the return");
        } catch (RuntimeException e) {
            rollbackQuietly(connection);
            throw e;
        } finally {
            closeQuietly(connection);
        }
    }

    // ------------------------------------------------------------------
    // Reporting
    // ------------------------------------------------------------------

    @Override
    public int countActiveByMember(int memberId) {
        return (int) queryCount("SELECT COUNT(*) FROM loans WHERE member_id = ? AND status = 'ON_LOAN'",
                statement -> statement.setInt(1, memberId),
                "counting the loans held by member " + memberId);
    }

    @Override
    public boolean hasActiveLoan(int bookId, int memberId) {
        return queryCount(
                "SELECT COUNT(*) FROM loans WHERE book_id = ? AND member_id = ? AND status = 'ON_LOAN'",
                statement -> {
                    statement.setInt(1, bookId);
                    statement.setInt(2, memberId);
                }, "checking for an existing loan") > 0;
    }

    @Override
    public boolean hasActiveLoansForBook(int bookId) {
        return queryCount("SELECT COUNT(*) FROM loans WHERE book_id = ? AND status = 'ON_LOAN'",
                statement -> statement.setInt(1, bookId),
                "checking whether copies are on loan") > 0;
    }

    @Override
    public long countActive() {
        return queryCount("SELECT COUNT(*) FROM loans WHERE status = 'ON_LOAN'",
                StatementBinder.NONE, "counting active loans");
    }

    @Override
    public long countOverdue(LocalDate asOf) {
        return queryCount("SELECT COUNT(*) FROM loans WHERE status = 'ON_LOAN' AND due_date < ?",
                statement -> statement.setDate(1, toSqlDate(asOf)),
                "counting overdue loans");
    }

    @Override
    public Map<Integer, List<Integer>> findBorrowingHistory() {
        Map<Integer, List<Integer>> history = new HashMap<>();
        // Read the whole (member, book) projection in one pass: the graph builder
        // needs every pair, and one scan is far cheaper than a query per member.
        String sql = "SELECT DISTINCT member_id, book_id FROM loans ORDER BY member_id";
        try (Connection connection = connection();
             PreparedStatement statement = connection.prepareStatement(sql);
             ResultSet resultSet = statement.executeQuery()) {
            while (resultSet.next()) {
                history.computeIfAbsent(resultSet.getInt("member_id"), key -> new ArrayList<>())
                        .add(resultSet.getInt("book_id"));
            }
            return history;
        } catch (SQLException e) {
            throw translate(e, "loading borrowing history");
        }
    }

    // ------------------------------------------------------------------
    // Transaction helpers
    // ------------------------------------------------------------------

    private void rollbackQuietly(Connection connection) {
        if (connection == null) {
            return;
        }
        try {
            connection.rollback();
        } catch (SQLException e) {
            // Nothing further can be done; the pool discards a broken connection.
            System.err.println("[loans] rollback failed: " + e.getMessage());
        }
    }

    /** Restores auto-commit before returning the connection to the pool. */
    private void closeQuietly(Connection connection) {
        if (connection == null) {
            return;
        }
        try {
            connection.setAutoCommit(true);
        } catch (SQLException e) {
            System.err.println("[loans] could not restore auto-commit: " + e.getMessage());
        }
        try {
            connection.close();
        } catch (SQLException e) {
            System.err.println("[loans] could not return the connection to the pool: " + e.getMessage());
        }
    }
}
