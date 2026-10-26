# verify-phone-link.ps1 — BT 링크 실제 상태와 앱 판정을 비교하는 회귀 검증 루프
#
# 사용:
#   powershell -File scripts/verify-phone-link.ps1 [-Device 192.168.0.94:37247]
#
# 종료 코드: 0 = 일치(정상), 1 = 불일치(버그), 2 = 측정 불가
#
# ground truth  : dumpsys bluetooth_manager 의 ConnectionState
# app belief    : logcat 의 "PhoneConnectionManager: poll: ... connected=..."
param(
    [string]$Device = "192.168.0.94:37247",
    [string]$Adb = "C:\Android\platform-tools\adb.exe"
)

$ErrorActionPreference = "Stop"

function Invoke-Adb([string[]]$Arguments) {
    $out = & $Adb -s $Device @Arguments 2>&1
    return ($out | Out-String)
}

# 1) ground truth
$btDump = Invoke-Adb @("shell", "dumpsys bluetooth_manager")
$btOn = (Invoke-Adb @("shell", "settings get global bluetooth_on")).Trim() -eq "1"
if (-not $btOn) {
    # 어댑터 꺼짐 = 링크 끊김 확정 (dumpsys 에 ConnectionState 가 없을 수 있음)
    $truth = $false
} elseif ($btDump -match "ConnectionState: STATE_CONNECTED") {
    $truth = $true
} elseif ($btDump -match "ConnectionState: STATE_DISCONNECTED") {
    $truth = $false
} else {
    Write-Output "RESULT=UNKNOWN reason=no ConnectionState in dumpsys (bluetooth_on=$btOn)"
    exit 2
}

# 2) 앱 판정 (가장 최근 poll 로그)
$logDump = Invoke-Adb @("logcat", "-d")
$pollLines = ($logDump -split "`r?`n") | Where-Object { $_ -match "PhoneConnectionManager: poll:" }
if (-not $pollLines -or $pollLines.Count -eq 0) {
    Write-Output "RESULT=UNKNOWN reason=no poll log (app not running?)"
    exit 2
}
$last = $pollLines[-1]
if ($last -match "connected=(true|false)") {
    $belief = ($matches[1] -eq "true")
} else {
    Write-Output "RESULT=UNKNOWN reason=cannot parse connected= from: $last"
    exit 2
}

Write-Output ("TRUTH_BT_CONNECTED={0}" -f $truth)
Write-Output ("APP_BELIEVES_CONNECTED={0}" -f $belief)
Write-Output ("POLL_LINE={0}" -f $last.Trim())

if ($truth -eq $belief) {
    Write-Output "RESULT=PASS"
    exit 0
} else {
    Write-Output "RESULT=FAIL (app decision disagrees with real BT link)"
    exit 1
}
