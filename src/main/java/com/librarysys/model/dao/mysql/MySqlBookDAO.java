package com.librarysys.model.dao.mysql;

import com.librarysys.model.dao.BookDAO;
import com.librarysys.model.entity.Book;

import java.sql.ResultSet;
import java.sql.SQLException;
import java.sql.Timestamp;
import java.sql.Types;
import java.util.Collection;
import java.util.List;
import java.util.Optional;

/**
 * MySQL implementation of {@link BookDAO}.
 *
 * <p><b>Every</b> statement below is a {@code PreparedStatement} with {@code ?}
 * placeholders. Note in particular {@link #search(String)}: the wildcards are
 * added to the <em>value</em> ({@code "%" + keyword + "%"}) and the whole string
 * is then bound as a parameter, so a keyword such as
 * {@code ' OR 1=1 -- } is matched as literal text rather than becoming part of
 * the query. There is no string concatenation of user input anywhere in this
 * class.</p>
 */
public class MySqlBookDAO extends AbstractMySqlDAO implements BookDAO {

    private static final String COLUMNS =
            "book_id, isbn, title, author, category, published_year, "
                    + "total_copies, available_copies, created_at";

    private static final String SELECT_ALL =
            "SELECT " + COLUMNS + " FROM books ORDER BY title";

    private static final String SELECT_BY_ID =
            "SELECT " + COLUMNS + " FROM books WHERE book_id = ?";

    private static final String SELECT_BY_ISBN =
            "SELECT " + COLUMNS + " FROM books WHERE isbn = ?";

    private static final String SEARCH =
            "SELECT " + COLUMNS + " FROM books "
                    + "WHERE title LIKE ? OR author LIKE ? OR isbn LIKE ? OR category LIKE ? "
                    + "ORDER BY title";

    private static final String INSERT =
            "INSERT INTO books (isbn, title, author, category, published_year, "
                    + "total_copies, available_copies) VALUES (?, ?, ?, ?, ?, ?, ?)";

    private static final String UPDATE =
            "UPDATE books SET isbn = ?, title = ?, author = ?, category = ?, "
                    + "published_year = ?, total_copies = ?, available_copies = ? WHERE book_id = ?";

    private static final String DELETE =
            "DELETE FROM books WHERE book_id = ?";

    /** Maps one catalogue row onto a {@link Book}. */
    private static final RowMapper<Book> MAPPER = resultSet -> {
        Book book = new Book();
        book.setBookId(resultSet.getInt("book_id"));
        book.setIsbn(resultSet.getString("isbn"));
        book.setTitle(resultSet.getString("title"));
        book.setAuthor(resultSet.getString("author"));
        book.setCategory(resultSet.getString("category"));
        book.setPublishedYear(getNullableInt(resultSet, "published_year"));
        book.setTotalCopies(resultSet.getInt("total_copies"));
        book.setAvailableCopies(resultSet.getInt("available_copies"));
        Timestamp created = resultSet.getTimestamp("created_at");
        if (created != null) {
            book.setCreatedAt(created.toLocalDateTime());
        }
        return book;
    };

    @Override
    public List<Book> findAll() {
        return queryList(SELECT_ALL, StatementBinder.NONE, MAPPER, "loading the catalogue");
    }

    @Override
    public Optional<Book> findById(int bookId) {
        return querySingle(SELECT_BY_ID,
                statement -> statement.setInt(1, bookId),
                MAPPER, "loading book " + bookId);
    }

    @Override
    public Optional<Book> findByIsbn(String isbn) {
        return querySingle(SELECT_BY_ISBN,
                statement -> statement.setString(1, isbn),
                MAPPER, "looking up ISBN " + isbn);
    }

    @Override
    public List<Book> search(String keyword) {
        String pattern = "%" + (keyword == null ? "" : keyword.trim()) + "%";
        return queryList(SEARCH, statement -> {
            // The same pattern is bound to all four placeholders as data, never
            // spliced into the SQL text.
            statement.setString(1, pattern);
            statement.setString(2, pattern);
            statement.setString(3, pattern);
            statement.setString(4, pattern);
        }, MAPPER, "searching the catalogue");
    }

    @Override
    public List<Book> findByIds(Collection<Integer> bookIds) {
        if (bookIds == null || bookIds.isEmpty()) {
            return List.of();
        }
        List<Integer> ids = List.copyOf(bookIds);
        String sql = "SELECT " + COLUMNS + " FROM books WHERE book_id IN ("
                + placeholders(ids.size()) + ") ORDER BY title";
        return queryList(sql, statement -> {
            for (int i = 0; i < ids.size(); i++) {
                statement.setInt(i + 1, ids.get(i));
            }
        }, MAPPER, "loading " + ids.size() + " search results");
    }

    @Override
    public int insert(Book book) {
        return executeInsert(INSERT, statement -> {
            statement.setString(1, book.getIsbn());
            statement.setString(2, book.getTitle());
            statement.setString(3, book.getAuthor());
            statement.setString(4, book.getCategory());
            setNullableYear(statement, 5, book.getPublishedYear());
            statement.setInt(6, book.getTotalCopies());
            statement.setInt(7, book.getAvailableCopies());
        }, "adding '" + book.getTitle() + "'");
    }

    @Override
    public boolean update(Book book) {
        int rows = executeUpdate(UPDATE, statement -> {
            statement.setString(1, book.getIsbn());
            statement.setString(2, book.getTitle());
            statement.setString(3, book.getAuthor());
            statement.setString(4, book.getCategory());
            setNullableYear(statement, 5, book.getPublishedYear());
            statement.setInt(6, book.getTotalCopies());
            statement.setInt(7, book.getAvailableCopies());
            statement.setInt(8, book.getBookId());
        }, "updating '" + book.getTitle() + "'");
        return rows > 0;
    }

    @Override
    public boolean delete(int bookId) {
        return executeUpdate(DELETE,
                statement -> statement.setInt(1, bookId),
                "deleting book " + bookId) > 0;
    }

    @Override
    public long count() {
        return queryCount("SELECT COUNT(*) FROM books", StatementBinder.NONE, "counting titles");
    }

    @Override
    public long countAvailableTitles() {
        return queryCount("SELECT COUNT(*) FROM books WHERE available_copies > 0",
                StatementBinder.NONE, "counting available titles");
    }

    @Override
    public List<String> findCategories() {
        return queryList("SELECT DISTINCT category FROM books ORDER BY category",
                StatementBinder.NONE,
                (ResultSet resultSet) -> resultSet.getString(1),
                "loading categories");
    }

    private static void setNullableYear(java.sql.PreparedStatement statement, int index, Integer year)
            throws SQLException {
        if (year == null) {
            statement.setNull(index, Types.SMALLINT);
        } else {
            statement.setInt(index, year);
        }
    }
}
