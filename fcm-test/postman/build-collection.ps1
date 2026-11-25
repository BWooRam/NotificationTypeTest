$ErrorActionPreference = "Stop"
$dir = "fcm-test\postman"

# Merge folder JSON fragments into one importable Postman collection (UTF-8 explicit)
$bItems = @((Get-Content "$dir\fcm-v2-B-mutable.json" -Raw -Encoding UTF8 | ConvertFrom-Json).item)
$cItems = @((Get-Content "$dir\fcm-v2-C-notification-fields.json" -Raw -Encoding UTF8 | ConvertFrom-Json).item)
$dItems = @((Get-Content "$dir\fcm-v2-D-common.json" -Raw -Encoding UTF8 | ConvertFrom-Json).item)
$efItems = @((Get-Content "$dir\fcm-v2-EF-environment.json" -Raw -Encoding UTF8 | ConvertFrom-Json).item)

$prereqExec = @(
  "// Check token expiry: reuse cached access_token if token_expires_at(ms) is in the future",
  "const exp = Number(pm.variables.get('token_expires_at') || 0);",
  "if (Date.now() < exp - 60000) {",
  "  // cached access_token is still valid, reuse",
  "} else {",
  "  console.log('access_token refresh needed: run gcloud auth print-access-token and set env vars.');",
  "}"
)

$collection = [ordered]@{
  info = [ordered]@{
    name        = "FCM AndroidConfigV2 Test"
    _postman_id = [guid]::NewGuid().ToString()
    schema      = "https://schema.getpostman.com/json/collection/v2.1.0/collection.json"
  }
  auth = @{
    type   = "bearer"
    bearer = @(@{ key = "token"; value = "{{access_token}}"; type = "string" })
  }
  event = @(
    @{ listen = "prerequest"; script = @{ type = "text/javascript"; exec = $prereqExec } }
  )
  variable = @(
    @{ key = "project_id"; value = "fcmtest-58cf8" },
    @{ key = "device_token"; value = "" },
    @{ key = "access_token"; value = ""; type = "secret" },
    @{ key = "token_expires_at"; value = "" }
  )
  item = @(
    @{ name = "B. MutableContent"; item = $bItems },
    @{ name = "C. Notification Fields"; item = $cItems },
    @{ name = "D. Common Params"; item = $dItems },
    @{ name = "E. Environment-States"; item = $efItems }
  )
}

$json = ConvertTo-Json -InputObject $collection -Depth 8
[System.IO.File]::WriteAllText("$dir\fcm-v2-collection-full.json", $json, (New-Object System.Text.UTF8Encoding($false)))
Write-Output "written: $((Get-Item "$dir\fcm-v2-collection-full.json").Length) bytes"
