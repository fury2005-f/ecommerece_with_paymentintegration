# Password Update Guide

This guide will help you update all passwords in the Bank Management System to **123456**.

## Steps to Update Passwords

### 1. Change MySQL Root Password

Run the script:
```
change_mysql_password.bat
```

Or manually:
```sql
ALTER USER 'root'@'localhost' IDENTIFIED BY '123456';
FLUSH PRIVILEGES;
```

### 2. Update Application User Passwords in Database

Connect to MySQL:
```bash
cd C:\xampp\mysql\bin
.\mysql.exe -u root -p
```
(Enter password: 123456)

Then run:
```sql
USE bank;
UPDATE admin SET password = '123456' WHERE cust_id IN ('admin1', 'admin2');
UPDATE user SET password = '123456' WHERE username = 'admin';
```

Or use the provided SQL file:
```bash
.\mysql.exe -u root -p bank < update_passwords.sql
```

### 3. Update Java Code Database Connection Password

**IMPORTANT:** You need to update the Java source files if they have hardcoded database passwords.

1. Open all Java files in `src\bank\` directory
2. Search for: `bharath123` or any hardcoded password
3. Replace with: `123456`
4. Look for database connection code like:
   ```java
   Connection conn = DriverManager.getConnection(
       "jdbc:mysql://localhost/bank", 
       "root", 
       "bharath123"  // <-- Change this to "123456"
   );
   ```

Common files to check:
- `src\bank\login.java`
- `src\bank\DBConnection.java` (or similar)
- `src\bank\DatabaseConnection.java` (or similar)
- Any file with `getConnection` method

### 4. Recompile and Run

After updating passwords:
```bash
build.bat
run.bat
```

## Default Login Credentials

After updating, use these credentials to login:
- **Username:** admin
- **Password:** 123456

Or for admin accounts:
- **Username:** admin1 or admin2
- **Password:** 123456

## Verification

To verify passwords were updated:
```sql
USE bank;
SELECT * FROM admin;
SELECT * FROM user;
```

All passwords should show as: **123456**

