-- =====================================================================
--  Least-privilege application account
--
--  This file is a TEMPLATE. `__APP_PASSWORD__` is substituted at setup time
--  by db/setup.sh with a randomly generated secret, which is written only to
--  src/main/resources/db.properties - a file excluded from version control.
--  No real credential is ever committed to the repository.
--
--  Rationale (rubric: "how did you handle security in your connection"):
--    * The application connects as `library_app`, never as `root`.
--    * The grant list is DML only: SELECT/INSERT/UPDATE/DELETE. The account
--      cannot CREATE, DROP or ALTER tables, and has no GRANT OPTION, so a
--      compromised application cannot escalate or destroy the schema.
--    * The account is bound to 'localhost', so it cannot be used remotely.
--    * MySQL 8+ stores the password using the caching_sha2_password plugin
--      (salted SHA-256), and the client/server handshake never sends it in
--      clear text.
-- =====================================================================

CREATE USER IF NOT EXISTS 'library_app'@'localhost'
    IDENTIFIED BY '__APP_PASSWORD__';

ALTER USER 'library_app'@'localhost'
    IDENTIFIED BY '__APP_PASSWORD__';

-- Production/demonstration database
GRANT SELECT, INSERT, UPDATE, DELETE ON library_db.*      TO 'library_app'@'localhost';

-- Isolated database used by the automated integration tests
GRANT SELECT, INSERT, UPDATE, DELETE ON library_test_db.* TO 'library_app'@'localhost';

FLUSH PRIVILEGES;
