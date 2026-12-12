@echo off
setlocal

set DB_PASS=
set DB_USER=root
set JAR=mysql-connector-java-8.0.33.jar

echo ========================================
echo  Bank Management System - Setup & Run
echo ========================================
echo.

echo [1/4] Testing MySQL connection...
mysql -u %DB_USER% -p%DB_PASS% -e "SELECT 1" >nul 2>&1
if %ERRORLEVEL% NEQ 0 (
    echo ERROR: Could not connect to MySQL with provided credentials!
    echo Please check your MySQL root password.
    pause
    exit /b 1
)
echo OK - MySQL connection successful.
echo.

echo [2/4] Setting up database...
mysql -u %DB_USER% -p%DB_PASS% < sql\database_setup.sql
if %ERRORLEVEL% NEQ 0 (
    echo ERROR: Database setup failed!
    pause
    exit /b 1
)
echo OK - Database 'bank' setup complete.
echo.

echo [3/4] Compiling Java source files...
if not exist "out" mkdir out
javac -cp "%JAR%" -d out src\bank\*.java
if %ERRORLEVEL% NEQ 0 (
    echo ERROR: Compilation failed!
    pause
    exit /b 1
)
echo OK - Compilation successful.
echo.

echo [4/4] Launching application...
echo  Default login: admin / 123456
echo.
java -cp "%JAR%;out" bank.login

pause
