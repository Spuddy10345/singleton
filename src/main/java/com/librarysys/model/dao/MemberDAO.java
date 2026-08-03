package com.librarysys.model.dao;

import com.librarysys.model.entity.Member;

import java.util.List;
import java.util.Optional;

/** Persistence contract for library members. */
public interface MemberDAO {

    List<Member> findAll();

    Optional<Member> findById(int memberId);

    Optional<Member> findByMembershipNo(String membershipNo);

    Optional<Member> findByEmail(String email);

    /** Case-insensitive substring match across name, membership number and email. */
    List<Member> search(String keyword);

    int insert(Member member);

    boolean update(Member member);

    boolean delete(int memberId);

    long count();

    long countActive();

    /** Suggests the next membership number in sequence, e.g. {@code MEM-0009}. */
    String nextMembershipNumber();
}
