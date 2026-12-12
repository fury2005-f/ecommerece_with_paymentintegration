@echo off
echo ========================================
echo Finding and updating Java database passwords
echo ========================================
echo.

REM Common patterns to search for in Java files
echo Searching for database connection code in Java files...
echo.

REM Search for common password patterns
findstr /S /I /N "password.*root\|root.*password\|bharath123\|getConnection" src\*.java src\bank\*.java 2>nul

if %ERRORLEVEL% NEQ 0 (
    echo.
    echo No Java files found or no password patterns detected.
    echo.
    echo Please manually check these files for database connection code:
    echo - src\bank\login.java
    echo - src\bank\*.java (any database connection class)
    echo.
    echo Look for lines like:
    echo   Connection conn = DriverManager.getConnection("jdbc:mysql://localhost/bank", "root", "PASSWORD");
    echo   String password = "bharath123";
    echo.
    echo Change any password from "bharath123" to "123456"
    echo.
)

echo.
echo ========================================
echo Manual Update Instructions:
echo ========================================
echo.
echo 1. Open your Java files in src\bank\ directory
echo 2. Search for: bharath123
echo 3. Replace with: 123456
echo 4. Search for database connection strings like:
echo    - getConnection(..., "root", "PASSWORD")
echo    - password = "PASSWORD"
echo 5. Update any hardcoded passwords to: 123456
echo.
pause

