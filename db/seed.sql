-- =====================================================================
--  Meridian Library Management System - Demonstration Data
--  Apply with : mysql -u root < db/seed.sql   (run schema.sql first)
--
--  The data set is deliberately small but shaped to exercise every module:
--    * overlapping titles/authors so the Trie prefix search returns results
--    * shared borrowing history so the co-borrowing graph has real edges
--    * a mix of returned, active and overdue loans for the overdue monitor
-- =====================================================================

USE library_db;

DELETE FROM loans;
DELETE FROM members;
DELETE FROM books;

ALTER TABLE books   AUTO_INCREMENT = 1;
ALTER TABLE members AUTO_INCREMENT = 1;
ALTER TABLE loans   AUTO_INCREMENT = 1;

-- ---------------------------------------------------------------------
-- Catalogue
-- ---------------------------------------------------------------------
INSERT INTO books (isbn, title, author, category, published_year, total_copies, available_copies) VALUES
('978-0132350884', 'Clean Code',                              'Robert C. Martin',   'Software Engineering', 2008, 4, 4),
('978-0134494166', 'Clean Architecture',                      'Robert C. Martin',   'Software Engineering', 2017, 3, 3),
('978-0201633610', 'Design Patterns',                         'Erich Gamma',        'Software Engineering', 1994, 2, 2),
('978-0134685991', 'Effective Java',                          'Joshua Bloch',       'Programming',          2018, 5, 5),
('978-1617294945', 'Java Concurrency in Practice',            'Brian Goetz',        'Programming',          2006, 2, 2),
('978-0596009205', 'Head First Design Patterns',              'Eric Freeman',       'Software Engineering', 2004, 3, 3),
('978-0262033848', 'Introduction to Algorithms',              'Thomas H. Cormen',   'Algorithms',           2009, 3, 3),
('978-0321573513', 'Algorithms',                              'Robert Sedgewick',   'Algorithms',           2011, 2, 2),
('978-0134610993', 'Computer Networking',                     'James F. Kurose',    'Networking',           2016, 2, 2),
('978-0133594140', 'Computer Networks',                       'Andrew S. Tanenbaum','Networking',           2010, 1, 1),
('978-0136042594', 'Artificial Intelligence: A Modern Approach','Stuart Russell',   'Artificial Intelligence', 2020, 3, 3),
('978-0262035613', 'Deep Learning',                           'Ian Goodfellow',     'Artificial Intelligence', 2016, 2, 2),
('978-1449373320', 'Designing Data-Intensive Applications',   'Martin Kleppmann',   'Databases',            2017, 4, 4),
('978-0321884497', 'Database Systems',                        'Ramez Elmasri',      'Databases',            2015, 2, 2),
('978-0596517748', 'JavaScript: The Good Parts',              'Douglas Crockford',  'Programming',          2008, 2, 2),
('978-1593279509', 'Eloquent JavaScript',                     'Marijn Haverbeke',   'Programming',          2018, 3, 3),
('978-0135957059', 'The Pragmatic Programmer',                'David Thomas',       'Software Engineering', 2019, 3, 3),
('978-0201485677', 'Refactoring',                             'Martin Fowler',      'Software Engineering', 1999, 2, 2),
('978-1491950357', 'Building Microservices',                  'Sam Newman',         'Architecture',         2015, 2, 2),
('978-0321125217', 'Domain-Driven Design',                    'Eric Evans',         'Architecture',         2003, 2, 2),
('978-0134757599', 'Refactoring to Patterns',                 'Joshua Kerievsky',   'Software Engineering', 2004, 1, 1),
('978-0596007126', 'Head First Java',                         'Kathy Sierra',       'Programming',          2005, 4, 4);

-- ---------------------------------------------------------------------
-- Members
-- ---------------------------------------------------------------------
INSERT INTO members (membership_no, full_name, email, phone, join_date, status) VALUES
('MEM-0001', 'Alice Bennett',   'alice.bennett@example.com',   '07700 900101', '2024-09-12', 'ACTIVE'),
('MEM-0002', 'Bilal Ahmed',     'bilal.ahmed@example.com',     '07700 900102', '2024-10-03', 'ACTIVE'),
('MEM-0003', 'Chloe Davies',    'chloe.davies@example.com',    '07700 900103', '2025-01-21', 'ACTIVE'),
('MEM-0004', 'Daniel Okafor',   'daniel.okafor@example.com',   '07700 900104', '2025-02-14', 'ACTIVE'),
('MEM-0005', 'Elena Rossi',     'elena.rossi@example.com',     '07700 900105', '2025-03-30', 'ACTIVE'),
('MEM-0006', 'Farhan Iqbal',    'farhan.iqbal@example.com',    '07700 900106', '2025-05-18', 'ACTIVE'),
('MEM-0007', 'Grace Williams',  'grace.williams@example.com',  '07700 900107', '2025-06-02', 'SUSPENDED'),
('MEM-0008', 'Hugo Martinez',   'hugo.martinez@example.com',   '07700 900108', '2025-07-11', 'ACTIVE');

