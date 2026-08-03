package com.librarysys.model.dao.mysql;

import com.librarysys.model.dao.MemberDAO;
import com.librarysys.model.entity.Member;
import com.librarysys.model.entity.MemberStatus;

import java.util.List;
import java.util.Optional;

/**
 * MySQL implementation of {@link MemberDAO}. As with the catalogue DAO, all
 * input reaches the server as bound parameters.
 */
public class MySqlMemberDAO extends AbstractMySqlDAO implements MemberDAO {

    private static final String COLUMNS =
            "member_id, membership_no, full_name, email, phone, join_date, status";

    private static final String SELECT_ALL =
            "SELECT " + COLUMNS + " FROM members ORDER BY full_name";

    private static final String SELECT_BY_ID =
            "SELECT " + COLUMNS + " FROM members WHERE member_id = ?";

    private static final String SELECT_BY_MEMBERSHIP_NO =
            "SELECT " + COLUMNS + " FROM members WHERE membership_no = ?";

    private static final String SELECT_BY_EMAIL =
            "SELECT " + COLUMNS + " FROM members WHERE email = ?";

    private static final String SEARCH =
            "SELECT " + COLUMNS + " FROM members "
                    + "WHERE full_name LIKE ? OR membership_no LIKE ? OR email LIKE ? "
                    + "ORDER BY full_name";

    private static final String INSERT =
            "INSERT INTO members (membership_no, full_name, email, phone, join_date, status) "
                    + "VALUES (?, ?, ?, ?, ?, ?)";

    private static final String UPDATE =
            "UPDATE members SET membership_no = ?, full_name = ?, email = ?, phone = ?, "
                    + "join_date = ?, status = ? WHERE member_id = ?";

    private static final String DELETE =
            "DELETE FROM members WHERE member_id = ?";

    private static final RowMapper<Member> MAPPER = resultSet -> {
        Member member = new Member();
        member.setMemberId(resultSet.getInt("member_id"));
        member.setMembershipNo(resultSet.getString("membership_no"));
        member.setFullName(resultSet.getString("full_name"));
        member.setEmail(resultSet.getString("email"));
        member.setPhone(resultSet.getString("phone"));
        member.setJoinDate(getNullableDate(resultSet, "join_date"));
        member.setStatus(MemberStatus.fromDatabase(resultSet.getString("status")));
        return member;
    };

    @Override
    public List<Member> findAll() {
        return queryList(SELECT_ALL, StatementBinder.NONE, MAPPER, "loading members");
    }

    @Override
    public Optional<Member> findById(int memberId) {
        return querySingle(SELECT_BY_ID,
                statement -> statement.setInt(1, memberId),
                MAPPER, "loading member " + memberId);
    }

    @Override
    public Optional<Member> findByMembershipNo(String membershipNo) {
        return querySingle(SELECT_BY_MEMBERSHIP_NO,
                statement -> statement.setString(1, membershipNo),
                MAPPER, "looking up membership number " + membershipNo);
    }

    @Override
    public Optional<Member> findByEmail(String email) {
        return querySingle(SELECT_BY_EMAIL,
                statement -> statement.setString(1, email),
                MAPPER, "looking up email address");
    }

    @Override
    public List<Member> search(String keyword) {
        String pattern = "%" + (keyword == null ? "" : keyword.trim()) + "%";
        return queryList(SEARCH, statement -> {
            statement.setString(1, pattern);
            statement.setString(2, pattern);
            statement.setString(3, pattern);
        }, MAPPER, "searching members");
    }

    @Override
    public int insert(Member member) {
        return executeInsert(INSERT, statement -> {
            statement.setString(1, member.getMembershipNo());
            statement.setString(2, member.getFullName());
            statement.setString(3, member.getEmail());
            statement.setString(4, member.getPhone());
            statement.setDate(5, toSqlDate(member.getJoinDate()));
            statement.setString(6, member.getStatus().name());
        }, "registering '" + member.getFullName() + "'");
    }

    @Override
    public boolean update(Member member) {
        int rows = executeUpdate(UPDATE, statement -> {
            statement.setString(1, member.getMembershipNo());
            statement.setString(2, member.getFullName());
            statement.setString(3, member.getEmail());
            statement.setString(4, member.getPhone());
            statement.setDate(5, toSqlDate(member.getJoinDate()));
            statement.setString(6, member.getStatus().name());
            statement.setInt(7, member.getMemberId());
        }, "updating '" + member.getFullName() + "'");
        return rows > 0;
    }

    @Override
    public boolean delete(int memberId) {
        return executeUpdate(DELETE,
                statement -> statement.setInt(1, memberId),
                "deleting member " + memberId) > 0;
    }

    @Override
    public long count() {
        return queryCount("SELECT COUNT(*) FROM members", StatementBinder.NONE, "counting members");
    }

    @Override
    public long countActive() {
        return queryCount("SELECT COUNT(*) FROM members WHERE status = 'ACTIVE'",
                StatementBinder.NONE, "counting active members");
    }

    @Override
    public String nextMembershipNumber() {
        // CAST the numeric suffix so MEM-0010 sorts after MEM-0009 rather than
        // before it, which a plain string MAX() would get wrong.
        long highest = queryCount(
                "SELECT COALESCE(MAX(CAST(SUBSTRING(membership_no, 5) AS UNSIGNED)), 0) "
                        + "FROM members WHERE membership_no LIKE 'MEM-%'",
                StatementBinder.NONE, "generating the next membership number");
        return String.format("MEM-%04d", highest + 1);
    }
}
