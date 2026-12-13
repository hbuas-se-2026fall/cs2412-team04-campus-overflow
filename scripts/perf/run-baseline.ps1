# PB-45 / #71: question read-path baseline runner (k6 + Redis cache hit ratio).
#
# What it does (all read-only w.r.t. business data):
#   1. checks /actuator/health/readiness
#   2. clears only the question-list cache keys (qa:list:*) so the run starts cold
#   3. snapshots Redis keyspace hits/misses, runs k6, snapshots again -> cache hit ratio
#   4. writes a markdown baseline report to docs/perf/baseline-<timestamp>.md
#
# Usage:
#   pwsh scripts/perf/run-baseline.ps1
#   pwsh scripts/perf/run-baseline.ps1 -Vus 50 -Duration 5m
#   pwsh scripts/perf/run-baseline.ps1 -BaseUrl http://localhost:8081 -SkipK6
#
# Requires: Docker Desktop (for the k6 image and the co-redis-dev container).
# The stack itself is expected to be up: docker compose -f deploy/docker-compose.dev.yml up -d

param(
    [string]$BaseUrl = "http://localhost:8080",
    [string]$User = "2023001",
    [string]$Password = "Campus2026",
    [int]$Vus = 20,
    [string]$Duration = "2m",
    [string]$RedisContainer = "co-redis-dev",
    [string]$K6Image = "grafana/k6:0.54.0",
    [string]$OutDir = "",
    [switch]$SkipK6
)

$ErrorActionPreference = "Stop"
$scriptDir = $PSScriptRoot
if (-not $OutDir) {
    $OutDir = Join-Path $scriptDir "..\..\docs\perf"
}
$OutDir = [System.IO.Path]::GetFullPath($OutDir)
if (-not (Test-Path $OutDir)) {
    New-Item -ItemType Directory -Path $OutDir -Force | Out-Null
}

function Write-Step([string]$Message) {
    Write-Host ("==> " + $Message) -ForegroundColor Cyan
}

function Get-RedisStats {
    $info = docker exec $RedisContainer redis-cli INFO stats 2>$null
    if ($LASTEXITCODE -ne 0 -or -not $info) {
        return $null
    }
    $hits = 0
    $misses = 0
    foreach ($line in $info) {
        if ($line -match '^keyspace_hits:(\d+)') { $hits = [int64]$Matches[1] }
        if ($line -match '^keyspace_misses:(\d+)') { $misses = [int64]$Matches[1] }
    }
    return [pscustomobject]@{ Hits = $hits; Misses = $misses }
}

function Clear-ListCache {
    $lua = "local ks = redis.call('KEYS', KEYS[1]); local n = 0; for i = 1, #ks do redis.call('DEL', ks[i]); n = n + 1 end; return n"
    $deleted = docker exec $RedisContainer redis-cli EVAL $lua 1 "qa:list:*" 2>$null
    if ($LASTEXITCODE -ne 0) {
        Write-Warning "cannot clear list cache; hit ratio will reflect a warm cache"
        return 0
    }
    return [int]$deleted
}

function Get-MetricValue($summary, [string]$Metric, [string]$Key) {
    if (-not $summary -or -not $summary.metrics.$Metric) { return $null }
    $values = $summary.metrics.$Metric.values
    if (-not $values) { return $null }
    return $values.$Key
}

Write-Step "preflight: $BaseUrl/actuator/health/readiness"
$health = Invoke-RestMethod -Uri "$BaseUrl/actuator/health/readiness" -TimeoutSec 10
if ($health.status -ne "UP") {
    throw "backend is not ready: $($health.status). start the dev stack first."
}

Write-Step "clearing question-list cache (qa:list:*)"
$cleared = Clear-ListCache
Write-Host ("    cleared keys: " + $cleared)

$before = Get-RedisStats
if ($before) { Write-Host ("    redis hits/misses before: {0}/{1}" -f $before.Hits, $before.Misses) }

$summaryPath = Join-Path ([System.IO.Path]::GetTempPath()) ("k6-summary-" + [guid]::NewGuid().ToString("N") + ".json")
# Docker on Windows creates a *directory* when the bind-mount source is missing, so pre-create the file.
New-Item -ItemType File -Path $summaryPath -Force | Out-Null
$k6Exit = 0
$k6Output = ""

