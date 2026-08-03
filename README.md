# Meridian Community Library - Management System

A desktop library management system built for **SEN6000 Advanced Programming
(WRIT1)**. Java 21+ with Swing, MySQL, Maven, and an MVC architecture.

| | |
| :--- | :--- |
| **Language / UI** | Java (release 21), Swing |
| **Database** | MySQL 8.0+ (developed against MySQL 9.7), HikariCP connection pool |
| **Build** | Maven |
| **Tests** | JUnit 5 + Mockito - 157 unit tests, 34 integration tests, all passing |
| **Architecture** | Model-View-Controller with a DAO persistence layer |
| **Patterns** | Singleton, Abstract Factory, DAO, Template Method, Observer |

---

## 1. Prerequisites

```bash
java -version      # 21 or newer
mvn -version       # Maven 3.8+
mysql --version    # MySQL 8.0+   (brew install mysql)
```

## 2. Set up

```bash
# start MySQL if it is not already running
brew services start mysql

# create both schemas, load demonstration data, create the least-privilege
# application account, and write db.properties with a random password
./db/setup.sh
```

`db/setup.sh` is safe to re-run: it rebuilds the schema and reloads the sample
data from scratch. It creates:

- `library_db` - the demonstration database (22 books, 8 members, 27 loans);
- `library_test_db` - an isolated schema used only by the integration tests;
- `library_app@localhost` - an account with **SELECT, INSERT, UPDATE, DELETE
  only**, no DDL and no GRANT option;
- `db.properties` in the project root - mode 600, git-ignored, and deliberately
  *not* under `src/main/resources` so the password is never packaged into the
  jar.

## 3. Run

```bash
mvn exec:java                                   # run from source
# or
mvn package -DskipTests
java -jar target/library-management-system.jar  # run the packaged jar
```

Credentials can be supplied without a file, as a deployment would:

```bash
LIBRARY_DB_URL='jdbc:mysql://localhost:3306/library_db' \
LIBRARY_DB_USER=library_app \
LIBRARY_DB_PASSWORD='...' \
java -jar target/library-management-system.jar
```

## 4. Test

```bash
mvn test      # 157 unit tests - no database required
mvn verify    # adds 34 integration tests against library_test_db
```

Integration tests are named `*IT.java` and run under Failsafe, which points them
at `library_test_db`. If MySQL is not running they are **skipped**, not failed,
so the unit suite still runs anywhere.

```bash
python3 tools/generate_test_report.py   # -> docs/test-results.md
```

## 5. Regenerating the documentation assets

```bash
# screenshots of every screen, driven through the live application
mvn test-compile
mvn dependency:build-classpath -Dmdep.outputFile=/tmp/cp.txt -Dmdep.includeScope=test
java -cp "target/classes:target/test-classes:$(cat /tmp/cp.txt)" \
     com.librarysys.tools.ScreenshotCapture      # -> docs/screenshots/

# the homepage background image
java tools/GenerateBackground.java               # -> src/main/resources/images/
```

---

## 6. Project structure

```
singleton/
├── db/
│   ├── schema.sql              tables, constraints, indexes
│   ├── seed.sql                demonstration data
│   ├── create_app_user.sql     least-privilege account (password templated)
│   └── setup.sh                one-shot setup
├── src/main/java/com/librarysys/
│   ├── Main.java               entry point, start-up checks, global error handler
│   ├── ApplicationContext.java composition root - where everything is wired
│   ├── config/AppConfig        credential resolution (JVM property > env > file)
│   ├── model/
│   │   ├── entity/             Book, Member, Loan, enums
│   │   └── dao/                DAO interfaces + DAOFactory
│   │       └── mysql/          MySQL implementations, all parameterised
│   ├── datastructure/          Trie, BookGraph
│   ├── service/                business rules (the Model's logic)
│   ├── controller/             the C in MVC - no Swing, no SQL
│   ├── view/                   Swing screens - no SQL, no DAO
│   ├── util/                   DatabaseConnection, TaskExecutor, Validator
│   └── exception/              LibraryException hierarchy
├── src/main/resources/images/  background image (packaged into the jar)
├── src/test/java/              unit tests, integration tests, in-memory fakes
├── tools/                      background generator, test-report generator
└── docs/                       diagrams, screenshots, generated test results
```

---

## 7. Where each requirement of the brief is implemented

