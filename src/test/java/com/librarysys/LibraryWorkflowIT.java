package com.librarysys;

import com.librarysys.exception.BusinessRuleException;
import com.librarysys.model.entity.Book;
import com.librarysys.model.entity.Loan;
import com.librarysys.model.entity.Member;
import com.librarysys.model.entity.MemberStatus;
import com.librarysys.service.BookService;
import com.librarysys.service.LoanService;
import com.librarysys.service.MemberService;
import com.librarysys.service.OverdueMonitorService;
import com.librarysys.service.RecommendationService;
import com.librarysys.service.SearchService;
import com.librarysys.testsupport.TestDatabase;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.MethodOrderer;
import org.junit.jupiter.api.Order;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.TestMethodOrder;

import java.time.LocalDate;
import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.junit.jupiter.api.Assumptions.assumeTrue;

/**
 * End-to-end integration test across every module.
 *
 * <p>The unit tests examine each module in isolation with the database replaced.
 * This test does the opposite: it wires the application together exactly as
 * {@link ApplicationContext} does at start-up and follows a complete day's work
 * through it - catalogue a book, register a borrower, issue a copy, watch the
 * search index and the recommendation graph react, take the copy back, then
 * remove the records.</p>
 *
 * <p>What it is really testing is the <em>joins</em> between the modules: that a
 * catalogue change is visible to the search module, that a loan changes both the
 * loans table and the catalogue's availability, that the recommendation graph is
 * built from what circulation actually recorded, and that the overdue monitor
 * sees the same rows the loans screen does.</p>
 */
@DisplayName("IT: end-to-end library workflow")
@TestMethodOrder(MethodOrderer.OrderAnnotation.class)
class LibraryWorkflowIT {

    private static ApplicationContext context;
    private static BookService bookService;
    private static MemberService memberService;
    private static LoanService loanService;
    private static SearchService searchService;
    private static RecommendationService recommendationService;
    private static OverdueMonitorService overdueMonitor;

    @BeforeAll
    static void checkDatabase() {
        assumeTrue(TestDatabase.isAvailable(),
                "MySQL is not running - skipping the integration tests");
        TestDatabase.assertUsingTestSchema();

        context = new ApplicationContext();
        bookService = context.getBookService();
        memberService = context.getMemberService();
        loanService = context.getLoanService();
        searchService = context.getSearchService();
        recommendationService = context.getRecommendationService();
        overdueMonitor = context.getOverdueMonitorService();
    }

    @BeforeEach
    void resetDatabase() {
        TestDatabase.reset();
    }

    private Book catalogue(String isbn, String title, String author, int copies) {
        return bookService.addBook(new Book(isbn, title, author, "Software Engineering",
                2020, copies, copies));
    }

    private Member register(String number, String name) {
        return memberService.addMember(new Member(number, name,
                name.toLowerCase().replace(' ', '.') + "@example.com",
                "07700 900101", LocalDate.now().minusMonths(3), MemberStatus.ACTIVE));
    }

    // ------------------------------------------------------------------

    @Test
    @Order(1)
    @DisplayName("Step 1-4: catalogue a book, register a member, issue a copy, take it back")
    void completeLoanCycle() {
        // --- Step 1: a new title arrives ---
        Book book = catalogue("978-0132350884", "Clean Code", "Robert C. Martin", 2);
        assertTrue(book.getBookId() > 0);
        assertEquals(2, TestDatabase.availableCopies(book.getBookId()));

        // --- Step 2: a borrower joins ---
        Member member = register("MEM-0001", "Alice Bennett");
        assertTrue(member.getMemberId() > 0);
        assertEquals(1, TestDatabase.countRows("members"));

        // --- Step 3: a copy goes out; the catalogue reflects it immediately ---
        Loan loan = loanService.issueLoan(book.getBookId(), member.getMemberId());
        assertEquals(LocalDate.now().plusDays(loanService.getLoanPeriodDays()), loan.getDueDate());
        assertEquals(1, TestDatabase.availableCopies(book.getBookId()),
                "issuing decremented the shelf count in the same transaction");
        assertEquals(1, bookService.findById(book.getBookId()).getCopiesOnLoan());
        assertEquals(1, loanService.countActive());

        // --- Step 4: the copy comes back ---
        Loan returned = loanService.returnLoan(loan.getLoanId());
        assertTrue(returned.isReturned());
        assertEquals(2, TestDatabase.availableCopies(book.getBookId()),
                "returning restored the shelf count");
        assertEquals(0, loanService.countActive());
        assertEquals(1, TestDatabase.countRows("loans"), "the loan history is retained");
    }

