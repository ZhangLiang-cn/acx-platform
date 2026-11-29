# ACX safe updater - keeps PostgreSQL and Ollama volumes
$ErrorActionPreference = "Stop"
Set-Location $PSScriptRoot
if (-not (Get-Command docker -ErrorAction SilentlyContinue)) { throw "Docker Desktop is required." }
$backupDir = Join-Path $PSScriptRoot "backups"
New-Item -ItemType Directory -Force -Path $backupDir | Out-Null
$stamp = Get-Date -Format "yyyyMMdd-HHmmss"
$containers = docker compose ps --status running --services
if ($containers -contains "postgres") {
    Write-Host "Backing up PostgreSQL before update..."
    docker compose exec -T postgres pg_dump -U acx acx | Set-Content -Path (Join-Path $backupDir "acx-$stamp.sql") -Encoding utf8
}
if (Test-Path (Join-Path $PSScriptRoot ".git")) {
    git pull --ff-only
    if ($LASTEXITCODE -ne 0) { throw "Git update failed; current containers and data were not changed." }
} else {
    throw "Git metadata is missing. Download a complete ACX release package before updating."
}
docker compose up --build -d
if ($LASTEXITCODE -ne 0) {
    docker compose logs --tail 100 acx
    throw "Update failed. Existing persistent volumes were retained."
}
docker compose ps
Write-Host "ACX update completed. Database backup: $backupDir\acx-$stamp.sql" -ForegroundColor Green
