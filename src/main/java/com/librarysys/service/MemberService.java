package com.librarysys.service;

import com.librarysys.exception.BusinessRuleException;
import com.librarysys.exception.EntityNotFoundException;
import com.librarysys.exception.ValidationException;
import com.librarysys.model.dao.LoanDAO;
import com.librarysys.model.dao.MemberDAO;
import com.librarysys.model.entity.Member;
import com.librarysys.util.Validator;

import java.time.LocalDate;
import java.util.List;
import java.util.Objects;
import java.util.Optional;

/**
 * Membership module: registration, amendment and removal of borrowers.
 *
 * <p>Like {@link BookService} this class depends only on DAO interfaces, so its
 * rules can be unit tested without a database.</p>
 */
public class MemberService {

    private final MemberDAO memberDAO;
    private final LoanDAO loanDAO;

    public MemberService(MemberDAO memberDAO, LoanDAO loanDAO) {
        this.memberDAO = Objects.requireNonNull(memberDAO, "memberDAO");
        this.loanDAO = Objects.requireNonNull(loanDAO, "loanDAO");
    }

    public List<Member> findAll() {
        return memberDAO.findAll();
    }

    public Member findById(int memberId) {
        return memberDAO.findById(memberId)
                .orElseThrow(() -> new EntityNotFoundException("Member", memberId));
    }

    public List<Member> search(String keyword) {
        if (keyword == null || keyword.isBlank()) {
            return findAll();
        }
        return memberDAO.search(keyword.trim());
    }

    public long countMembers() {
        return memberDAO.count();
    }

    public long countActiveMembers() {
        return memberDAO.countActive();
    }

    /** The next membership number in sequence, offered as a default on the form. */
    public String suggestMembershipNumber() {
        return memberDAO.nextMembershipNumber();
    }

    /**
     * Registers a new member.
     *
     * <p>Rules: name, email and membership number required and well-formed; the
     * membership number and the email address must both be unique; the join date
     * cannot be in the future.</p>
     */
    public Member addMember(Member member) {
        validate(member);

        String membershipNo = member.getMembershipNo().trim();
        if (memberDAO.findByMembershipNo(membershipNo).isPresent()) {
            throw new BusinessRuleException("Membership number " + membershipNo + " is already in use.");
        }

        String email = member.getEmail().trim();
        if (memberDAO.findByEmail(email).isPresent()) {
            throw new BusinessRuleException("A member is already registered with the email address " + email + ".");
        }

        member.setMembershipNo(membershipNo);
        member.setFullName(member.getFullName().trim());
        member.setEmail(email);
        member.setPhone(Validator.trimToNull(member.getPhone()));
        if (member.getJoinDate() == null) {
            member.setJoinDate(LocalDate.now());
        }

        member.setMemberId(memberDAO.insert(member));
        return member;
    }

    /** Updates a member. Uniqueness is checked against every <em>other</em> row. */
    public Member updateMember(Member member) {
        validate(member);

        memberDAO.findById(member.getMemberId())
                .orElseThrow(() -> new EntityNotFoundException("Member", member.getMemberId()));

        String membershipNo = member.getMembershipNo().trim();
        Optional<Member> byNumber = memberDAO.findByMembershipNo(membershipNo);
        if (byNumber.isPresent() && byNumber.get().getMemberId() != member.getMemberId()) {
            throw new BusinessRuleException(
                    "Membership number " + membershipNo + " already belongs to "
                            + byNumber.get().getFullName() + ".");
        }

        String email = member.getEmail().trim();
        Optional<Member> byEmail = memberDAO.findByEmail(email);
        if (byEmail.isPresent() && byEmail.get().getMemberId() != member.getMemberId()) {
            throw new BusinessRuleException(
                    "The email address " + email + " already belongs to " + byEmail.get().getFullName() + ".");
        }

        member.setMembershipNo(membershipNo);
        member.setFullName(member.getFullName().trim());
        member.setEmail(email);
        member.setPhone(Validator.trimToNull(member.getPhone()));

        if (!memberDAO.update(member)) {
            throw new EntityNotFoundException("Member", member.getMemberId());
        }
        return member;
    }

    /**
     * Removes a member.
     *
     * <p>Refused while they are holding books - the library would lose all record
     * of who has them.</p>
     */
    public void deleteMember(int memberId) {
        Member member = memberDAO.findById(memberId)
                .orElseThrow(() -> new EntityNotFoundException("Member", memberId));

        int onLoan = loanDAO.countActiveByMember(memberId);
        if (onLoan > 0) {
            throw new BusinessRuleException(
                    member.getFullName() + " still has " + onLoan + " "
                            + (onLoan == 1 ? "book" : "books") + " on loan and cannot be removed. "
                            + "Record the returns first, or suspend the membership instead.");
        }

        if (!memberDAO.delete(memberId)) {
            throw new EntityNotFoundException("Member", memberId);
        }
    }

    private void validate(Member member) {
        if (member == null) {
            throw new ValidationException("No member details were supplied.");
        }
        Validator.collector()
                .requireText(member.getMembershipNo(), "Membership number", 20)
                .requireText(member.getFullName(), "Full name", 150)
                .requireEmail(member.getEmail())
                .optionalPhone(member.getPhone())
                .requireNotFuture(member.getJoinDate() == null ? LocalDate.now() : member.getJoinDate(),
                        "Join date")
                .require(member.getStatus() != null, "Membership status is required.")
                .throwIfInvalid();
    }
}