    @Test
    @Order(2)
    @DisplayName("Step 5: a catalogue change is picked up by the search module")
    void catalogueChangesReachTheSearchIndex() {
        Book book = catalogue("978-1617294945", "Java Concurrency in Practice", "Brian Goetz", 1);
        searchService.rebuildIndex();

        // The Trie finds it by title and by author, from any word.
        assertEquals(1, searchService.searchByPrefix("concurrency").size());
        assertEquals(1, searchService.searchByPrefix("goetz").size());
        assertTrue(searchService.suggest("conc", 5).contains("concurrency"));

        // Update the record; after a rebuild the old term is gone and the new works.
        book.setTitle("Java Concurrency in Practice, Revised");
        bookService.updateBook(book);
        searchService.rebuildIndex();
        assertEquals(1, searchService.searchByPrefix("revised").size());

        // Delete it; the index no longer offers it.
        bookService.deleteBook(book.getBookId());
        searchService.rebuildIndex();
        assertTrue(searchService.searchByPrefix("concurrency").isEmpty());
        assertEquals(0, searchService.getIndexedTitleCount());
    }

    @Test
    @Order(3)
    @DisplayName("Step 6: circulation history builds the recommendation graph")
    void loansFeedTheRecommendationGraph() {
        Book cleanCode = catalogue("978-0132350884", "Clean Code", "Robert C. Martin", 3);
        Book architecture = catalogue("978-0134494166", "Clean Architecture", "Robert C. Martin", 3);
        Book patterns = catalogue("978-0201633610", "Design Patterns", "Erich Gamma", 3);

        Member alice = register("MEM-0001", "Alice Bennett");
        Member bilal = register("MEM-0002", "Bilal Ahmed");

        // Alice reads all three; Bilal reads two of them.
        for (Book book : List.of(cleanCode, architecture, patterns)) {
            Loan loan = loanService.issueLoan(book.getBookId(), alice.getMemberId());
            loanService.returnLoan(loan.getLoanId());
        }
        for (Book book : List.of(cleanCode, patterns)) {
            Loan loan = loanService.issueLoan(book.getBookId(), bilal.getMemberId());
            loanService.returnLoan(loan.getLoanId());
        }

        int vertices = recommendationService.rebuildGraph();

        assertEquals(3, vertices, "three titles have been borrowed");
        assertEquals(3, recommendationService.getEdgeCount(), "all three pairs are linked");

        List<RecommendationService.Suggestion> suggestions =
                recommendationService.recommendFor(cleanCode.getBookId(), 5);

        assertEquals(2, suggestions.size());
        assertEquals("Design Patterns", suggestions.get(0).book().getTitle(),
                "two readers borrowed Clean Code and Design Patterns together");
        assertEquals(1, suggestions.get(0).hops());
        assertTrue(suggestions.stream()
                .noneMatch(suggestion -> suggestion.book().getBookId() == cleanCode.getBookId()));
    }

    @Test
    @Order(4)
    @DisplayName("Step 7: an overdue loan is found by the background monitor")
    void overdueLoansAreDetected() {
        Book book = catalogue("978-0134685991", "Effective Java", "Joshua Bloch", 1);
        Member member = register("MEM-0003", "Chloe Davies");

        // Issued 30 days ago on a 14-day loan, so it is 16 days late.
        loanService.issueLoan(book.getBookId(), member.getMemberId(), LocalDate.now().minusDays(30));

        assertEquals(1, loanService.countOverdue());

        OverdueMonitorService.OverdueSnapshot snapshot = overdueMonitor.scanNow();

        assertEquals(1, snapshot.overdueCount());
        assertTrue(snapshot.hasOverdue());
        assertEquals("Effective Java", snapshot.mostOverdue().get(0).getBookTitle());
        assertEquals(16, snapshot.mostOverdue().get(0).getDaysOverdue());
    }

