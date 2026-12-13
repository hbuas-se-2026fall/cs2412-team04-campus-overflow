<#
.SYNOPSIS
    D6 演示前的补充种子：为 demo 环境补足 20 条问题（默认补 15 条）。
.DESCRIPTION
    使用 demo 账号 2023001 登录，在课程 1 下创建带 5 个标签的问题；
    重复执行会继续追加带时间戳的演示问题，不会覆盖已有数据。
.EXAMPLE
    powershell -ExecutionPolicy Bypass -File D6-seed-demo.ps1 -Count 15
#>
[CmdletBinding()]
param(
    [string]$BaseUrl = "http://localhost:8080",
    [string]$Username = "2023001",
    [string]$Password = "Campus2026",
    [long]$CourseId = 1,
    [int]$Count = 15,
    [int]$TimeoutSec = 20
)

$ErrorActionPreference = "Stop"
$BaseUrl = $BaseUrl.TrimEnd('/')
$session = New-Object Microsoft.PowerShell.Commands.WebRequestSession
$stamp = Get-Date -Format "MMddHHmmss"
$tags = @("java", "spring", "数据结构", "红黑树", "mysql")
$titles = @(
    "红黑树插入后为什么需要旋转？",
    "MySQL ngram 全文索引如何切分中文？",
    "Spring 事务在同类方法调用时为什么失效？",
    "课程问题列表的分页边界应该怎样设计？",
    "投票改投后分数应该如何回滚？",
    "悬赏冻结积分的账本如何保证一致？",
    "相关问题推荐的相似度应该怎样计算？",
    "管理员认证学生时需要校验哪些权限？",
    "回答被采纳后通知为什么要异步发送？",
    "中文搜索单字输入为什么返回 422？",
    "软工答辩演示应该先讲结论还是先点页面？",
    "并发采纳和悬赏到期怎样避免重复退款？",
    "课程成员退出后历史问题还能看到吗？",
    "Markdown 代码块在前端如何安全渲染？",
    "每日投票上限达到后改投会怎样？"
)

function Get-Csrf {
    $resp = Invoke-RestMethod -Uri "$BaseUrl/api/v1/auth/csrf" -WebSession $session -TimeoutSec $TimeoutSec
    $cookie = $session.Cookies.GetCookies([Uri]$BaseUrl) |
        Where-Object { $_.Name -eq "XSRF-TOKEN" } | Select-Object -First 1
    if (-not $cookie) { throw "CSRF 失败：没有 XSRF-TOKEN Cookie" }
    return @{ Header = $resp.headerName; Token = $cookie.Value }
}

function Invoke-Json {
    param([string]$Method, [string]$Path, $Body, $Csrf)
    $params = @{
        Uri = "$BaseUrl$Path"; Method = $Method; WebSession = $session
        TimeoutSec = $TimeoutSec; Headers = @{ $Csrf.Header = $Csrf.Token }
    }
    if ($null -ne $Body) {
        $params.ContentType = "application/json; charset=utf-8"
        $params.Body = [System.Text.Encoding]::UTF8.GetBytes(($Body | ConvertTo-Json -Depth 6))
    }
    return Invoke-RestMethod @params
}

$csrf = Get-Csrf
Invoke-Json POST "/api/v1/auth/login" @{ username = $Username; password = $Password } $csrf | Out-Null
Write-Host "登录 $Username 成功，开始补 $Count 条演示问题……"

for ($i = 0; $i -lt $Count; $i++) {
    $title = ("D6演示 {0}-{1}：{2}" -f $stamp, ($i + 1), $titles[$i % $titles.Count])
    $body = "这是 D6 现场演示准备数据，用于展示课程问题列表、标签、回答与搜索链路。第 $($i + 1) 条。"
    $csrf = Get-Csrf
    $question = Invoke-Json POST "/api/v1/questions" @{
        courseId = $CourseId
        title = $title
        body = $body
        tags = $tags
    } $csrf
    Write-Host ("  [{0}/{1}] question id={2}" -f ($i + 1), $Count, $question.id)
}

Write-Host "SEED PASS：已补充 $Count 条问题；演示前可再运行一次以补足 20 条。" -ForegroundColor Green
