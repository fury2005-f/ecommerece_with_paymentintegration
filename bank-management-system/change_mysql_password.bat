@echo off
echo ========================================
echo Changing MySQL root password to 123456
echo ========================================
echo.

cd /d C:\xampp\mysql\bin

echo Step 1: Trying to connect without password...
.\mysql.exe -u root -e "ALTER USER 'root'@'localhost' IDENTIFIED BY '123456'; FLUSH PRIVILEGES;" 2>nul

if %ERRORLEVEL% EQU 0 (
    echo.
    echo SUCCESS: MySQL root password changed to 123456!
    echo.
    goto :end
)

echo.
echo Step 2: Connection requires password. Please enter your current password:
echo (Current password is: bharath123)
echo.
.\mysql.exe -u root -p -e "ALTER USER 'root'@'localhost' IDENTIFIED BY '123456'; FLUSH PRIVILEGES;"

if %ERRORLEVEL% EQU 0 (
    echo.
    echo SUCCESS: MySQL root password changed to 123456!
) else (
    echo.
    echo ERROR: Failed to change password. Please check your current password.
)

:end
echo.
echo ========================================
echo Next steps:
echo 1. Update application passwords in database: Run update_passwords.sql
echo 2. Update Java code if it has hardcoded database connection password
echo ========================================
echo.
pause

