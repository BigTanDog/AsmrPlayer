# 4 镜像 × 关键端点的连通性与字段完整性检查。
#
# 用法：powershell -ExecutionPolicy Bypass -File tools/contract-check.ps1
# 退出码：0 = 至少一个镜像可用；1 = 全部不可用。
#
# 注意：脚本用 --noproxy '*'，因为本机有代理会把这些域名劫走。
# 若本机根本访问不了这些域名（返回 000），说明网络受限，**不代表接口不可用**——
# 那就只能在手机上验（把 APK 装上去看在线页能不能出数据）。

$ErrorActionPreference = 'Continue'

$mirrors = @(
    'https://api.asmr.one',
    'https://api.asmr-100.com',
    'https://api.asmr-200.com',
    'https://api.asmr-300.com'
)

# 端点：路径 + 必含字段（用点号路径粗略匹配 JSON 文本）
$endpoints = @(
    @{ path = '/api/works?page=1&pageSize=2&order=release&sort=desc&subtitle=0'; must = @('works', 'pagination', 'totalCount') },
    @{ path = '/api/search/test?page=1&pageSize=2'; must = @('works') },
    @{ path = '/api/health'; must = @('OK') }
)

$headers = @{
    'User-Agent'      = 'Mozilla/5.0 (Linux; Android 16) AppleWebKit/537.36 Chrome/131.0.0.0 Mobile Safari/537.36'
    'Accept'          = 'application/json, text/plain, */*'
    'Accept-Language' = 'zh-CN,zh;q=0.9,ja;q=0.8'
    'Referer'         = 'https://asmr.one/'
    'Origin'          = 'https://asmr.one'
}

$okCount = 0
$rows = @()

foreach ($mirror in $mirrors) {
    foreach ($ep in $endpoints) {
        $url = "$mirror$($ep.path)"
        $code = & curl.exe --noproxy '*' -s -m 15 -o NUL -w '%{http_code}' -H "User-Agent: $($headers['User-Agent'])" -H "Accept: $($headers['Accept'])" -H "Referer: $($headers['Referer'])" $url 2>&1
        $body = ''
        if ($code -eq '200') {
            $body = & curl.exe --noproxy '*' -s -m 15 -H "User-Agent: $($headers['User-Agent'])" -H "Referer: $($headers['Referer'])" $url 2>&1 | Out-String
            $okCount++
        }
        $missing = @()
        foreach ($m in $ep.must) {
            if ($body -notmatch [regex]::Escape($m)) { $missing += $m }
        }
        $verdict = if ($code -ne '200') { 'FAIL' } elseif ($missing.Count -gt 0) { 'PARTIAL' } else { 'OK' }
        $rows += [pscustomobject]@{
            Mirror   = $mirror
            Endpoint = $ep.path
            Code     = $code
            Verdict  = $verdict
            Missing  = ($missing -join ',')
        }
    }
}

$rows | Format-Table -AutoSize | Out-String | Write-Output

if ($okCount -eq 0) {
    Write-Output '全部镜像不可用。若本机有代理或网络受限，请在手机上验证。'
    exit 1
}
Write-Output "至少 $okCount 个请求返回 200。"
exit 0
