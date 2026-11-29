# ACX safe updater - backs up database and secrets, preserves both persistent volumes
$ErrorActionPreference = "Stop"
Set-Location $PSScriptRoot
if (-not (Get-Command docker -ErrorAction SilentlyContinue)) { throw "Docker Desktop is required." }
$backupDir = Join-Path $PSScriptRoot "backups"
# Fail closed: an upgrade must not proceed without a verified database backup.
& (Join-Path $PSScriptRoot "backup.ps1") -OutputDirectory $backupDir -IncludeSecrets
if (Test-Path (Join-Path $PSScriptRoot ".git")) {
    git pull --ff-only
    if ($LASTEXITCODE -ne 0) { throw "Git update failed; current containers and data were not changed." }
} else {
    throw "Git metadata is missing. Clone the complete ACX branch before updating."
}
Write-Host "Rebuilding ACX without stale Docker build cache..."
docker compose build --pull --no-cache acx
if ($LASTEXITCODE -ne 0) {
    docker compose logs --tail 100 acx
    throw "Image build failed. Existing containers and persistent volumes were retained."
}
docker compose up -d postgres ollama
if ($LASTEXITCODE -ne 0) { throw "PostgreSQL or Ollama service could not be started." }
docker compose up -d --force-recreate acx
if ($LASTEXITCODE -ne 0) {
    docker compose logs --tail 100 acx
    throw "ACX restart failed. PostgreSQL and Ollama data volumes were retained."
}
docker compose ps
Write-Host "ACX update completed. Backups: $backupDir" -ForegroundColor Green
