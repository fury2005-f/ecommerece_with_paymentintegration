<#
  One-command control for the Ultimate E-commerce stack (Windows / PowerShell).
    .\run.ps1 up        full stack (infra + 3 backends + paysave dashboard + kafka-ui), then seed
    .\run.ps1 core      low-RAM: infra + 3 backends only
    .\run.ps1 seed      (re)run the three seed endpoints
    .\run.ps1 down      stop + remove
    .\run.ps1 logs      tail logs
    .\run.ps1 ps        status
#>
param([string]$cmd = "up")

$ErrorActionPreference = "Stop"
Set-Location $PSScriptRoot

if (-not (Test-Path ".env")) { Write-Host "creating .env from .env.example"; Copy-Item ".env.example" ".env" }

function Env($name, $default) {
  $line = (Get-Content .env | Where-Object { $_ -match "^\s*$name=" } | Select-Object -First 1)
  if ($line) { return ($line -split "=", 2)[1].Trim() } else { return $default }
}
$ECOM = Env "ECOMMERCE_SERVICE_PORT" "8082"
$BANK = Env "BANK_PAYMENT_SERVICE_PORT" "8083"
$PAY  = Env "PAYSAVE_BACKEND_PORT" "8081"

function Wait-Healthy {
  Write-Host "waiting for backends to report healthy (up to ~180s)..."
  for ($i = 0; $i -lt 60; $i++) {
    $rows = docker compose ps --format "{{.Service}} {{.Health}}" 2>$null |
            Where-Object { $_ -match "ecommerce-service|bank-payment-service|paysave-backend" }
    if ($rows -and -not ($rows | Where-Object { $_ -notmatch "healthy" })) {
      Write-Host "all backends healthy."; return
    }
    Start-Sleep -Seconds 3
  }
  Write-Host "WARNING: not all services healthy yet; retry '.\run.ps1 seed' shortly." -ForegroundColor Yellow
}

function Seed {
  Write-Host "== seeding ecommerce catalog =="
  try { Invoke-RestMethod -Method Post "http://localhost:$ECOM/api/dev/seed" | Out-Null; Write-Host "  ok" } catch { Write-Host "  (ecommerce seed failed)" -ForegroundColor Yellow }
  Write-Host "== seeding bank demo accounts (A0001 funded, A0002 under-funded) =="
  try { Invoke-RestMethod -Method Post "http://localhost:$BANK/dev/seed" | Out-Null; Write-Host "  ok" } catch { Write-Host "  (bank seed failed)" -ForegroundColor Yellow }
  Write-Host "== seeding paysave demo batch =="
  try {
    $login = Invoke-RestMethod -Method Post "http://localhost:$PAY/api/auth/login" -ContentType "application/json" -Body '{"username":"admin","password":"admin123"}'
    Invoke-RestMethod -Method Post "http://localhost:$PAY/api/seed" -Headers @{ Authorization = "Bearer $($login.token)" } | Out-Null
    Write-Host "  ok"
  } catch { Write-Host "  (paysave seed skipped - pipeline still works from live PaymentFailed events)" -ForegroundColor Yellow }
}

function Urls {
@"

  ───────────────────────────────────────────────
   Storefront             http://localhost:$(Env 'ECOMMERCE_STOREFRONT_PORT' '5174')
   Bank Console           http://localhost:$BANK/console   (open an account, add funds)
   paysave dashboard      http://localhost:$PAY      (admin / admin123)
   Kafka UI               http://localhost:$(Env 'KAFKA_UI_PORT' '8090')
   ecommerce API          http://localhost:$ECOM/api
   bank API               http://localhost:$BANK
   event stream (SSE)     http://localhost:$ECOM/api/events/stream
  ───────────────────────────────────────────────
"@ | Write-Host
}

switch ($cmd) {
  "up"   { docker compose --profile full up --build -d; Wait-Healthy; Seed; Urls; Start-Process "http://localhost:$(Env 'ECOMMERCE_STOREFRONT_PORT' '5174')/apps" }
  "core" { docker compose up --build -d; Wait-Healthy; Seed; Urls }
  "seed" { Seed }
  "down" { docker compose --profile full --profile observability down }
  "logs" { docker compose logs -f }
  "ps"   { docker compose ps }
  default { Write-Host "usage: .\run.ps1 {up|core|seed|down|logs|ps}" }
}