-- ---------------------------------------------------------------------
-- Loan history
--   Returned loans build the co-borrowing graph used by recommendations.
-- ---------------------------------------------------------------------
INSERT INTO loans (book_id, member_id, loan_date, due_date, return_date, status) VALUES
-- Alice: clean-code / architecture reader
(1, 1, '2026-01-05', '2026-01-19', '2026-01-17', 'RETURNED'),
(2, 1, '2026-01-20', '2026-02-03', '2026-02-01', 'RETURNED'),
(3, 1, '2026-02-05', '2026-02-19', '2026-02-18', 'RETURNED'),
-- Bilal: same cluster, so 1-2-3 gain strong edges
(1, 2, '2026-02-10', '2026-02-24', '2026-02-22', 'RETURNED'),
(3, 2, '2026-03-01', '2026-03-15', '2026-03-12', 'RETURNED'),
(6, 2, '2026-03-16', '2026-03-30', '2026-03-28', 'RETURNED'),
-- Chloe: algorithms cluster
(7, 3, '2026-02-02', '2026-02-16', '2026-02-15', 'RETURNED'),
(8, 3, '2026-02-18', '2026-03-04', '2026-03-01', 'RETURNED'),
(4, 3, '2026-03-05', '2026-03-19', '2026-03-18', 'RETURNED'),
-- Daniel: data / AI cluster
(13, 4, '2026-03-02', '2026-03-16', '2026-03-14', 'RETURNED'),
(11, 4, '2026-03-18', '2026-04-01', '2026-03-30', 'RETURNED'),
(12, 4, '2026-04-02', '2026-04-16', '2026-04-15', 'RETURNED'),
-- Elena: overlaps Alice's cluster and Daniel's cluster (bridge node)
(2, 5, '2026-04-01', '2026-04-15', '2026-04-13', 'RETURNED'),
(13, 5, '2026-04-16', '2026-04-30', '2026-04-28', 'RETURNED'),
(17, 5, '2026-05-01', '2026-05-15', '2026-05-14', 'RETURNED'),
-- Farhan: programming cluster
(4, 6, '2026-04-10', '2026-04-24', '2026-04-22', 'RETURNED'),
(22, 6, '2026-04-25', '2026-05-09', '2026-05-08', 'RETURNED'),
(5, 6, '2026-05-10', '2026-05-24', '2026-05-22', 'RETURNED'),
-- Hugo
(16, 8, '2026-05-02', '2026-05-16', '2026-05-15', 'RETURNED'),
(15, 8, '2026-05-18', '2026-06-01', '2026-05-30', 'RETURNED'),

-- --- Currently on loan (dates relative to "today" so the demo always works) ---
(1,  3, DATE_SUB(CURDATE(), INTERVAL  4 DAY), DATE_ADD(CURDATE(), INTERVAL 10 DAY), NULL, 'ON_LOAN'),
(4,  1, DATE_SUB(CURDATE(), INTERVAL  7 DAY), DATE_ADD(CURDATE(), INTERVAL  7 DAY), NULL, 'ON_LOAN'),
(13, 2, DATE_SUB(CURDATE(), INTERVAL  2 DAY), DATE_ADD(CURDATE(), INTERVAL 12 DAY), NULL, 'ON_LOAN'),
(7,  6, DATE_SUB(CURDATE(), INTERVAL 10 DAY), DATE_ADD(CURDATE(), INTERVAL  4 DAY), NULL, 'ON_LOAN'),

-- --- Overdue: drive the background overdue-monitor thread ---
(11, 5, DATE_SUB(CURDATE(), INTERVAL 30 DAY), DATE_SUB(CURDATE(), INTERVAL 16 DAY), NULL, 'ON_LOAN'),
(19, 4, DATE_SUB(CURDATE(), INTERVAL 24 DAY), DATE_SUB(CURDATE(), INTERVAL 10 DAY), NULL, 'ON_LOAN'),
(20, 8, DATE_SUB(CURDATE(), INTERVAL 19 DAY), DATE_SUB(CURDATE(), INTERVAL  5 DAY), NULL, 'ON_LOAN');

-- Keep available_copies consistent with the ON_LOAN rows inserted above.
UPDATE books b
SET b.available_copies = b.total_copies - (
    SELECT COUNT(*) FROM loans l
    WHERE l.book_id = b.book_id AND l.status = 'ON_LOAN'
);
