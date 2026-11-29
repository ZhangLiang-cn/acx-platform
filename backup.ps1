# ACX database backup. Uses Docker Compose; no Python or external PostgreSQL client required.
param([string]$OutputDirectory = "", [switch]$IncludeSecrets)
$ErrorActionPreference = "Stop"
Set-Location $PSScriptRoot
if (-not (Get-Command docker -ErrorAction SilentlyContinue)) { throw "Docker Engine is required." }
if (-not $OutputDirectory) { $OutputDirectory = Join-Path $PSScriptRoot "backups" }
$OutputDirectory = [System.IO.Path]::GetFullPath($OutputDirectory)
if ($IncludeSecrets -and -not (Test-Path -LiteralPath (Join-Path $PSScriptRoot ".env") -PathType Leaf)) {
    throw "Missing .env; credentials cannot be backed up."
}
$stamp = (Get-Date).ToUniversalTime().ToString("yyyyMMdd-HHmmss") + "-" + [Guid]::NewGuid().ToString("N")
$folder = Join-Path $OutputDirectory ("acx-" + $stamp)
New-Item -ItemType Directory -Path $folder -Force | Out-Null
$remote = "/tmp/acx-backup-" + $stamp + ".dump"
$local = Join-Path $folder "acx.dump"
$complete = $false
try {
    & docker compose exec -T postgres pg_dump -U acx -d acx -Fc -f $remote
    if ($LASTEXITCODE -ne 0) { throw "PostgreSQL dump failed; backup not complete." }
    & docker compose exec -T postgres pg_restore --list $remote | Out-Null
    if ($LASTEXITCODE -ne 0) { throw "Archive validation failed." }
    $remoteHash = & docker compose exec -T postgres sha256sum $remote
    if ($LASTEXITCODE -ne 0 -or -not ("$remoteHash" -match '^([a-f0-9]{64})\s')) { throw "Cannot compute source archive checksum." }
    $expected = $Matches[1]
    & docker compose cp ("postgres:" + $remote) $local
    if ($LASTEXITCODE -ne 0 -or -not (Test-Path -LiteralPath $local -PathType Leaf)) { throw "Backup copy failed." }
    $actual = (Get-FileHash -LiteralPath $local -Algorithm SHA256).Hash.ToLowerInvariant()
    if ($actual -ne $expected -or (Get-Item -LiteralPath $local).Length -le 0) { throw "Backup checksum mismatch." }
    if ($IncludeSecrets) {
        Copy-Item -LiteralPath (Join-Path $PSScriptRoot ".env") -Destination (Join-Path $folder ".env.bak")
    }
    [System.IO.File]::WriteAllText((Join-Path $folder "manifest-sha256.txt"), ($actual + "  acx.dump" + [char]10), [System.Text.Encoding]::ASCII)
    $complete = $true
    Write-Host "Backup created and archive checksum verified: $folder"
    Write-Host "Archive listing and checksum do not prove a full restore. Protect backup files and credential keys."
} finally {
    try { & docker compose exec -T postgres rm -f -- $remote | Out-Null } catch { Write-Warning "Temporary container archive cleanup failed." }
    if (-not $complete) { Remove-Item -LiteralPath $folder -Recurse -Force -ErrorAction SilentlyContinue }
}
