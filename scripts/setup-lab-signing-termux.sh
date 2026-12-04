#!/data/data/com.termux/files/usr/bin/bash
# Owner-only bootstrap; the key/password never enter Git or terminal output.
set -euo pipefail
umask 077
REPO=C666249/LunaxyMusic
DIR="$HOME/.lunaxy-lab-signing"
KEY="$DIR/lunaxy-lab.p12"
PASS="$DIR/password.txt"
CERT="$DIR/certificate.der"
for cmd in gh keytool openssl jq; do
  command -v "$cmd" >/dev/null || { echo "Install dependencies: pkg install gh openjdk-17 openssl jq"; exit 1; }
done
if ! gh auth status --hostname github.com >/dev/null 2>&1; then
  gh auth login --hostname github.com --web --git-protocol https
fi
[[ "$(gh api user --jq .login | tr '[:upper:]' '[:lower:]')" == c666249 ]] || { echo "Wrong GitHub account; authorize C666249."; exit 1; }
[[ "$(gh api "repos/$REPO" --jq .permissions.admin)" == true ]] || { echo "Repository admin permission required."; exit 1; }
# Fail closed on API errors, never mistake missing permission for absence of a key.
vars="$(gh variable list --repo "$REPO" --json name,value --limit 100)"
secrets="$(gh secret list --repo "$REPO" --json name --limit 100)"
pin="$(jq -r '[.[]|select(.name=="LUNAXY_LAB_CERT_SHA256")|.value][0] // ""' <<< "$vars")"
remote="$(jq -r '[.[]|select(.name=="LUNAXY_LAB_KEYSTORE_B64" or .name=="LUNAXY_LAB_KEYSTORE_PASSWORD")]|length' <<< "$secrets")"
if [[ -n "$pin" || "$remote" != 0 ]]; then
  [[ -f "$KEY" && -f "$PASS" ]] || { echo "Existing signer: restore its original private backup before running. Never create a replacement."; exit 1; }
fi
mkdir -p "$DIR"; chmod 700 "$DIR"
if [[ -f "$KEY" && ! -f "$PASS" || ! -f "$KEY" && -f "$PASS" ]]; then
  echo "Incomplete local signing backup. Restore it; do not rotate."; exit 1
fi
trap 'unset LAB_TEMP_PASS; rm -f "$DIR/password.new" "$DIR/key.new"' EXIT
if [[ ! -f "$KEY" ]]; then
  openssl rand -base64 32 | tr -d '\n' > "$DIR/password.new"
  export LAB_TEMP_PASS="$(cat "$DIR/password.new")"
  keytool -genkeypair -alias lunaxy-lab -keyalg RSA -keysize 3072 -validity 20000 -storetype PKCS12 -keystore "$DIR/key.new" -storepass:env LAB_TEMP_PASS -keypass:env LAB_TEMP_PASS -dname "CN=Lunaxy Lab, O=Lunaxy" -noprompt
  mv "$DIR/key.new" "$KEY"; mv "$DIR/password.new" "$PASS"
fi
export LAB_TEMP_PASS="$(cat "$PASS")"
keytool -exportcert -alias lunaxy-lab -keystore "$KEY" -storetype PKCS12 -storepass:env LAB_TEMP_PASS -file "$CERT"
actual="$(sha256sum "$CERT" | cut -d' ' -f1)"
[[ -z "$pin" || "${pin,,}" == "$actual" ]] || { echo "Certificate mismatch; refusing rotation."; exit 1; }
[[ -n "$pin" || "$remote" == 0 ]] || { echo "Existing secrets lack a pin. Verify original signer before proceeding."; exit 1; }
gh variable set LUNAXY_LAB_CERT_SHA256 --repo "$REPO" --body "$actual"
base64 -w0 "$KEY" | gh secret set LUNAXY_LAB_KEYSTORE_B64 --repo "$REPO"
printf '%s' "$LAB_TEMP_PASS" | gh secret set LUNAXY_LAB_KEYSTORE_PASSWORD --repo "$REPO"
unset LAB_TEMP_PASS
[[ "$(gh variable get LUNAXY_LAB_CERT_SHA256 --repo "$REPO")" == "$actual" ]]
gh secret list --repo "$REPO" --json name | jq -e '([.[].name]|index("LUNAXY_LAB_KEYSTORE_B64")) != null and ([.[].name]|index("LUNAXY_LAB_KEYSTORE_PASSWORD")) != null' >/dev/null
echo "Fixed signer provisioned. Keep an encrypted private backup of $DIR; uninstalling Termux deletes it."
head="$(gh api "repos/$REPO/git/ref/heads/lab" --jq .object.sha)"
run=""
for i in {1..12}; do
  run="$(gh api "repos/$REPO/actions/runs?branch=lab&event=push&per_page=100" | jq -r --arg head "$head" '[.workflow_runs[]|select(.head_sha==$head and .name=="Lunaxy Lab fixed-signature release")][0].id // empty')"
  [[ -z "$run" ]] || break
  sleep 5
done
[[ -n "$run" ]] || { echo "Signer saved; no current push run. Next lab commit will build."; exit 0; }
status="$(gh api "repos/$REPO/actions/runs/$run" --jq .status)"
if [[ "$status" != completed ]]; then gh run watch "$run" --repo "$REPO" || true; fi
conclusion="$(gh api "repos/$REPO/actions/runs/$run" --jq .conclusion)"
if [[ "$conclusion" != success ]]; then
  gh run rerun "$run" --repo "$REPO"
  echo "Release build triggered: https://github.com/$REPO/actions/runs/$run"
else
  echo "Release build already succeeded."
fi
echo "Lab channel: https://github.com/$REPO/releases/tag/lunaxy-lab-channel"
