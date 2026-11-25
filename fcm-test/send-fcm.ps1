# FCM AndroidConfigV2 테스트 전송 스크립트
# 사용법:
#   .\send-fcm.ps1 -Case b2_mutable_true -Token "<디바이스 토큰>"
#   .\send-fcm.ps1 -Case b1_mutable_false -Token "<...>" -AccessToken "<OAuth 토큰>"
#   .\send-fcm.ps1 -List   # 케이스 목록 보기
param(
    [string]$Case,
    [string]$Token,
    [string]$ProjectId = "fcmtest-58cf8",
    [string]$AccessToken,
    [switch]$List
)

$ErrorActionPreference = "Stop"
$casesDir = Join-Path $PSScriptRoot "cases"

if ($List) {
    Get-ChildItem $casesDir -Filter "*.json" | ForEach-Object { $_.BaseName }
    return
}

if (-not $Case)   { Write-Error "케이스 지정 필요: -Case <케이스ID>"; exit 1 }
if (-not $Token)  { Write-Error "토큰 지정 필요: -Token <디바이스 토큰>"; exit 1 }

$file = Join-Path $casesDir "$Case.json"
if (-not (Test-Path $file)) { Write-Error "케이스 파일 없음: $file"; exit 1 }

# OAuth 토큰: 파라미터 없으면 gcloud 시도
if (-not $AccessToken) {
    try { $AccessToken = (& gcloud auth print-access-token 2>$null | Select-Object -First 1) } catch {}
    if (-not $AccessToken) {
        Write-Error "AccessToken이 없습니다. -AccessToken <토큰> 으로 전달하거나 gcloud 로그인 후 재시도"
        exit 1
    }
}

# 템플릿 로드 + 토큰 치환
$json = [System.IO.File]::ReadAllText($file)
$json = $json.Replace("__TOKEN__", $Token.Trim())

$uri = "https://fcm.googleapis.com/v1/projects/$ProjectId/messages:send"
Write-Output "== 전송: $Case =="
try {
    $res = Invoke-WebRequest -Uri $uri -Method Post `
        -Headers @{ Authorization = "Bearer $AccessToken" } `
        -ContentType "application/json; charset=utf-8" `
        -Body ([System.Text.Encoding]::UTF8.GetBytes($json))
    Write-Output "HTTP $($res.StatusCode)"
    Write-Output $res.Content
}
catch {
    $code = $null
    try { $code = [int]$_.Exception.Response.StatusCode } catch {}
    if ($code) {
        Write-Output "HTTP $code  <-- 400이면 페이로드/스키마 문제"
        if ($_.ErrorDetails.Message) { Write-Output $_.ErrorDetails.Message }
        else {
            try {
                $reader = New-Object IO.StreamReader($_.Exception.Response.GetResponseStream())
                Write-Output $reader.ReadToEnd()
            } catch { Write-Output $_.Exception.Message }
        }
    } else {
        Write-Output "ERROR: $($_.Exception.Message)"
    }
}
