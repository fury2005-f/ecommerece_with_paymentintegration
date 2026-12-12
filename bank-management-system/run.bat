@echo off
echo Starting Bank Management System...
echo.

REM Set MySQL JDBC driver path (update this to your actual path)
set MYSQL_DRIVER=mysql-connector-java-5.1.49.jar

REM Check if compiled classes exist
if not exist "out\bank\login.class" (
    echo ERROR: Classes not compiled!
    echo Please run build.bat first.
    pause
    exit /b 1
)

REM Run the application
java -cp "%MYSQL_DRIVER%;out" bank.login

pause

