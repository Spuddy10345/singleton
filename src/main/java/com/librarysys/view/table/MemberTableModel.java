package com.librarysys.view.table;

import com.librarysys.model.entity.Member;

import java.time.format.DateTimeFormatter;

/** Presents registered borrowers in the Members screen. */
public class MemberTableModel extends AbstractEntityTableModel<Member> {

    private static final String[] COLUMNS = {
            "ID", "Membership No.", "Name", "Email", "Phone", "Joined", "Status"
    };

    private static final DateTimeFormatter DATE = DateTimeFormatter.ofPattern("dd MMM yyyy");

    @Override
    protected String[] columnNames() {
        return COLUMNS;
    }

    @Override
    protected Object valueAt(Member member, int columnIndex) {
        return switch (columnIndex) {
            case 0 -> member.getMemberId();
            case 1 -> member.getMembershipNo();
            case 2 -> member.getFullName();
            case 3 -> member.getEmail();
            case 4 -> member.getPhone() == null ? "-" : member.getPhone();
            case 5 -> member.getJoinDate() == null ? "-" : DATE.format(member.getJoinDate());
            case 6 -> member.getStatus().getLabel();
            default -> "";
        };
    }

    @Override
    public Class<?> getColumnClass(int columnIndex) {
        return columnIndex == 0 ? Integer.class : String.class;
    }
}
