package com.librarysys.model.entity;

import java.time.LocalDate;
import java.util.Objects;

/**
 * A registered borrower. A {@code SUSPENDED} member remains in the catalogue and
 * keeps their loan history but cannot take out new loans.
 */
public class Member {

    private int memberId;
    private String membershipNo;
    private String fullName;
    private String email;
    private String phone;
    private LocalDate joinDate;
    private MemberStatus status = MemberStatus.ACTIVE;

    public Member() {
    }

    public Member(String membershipNo, String fullName, String email,
                  String phone, LocalDate joinDate, MemberStatus status) {
        this.membershipNo = membershipNo;
        this.fullName = fullName;
        this.email = email;
        this.phone = phone;
        this.joinDate = joinDate;
        this.status = status;
    }

    public int getMemberId() {
        return memberId;
    }

    public void setMemberId(int memberId) {
        this.memberId = memberId;
    }

    public String getMembershipNo() {
        return membershipNo;
    }

    public void setMembershipNo(String membershipNo) {
        this.membershipNo = membershipNo;
    }

    public String getFullName() {
        return fullName;
    }

    public void setFullName(String fullName) {
        this.fullName = fullName;
    }

    public String getEmail() {
        return email;
    }

    public void setEmail(String email) {
        this.email = email;
    }

    public String getPhone() {
        return phone;
    }

    public void setPhone(String phone) {
        this.phone = phone;
    }

    public LocalDate getJoinDate() {
        return joinDate;
    }

    public void setJoinDate(LocalDate joinDate) {
        this.joinDate = joinDate;
    }

    public MemberStatus getStatus() {
        return status;
    }

    public void setStatus(MemberStatus status) {
        this.status = status;
    }

    public boolean isActive() {
        return status == MemberStatus.ACTIVE;
    }

    @Override
    public boolean equals(Object other) {
        if (this == other) {
            return true;
        }
        if (!(other instanceof Member member)) {
            return false;
        }
        if (memberId != 0 && member.memberId != 0) {
            return memberId == member.memberId;
        }
        return Objects.equals(membershipNo, member.membershipNo);
    }

    @Override
    public int hashCode() {
        return memberId != 0 ? Integer.hashCode(memberId) : Objects.hashCode(membershipNo);
    }

    @Override
    public String toString() {
        return membershipNo + " - " + fullName;
    }
}
