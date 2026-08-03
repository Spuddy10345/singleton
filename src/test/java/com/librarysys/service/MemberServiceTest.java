package com.librarysys.service;

import com.librarysys.exception.BusinessRuleException;
import com.librarysys.exception.EntityNotFoundException;
import com.librarysys.exception.ValidationException;
import com.librarysys.model.entity.Member;
import com.librarysys.model.entity.MemberStatus;
import com.librarysys.testsupport.InMemoryBookDAO;
import com.librarysys.testsupport.InMemoryLoanDAO;
import com.librarysys.testsupport.InMemoryMemberDAO;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Nested;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;

import java.time.LocalDate;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

/** Unit tests for the membership module. */
@DisplayName("MemberService (membership module)")
class MemberServiceTest {

    private InMemoryMemberDAO memberDAO;
    private InMemoryBookDAO bookDAO;
    private InMemoryLoanDAO loanDAO;
    private MemberService service;

    @BeforeEach
    void setUp() {
        memberDAO = new InMemoryMemberDAO();
        bookDAO = new InMemoryBookDAO();
        loanDAO = new InMemoryLoanDAO(bookDAO);
        service = new MemberService(memberDAO, loanDAO);
    }

    private static Member validMember() {
        return new Member("MEM-0001", "Alice Bennett", "alice.bennett@example.com",
                "07700 900101", LocalDate.of(2025, 9, 12), MemberStatus.ACTIVE);
    }

    @Nested
    @DisplayName("Registering a member")
    class Registering {

        @Test
        @DisplayName("valid details -> registered with an identifier")
        void registersValidMember() {
            Member saved = service.addMember(validMember());

            assertTrue(saved.getMemberId() > 0);
            assertEquals(1, service.countMembers());
            assertEquals(1, service.countActiveMembers());
        }

        @Test
        @DisplayName("duplicate membership number -> rejected")
        void rejectsDuplicateMembershipNumber() {
            service.addMember(validMember());

            Member clash = validMember();
            clash.setEmail("someone.else@example.com");

            BusinessRuleException error =
                    assertThrows(BusinessRuleException.class, () -> service.addMember(clash));

            assertTrue(error.getMessage().contains("already in use"));
            assertEquals(1, service.countMembers());
        }

        @Test
        @DisplayName("duplicate email address -> rejected")
        void rejectsDuplicateEmail() {
            service.addMember(validMember());

            Member clash = validMember();
            clash.setMembershipNo("MEM-0002");

            assertThrows(BusinessRuleException.class, () -> service.addMember(clash));
        }

        @ParameterizedTest(name = "[{index}] \"{0}\" is not a valid email address")
        @DisplayName("malformed email -> ValidationException")
        @ValueSource(strings = {"not-an-email", "missing@domain", "@example.com", "spaces in@mail.com"})
        void rejectsMalformedEmail(String email) {
            Member member = validMember();
            member.setEmail(email);

            assertThrows(ValidationException.class, () -> service.addMember(member));
        }

        @Test
        @DisplayName("a join date in the future -> rejected")
        void rejectsFutureJoinDate() {
            Member member = validMember();
            member.setJoinDate(LocalDate.now().plusDays(1));

            assertThrows(ValidationException.class, () -> service.addMember(member));
        }

        @Test
        @DisplayName("no join date supplied -> defaults to today")
        void defaultsJoinDateToToday() {
            Member member = validMember();
            member.setJoinDate(null);

            assertEquals(LocalDate.now(), service.addMember(member).getJoinDate());
        }

        @Test
        @DisplayName("blank phone number is accepted and stored as absent")
        void phoneIsOptional() {
            Member member = validMember();
            member.setPhone("   ");

            assertEquals(null, service.addMember(member).getPhone());
        }

        @Test
        @DisplayName("a nonsensical phone number is rejected")
        void rejectsMalformedPhone() {
            Member member = validMember();
            member.setPhone("telephone");

            assertThrows(ValidationException.class, () -> service.addMember(member));
        }
    }

