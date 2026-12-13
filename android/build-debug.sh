#!/usr/bin/env bash
# Requires JDK 17+ and Android SDK platform / build tools 36.
set -euo pipefail
cd "$(dirname "$0")"
SDK="${ANDROID_SDK_ROOT:-${ANDROID_HOME:-}}"
TOOLS="${ANDROID_BUILD_TOOLS:-${SDK}/build-tools/36.0.0}"
PLATFORM="${ANDROID_JAR:-${SDK}/platforms/android-36/android.jar}"
OUT="${BOTROOM_ANDROID_OUT:-$PWD/build}"
mkdir -p "$OUT/classes" "$OUT/dex"
for exe in aapt2 d8 zipalign apksigner; do test -x "$TOOLS/$exe"; done
test -f "$PLATFORM"
mapfile -t SOURCES < <(find src -name '*.java' | sort)
if [[ -n "${ECJ_JAR:-}" ]]; then
    java -jar "$ECJ_JAR" -1.8 -proc:none -encoding UTF-8 -classpath "$PLATFORM" -d "$OUT/classes" "${SOURCES[@]}"
else
    javac -source 8 -target 8 -encoding UTF-8 -classpath "$PLATFORM" -d "$OUT/classes" "${SOURCES[@]}"
fi
mapfile -t CLASS_FILES < <(find "$OUT/classes" -name '*.class' | sort)
"$TOOLS/d8" --lib "$PLATFORM" --min-api 26 --output "$OUT/dex" "${CLASS_FILES[@]}"
"$TOOLS/aapt2" compile --dir res -o "$OUT/resources.zip"
"$TOOLS/aapt2" link -I "$PLATFORM" --manifest AndroidManifest.xml -o "$OUT/unsigned.apk" "$OUT/resources.zip"
python3 - "$OUT" <<'PY'
from pathlib import Path
from zipfile import ZipFile, ZIP_DEFLATED
import sys
p=Path(sys.argv[1])
with ZipFile(p/"unsigned.apk","a",compression=ZIP_DEFLATED) as archive:
    for dex in sorted((p/"dex").glob("classes*.dex")):
        archive.write(dex,dex.name)
PY
"$TOOLS/zipalign" -f -p 4 "$OUT/unsigned.apk" "$OUT/aligned.apk"
KEY="${BOTROOM_DEBUG_KEYSTORE:-$OUT/debug.jks}"
if [[ ! -f "$KEY" ]]; then
    keytool -genkeypair -keystore "$KEY" -storepass android -keypass android -alias androiddebugkey \
        -dname "CN=Botroom test only" -keyalg RSA -keysize 2048 -validity 3650
fi
"$TOOLS/apksigner" sign --ks "$KEY" --ks-pass pass:android --ks-key-alias androiddebugkey \
    --out "$OUT/Botroom-Android-0.2.0-debug.apk" "$OUT/aligned.apk"
"$TOOLS/apksigner" verify --verbose "$OUT/Botroom-Android-0.2.0-debug.apk"
