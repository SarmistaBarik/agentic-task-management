-- Development-only test accounts (dev profile; never included in production). Passwords:
--   alice / alice-password
--   bob   / bob-password
INSERT INTO user_account (username, password_hash, created_at)
SELECT 'alice', '{bcrypt}$2a$10$M/JiDx28il11rBiWbDnjUOzVBI6vcx1Jl5arHWWj/amHGqss26sFG', CURRENT_TIMESTAMP
WHERE NOT EXISTS (SELECT 1 FROM user_account WHERE username = 'alice');

INSERT INTO user_account (username, password_hash, created_at)
SELECT 'bob', '{bcrypt}$2a$10$TiX52moKf21izOXLmlR5LuNWQr4gyc01ngw6I7h1x7XC35ccV7Ntu', CURRENT_TIMESTAMP
WHERE NOT EXISTS (SELECT 1 FROM user_account WHERE username = 'bob');
