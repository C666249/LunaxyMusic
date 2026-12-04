# Run once on your own Windows PC. Requires GitHub CLI (gh) and JDK.
# Retain the original private backup; never commit or send the key/password.
$ErrorActionPreference = "Stop"
$Repo = "C666249/LunaxyMusic"
$HomeDir = Join-Path $env:LOCALAPPDATA "LunaxyLabSigning"
$Key = Join-Path $HomeDir "lunaxy-lab.p12"
$PassFile = Join-Path $HomeDir "password.txt"
$Cert = Join-Path $HomeDir "certificate.der"
function CheckExit([string]$what) { if ($LASTEXITCODE -ne 0) { throw "$what failed (exit $LASTEXITCODE)" } }
if (-not (Get-Command gh -ErrorAction SilentlyContinue)) { throw "Install GitHub CLI: winget install --id GitHub.cli; reopen PowerShell." }
gh auth status
CheckExit "GitHub login (run gh auth login first)"
$keytoolCmd = Get-Command keytool -ErrorAction SilentlyContinue
if ($keytoolCmd) { $Keytool = $keytoolCmd.Source } else { $Keytool = "C:\Program Files\Android\Android Studio\jbr\bin\keytool.exe" }
if (-not (Test-Path $Keytool)) { throw "Install JDK or add keytool to PATH." }
$remotePin = gh variable get LUNAXY_LAB_CERT_SHA256 --repo $Repo 2>$null
if ($LASTEXITCODE -ne 0) { $remotePin = "" }
$remoteSecrets = gh secret list --repo $Repo --json name
CheckExit "Read existing secret names"
$secretNames = @($remoteSecrets | ConvertFrom-Json | ForEach-Object { $_.name })
$hasRemote = $remotePin -or ($secretNames -contains "LUNAXY_LAB_KEYSTORE_B64") -or ($secretNames -contains "LUNAXY_LAB_KEYSTORE_PASSWORD")
if ($hasRemote -and ((-not (Test-Path $Key)) -or (-not (Test-Path $PassFile)))) { throw "A Lab signer already exists. Restore its original local backup." }
New-Item -ItemType Directory -Force -Path $HomeDir | Out-Null
if ((Test-Path $Key) -xor (Test-Path $PassFile)) { throw "Incomplete signing backup. Do not rotate." }
try {
  if (-not (Test-Path $Key)) {
    $bytes = New-Object byte[] 32
    $rng = [System.Security.Cryptography.RandomNumberGenerator]::Create()
    $rng.GetBytes($bytes); $rng.Dispose()
    $pass = [Convert]::ToBase64String($bytes)
    $env:LUNAXY_LAB_TEMP_PASS = $pass
    & $Keytool -genkeypair -alias lunaxy-lab -keyalg RSA -keysize 3072 -validity 20000 -storetype PKCS12 -keystore $Key -storepass:env LUNAXY_LAB_TEMP_PASS -keypass:env LUNAXY_LAB_TEMP_PASS -dname "CN=Lunaxy Lab, O=Lunaxy" -noprompt
    CheckExit "Generate Lab key"
    [IO.File]::WriteAllText($PassFile,$pass)
  }
  $pass = [IO.File]::ReadAllText($PassFile).Trim()
  $env:LUNAXY_LAB_TEMP_PASS = $pass
  & $Keytool -exportcert -alias lunaxy-lab -keystore $Key -storetype PKCS12 -storepass:env LUNAXY_LAB_TEMP_PASS -file $Cert
  CheckExit "Export public certificate"
  $pin = (Get-FileHash -Path $Cert -Algorithm SHA256).Hash.ToLowerInvariant()
  if ($remotePin -and $remotePin.Trim().ToLowerInvariant() -ne $pin) { throw "Certificate mismatch; refusing rotation." }
  if (-not $remotePin -and $hasRemote) { throw "Existing secrets without pin; verify the original signing key." }
  gh variable set LUNAXY_LAB_CERT_SHA256 --repo $Repo --body $pin
  CheckExit "Set certificate fingerprint"
  [Convert]::ToBase64String([IO.File]::ReadAllBytes($Key)) | gh secret set LUNAXY_LAB_KEYSTORE_B64 --repo $Repo
  CheckExit "Upload encrypted keystore secret"
  $pass | gh secret set LUNAXY_LAB_KEYSTORE_PASSWORD --repo $Repo
  CheckExit "Upload password secret"
  Write-Host "Certificate SHA256: $pin"
  Write-Host "Keep private backup of $HomeDir."
  gh workflow run build-agent-apk.yml --repo $Repo --ref lab
  if ($LASTEXITCODE -ne 0) { Write-Host "Secrets configured. Rerun the latest failed Lab Actions run manually." }
} finally { Remove-Item Env:LUNAXY_LAB_TEMP_PASS -ErrorAction SilentlyContinue }
