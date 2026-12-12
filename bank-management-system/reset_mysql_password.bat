@echo off
echo ============================================
echo  MySQL Root Password Reset (Remove Password)
echo ============================================
echo.
echo This script requires Administrator privileges.
echo.

:: Create init SQL file to reset password
echo ALTER USER 'root'@'localhost' IDENTIFIED BY ''; > "%TEMP%\mysql_reset.sql"
echo FLUSH PRIVILEGES; >> "%TEMP%\mysql_reset.sql"

echo [1/3] Stopping MySQL service...
net stop MySQL80
timeout /t 3 /nobreak >nul

echo.
echo [2/3] Starting MySQL with init file to reset password...
"C:\Program Files\MySQL\MySQL Server 8.0\bin\mysqld.exe" --init-file="%TEMP%\mysql_reset.sql" --console --daemonize
timeout /t 5 /nobreak >nul

echo.
echo [3/3] Restarting MySQL service normally...
net start MySQL80
timeout /t 3 /nobreak >nul

echo.
echo Testing connection with no password...
"C:\Program Files\MySQL\MySQL Server 8.0\bin\mysql.exe" -u root --password= -e "SELECT 'Connection OK' AS Status;"

echo.
echo Done! MySQL root now has no password.
del "%TEMP%\mysql_reset.sql"
pause
