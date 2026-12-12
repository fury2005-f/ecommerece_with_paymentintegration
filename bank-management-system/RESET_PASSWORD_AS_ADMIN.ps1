# Run this script as Administrator!
# Right-click PowerShell -> "Run as Administrator"

Write-Host "=== MySQL Root Password Reset ===" -ForegroundColor Cyan
Write-Host ""

$mysqlDir = "C:\Program Files\MySQL\MySQL Server 8.0\bin"
$initFile = "$env:TEMP\mysql_reset.sql"

# Write reset SQL
Set-Content -Path $initFile -Value "ALTER USER 'root'@'localhost' IDENTIFIED WITH mysql_native_password BY ''; FLUSH PRIVILEGES;"
Write-Host "[1/3] Created init SQL file at: $initFile" -ForegroundColor Green

# Stop MySQL service
Write-Host "[2/3] Stopping MySQL80 service..." -ForegroundColor Yellow
Stop-Service -Name "MySQL80" -Force
Start-Sleep -Seconds 3
Write-Host "      MySQL stopped." -ForegroundColor Green

# Start mysqld with init-file to apply password reset
Write-Host "[3/3] Starting MySQL with init file (password reset)..." -ForegroundColor Yellow
$proc = Start-Process -FilePath "$mysqlDir\mysqld.exe" `
    -ArgumentList "--init-file=`"$initFile`"" `
    -PassThru -NoNewWindow
Start-Sleep -Seconds 6
Stop-Process -Id $proc.Id -Force -ErrorAction SilentlyContinue
Start-Sleep -Seconds 2

# Restart MySQL normally
Write-Host "      Restarting MySQL service normally..." -ForegroundColor Yellow
Start-Service -Name "MySQL80"
Start-Sleep -Seconds 3

# Test
Write-Host ""
Write-Host "Testing connection (no password)..." -ForegroundColor Cyan
$test = & "$mysqlDir\mysql.exe" -u root --password= -e "SELECT 'SUCCESS' AS Result;" 2>&1
if ($LASTEXITCODE -eq 0) {
    Write-Host "PASSWORD REMOVED SUCCESSFULLY!" -ForegroundColor Green
    Write-Host $test
} else {
    Write-Host "Something went wrong. Output:" -ForegroundColor Red
    Write-Host $test
}

Remove-Item $initFile -ErrorAction SilentlyContinue
Write-Host ""
Write-Host "Done! You can now run: setup_and_run.bat" -ForegroundColor Cyan
pause
