-- Update MySQL root password and application passwords to 123456
-- Run this after connecting to MySQL

-- Change root password (run this from MySQL command line or use change_mysql_password.bat)
-- ALTER USER 'root'@'localhost' IDENTIFIED BY '123456';
-- FLUSH PRIVILEGES;

-- Update application user passwords in the bank database
USE bank;

-- Update admin passwords
UPDATE admin SET password = '123456' WHERE cust_id IN ('admin1', 'admin2');

-- Update user table passwords
UPDATE user SET password = '123456' WHERE username = 'admin';

-- Verify changes
SELECT 'Admin passwords:' AS Info;
SELECT * FROM admin;

SELECT 'User passwords:' AS Info;
SELECT * FROM user;

