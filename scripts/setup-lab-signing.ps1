# One-time Lab signing bootstrap. Run on the owner's Windows PC.
# Only the dedicated Lab key goes to GitHub encrypted Actions Secrets; never commit it.
param([switch]$ConfigureOnly)
$ErrorActionPreference = "Stop"
$Repo = "C666249/LunaxyMusic"
$HomeDir = Join-Path $env:LOCALAPPDATA "LunaxyLabSigning"
$Key = Join-Path $HomeDir "lunaxy-lab.p12"
$PassFile = Join-Path $HomeDir "password.txt"
$Cert = Join-Path $HomeDir "certificate.der"
function CheckExit([string]$what) { if ($LASTEXITCODE -ne 0) { throw "$what failed (exit $LASTEXITCODE)" } }
function Find-Gh {
    $c = Get-Command gh -ErrorAction SilentlyContinue
    if ($c) { return $c.Source }
    $p = Join-Path $env:ProgramFiles "GitHub CLI\gh.exe"
    if (Test-Path $p) { return $p }
    return $null
}
$Gh = Find-Gh
if (-not $Gh) {
    if (-not (Get-Command winget -ErrorAction SilentlyContinue)) { throw "Install GitHub CLI from https://cli.github.com/ first." }
    Write-Host "Installing official GitHub CLI with winget..."
    winget install --id GitHub.cli --exact --accept-package-agreements --accept-source-agreements
    CheckExit "Install GitHub CLI"
    $Gh = Find-Gh
    if (-not $Gh) { throw "GitHub CLI installed. Reopen this setup script." }
}
& $Gh auth status --hostname github.com
if ($LASTEXITCODE -ne 0) {
    & $Gh auth login --hostname github.com --web --git-protocol https
    CheckExit "Authorize GitHub CLI"
}
$login = & $Gh api user --jq .login
CheckExit "Read GitHub identity"
if ($login.Trim().ToLowerInvariant() -ne "c666249") { throw "Wrong GitHub account. Switch to C666249 using gh auth switch or gh auth login, then rerun." }
$admin = & $Gh api "repos/$Repo" --jq .permissions.admin
CheckExit "Check repository permission"
if ("$admin".Trim() -ne "true") { throw "Repository administrator authorization required." }
$keytoolCmd = Get-Command keytool -ErrorAction SilentlyContinue
$Keytool = $null
if ($keytoolCmd) { $Keytool = $keytoolCmd.Source }
if (-not $Keytool -and $env:JAVA_HOME) {
    $p = Join-Path $env:JAVA_HOME "bin\keytool.exe"
    if (Test-Path $p) { $Keytool = $p }
}
if (-not $Keytool) {
    $p = Join-Path $env:ProgramFiles "Android\Android Studio\jbr\bin\keytool.exe"
    if (Test-Path $p) { $Keytool = $p }
}
if (-not $Keytool) { throw "JDK keytool not found. Set JAVA_HOME to Android Studio's jbr directory." }
# Never interpret an API authorization failure as absence of an existing key.
$variables = & $Gh variable list --repo $Repo --json name,value
CheckExit "Read Actions variables"
$remotePin = @($variables | ConvertFrom-Json | Where-Object { $_.name -eq "LUNAXY_LAB_CERT_SHA256" } | ForEach-Object { $_.value }) -join ""
$secrets = & $Gh secret list --repo $Repo --json name
CheckExit "Read Actions secret names"
$secretNames = @($secrets | ConvertFrom-Json | ForEach-Object { $_.name })
$hasRemote = $remotePin -or ($secretNames -contains "LUNAXY_LAB_KEYSTORE_B64") -or ($secretNames -contains "LUNAXY_LAB_KEYSTORE_PASSWORD")
if ($hasRemote -and ((-not (Test-Path $Key)) -or (-not (Test-Path $PassFile)))) {
    throw "A Lab signer already exists remotely. Restore the original local backup. Do not rotate the signing key."
}
New-Item -ItemType Directory -Force -Path $HomeDir | Out-Null
if ((Test-Path $Key) -xor (Test-Path $PassFile)) { throw "Incomplete signing backup; restore it instead of generating another key." }
try {
    if (-not (Test-Path $Key)) {
        $bytes = New-Object byte[] 32
        $rng = [System.Security.Cryptography.RandomNumberGenerator]::Create()
        try { $rng.GetBytes($bytes) } finally { $rng.Dispose() }
        $pass = [Convert]::ToBase64String($bytes)
        $env:LUNAXY_LAB_TEMP_PASS = $pass
        & $Keytool -genkeypair -alias lunaxy-lab -keyalg RSA -keysize 3072 -validity 20000 -storetype PKCS12 -keystore $Key -storepass:env LUNAXY_LAB_TEMP_PASS -keypass:env LUNAXY_LAB_TEMP_PASS -dname "CN=Lunaxy Lab, O=Lunaxy" -noprompt
        CheckExit "Generate dedicated signing key"
        [IO.File]::WriteAllText($PassFile,$pass)
    }
    $pass = [IO.File]::ReadAllText($PassFile).Trim()
    $env:LUNAXY_LAB_TEMP_PASS = $pass
    & $Keytool -exportcert -alias lunaxy-lab -keystore $Key -storetype PKCS12 -storepass:env LUNAXY_LAB_TEMP_PASS -file $Cert
    CheckExit "Export public certificate"
    $pin = (Get-FileHash -Path $Cert -Algorithm SHA256).Hash.ToLowerInvariant()
    if ($remotePin -and $remotePin.Trim().ToLowerInvariant() -ne $pin) { throw "Remote signer differs; refusing rotation." }
    if (-not $remotePin -and $hasRemote) { throw "Existing signing secrets without public pin; verify the original signer before proceeding." }
    & $Gh variable set LUNAXY_LAB_CERT_SHA256 --repo $Repo --body $pin
    CheckExit "Set public certificate pin"
    [Convert]::ToBase64String([IO.File]::ReadAllBytes($Key)) | & $Gh secret set LUNAXY_LAB_KEYSTORE_B64 --repo $Repo
    CheckExit "Write encrypted Lab keystore secret"
    $pass | & $Gh secret set LUNAXY_LAB_KEYSTORE_PASSWORD --repo $Repo
    CheckExit "Write encrypted Lab password secret"
    $confirmed = & $Gh secret list --repo $Repo --json name
    CheckExit "Verify secret names"
    $confirmedNames = @($confirmed | ConvertFrom-Json | ForEach-Object { $_.name })
    if ($confirmedNames -notcontains "LUNAXY_LAB_KEYSTORE_B64" -or $confirmedNames -notcontains "LUNAXY_LAB_KEYSTORE_PASSWORD") { throw "Signing secrets were not saved." }
    $confirmedPin = & $Gh variable get LUNAXY_LAB_CERT_SHA256 --repo $Repo
    CheckExit "Verify certificate pin"
    if ($confirmedPin.Trim().ToLowerInvariant() -ne $pin) { throw "Remote pin verification failed." }
    Write-Host "Fixed Lab signing saved. Public SHA256: $pin" -ForegroundColor Green
    Write-Host "Keep a private, preferably encrypted backup of $HomeDir. Never share the key/password."
} finally { Remove-Item Env:LUNAXY_LAB_TEMP_PASS -ErrorAction SilentlyContinue; Remove-Variable pass -ErrorAction SilentlyContinue }
if ($ConfigureOnly) { return }
# The workflow exists on lab, not necessarily on default main. Find the latest
# actual push run at current lab HEAD and rerun it rather than depending on workflow_dispatch.
$head = & $Gh api "repos/$Repo/git/ref/heads/lab" --jq .object.sha
CheckExit "Read current Lab commit"
$run = $null
for ($i=0; $i -lt 12 -and -not $run; $i++) {
    $runs = & $Gh api "repos/$Repo/actions/runs?branch=lab&event=push&per_page=100"
    CheckExit "Find current Lab build"
    $run = ($runs | ConvertFrom-Json).workflow_runs | Where-Object { $_.head_sha -eq $head.Trim() -and $_.name -eq "Lunaxy Lab fixed-signature release" } | Select-Object -First 1
    if (-not $run) { Start-Sleep -Seconds 5 }
}
if (-not $run) { throw "Signing configured, but no build run found at current lab HEAD. A new Lab push will trigger release." }
Write-Host "Current build: $($run.html_url)"
if ($run.status -ne "completed") {
    & $Gh run watch $run.id --repo $Repo --exit-status
    $details = & $Gh api "repos/$Repo/actions/runs/$($run.id)"
    CheckExit "Read build result"
    $run = $details | ConvertFrom-Json
}
if ($run.conclusion -ne "success") {
    & $Gh run rerun $run.id --repo $Repo
    CheckExit "Restart Lab build with fixed signer"
    Write-Host "Build restarted: $($run.html_url)"
    Start-Sleep -Seconds 4
    & $Gh run watch $run.id --repo $Repo --exit-status
    CheckExit "Fixed-signature Lab release"
}
$release = & $Gh release view lunaxy-lab-channel --repo $Repo --json tagName,url
CheckExit "Confirm Lab release channel exists"
Write-Host "Lab Release confirmed: $release" -ForegroundColor Green
Write-Host "Download initial fixed-signed APK from https://github.com/$Repo/releases/tag/lunaxy-lab-channel (manifest points to versioned APK)."