if (-not $SkipK6) {
    Write-Step ("running k6: vus={0} duration={1}" -f $Vus, $Duration)
    $dockerBase = $BaseUrl
    if ($BaseUrl -match 'localhost|127\.0\.0\.1') {
        $dockerBase = $BaseUrl -replace 'localhost|127\.0\.0\.1', 'host.docker.internal'
    }
    # native stderr must not abort the script when ErrorActionPreference is Stop
    $prevEap = $ErrorActionPreference
    $ErrorActionPreference = 'Continue'
    $k6Output = (& docker run --rm `
        --add-host=host.docker.internal:host-gateway `
        -e "BASE_URL=$dockerBase" `
        -e "PERF_USER=$User" `
        -e "PERF_PASS=$Password" `
        -e "VUS=$Vus" `
        -e "DURATION=$Duration" `
        -v "${scriptDir}:/scripts:ro" `
        -v "${summaryPath}:/out/summary.json" `
        $K6Image run --summary-export=/out/summary.json /scripts/questions-read.js 2>&1 | Out-String)
    $k6Exit = $LASTEXITCODE
    $ErrorActionPreference = $prevEap
    Write-Host $k6Output
    if ($k6Exit -ne 0) {
        Write-Warning "k6 exited with $k6Exit (99 = a threshold failed; see output above)"
    }
}

$after = Get-RedisStats
$hitRatio = $null
$hitsDelta = $null
$missesDelta = $null
if ($before -and $after) {
    $hitsDelta = $after.Hits - $before.Hits
    $missesDelta = $after.Misses - $before.Misses
    $total = $hitsDelta + $missesDelta
    if ($total -gt 0) {
        $hitRatio = [math]::Round(100.0 * $hitsDelta / $total, 2)
    }
}

$summary = $null
if (Test-Path $summaryPath) {
    $summary = Get-Content $summaryPath -Raw | ConvertFrom-Json
}

$stamp = Get-Date -Format "yyyyMMdd-HHmm"
$reportPath = Join-Path $OutDir ("baseline-" + $stamp + ".md")

$lines = New-Object System.Collections.Generic.List[string]
$lines.Add("# 读路径压测基线（PB-45 / #71）")
$lines.Add("")
$lines.Add("- 生成时间：" + (Get-Date -Format "yyyy-MM-dd HH:mm:ss"))
$lines.Add("- 目标：" + $BaseUrl)
$lines.Add("- 场景：列表 / 搜索 / 详情（k6 constant-vus），vus=" + $Vus + "，duration=" + $Duration)
$lines.Add("- 账号：" + $User + "（demo 数据集）")
$lines.Add("- k6 镜像：" + $K6Image + "，退出码：" + $k6Exit + "（99 = 有阈值未达标）")
$lines.Add("")
$lines.Add("## 延迟基线（ms）")
$lines.Add("")
$lines.Add("| 指标 | avg | med | p90 | p95 | p99 | max |")
$lines.Add("|---|---|---|---|---|---|---|")
foreach ($metric in @("qa_list_duration", "qa_search_duration", "qa_detail_duration", "http_req_duration")) {
    $avg = Get-MetricValue $summary $metric "avg"
    if ($null -eq $avg) { continue }
    $lines.Add(("| {0} | {1:N1} | {2:N1} | {3:N1} | {4:N1} | {5:N1} | {6:N1} |" -f $metric,
        [double]$avg,
        [double](Get-MetricValue $summary $metric "med"),
        [double](Get-MetricValue $summary $metric "p(90)"),
        [double](Get-MetricValue $summary $metric "p(95)"),
        [double](Get-MetricValue $summary $metric "p(99)"),
        [double](Get-MetricValue $summary $metric "max")))
}
$lines.Add("")
$lines.Add("## 缓存命中基线（Redis keyspace，qa:* 含列表代际键）")
$lines.Add("")
$lines.Add("| 项 | 值 |")
$lines.Add("|---|---|")
$lines.Add("| 运行前清除的列表缓存键 | " + $cleared + " |")
$lines.Add("| keyspace_hits 增量 | " + $(if ($null -eq $hitsDelta) { "n/a" } else { $hitsDelta }) + " |")
$lines.Add("| keyspace_misses 增量 | " + $(if ($null -eq $missesDelta) { "n/a" } else { $missesDelta }) + " |")
$lines.Add("| 命中率 | " + $(if ($null -eq $hitRatio) { "n/a（$RedisContainer 不可访问）" } else { "$hitRatio%" }) + " |")
$lines.Add("")
$lines.Add("> 缓存命中率的读法：先清 qa:list:* 再压，前若干次请求必然是 miss（回源 DB 并把结果写回），")
$lines.Add("> 稳态后命中率应当收敛到高位。命中率显著偏低通常意味着写操作在频繁推进列表代际")
$lines.Add("> （qa:list:gen 自增），或代际键被 allkeys-lru 驱逐。")
$lines.Add("")
$lines.Add("## 阈值")
$lines.Add("")
$lines.Add("- \`http_req_failed < 1%\`、\`qa_read_ok > 99%\`")
$lines.Add("- 列表 p95 < 200ms、搜索 p95 < 400ms、详情 p95 < 300ms（QS-01）")
$lines.Add("")
$lines.Add("## 复现")
$lines.Add("")
$lines.Add('```powershell')
$lines.Add("pwsh scripts/perf/run-baseline.ps1 -Vus " + $Vus + " -Duration " + $Duration)
$lines.Add('```')

[System.IO.File]::WriteAllText($reportPath, ($lines -join [Environment]::NewLine), (New-Object System.Text.UTF8Encoding($false)))
Write-Step "baseline report written: $reportPath"
if ($null -ne $hitRatio) {
    Write-Host ("    cache hit ratio: {0}%  (hits +{1} / misses +{2})" -f $hitRatio, $hitsDelta, $missesDelta)
}
if ($k6Exit -ne 0) {
    exit $k6Exit
}
