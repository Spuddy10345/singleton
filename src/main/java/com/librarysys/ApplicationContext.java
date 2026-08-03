package com.librarysys;

import com.librarysys.config.AppConfig;
import com.librarysys.controller.BookController;
import com.librarysys.controller.LoanController;
import com.librarysys.controller.MemberController;
import com.librarysys.controller.SearchController;
import com.librarysys.model.dao.BookDAO;
import com.librarysys.model.dao.DAOFactory;
import com.librarysys.model.dao.LoanDAO;
import com.librarysys.model.dao.MemberDAO;
import com.librarysys.service.BookService;
import com.librarysys.service.LoanService;
import com.librarysys.service.MemberService;
import com.librarysys.service.OverdueMonitorService;
import com.librarysys.service.RecommendationService;
import com.librarysys.service.SearchService;
import com.librarysys.util.DatabaseConnection;
import com.librarysys.util.TaskExecutor;

/**
 * Composition root: the one place where the application is assembled.
 *
 * <p>Objects are wired together here and handed their collaborators through
 * constructors, so no class ever reaches out for its own dependencies. That is
 * what makes the Dependency Inversion Principle real rather than decorative -
 * {@code BookService} receives <em>a</em> {@link BookDAO}, and whether that is the
 * MySQL implementation or a test fake is decided outside the class.</p>
 *
 * <p>The wiring also makes the layering of the architecture explicit, in one
 * screen of code:</p>
 *
 * <pre>
 *   View  ─────▶  Controller  ─────▶  Service  ─────▶  DAO interface
 *  (Swing)        (no Swing,          (business        (implemented by
 *                  no SQL)             rules)           MySQL classes)
 * </pre>
 */
public class ApplicationContext {

    private final DAOFactory daoFactory;

    private final BookService bookService;
    private final MemberService memberService;
    private final LoanService loanService;
    private final SearchService searchService;
    private final RecommendationService recommendationService;
    private final OverdueMonitorService overdueMonitorService;

    private final BookController bookController;
    private final MemberController memberController;
    private final LoanController loanController;
    private final SearchController searchController;
    private final com.librarysys.controller.DashboardController dashboardController;

    public ApplicationContext() {
        this(DAOFactory.getDefaultFactory());
    }

    /** Injectable form, used by the integration tests to substitute a backend. */
    public ApplicationContext(DAOFactory daoFactory) {
        this.daoFactory = daoFactory;

        BookDAO bookDAO = daoFactory.getBookDAO();
        MemberDAO memberDAO = daoFactory.getMemberDAO();
        LoanDAO loanDAO = daoFactory.getLoanDAO();

        // --- Model: business services over the DAO interfaces ---
        this.bookService = new BookService(bookDAO, loanDAO);
        this.memberService = new MemberService(memberDAO, loanDAO);
        this.loanService = new LoanService(loanDAO, bookDAO, memberDAO);
        this.searchService = new SearchService(bookDAO);
        this.recommendationService = new RecommendationService(loanDAO, bookDAO);
        this.overdueMonitorService = new OverdueMonitorService(
                loanService, AppConfig.getInstance().getOverdueScanIntervalSeconds());

        // --- Controllers: the bridge between the screens and the model ---
        this.bookController = new BookController(bookService, searchService);
        this.memberController = new MemberController(memberService);
        this.loanController = new LoanController(
                loanService, bookService, memberService, recommendationService);
        this.searchController = new SearchController(searchService, recommendationService);
        this.dashboardController = new com.librarysys.controller.DashboardController(
                bookService, memberService, loanService);
    }

    /**
     * Builds the in-memory index and graph, and starts the overdue monitor.
     *
     * <p>Runs on a background thread: the window is drawn immediately and the
     * derived structures fill in behind it, so start-up never appears to hang.</p>
     */
    public void warmUp(Runnable onReady, java.util.function.Consumer<Throwable> onError) {
        TaskExecutor.getInstance().runAsync(() -> {
            searchService.rebuildIndex();
            recommendationService.rebuildGraph();
            return null;
        }, ignored -> {
            overdueMonitorService.start();
            onReady.run();
        }, onError);
    }

    /** Releases the pool and the thread pools in the right order. */
    public void shutdown() {
        overdueMonitorService.stop();
        TaskExecutor.getInstance().shutdown();
        DatabaseConnection.getInstance().shutdown();
    }

    public DAOFactory getDaoFactory() {
        return daoFactory;
    }

    public BookService getBookService() {
        return bookService;
    }

    public MemberService getMemberService() {
        return memberService;
    }

    public LoanService getLoanService() {
        return loanService;
    }

    public SearchService getSearchService() {
        return searchService;
    }

    public RecommendationService getRecommendationService() {
        return recommendationService;
    }

    public OverdueMonitorService getOverdueMonitorService() {
        return overdueMonitorService;
    }

    public BookController getBookController() {
        return bookController;
    }

    public MemberController getMemberController() {
        return memberController;
    }

    public LoanController getLoanController() {
        return loanController;
    }

    public SearchController getSearchController() {
        return searchController;
    }

    public com.librarysys.controller.DashboardController getDashboardController() {
        return dashboardController;
    }
}
