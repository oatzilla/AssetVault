#!/usr/bin/env bash
set -euo pipefail

# One-command release script for AssetVault -> Private GitHub Releases (OTA In-App Update)
# Usage: ./scripts/release.sh <version> [release_notes]
# Example: ./scripts/release.sh 1.4.1 "ปรับปรุงหน้าจอและเพิ่มฟีเจอร์ใหม่"

if [ $# -lt 1 ]; then
  echo "Usage: $0 <version> [release_notes]"
  echo "Example: $0 1.4.1 \"อัปเดตฟีเจอร์ใหม่\""
  exit 1
fi

VERSION="${1#v}"
NOTES="${2:-อัปเดต AssetVault v${VERSION}}"
ROOT_DIR="$(cd "$(dirname "$0")/.." && pwd)"
GRADLE_FILE="$ROOT_DIR/android-app/app/build.gradle.kts"
GRADLE_BIN="${GRADLE_BIN:-/Users/macbookairschalermchai/.gradle/wrapper/dists/gradle-9.5.0-all/aca6g93cdtcf0oapcfka748qh/gradle-9.5.0/bin/gradle}"

cd "$ROOT_DIR"

# 1. Bump versionCode & versionName if needed
CURRENT_CODE=$(grep -E 'versionCode\s*=' "$GRADLE_FILE" | head -n1 | tr -dc '0-9')
CURRENT_NAME=$(grep -E 'versionName\s*=' "$GRADLE_FILE" | head -n1 | sed -E 's/.*"([^"]+)".*/\1/')
if [ "$CURRENT_NAME" != "$VERSION" ]; then
  NEXT_CODE=$((CURRENT_CODE + 1))
  sed -i '' -E "s/versionCode = [0-9]+/versionCode = ${NEXT_CODE}/" "$GRADLE_FILE"
  sed -i '' -E "s/versionName = \"[^\"]+\"/versionName = \"${VERSION}\"/" "$GRADLE_FILE"
  echo "Bumped version: v${CURRENT_NAME} (${CURRENT_CODE}) -> v${VERSION} (${NEXT_CODE})"
fi

# 2. Run unit tests & assemble zero-secret arm64-v8a APK for GitHub Releases
echo "Running unit tests & building zero-secret APK..."
(cd "$ROOT_DIR/android-app" && "$GRADLE_BIN" testDebugUnitTest assembleDebug -PpublicRelease=true --no-daemon)

APK_SRC="$ROOT_DIR/android-app/app/build/outputs/apk/debug/app-debug.apk"
APK_RELEASE="/tmp/AssetVault-v${VERSION}.apk"
cp "$APK_SRC" "$APK_RELEASE"

# 3. Commit & push code to GitHub (never includes gitignored secrets!)
git add -A
if ! git diff --cached --quiet; then
  git commit -m "Release v${VERSION}: ${NOTES}"
fi
git push origin main

# 4. Create or replace GitHub Release with attached APK
echo "Publishing GitHub Release v${VERSION}..."
if gh release view "v${VERSION}" >/dev/null 2>&1; then
  gh release upload "v${VERSION}" "$APK_RELEASE" --clobber
  gh release edit "v${VERSION}" --notes "$NOTES"
else
  gh release create "v${VERSION}" "$APK_RELEASE" \
    --title "AssetVault v${VERSION}" \
    --notes "$NOTES"
fi

rm -f "$APK_RELEASE"
echo "✅ Published AssetVault v${VERSION} to GitHub Releases! Tap 'ตรวจสอบอัปเดต' in the app to update."
