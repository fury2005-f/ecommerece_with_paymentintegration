# PowerShell script to run Bank Management System
Write-Host "Bank Management System - Launcher" -ForegroundColor Cyan
Write-Host "=================================" -ForegroundColor Cyan
Write-Host ""

# Check if MySQL driver exists
$driverFiles = Get-ChildItem -Filter "mysql-connector*.jar" | Select-Object -First 1

if (-not $driverFiles) {
    Write-Host "ERROR: MySQL JDBC driver not found!" -ForegroundColor Red
    Write-Host ""
    Write-Host "Please download mysql-connector-java.jar and place it in this directory." -ForegroundColor Yellow
    Write-Host "Download from: https://dev.mysql.com/downloads/connector/j/" -ForegroundColor Yellow
    Write-Host ""
    pause
    exit 1
}

$driverPath = $driverFiles.Name
Write-Host "Found MySQL driver: $driverPath" -ForegroundColor Green

# Check if compiled classes exist
if (-not (Test-Path "out\bank\login.class")) {
    Write-Host ""
    Write-Host "Classes not compiled. Compiling now..." -ForegroundColor Yellow
    
    # Create output directory
    if (-not (Test-Path "out")) {
        New-Item -ItemType Directory -Path "out" | Out-Null
    }
    
    # Compile
    Write-Host "Compiling Java files..." -ForegroundColor Yellow
    javac -cp "$driverPath" -d out src\bank\*.java
    
    if ($LASTEXITCODE -ne 0) {
        Write-Host "Compilation failed!" -ForegroundColor Red
        pause
        exit 1
    }
    
    Write-Host "Compilation successful!" -ForegroundColor Green
    Write-Host ""
}

# Run the application
Write-Host "Starting Bank Management System..." -ForegroundColor Cyan
Write-Host ""
java -cp "$driverPath;out" bank.login

if ($LASTEXITCODE -ne 0) {
    Write-Host ""
    Write-Host "Application failed to start. Check error messages above." -ForegroundColor Red
    pause
}


