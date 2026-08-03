package com.librarysys.model.dao;

import com.librarysys.model.dao.mysql.MySqlDAOFactory;

/**
 * <h2>Abstract Factory design pattern - creation of the persistence layer.</h2>
 *
 * <p>The rest of the application asks this factory for a DAO and receives an
 * interface; it never names a concrete class, never calls {@code new
 * MySqlBookDAO()} and never imports anything from the {@code mysql} package.
 * Two things follow:</p>
 *
 * <ul>
 *   <li><b>The storage technology becomes a configuration decision.</b> Adding a
 *       PostgreSQL or SQLite backend means writing a new factory and adding an
 *       enum constant - no service, controller or view changes. That is the
 *       Open/Closed Principle: open to extension, closed to modification.</li>
 *   <li><b>Related objects stay consistent.</b> An <em>abstract</em> factory
 *       creates a whole family of products (book, member and loan DAOs) that must
 *       come from the same backend. It is impossible to accidentally pair a MySQL
 *       book DAO with an in-memory loan DAO.</li>
 * </ul>
 *
 * <p>The DAO instances are stateless - they borrow a pooled connection per call -
 * so each factory returns cached singletons rather than constructing a new
 * object on every request.</p>
 */
public abstract class DAOFactory {

    /** Supported persistence backends. */
    public enum DatabaseType {
        MYSQL
    }

    /**
     * Factory method: returns the concrete factory for the requested backend.
     *
     * @throws IllegalArgumentException if the backend is not supported
     */
    public static DAOFactory getFactory(DatabaseType type) {
        return switch (type) {
            case MYSQL -> MySqlDAOFactory.getInstance();
        };
    }

    /** The backend configured for this application. */
    public static DAOFactory getDefaultFactory() {
        return getFactory(DatabaseType.MYSQL);
    }

    public abstract BookDAO getBookDAO();

    public abstract MemberDAO getMemberDAO();

    public abstract LoanDAO getLoanDAO();

    /** Identifies the backend, e.g. for the About dialog. */
    public abstract DatabaseType getDatabaseType();
}
