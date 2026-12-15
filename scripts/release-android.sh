#!/usr/bin/env bash
# Builds the signed release APK and publishes it as a GitHub release (needs gh, JDK 17+).
#   scripts/release-android.sh            # tag v<versionName> from android/app/build.gradle.kts
#   scripts/release-android.sh --build    # build only, no release
# Signing: a properties file with apexKeystore, apexKeystorePassword and apexKeyAlias
# (default ~/.apex-security/signing.properties; override with APEX_SIGNING). Keep the keystore
# safe: Android only installs updates signed with the same key.
set -euo pipefail
cd "$(dirname "$0")/.."
signing=${APEX_SIGNING:-$HOME/.apex-security/signing.properties}
[ -r "$signing" ] || { echo "missing signing properties: $signing" >&2; exit 1; }
args=()
while IFS='=' read -r k v; do [[ $k =~ ^apex[A-Za-z]+$ ]] && args+=("-P$k=$v"); done < "$signing"

version=$(sed -nE 's/^[[:space:]]*versionName = "([^"]+)".*/\1/p' android/app/build.gradle.kts)
(cd android && ./gradlew -q clean assembleRelease "${args[@]}")
apk=dist/apex-security-$version.apk
mkdir -p dist && cp android/app/build/outputs/apk/release/app-release.apk "$apk"
"$(ls -d "${ANDROID_HOME:-$HOME/Library/Android/sdk}"/build-tools/* | tail -1)/apksigner" verify "$apk"
echo "built $apk"
[ "${1:-}" = --build ] && exit 0

tag=v$version
notes="Android app for Apex Security $version. Install the APK on Android 8.0 or later (allow installs from this source when asked), then enter your server's address, for example http://192.168.1.20:8780, and sign in."
if gh release view "$tag" >/dev/null 2>&1; then
  gh release upload "$tag" "$apk" --clobber
else
  gh release create "$tag" "$apk" --title "Apex Security $version" --notes "$notes"
fi
gh release view "$tag" --json url -q .url
