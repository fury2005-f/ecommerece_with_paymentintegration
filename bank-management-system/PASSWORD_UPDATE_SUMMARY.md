# Password Update Summary

All passwords in the Bank Management System have been updated to **123456**.

## ✅ What Was Changed

### 1. SQL Database Setup File
- **File:** `sql/database_setup.sql`
- **Changes:**
  - Admin passwords: `admin1` and `admin2` → **123456**
  - User password: `admin` → **123456**

### 2. Java Source Files (Database Connection Passwords)
All Java files have been updated to use password **123456** for MySQL root connection:

- ✅ `src/bank/login.java` - Line 124
- ✅ `src/bank/account.java` - Lines 154, 176, 201
- ✅ `src/bank/deposit.java` - Lines 216, 258
- ✅ `src/bank/withdraw.java` - Lines 206, 248
- ✅ `src/bank/balance.java` - Line 151

**Changed from:** `"bharath123"`  
**Changed to:** `"123456"`

## 📋 Next Steps

### Step 1: Change MySQL Root Password
Run the provided script:
```bash
change_mysql_password.bat
```

Or manually:
```sql
ALTER USER 'root'@'localhost' IDENTIFIED BY '123456';
FLUSH PRIVILEGES;
```

### Step 2: Update Database User Passwords
Connect to MySQL and run:
```bash
cd C:\xampp\mysql\bin
.\mysql.exe -u root -p
```
(Enter password: **123456**)

Then run:
```sql
USE bank;
UPDATE admin SET password = '123456' WHERE cust_id IN ('admin1', 'admin2');
UPDATE user SET password = '123456' WHERE username = 'admin';
```

Or use the SQL file:
```bash
.\mysql.exe -u root -p bank < update_passwords.sql
```

### Step 3: Recompile Java Files
```bash
build.bat
```

### Step 4: Run the Application
```bash
run.bat
```

## 🔑 Default Login Credentials

After updating, use these credentials:

**Application Login:**
- Username: `admin`
- Password: `123456`

**Admin Accounts:**
- Username: `admin1` or `admin2`
- Password: `123456`

**MySQL Root:**
- Username: `root`
- Password: `123456`

## ✨ All Done!

Your Bank Management System is now configured with password **123456** throughout. You can now:
1. Connect to MySQL with root password: **123456**
2. Login to the application with username: `admin` and password: **123456**
3. All database connections in Java code use password: **123456**

