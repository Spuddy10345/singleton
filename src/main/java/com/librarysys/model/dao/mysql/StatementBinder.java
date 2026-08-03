package com.librarysys.model.dao.mysql;

import java.sql.PreparedStatement;
import java.sql.SQLException;

/**
 * Binds values to the {@code ?} placeholders of a {@link PreparedStatement}.
 *
 * <p>Every query in the application supplies its arguments through one of these,
 * which is what guarantees that user input is transmitted as a typed parameter
 * and never concatenated into SQL text.</p>
 */
@FunctionalInterface
public interface StatementBinder {

    void bind(PreparedStatement statement) throws SQLException;

    /** A binder for statements that take no parameters. */
    StatementBinder NONE = statement -> { };
}
