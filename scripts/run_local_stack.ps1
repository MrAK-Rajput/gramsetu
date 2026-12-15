<#
.SYNOPSIS
Starts the complete GramSetu local stack (PostgreSQL/PostGIS, MinIO, Alembic migrations, seed data, AI service, Backend API, and Web Admin).
#>
param(
    [switch]$SkipSeed,
    [switch]$StopOnly
)

$ErrorActionPreference = "Stop"
$RepoRoot = Split-Path -Parent $PSScriptRoot
Push-Location $RepoRoot

try {
    if ($StopOnly) {
        docker compose --env-file .env -f infra/docker-compose.yml down
        Write-Host "Infra containers stopped." -ForegroundColor Yellow
        exit 0
    }

    if (-not (Test-Path ".env")) {
        Copy-Item ".env.example" ".env"
        Write-Host "Created .env from .env.example (fill LLM_API_KEY before calling Gemini endpoints)." -ForegroundColor Yellow
    }

    Write-Host "[1/5] Starting PostgreSQL/PostGIS and MinIO containers..." -ForegroundColor Cyan
    docker compose --env-file .env -f infra/docker-compose.yml up -d

    Write-Host "[2/5] Running PostgreSQL migrations..." -ForegroundColor Cyan
    Push-Location backend
    uv run alembic upgrade head
    if (-not $SkipSeed) {
        Write-Host "[3/5] Applying idempotent dev seed data..." -ForegroundColor Cyan
        uv run python -m scripts.seed_dev
    }
    Pop-Location

    Write-Host "[4/5] Starting AI Service (127.0.0.1:8001) and Backend API (127.0.0.1:8000)..." -ForegroundColor Cyan
    $aiProc = Start-Process -FilePath "uv" -ArgumentList @("run", "fastapi", "dev", "app/main.py", "--host", "127.0.0.1", "--port", "8001") -WorkingDirectory (Join-Path $RepoRoot "ai-service") -PassThru
    $apiProc = Start-Process -FilePath "uv" -ArgumentList @("run", "fastapi", "dev", "app/main.py", "--host", "0.0.0.0", "--port", "8000") -WorkingDirectory (Join-Path $RepoRoot "backend") -PassThru

    Write-Host "[5/5] Stack started:" -ForegroundColor Green
    Write-Host "  Backend API : http://127.0.0.1:8000/docs  (PID $($apiProc.Id))"
    Write-Host "  AI Service  : http://127.0.0.1:8001/docs  (PID $($aiProc.Id))"
    Write-Host "  MinIO       : http://127.0.0.1:9001"
    Write-Host "  Android AVD : configure base URL http://10.0.2.2:8000/"
} finally {
    Pop-Location
}