    @Nested
    @DisplayName("Updating a member")
    class Updating {

        @Test
        @DisplayName("changed details -> saved")
        void updatesMember() {
            Member saved = service.addMember(validMember());
            saved.setFullName("Alice Bennett-Clarke");
            saved.setStatus(MemberStatus.SUSPENDED);

            service.updateMember(saved);

            Member reloaded = service.findById(saved.getMemberId());
            assertEquals("Alice Bennett-Clarke", reloaded.getFullName());
            assertEquals(MemberStatus.SUSPENDED, reloaded.getStatus());
            assertEquals(0, service.countActiveMembers());
        }

        @Test
        @DisplayName("taking another member's email -> rejected")
        void cannotTakeAnotherMembersEmail() {
            service.addMember(validMember());
            Member second = service.addMember(new Member("MEM-0002", "Bilal Ahmed",
                    "bilal@example.com", null, LocalDate.now(), MemberStatus.ACTIVE));

            second.setEmail("alice.bennett@example.com");

            assertThrows(BusinessRuleException.class, () -> service.updateMember(second));
        }

        @Test
        @DisplayName("a member who no longer exists -> EntityNotFoundException")
        void rejectsUpdateOfMissingMember() {
            Member ghost = validMember();
            ghost.setMemberId(777);

            assertThrows(EntityNotFoundException.class, () -> service.updateMember(ghost));
        }
    }

    @Nested
    @DisplayName("Removing a member")
    class Removing {

        @Test
        @DisplayName("member holding nothing -> removed")
        void removesMemberWithNoLoans() {
            Member saved = service.addMember(validMember());

            service.deleteMember(saved.getMemberId());

            assertEquals(0, service.countMembers());
        }

        @Test
        @DisplayName("member still holding books -> refused, with the count in the message")
        void refusesToRemoveMemberHoldingBooks() {
            Member saved = service.addMember(validMember());
            var book = bookDAO.seed(new com.librarysys.model.entity.Book(
                    "978-0132350884", "Clean Code", "Robert C. Martin",
                    "Software Engineering", 2008, 2, 2));
            loanDAO.issue(book.getBookId(), saved.getMemberId(),
                    LocalDate.now(), LocalDate.now().plusDays(14));

            BusinessRuleException error = assertThrows(BusinessRuleException.class,
                    () -> service.deleteMember(saved.getMemberId()));

            assertTrue(error.getMessage().contains("1 book on loan"));
            assertTrue(error.getMessage().contains("suspend the membership instead"),
                    "the message offers the alternative action");
            assertEquals(1, service.countMembers());
        }

        @Test
        @DisplayName("unknown identifier -> EntityNotFoundException")
        void rejectsRemovalOfMissingMember() {
            assertThrows(EntityNotFoundException.class, () -> service.deleteMember(999));
        }
    }

    @Nested
    @DisplayName("Searching and numbering")
    class SearchingAndNumbering {

        @Test
        @DisplayName("part of a name, number or email finds the member")
        void searchMatchesAcrossFields() {
            service.addMember(validMember());

            assertEquals(1, service.search("Alice").size());
            assertEquals(1, service.search("MEM-0001").size());
            assertEquals(1, service.search("alice.bennett@example.com").size());
            assertTrue(service.search("Zebedee").isEmpty());
        }

        @Test
        @DisplayName("a blank search lists every member")
        void blankSearchListsEveryone() {
            service.addMember(validMember());

            assertEquals(1, service.search("").size());
            assertEquals(1, service.search(null).size());
        }

        @Test
        @DisplayName("the next membership number follows the sequence")
        void suggestsNextMembershipNumber() {
            assertEquals("MEM-0001", service.suggestMembershipNumber());

            service.addMember(validMember());

            assertEquals("MEM-0002", service.suggestMembershipNumber());
        }
    }
}
