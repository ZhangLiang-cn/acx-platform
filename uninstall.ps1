# ACX uninstaller. Data deletion requires an explicit confirmation word.
$ErrorActionPreference = "Stop"
Set-Location $PSScriptRoot
$choice = Read-Host "Type KEEP to remove containers but retain data, or DELETE to erase all ACX data volumes"
if ($choice -eq "KEEP") {
    docker compose down
    Write-Host "Containers removed. acx-db and acx-ollama data volumes were retained." -ForegroundColor Green
} elseif ($choice -eq "DELETE") {
    $confirm = Read-Host "This permanently deletes PostgreSQL records, downloaded Ollama models, .env credentials and local backups. Type DELETE again"
    if ($confirm -ne "DELETE") { throw "Confirmation did not match; nothing was deleted." }
    docker compose down -v
    Remove-Item (Join-Path $PSScriptRoot ".env") -Force -ErrorAction SilentlyContinue
    Remove-Item (Join-Path $PSScriptRoot "backups") -Recurse -Force -ErrorAction SilentlyContinue
    Write-Host "ACX containers, data volumes, generated credentials and local backups removed." -ForegroundColor Yellow
} else {
    throw "No action taken. Type KEEP or DELETE."
}
