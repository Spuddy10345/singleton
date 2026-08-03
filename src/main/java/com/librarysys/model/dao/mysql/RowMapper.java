package com.librarysys.model.dao.mysql;

import java.sql.ResultSet;
import java.sql.SQLException;

/**
 * Converts the current row of a {@link ResultSet} into a domain object.
 *
 * <p>Declaring this as a functional interface lets every DAO share one piece of
 * result-set iteration code in {@link AbstractMySqlDAO} and supply only the
 * per-row mapping - the row loop, resource closing and exception translation are
 * written once (DRY) rather than repeated in each query method.</p>
 */
@FunctionalInterface
public interface RowMapper<T> {

    T map(ResultSet resultSet) throws SQLException;
}
