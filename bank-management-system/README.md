# Bank Management System

This is a simple Bank Management System I made using Java Swing (for the GUI) and MySQL (for the database). I built this mainly as a college mini project to practice Java, JDBC, and basic database connectivity stuff.

It's nothing fancy, but it covers the basic banking operations like creating accounts, checking balance, depositing, and withdrawing money.

## Features

- **Login Module** – simple login for admin before entering the system
- **Account Management** – create new bank accounts for customers
- **Balance Inquiry** – check balance and customer details of an account
- **Deposit Money** – add money to an existing account
- **Withdraw Money** – withdraw money from an account (it checks if you have enough balance first)

## Things You Need Before Running This

1. **JDK** (Java Development Kit) – 8 or above should work fine
2. **MySQL Server** – I used 5.7, but newer versions should also work
3. **MySQL JDBC Driver jar file** – `mysql-connector-java.jar` (either 5.x or 8.x version)

## Setting Up the Database

1. First, start your MySQL server
2. Open MySQL command line (or Workbench if you prefer GUI)
3. Run the SQL file I've provided to create the database and all the tables:

```bash
mysql -u root -p < sql/database_setup.sql
```

If that doesn't work for some reason, you can just open the `sql/database_setup.sql` file and run the queries manually one by one.

This will create:
- `bank` database
- `customer` table
- `account` table
- `admin` table
- `user` table (used for login)

## Configuration

### Database Connection

By default the project connects to MySQL like this:
- **Host**: localhost
- **Database**: bank
- **Username**: root
- **Password**: (kept empty, since that's what I used while developing)

If your MySQL username/password is different (which it probably will be), you need to go into each Java file and change this line:

```java
con1 = DriverManager.getConnection("jdbc:mysql://localhost/bank", "root", "");
```

Just replace `"root"` with your username and `""` with your password.

### Adding the JDBC Driver

1. Download the MySQL JDBC driver from here: https://dev.mysql.com/downloads/connector/j/
2. Add it to your project:
   - **Eclipse**: Right click project → Properties → Java Build Path → Libraries → Add External JARs
   - **NetBeans**: Right click project → Properties → Libraries → Add JAR/Folder
   - **If using terminal**: use `-cp` flag like `javac -cp "path/to/mysql-connector-java.jar" src/bank/*.java`

## How to Compile and Run

### Command Line Way

1. Go into the project folder:
```bash
cd bank-management-system
```

2. Compile everything:
```bash
javac -cp "path/to/mysql-connector-java.jar" src/bank/*.java
```

3. Run it:
```bash
java -cp "path/to/mysql-connector-java.jar:src" bank.login
```

### IDE Way (Eclipse/NetBeans/IntelliJ)

1. Import this project into your IDE
2. Add the MySQL JDBC jar to the build path
3. Run `login.java` since that's the main/starting file

## Login Details

Once you've run the database setup script, use this to log in:
- **Username**: admin
- **Password**: admin123

(you can obviously change this later in the database if you want)

## Project Structure

```
bank-management-system/
├── src/
│   └── bank/
│       ├── login.java          # login screen
│       ├── mainmenu.java       # main menu after login
│       ├── account.java        # create new account
│       ├── balance.java        # check balance
│       ├── deposit.java        # deposit money
│       └── withdraw.java       # withdraw money
├── sql/
│   └── database_setup.sql      # creates database + tables
└── README.md
```

## How to Use It

1. **Login** – open the app and enter admin credentials
2. **Create Account** – Account menu → New Account. Note: the customer ID you enter must already exist in the customer table
3. **Check Balance** – Account menu → View Balance, then enter the account number
4. **Deposit** – Transaction menu → Deposit, enter account number + amount
5. **Withdraw** – Transaction menu → Withdraw, enter account number + amount (it won't let you withdraw more than what's in the account)

## Database Tables

### customer
- `id` – auto increment primary key
- `customer_id` – unique id for customer
- `customer_name`
- `branch`
- `city`
- `phone`

### account
- `id` – auto increment primary key
- `account_id` – unique
- `customer_id` – foreign key linking to customer table
- `balance`
- `account_type`

### admin
- `cust_id` – primary key
- `password`

### user
- `username` – primary key
- `password`

## Common Errors I Faced (and how I fixed them)

**Connection error / can't connect to DB**
- Check if MySQL service is actually running
- Double check db name, username and password in the code
- Make sure the JDBC jar is added properly to the classpath

**ClassNotFoundException: com.mysql.jdbc.Driver**
- This usually means the driver jar isn't added correctly
- If you're on MySQL 8, you might need `com.mysql.cj.jdbc.Driver` instead of the older one

**Table not found**
- Means you probably forgot to run the setup SQL script
- Also check that your database is actually named `bank`

## A Few Notes

- I'm still using the older `com.mysql.jdbc.Driver` in the code, I know it's deprecated for MySQL 8.x, planning to update it to `com.mysql.cj.jdbc.Driver` later
- Account IDs get auto generated like A0001, A0002, and so on
- Withdraw function checks balance before letting the transaction go through, so no negative balance issues

## License

Made this for learning purposes as part of my coursework, feel free to use it if it helps you too.