    @Test
    @Order(5)
    @DisplayName("Step 8: business rules hold across modules against the real database")
    void crossModuleRulesAreEnforced() {
        Book book = catalogue("978-0201485677", "Refactoring", "Martin Fowler", 1);
        Member member = register("MEM-0004", "Daniel Okafor");

        Loan loan = loanService.issueLoan(book.getBookId(), member.getMemberId());

        // A title with a copy out cannot be deleted...
        BusinessRuleException bookError = assertThrows(BusinessRuleException.class,
                () -> bookService.deleteBook(book.getBookId()));
        assertTrue(bookError.getMessage().contains("cannot be deleted while copies are on loan"));

        // ...nor can the member holding it be removed.
        BusinessRuleException memberError = assertThrows(BusinessRuleException.class,
                () -> memberService.deleteMember(member.getMemberId()));
        assertTrue(memberError.getMessage().contains("on loan"));

        // Both records survived the refusals.
        assertEquals(1, TestDatabase.countRows("books"));
        assertEquals(1, TestDatabase.countRows("members"));

        // Once the copy is back, both deletions succeed.
        loanService.returnLoan(loan.getLoanId());
        bookService.deleteBook(book.getBookId());
        memberService.deleteMember(member.getMemberId());

        assertEquals(0, TestDatabase.countRows("books"));
        assertEquals(0, TestDatabase.countRows("members"));
        assertEquals(0, TestDatabase.countRows("loans"),
                "deleting the book cascaded to its loan history");
    }

    @Test
    @Order(6)
    @DisplayName("Step 9: a suspended member is refused, and reinstating them works")
    void suspensionBlocksBorrowing() {
        Book book = catalogue("978-0596007126", "Head First Java", "Kathy Sierra", 2);
        Member member = register("MEM-0005", "Elena Rossi");

        member.setStatus(MemberStatus.SUSPENDED);
        memberService.updateMember(member);

        assertThrows(BusinessRuleException.class,
                () -> loanService.issueLoan(book.getBookId(), member.getMemberId()));
        assertEquals(0, TestDatabase.countRows("loans"));
        assertEquals(2, TestDatabase.availableCopies(book.getBookId()));

        member.setStatus(MemberStatus.ACTIVE);
        memberService.updateMember(member);

        assertTrue(loanService.issueLoan(book.getBookId(), member.getMemberId()).getLoanId() > 0);
        assertEquals(1, TestDatabase.availableCopies(book.getBookId()));
    }

    @Test
    @Order(7)
    @DisplayName("Step 10: the borrowing limit is enforced against real loan rows")
    void borrowingLimitIsEnforced() {
        Member member = register("MEM-0006", "Farhan Iqbal");
        int limit = loanService.getMaxLoansPerMember();

        for (int i = 0; i < limit; i++) {
            Book book = catalogue("978-100000" + String.format("%04d", i), "Title " + i, "Author", 1);
            loanService.issueLoan(book.getBookId(), member.getMemberId());
        }

        Book oneTooMany = catalogue("978-1999999999", "One Too Many", "Author", 1);
        BusinessRuleException error = assertThrows(BusinessRuleException.class,
                () -> loanService.issueLoan(oneTooMany.getBookId(), member.getMemberId()));

        assertTrue(error.getMessage().contains("limit of " + limit));
        assertEquals(limit, TestDatabase.countRows("loans"));
        assertEquals(1, TestDatabase.availableCopies(oneTooMany.getBookId()),
                "the refused issue left this title untouched");
        assertFalse(loanService.findByMember(member.getMemberId()).isEmpty());
    }
}
