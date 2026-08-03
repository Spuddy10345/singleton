package com.librarysys.testsupport;

import com.librarysys.model.dao.MemberDAO;
import com.librarysys.model.entity.Member;
import com.librarysys.model.entity.MemberStatus;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.concurrent.atomic.AtomicInteger;

/** In-memory {@link MemberDAO} used by the service unit tests. */
public class InMemoryMemberDAO implements MemberDAO {

    private final Map<Integer, Member> members = new LinkedHashMap<>();
    private final AtomicInteger sequence = new AtomicInteger();

    public Member seed(Member member) {
        int id = sequence.incrementAndGet();
        member.setMemberId(id);
        members.put(id, copyOf(member));
        return member;
    }

    @Override
    public List<Member> findAll() {
        List<Member> all = new ArrayList<>();
        for (Member member : members.values()) {
            all.add(copyOf(member));
        }
        return all;
    }

    @Override
    public Optional<Member> findById(int memberId) {
        return Optional.ofNullable(members.get(memberId)).map(InMemoryMemberDAO::copyOf);
    }

    @Override
    public Optional<Member> findByMembershipNo(String membershipNo) {
        return members.values().stream()
                .filter(member -> member.getMembershipNo().equalsIgnoreCase(membershipNo))
                .findFirst()
                .map(InMemoryMemberDAO::copyOf);
    }

    @Override
    public Optional<Member> findByEmail(String email) {
        return members.values().stream()
                .filter(member -> member.getEmail().equalsIgnoreCase(email))
                .findFirst()
                .map(InMemoryMemberDAO::copyOf);
    }

    @Override
    public List<Member> search(String keyword) {
        String needle = keyword == null ? "" : keyword.toLowerCase();
        List<Member> matches = new ArrayList<>();
        for (Member member : members.values()) {
            String haystack = (member.getFullName() + " " + member.getMembershipNo()
                    + " " + member.getEmail()).toLowerCase();
            if (haystack.contains(needle)) {
                matches.add(copyOf(member));
            }
        }
        return matches;
    }

    @Override
    public int insert(Member member) {
        int id = sequence.incrementAndGet();
        Member stored = copyOf(member);
        stored.setMemberId(id);
        members.put(id, stored);
        return id;
    }

    @Override
    public boolean update(Member member) {
        if (!members.containsKey(member.getMemberId())) {
            return false;
        }
        members.put(member.getMemberId(), copyOf(member));
        return true;
    }

    @Override
    public boolean delete(int memberId) {
        return members.remove(memberId) != null;
    }

    @Override
    public long count() {
        return members.size();
    }

    @Override
    public long countActive() {
        return members.values().stream().filter(Member::isActive).count();
    }

    @Override
    public String nextMembershipNumber() {
        return String.format("MEM-%04d", members.size() + 1);
    }

    private static Member copyOf(Member source) {
        Member copy = new Member(source.getMembershipNo(), source.getFullName(), source.getEmail(),
                source.getPhone(), source.getJoinDate(),
                source.getStatus() == null ? MemberStatus.ACTIVE : source.getStatus());
        copy.setMemberId(source.getMemberId());
        return copy;
    }
}
