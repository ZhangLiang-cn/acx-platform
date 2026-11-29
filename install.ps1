# ACX Windows first-run installer
$ErrorActionPreference = "Stop"
$Root = $PSScriptRoot
Set-Location $Root

function New-RandomSecret([int]$Bytes = 32) {
    $buffer = New-Object byte[] $Bytes
    $rng = [System.Security.Cryptography.RandomNumberGenerator]::Create()
    try { $rng.GetBytes($buffer) } finally { $rng.Dispose() }
    return [Convert]::ToBase64String($buffer)
}
function Read-EnvValue([string[]]$Lines, [string]$Name) {
    $prefix = $Name + "="
    $line = $Lines | Where-Object { $_.StartsWith($prefix) } | Select-Object -Last 1
    if ($null -eq $line) { return "" }
    return $line.Substring($prefix.Length)
}
function Set-EnvValue([string[]]$Lines, [string]$Name, [string]$Value) {
    $prefix = $Name + "="
    $filtered = @($Lines | Where-Object { -not $_.StartsWith($prefix) })
    return @($filtered + ($prefix + $Value))
}

Write-Host ""
Write-Host "ACX Enterprise Console - Windows Installer" -ForegroundColor Cyan
Write-Host "-------------------------------------------"
if (-not (Get-Command docker -ErrorAction SilentlyContinue)) {
    Write-Host "Docker CLI not found. Install Docker Desktop first:" -ForegroundColor Yellow
    Start-Process "https://www.docker.com/products/docker-desktop/"
    throw "Docker Desktop is required. Re-run this installer after installation."
}
docker compose version | Out-Null
if ($LASTEXITCODE -ne 0) { throw "Docker Compose v2 is required." }
docker info | Out-Null
if ($LASTEXITCODE -ne 0) {
    Write-Host "Docker Engine is not running. Start Docker Desktop and retry." -ForegroundColor Yellow
    throw "Docker Engine is unavailable."
}

if (Test-Path (Join-Path $Root ".env")) {
    $lines = @(Get-Content (Join-Path $Root ".env"))
} else {
    $example = Join-Path $Root ".env.example"
    if (-not (Test-Path $example)) { throw ".env.example is missing." }
    $lines = @(Get-Content $example)
}

if (-not (Read-EnvValue $lines "ACX_ADMIN_KEY").Trim()) {
    $lines = Set-EnvValue $lines "ACX_ADMIN_KEY" (New-RandomSecret 32)
}
if (-not (Read-EnvValue $lines "POSTGRES_PASSWORD").Trim()) {
    $lines = Set-EnvValue $lines "POSTGRES_PASSWORD" (New-RandomSecret 32)
}
if (-not (Read-EnvValue $lines "ACX_CREDENTIAL_KEY").Trim()) {
    $lines = Set-EnvValue $lines "ACX_CREDENTIAL_KEY" (New-RandomSecret 32)
}
if (-not (Read-EnvValue $lines "ACX_BIND_ADDRESS").Trim()) {
    $lan = Read-Host "Allow other devices on your trusted LAN to access ACX? (y/N)"
    $bind = if ($lan -match "^(y|yes)$") { "0.0.0.0" } else { "127.0.0.1" }
    $lines = Set-EnvValue $lines "ACX_BIND_ADDRESS" $bind
}
if (-not (Read-EnvValue $lines "ACX_ALLOWED_PROVIDER_URLS").Trim()) {
    $providers = "https://api.openai.com/v1,https://api.deepseek.com/v1,https://dashscope.aliyuncs.com/compatible-mode/v1,https://open.bigmodel.cn/api/paas/v4,https://api.moonshot.cn/v1,https://api.siliconflow.cn/v1,http://ollama:11434/v1"
    $lines = Set-EnvValue $lines "ACX_ALLOWED_PROVIDER_URLS" $providers
}
$lines = Set-EnvValue $lines "ACX_LOCAL_URL" "http://ollama:11434/v1"
$lines = Set-EnvValue $lines "ACX_CLOUD_URL" (Read-EnvValue $lines "ACX_CLOUD_URL")
$lines = Set-EnvValue $lines "ACX_CLOUD_MODEL" (Read-EnvValue $lines "ACX_CLOUD_MODEL")
$lines = Set-EnvValue $lines "ACX_CLOUD_KEY" (Read-EnvValue $lines "ACX_CLOUD_KEY")
$lines = Set-EnvValue $lines "ACX_LOCAL_MODEL" (Read-EnvValue $lines "ACX_LOCAL_MODEL")
$lines = Set-EnvValue $lines "ACX_LOCAL_KEY" (Read-EnvValue $lines "ACX_LOCAL_KEY")
$envPath = Join-Path $Root ".env"
$lines | Set-Content -Path $envPath -Encoding ascii

Write-Host "Starting ACX, PostgreSQL and the built-in Ollama runtime..." -ForegroundColor Cyan
docker compose up --build -d
if ($LASTEXITCODE -ne 0) {
    docker compose logs --tail 100 acx
    throw "ACX deployment failed. Review the logs above."
}

$bindAddress = Read-EnvValue $lines "ACX_BIND_ADDRESS"
$adminKey = Read-EnvValue $lines "ACX_ADMIN_KEY"
$url = "http://127.0.0.1:18790"
Write-Host ""
Write-Host "Deployment containers:" -ForegroundColor Cyan
docker compose ps
$ready = $false
for ($attempt = 0; $attempt -lt 60; $attempt++) {
    try {
        $response = Invoke-WebRequest -Uri $url -UseBasicParsing -TimeoutSec 3
        if ($response.StatusCode -eq 200) { $ready = $true; break }
    } catch { Start-Sleep -Seconds 2 }
}
if (-not $ready) {
    docker compose logs --tail 120 acx
    throw "ACX did not become ready within 120 seconds. Review the application and database logs."
}
Write-Host ""
Write-Host "ACX URL: $url" -ForegroundColor Green
if ($bindAddress -eq "0.0.0.0") {
    Write-Host "LAN access: http://<this-computer-LAN-IP>:18790"
}
Write-Host "ACX administrator key (save it securely):" -ForegroundColor Yellow
Write-Host $adminKey
Write-Host ""
Write-Host "No model API key is needed during installation."
Write-Host "Add official provider keys later in ACX > Model Center."
Write-Host "Ollama is bundled; download local models in ACX > Model Center."
Write-Host "Persistent data volumes: acx-db and acx-ollama."
Write-Host "Never run 'docker compose down -v' unless you intend to erase all ACX data."
try { Start-Process $url } catch {}
