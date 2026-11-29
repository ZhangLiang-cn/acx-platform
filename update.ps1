# ACX safe updater - backs up database and secrets, preserves both persistent volumes
$ErrorActionPreference = "Stop"
Set-Location $PSScriptRoot
if (-not (Get-Command docker -ErrorAction SilentlyContinue)) { throw "Docker Desktop is required." }
$backupDir = Join-Path $PSScriptRoot "backups"
New-Item -ItemType Directory -Force -Path $backupDir | Out-Null
$stamp = Get-Date -Format "yyyyMMdd-HHmmss"
$envPath = Join-Path $PSScriptRoot ".env"
if (Test-Path $envPath) { Copy-Item $envPath (Join-Path $backupDir ".env-$stamp.bak") -Force }
$containers = docker compose ps --status running --services
if ($containers -contains "postgres") {
    Write-Host "Backing up PostgreSQL before update..."
    $dump = docker compose exec -T postgres pg_dump -U acx acx
    if ($LASTEXITCODE -ne 0 -or -not $dump) { throw "Database backup failed; update aborted." }
    $encoding = New-Object System.Text.UTF8Encoding($false)
    [System.IO.File]::WriteAllLines((Join-Path $backupDir "acx-$stamp.sql"), [string[]]$dump, $encoding)
}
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
