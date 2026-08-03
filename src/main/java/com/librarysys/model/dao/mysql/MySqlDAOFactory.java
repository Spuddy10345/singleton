package com.librarysys.model.dao.mysql;

import com.librarysys.model.dao.BookDAO;
import com.librarysys.model.dao.DAOFactory;
import com.librarysys.model.dao.LoanDAO;
import com.librarysys.model.dao.MemberDAO;

/**
 * Concrete factory producing the MySQL family of DAOs.
 *
 * <p>The DAOs hold no mutable state - each method borrows a pooled connection,
 * uses it and returns it - so one instance of each can safely be shared by every
 * thread, and they are created eagerly here.</p>
 */
public final class MySqlDAOFactory extends DAOFactory {

    private static final class Holder {
        private static final MySqlDAOFactory INSTANCE = new MySqlDAOFactory();
    }

    private final BookDAO bookDAO = new MySqlBookDAO();
    private final MemberDAO memberDAO = new MySqlMemberDAO();
    private final LoanDAO loanDAO = new MySqlLoanDAO();

    private MySqlDAOFactory() {
    }

    public static MySqlDAOFactory getInstance() {
        return Holder.INSTANCE;
    }

    @Override
    public BookDAO getBookDAO() {
        return bookDAO;
    }

    @Override
    public MemberDAO getMemberDAO() {
        return memberDAO;
    }

    @Override
    public LoanDAO getLoanDAO() {
        return loanDAO;
    }

    @Override
    public DatabaseType getDatabaseType() {
        return DatabaseType.MYSQL;
    }
}