| Brief requirement | Implementation | Evidence |
| :--- | :--- | :--- |
| **1. Homepage** - window title, background image kept in the project | `view/HomeFrame.java` sets the title to the library name; `view/BackgroundPanel.java` paints `src/main/resources/images/library_background.png`, scaled to cover and packaged into the jar | `docs/screenshots/00-homepage.png` |
| **2. Database connection** - correct credentials, security | `util/DatabaseConnection.java` (Singleton HikariCP pool), `config/AppConfig.java` (no hard-coded secrets), `db/create_app_user.sql` (least privilege) | `DatabaseConnectionIT` - 9 tests including proof the account is refused DDL |
| **3. CRUD buttons wired to the database** | `view/BookPanel.java` → `controller/BookController` → `service/BookService` → `model/dao/mysql/MySqlBookDAO` | `docs/screenshots/02-catalogue.png`, `BookServiceTest`, `BookDaoIT` |
| **4.1 UML diagrams** | Use case, class and MVC/sequence diagrams | `docs/diagrams/` |
| **4.1 Design patterns** | Singleton (`DatabaseConnection`, `TaskExecutor`, `AppConfig`), Abstract Factory (`DAOFactory` / `MySqlDAOFactory`), DAO, Template Method (`AbstractMySqlDAO`, `AbstractEntityTableModel`), Observer (`OverdueMonitorService` listeners) | class Javadoc explains the rationale in each case |
| **4.1 SOLID / DRY** | SRP - one service per module; DIP - services depend on DAO *interfaces*, which is what makes the unit tests possible; OCP - a new database is a new factory; DRY - `AbstractMySqlDAO`, `Validator`, `UITheme`, `AbstractEntityTableModel` | `testsupport/InMemory*DAO` substituted for MySQL in 157 tests |
| **4.1 MVC** | `view` / `controller` / `service`+`model.dao` packages, with the layering rules stated in `docs/diagrams/03-mvc-architecture.md` | verified by inspection: no `view` class imports `model.dao`, no `service` class imports `java.sql`, no `controller` class imports `javax.swing` |
| **4.2 Modules** | Catalogue, Membership, Circulation, Search & Recommendation, Dashboard | five tabs, five service classes |
| **4.2 Advanced data structures** | **Trie** (`datastructure/Trie.java`) for O(prefix) catalogue search; **Graph** (`datastructure/BookGraph.java`) for co-borrowing recommendations via depth-2 BFS; **binary min-heap** (`PriorityQueue` in `OverdueMonitorService`) for the most urgent overdue loans | `TrieTest` (17), `BookGraphTest` (16), live statistics in the Search screen footer |
| **4.2 Concurrency** | `TaskExecutor` keeps every query off the event dispatch thread; `LoanService` striped per-title locks; `MySqlLoanDAO` transaction + `SELECT ... FOR UPDATE`; `OverdueMonitorService` scheduled background scan; read/write locks guarding the Trie and graph | `LoanServiceConcurrencyIT` - 20 threads race for one copy, exactly one wins |
| **4.2 Exception handling** | `exception/LibraryException` hierarchy, `SQLException` translated at the DAO boundary, `Dialogs.showError` as the single presentation point, `Thread.setDefaultUncaughtExceptionHandler` as the last resort | every service test asserts the specific exception type and message |
| **4.2 Unit testing** | 157 tests, database replaced by in-memory DAOs | `docs/test-results.md` |
| **4.2 Integration testing** | 34 tests against real MySQL, including a full end-to-end workflow | `LibraryWorkflowIT`, `BookDaoIT`, `DatabaseConnectionIT`, `LoanServiceConcurrencyIT` |

---

## 8. Security notes

1. **No credentials in source control or in the build artifact.** `db.properties`
   is git-ignored and lives in the project root, so it is never copied into
   `target/classes` or the shaded jar. `db.properties.example` documents the
   format. A JVM property or environment variable overrides the file.
2. **Least privilege.** The application connects as `library_app`, which holds
   DML rights on two schemas and nothing else - no `DROP`, no `GRANT`.
   `DatabaseConnectionIT` asserts that a `DROP TABLE` from the application is
   refused.
3. **Parameterised queries throughout.** Every statement is a
   `PreparedStatement`; `AbstractMySqlDAO` offers no method that accepts
   concatenated SQL, so there is no code path that could introduce an injection.
   `LIKE` searches bind `%term%` as a value. `BookDaoIT` fires five classic
   injection payloads at the search box and asserts the table is untouched.
4. **Multi-statement execution disabled** (`allowMultiQueries=false`), so a
   stacked `; DROP TABLE` payload cannot execute even in principle.
5. **Constraints in the database as well as the application.** Unique keys and
   `CHECK` constraints mean a rule that was somehow bypassed in Java is still
   refused by MySQL - defence in depth, demonstrated by
   `BookDaoIT.uniqueConstraintIsEnforcedByTheDatabase`.

## 9. Business rules

| Rule | Value | Configurable in |
| :--- | :--- | :--- |
| Loan period | 14 days | `db.properties` → `library.loanPeriodDays` |
| Titles per member | 5 | `library.maxLoansPerMember` |
| Overdue scan interval | 60 s | `library.overdueScanIntervalSeconds` |
| A suspended member cannot borrow | - | `LoanService.issueLoan` |
| A member cannot hold two copies of one title | - | `LoanService.issueLoan` |
| A title with copies on loan cannot be deleted | - | `BookService.deleteBook` |
| A member holding books cannot be removed | - | `MemberService.deleteMember` |
| Copies owned can never drop below copies on loan | - | `BookService.updateBook` |
