#!/data/data/com.termux/files/usr/bin/bash
set -euo pipefail

SCRIPT_DIR="$(cd "$(dirname "${BASH_SOURCE[0]}")" && pwd)"
cd "$SCRIPT_DIR"

for bin in aapt2 javac d8 zipalign apksigner zip; do
  if ! command -v "$bin" >/dev/null 2>&1; then
    echo "Error: Missing build tool '$bin'. Install in Termux with:" >&2
    echo "  pkg install -y aapt2 openjdk-17 d8 apksigner zip" >&2
    exit 1
  fi
done

JAR="$HOME/.android/android-35.jar"
if [[ ! -f "$JAR" ]]; then
  mkdir -p "$HOME/.android"
  echo "==> Downloading android-35.jar platform stub..."
  curl -fsSL -o "$JAR" "https://raw.githubusercontent.com/Sable/android-platforms/master/android-35/android.jar"
fi

KS="$HOME/.android/debug.keystore"
if [[ ! -f "$KS" ]]; then
  mkdir -p "$HOME/.android"
  echo "==> Generating debug keystore at $KS..."
  keytool -genkeypair -v -keystore "$KS" -storepass android -alias androiddebugkey \
    -keypass android -keyalg RSA -keysize 2048 -validity 10000 \
    -dname "CN=AGY Control,O=gemini-neon-termux,C=US" >/dev/null 2>&1
fi

OUT_APK="${1:-/sdcard/Download/AGY-Control.apk}"
mkdir -p "$(dirname "$OUT_APK")"

rm -rf build_local && mkdir -p build_local/{gen,classes,dex}
echo "==> 1/5 Compiling resources..."
aapt2 compile --dir app/src/main/res -o build_local/res.zip
aapt2 link -I "$JAR" --manifest app/src/main/AndroidManifest.xml \
  --min-sdk-version 26 --target-sdk-version 35 --version-code 1 --version-name 1.0.0 \
  --java build_local/gen -o build_local/unaligned.apk build_local/res.zip

echo "==> 2/5 Compiling Java sources..."
javac --release 17 -cp "$JAR" -d build_local/classes \
  $(find app/src/main/java build_local/gen -name "*.java")

echo "==> 3/5 Dexing..."
d8 --min-api 26 --lib "$JAR" --output build_local/dex $(find build_local/classes -name "*.class")
(cd build_local/dex && zip -q ../unaligned.apk classes.dex)

echo "==> 4/5 Aligning..."
zipalign -f -P 16 4 build_local/unaligned.apk build_local/aligned.apk

echo "==> 5/5 Signing -> $OUT_APK"
apksigner sign --ks "$KS" --ks-pass pass:android \
  --key-pass pass:android --ks-key-alias androiddebugkey \
  --out "$OUT_APK" build_local/aligned.apk

rm -rf build_local
ls -lh "$OUT_APK"
echo "Done! Install $OUT_APK on your Android device."
