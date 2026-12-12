@echo off
echo Building Bank Management System...
echo.

set MYSQL_DRIVER=mysql-connector-java-5.1.49.jar

if not exist "%MYSQL_DRIVER%" (
    echo ERROR: MySQL JDBC driver not found!
    pause
    exit /b 1
)

if not exist "out" mkdir out

echo Compiling Java files...

pushd src\bank

for %%f in (*.java) do (
    echo Compiling %%f ...
    javac -cp "..\..\%MYSQL_DRIVER%" -d ..\..\out "%%f"
)

popd

if %ERRORLEVEL% NEQ 0 (
    echo Compilation failed!
    pause
    exit /b 1
)

echo.
echo Build successful!
echo.
echo To run the application, use:
echo java -cp "%MYSQL_DRIVER%;out" bank.login
echo.
pause
