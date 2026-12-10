# Offline test runner (2026-11-21)
#
# Why this script exists - manual running hit four traps:
#   1) javac cannot compile the app: SenseVoiceEngine is Kotlin. Never recompile the app;
#      reuse the classes gradle already produced under app\build.
#   2) Each test prints "=== PASS n / FAIL m ===" - grepping for FAIL counts that summary line itself.
#   3) Some tests declare a package (e.g. com.ryuulee.memowhale) -> run them by fully qualified name,
#      otherwise java says "could not find or load main class" and it looks like a compile failure.
#   4) Some classes are probes without main() -> classify as SKIP, not CRASH.
#
# IMPORTANT: keep this file pure ASCII. PowerShell reads BOM-less .ps1 as ANSI,
# so non-ASCII comments break the parser (documented in AGENTS.md).
#
# Usage: powershell -ExecutionPolicy Bypass -File tools\run-tests.ps1
$ErrorActionPreference = 'Continue'   # native tools write to stderr; Stop would abort the whole run

$proj   = Split-Path -Parent $PSScriptRoot
$javaHome = 'D:\dsh-store\android\jdk17'
$javac  = Join-Path $javaHome 'bin\javac.exe'
$java   = Join-Path $javaHome 'bin\java.exe'
$aj     = 'D:\dsh-store\android\sdk\platforms\android-35\android.jar'
$json   = Join-Path $proj 'tools\lib\json.jar'
$appcls = Join-Path $proj 'app\build\intermediates\javac\debug\compileDebugJavaWithJavac\classes'
$ktcls  = Join-Path $proj 'app\build\tmp\kotlin-classes\debug'
$out    = Join-Path $proj 'tools\out_review'

foreach ($p in @($javac, $appcls, $aj, $json)) {
    if (-not (Test-Path $p)) { Write-Output "MISSING: $p"; exit 1 }
}

if (Test-Path $out) { Remove-Item $out -Recurse -Force }
New-Item -ItemType Directory -Path $out | Out-Null

$tests = Get-ChildItem (Join-Path $proj 'tools') -File -Filter '*.java' | ForEach-Object { $_.FullName }
& $javac --release 17 -encoding UTF-8 -cp "$appcls;$ktcls;$aj;$json" -d $out @tests 2>&1 | Out-Null
if ($LASTEXITCODE -ne 0) { Write-Output 'TEST COMPILE FAILED'; exit 1 }

# json.jar MUST come before android.jar: android.jar ships org.json STUBS whose methods throw Stub!,
# and MeetingRunner.restore() swallows that exception and returns null (looked like a product bug).
$cp = "$out;$json;$appcls;$ktcls;$aj"
$sumPass = 0
$sumFail = 0
$crash = @()
$skip  = @()

foreach ($f in (Get-ChildItem (Join-Path $proj 'tools') -File -Filter '*Test.java')) {
    $t = $f.BaseName
    $head = [System.IO.File]::ReadAllText($f.FullName, [System.Text.Encoding]::UTF8)
    $pm = [regex]::Match($head, '^\s*package\s+([\w\.]+)\s*;', 'Multiline')
    if ($pm.Success) { $fqn = $pm.Groups[1].Value + '.' + $t } else { $fqn = $t }

    $txt = ((& $java -cp $cp $fqn 2>&1) -join "`n")
    $rc  = $LASTEXITCODE
    $m   = [regex]::Match($txt, 'PASS\s+(\d+)\s*/\s*FAIL\s+(\d+)')

    if ($txt -match 'Main method not found' -or $txt -match 'NoSuchMethodError') {
        $skip += $t
        Write-Output ("  {0,-26} SKIP (no main)" -f $t)
    }
    elseif ($rc -ne 0 -or $txt -match 'Exception in thread') {
        $crash += $t
        Write-Output ("  {0,-26} CRASH (exit={1})" -f $t, $rc)
    }
    elseif ($m.Success) {
        $p = [int]$m.Groups[1].Value
        $fl = [int]$m.Groups[2].Value
        $sumPass += $p
        $sumFail += $fl
        Write-Output ("  {0,-26} PASS={1,-4} FAIL={2}" -f $t, $p, $fl)
    }
    elseif ($txt -match '(?m)^\s*PASS\s') {
        # older tests print per-assertion PASS lines but no summary line
        $p2 = ([regex]::Matches($txt, '(?m)^\s*PASS\s')).Count
        $sumPass += $p2
        Write-Output ("  {0,-26} PASS={1,-4} (no summary line)" -f $t, $p2)
    }
    else {
        $skip += $t
        Write-Output ("  {0,-26} SKIP (no assertions found)" -f $t)
    }
}

Write-Output ''
Write-Output "TOTAL PASS=$sumPass FAIL=$sumFail"
if ($crash.Count) { Write-Output ("CRASHED: " + ($crash -join ', ')) }
if ($skip.Count)  { Write-Output ("SKIPPED: " + ($skip -join ', ')) }
if ($sumFail -gt 0 -or $crash.Count -gt 0) { exit 2 }
