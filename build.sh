#!/usr/bin/env bash
set -euo pipefail
ROOT="$(cd "$(dirname "$0")" && pwd)"
SDK=${ANDROID_HOME:-/root/sdk}
AJ=$SDK/android-35/android.jar
FR=/usr/share/android-framework-res/framework-res.apk
D8=$SDK/android-14/lib/d8.jar
B=$ROOT/build
VERSION_FILE=$ROOT/version.txt
AUTO_VERSION=0
if [ -z "${VERSION_NAME:-}" ]; then
  CURRENT_VERSION=$(cat "$VERSION_FILE" 2>/dev/null || echo "1.0.0")
  IFS='.' read -r MAJOR MINOR PATCH <<< "$CURRENT_VERSION"
  PATCH=$((PATCH + 1))
  VERSION_NAME="$MAJOR.$MINOR.$PATCH"
  AUTO_VERSION=1
else
  IFS='.' read -r MAJOR MINOR PATCH <<< "$VERSION_NAME"
fi
if [ -z "${VERSION_CODE:-}" ]; then
  VERSION_CODE=$((MAJOR * 10000 + MINOR * 100 + PATCH))
fi
OUTPUT=${OUTPUT:-dafiyu-pet-${VERSION_NAME}-universal.apk}
DIST=$ROOT/dist

rm -rf "$B"
mkdir -p "$B/classes" "$B/dex"

echo "[1/7] javac"
find "$ROOT/src" -name '*.java' > "$B/sources.txt"
javac -encoding UTF-8 -nowarn --release 8 -classpath "$AJ:$ROOT/libs/shizuku-api.jar:$ROOT/libs/shizuku-provider.jar:$ROOT/libs/shizuku-aidl.jar" \
  -d "$B/classes" @"$B/sources.txt"

echo "[2/7] d8"
find "$B/classes" -name '*.class' > "$B/classes.txt"
java -cp "$D8" com.android.tools.r8.D8 --lib "$AJ" --min-api 26 --release \
  --output "$B/dex" @"$B/classes.txt" "$ROOT/libs/shizuku-api.jar" "$ROOT/libs/shizuku-provider.jar" "$ROOT/libs/shizuku-aidl.jar"

echo "[3/7] aapt2 compile"
aapt2 compile --dir "$ROOT/res" -o "$B/res.zip"

echo "[4/7] aapt2 link"
aapt2 link -o "$B/base.apk" -I "$FR" \
  --manifest "$ROOT/AndroidManifest.xml" \
  -A "$ROOT/assets" \
  -R "$B/res.zip" --auto-add-overlay \
  --min-sdk-version 26 --target-sdk-version 35 \
  --version-code "$VERSION_CODE" --version-name "$VERSION_NAME" --replace-version

echo "[5/7] add classes.dex"
cp "$B/base.apk" "$B/unsigned.apk"
python3 - "$B/unsigned.apk" "$B/dex/classes.dex" <<'PY'
import sys, zipfile
apk, dex = sys.argv[1], sys.argv[2]
with zipfile.ZipFile(apk, "a", zipfile.ZIP_DEFLATED) as z:
    z.write(dex, "classes.dex")
print("classes.dex added:", dex)
PY

echo "[6/7] zipalign"
zipalign -f -p 4 "$B/unsigned.apk" "$B/aligned.apk" >/dev/null 2>&1 || cp -f "$B/unsigned.apk" "$B/aligned.apk"

echo "[7/7] sign"
KS=$ROOT/pet.keystore
# 密码不写进仓库：优先环境变量，其次本地忽略文件，最后交互输入。
KS_PASS="${PET_KS_PASS:-}"
if [ -z "$KS_PASS" ] && [ -f "$ROOT/.pet-keystore-pass" ]; then
  KS_PASS="$(tr -d '\r\n' < "$ROOT/.pet-keystore-pass")"
fi
if [ -z "$KS_PASS" ]; then
  read -rsp "Keystore password: " KS_PASS
  echo
fi
if [ -z "$KS_PASS" ]; then
  echo "缺少 keystore 密码：设置 PET_KS_PASS 或写入本地 .pet-keystore-pass（已 gitignore）" >&2
  exit 1
fi
if [ ! -f "$KS" ]; then
  keytool -genkeypair -keystore "$KS" -alias pet -keyalg RSA -keysize 2048 \
    -validity 36500 -storepass "$KS_PASS" -keypass "$KS_PASS" \
    -dname "CN=DSHA Pet, O=DSHA, C=CN" >/dev/null 2>&1
fi
apksigner sign --ks "$KS" --ks-pass "pass:$KS_PASS" --key-pass "pass:$KS_PASS" \
  --v1-signing-enabled true --v2-signing-enabled true \
  --out "$B/$OUTPUT" "$B/aligned.apk"
apksigner verify --print-certs "$B/$OUTPUT" | head -3
mkdir -p "$DIST"
cp -f "$B/$OUTPUT" "$DIST/$OUTPUT"
if [ "$AUTO_VERSION" = "1" ]; then
  echo "$VERSION_NAME" > "$VERSION_FILE"
fi
ls -lh "$DIST/$OUTPUT"
