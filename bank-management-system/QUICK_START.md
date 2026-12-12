# Quick Start Guide - Bank Management System

## Step-by-Step Instructions to Run the Application

### Step 1: Install Prerequisites

1. **Java JDK** (if not installed):
   - Download from: https://www.oracle.com/java/technologies/downloads/
   - Verify installation: Open Command Prompt and type `java -version`

2. **MySQL Server** (if not installed):
   - Download from: https://dev.mysql.com/downloads/mysql/
   - Install and start MySQL service

3. **MySQL JDBC Driver**:
   - Download from: https://dev.mysql.com/downloads/connector/j/
   - Download the JAR file (e.g., `mysql-connector-java-8.0.33.jar`)
   - Place it in the `bank-management-system` folder

### Step 2: Set Up Database

**Option A: Using MySQL Command Line**
```bash
# Open Command Prompt or PowerShell
cd "C:\Users\My PC\bank-management-system"

# Run the SQL script (replace 'root' with your MySQL username if different)
mysql -u root -p < sql\database_setup.sql
# Enter your MySQL password when prompted
```

**Option B: Using MySQL Workbench**
1. Open MySQL Workbench
2. Connect to your MySQL server
3. Open `sql\database_setup.sql`
4. Execute the script (Ctrl+Shift+Enter)

**Option C: Manual Setup**
1. Open MySQL command line or Workbench
2. Copy and paste the contents of `sql\database_setup.sql`
3. Execute the commands

### Step 3: Configure Database Connection (if needed)

If your MySQL password is not empty, edit the connection strings in these files:
- `src\bank\login.java`
- `src\bank\account.java`
- `src\bank\balance.java`
- `src\bank\deposit.java`
- `src\bank\withdraw.java`

Change this line in each file:
```java
con1 = DriverManager.getConnection("jdbc:mysql://localhost/bank", "root", "");
```
To:
```java
con1 = DriverManager.getConnection("jdbc:mysql://localhost/bank", "root", "YOUR_PASSWORD");
```

### Step 4: Compile the Application

**Using Command Prompt/PowerShell:**

```powershell
# Navigate to project directory
cd "C:\Users\My PC\bank-management-system"

# Compile (replace with your actual MySQL driver filename)
javac -cp "mysql-connector-java-8.0.33.jar" -d out src\bank\*.java
```

**Or use the build script:**
1. Edit `build.bat` and update the MySQL driver filename
2. Double-click `build.bat` or run it from command line

### Step 5: Run the Application

**Using Command Prompt/PowerShell:**

```powershell
# Navigate to project directory
cd "C:\Users\My PC\bank-management-system"

# Run the application (replace with your actual MySQL driver filename)
java -cp "mysql-connector-java-8.0.33.jar;out" bank.login
```

**Or use the run script:**
1. Edit `run.bat` and update the MySQL driver filename
2. Double-click `run.bat` or run it from command line

### Step 6: Login

Use these default credentials:
- **Username**: `admin`
- **Password**: `admin123`

---

## Troubleshooting

### "java: command not found"
- Java is not installed or not in PATH
- Install JDK and add it to system PATH

### "ClassNotFoundException: com.mysql.jdbc.Driver"
- MySQL JDBC driver not found
- Make sure the JAR file is in the classpath
- For MySQL 8.x, you might need to use `com.mysql.cj.jdbc.Driver`

### "Access denied for user 'root'@'localhost'"
- Wrong MySQL password
- Update connection strings in Java files with correct password

### "Unknown database 'bank'"
- Database not created
- Run `sql\database_setup.sql` script

### "Table 'user' doesn't exist"
- Tables not created
- Run `sql\database_setup.sql` script

---

## Alternative: Using an IDE (Eclipse/NetBeans/IntelliJ)

1. **Import Project:**
   - Eclipse: File → Import → Existing Projects into Workspace
   - NetBeans: File → Open Project
   - IntelliJ: File → Open

2. **Add MySQL Driver:**
   - Right-click project → Properties → Libraries
   - Add External JAR → Select `mysql-connector-java.jar`

3. **Run:**
   - Right-click `login.java` → Run As → Java Application

---

## Quick Test

After setup, you can add sample data:
```bash
mysql -u root -p bank < sql\sample_data.sql
```

This will add sample customers and accounts for testing.

