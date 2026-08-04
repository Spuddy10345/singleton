-- =====================================================================
--  Meridian Library Management System - Database Schema
--  SEN6000 Advanced Programming (WRIT1)
--
--  Target RDBMS : MySQL 8.0+
--  Apply with   : mysql -u root < db/schema.sql
--
--  Security notes (see also db/create_app_user.sql):
--    * The application NEVER connects as root. A dedicated, least-privilege
--      account (library_app) is granted DML only - no DDL, no GRANT option.
--    * All data access from Java uses PreparedStatement placeholders, so the
--      schema below is never concatenated with user input.
--    * CHECK constraints and UNIQUE keys enforce integrity at the database
--      layer as well as in the service layer (defence in depth).
-- =====================================================================

CREATE DATABASE IF NOT EXISTS library_db
    CHARACTER SET utf8mb4
    COLLATE utf8mb4_unicode_ci;

USE library_db;

-- Dropped in reverse dependency order so the script is re-runnable.
DROP TABLE IF EXISTS loans;
DROP TABLE IF EXISTS members;
DROP TABLE IF EXISTS books;

-- ---------------------------------------------------------------------
-- books : the library catalogue
-- ---------------------------------------------------------------------
CREATE TABLE books (
    book_id          INT AUTO_INCREMENT PRIMARY KEY,
    isbn             VARCHAR(20)  NOT NULL,
    title            VARCHAR(255) NOT NULL,
    author           VARCHAR(150) NOT NULL,
    category         VARCHAR(80)  NOT NULL,
    published_year   SMALLINT     NULL,
    total_copies     INT          NOT NULL DEFAULT 1,
    available_copies INT          NOT NULL DEFAULT 1,
    created_at       TIMESTAMP    NOT NULL DEFAULT CURRENT_TIMESTAMP,

    CONSTRAINT uq_books_isbn UNIQUE (isbn),
    CONSTRAINT chk_books_total     CHECK (total_copies >= 0),
    CONSTRAINT chk_books_available CHECK (available_copies >= 0
                                          AND available_copies <= total_copies),
    CONSTRAINT chk_books_year      CHECK (published_year IS NULL
                                          OR published_year BETWEEN 1450 AND 2100)
) ENGINE = InnoDB;

-- Indexes supporting the catalogue search screen (title / author / category).
CREATE INDEX idx_books_title    ON books (title);
CREATE INDEX idx_books_author   ON books (author);
CREATE INDEX idx_books_category ON books (category);

-- ---------------------------------------------------------------------
-- members : registered borrowers
-- ---------------------------------------------------------------------
CREATE TABLE members (
    member_id     INT AUTO_INCREMENT PRIMARY KEY,
    membership_no VARCHAR(20)  NOT NULL,
    full_name     VARCHAR(150) NOT NULL,
    email         VARCHAR(150) NOT NULL,
    phone         VARCHAR(30)  NULL,
    join_date     DATE         NOT NULL,
    status        ENUM('ACTIVE', 'SUSPENDED') NOT NULL DEFAULT 'ACTIVE',

    CONSTRAINT uq_members_membership_no UNIQUE (membership_no),
    CONSTRAINT uq_members_email         UNIQUE (email)
) ENGINE = InnoDB;

CREATE INDEX idx_members_name ON members (full_name);

-- ---------------------------------------------------------------------
-- loans : issue / return history (one row per issued copy)
-- ---------------------------------------------------------------------
CREATE TABLE loans (
    loan_id     INT AUTO_INCREMENT PRIMARY KEY,
    book_id     INT  NOT NULL,
    member_id   INT  NOT NULL,
    loan_date   DATE NOT NULL,
    due_date    DATE NOT NULL,
    return_date DATE NULL,
    status      ENUM('ON_LOAN', 'RETURNED') NOT NULL DEFAULT 'ON_LOAN',

    CONSTRAINT fk_loans_book   FOREIGN KEY (book_id)
        REFERENCES books (book_id)   ON DELETE CASCADE,
    CONSTRAINT fk_loans_member FOREIGN KEY (member_id)
        REFERENCES members (member_id) ON DELETE CASCADE,
    CONSTRAINT chk_loans_dates CHECK (due_date >= loan_date)
) ENGINE = InnoDB;

CREATE INDEX idx_loans_status    ON loans (status);
CREATE INDEX idx_loans_due_date  ON loans (due_date);
CREATE INDEX idx_loans_member    ON loans (member_id);
CREATE INDEX idx_loans_book      ON loans (book_id);

-- Composite index: the "is this member already holding this title?" check and
-- the co-borrowing graph build both read (member_id, book_id) pairs.
CREATE INDEX idx_loans_member_book ON loans (member_id, book_id);
