#!/bin/sh
# Use standard SDK tools and host JDK. Does not read the user's keystore.
set -eu
cd "$(dirname "$0")/.."
: "${ANDROID_HOME:?Set ANDROID_HOME}" "${JAVA_HOME:?Set JAVA_HOME}"
BT="$ANDROID_HOME/build-tools/36.0.0"
CACHE="${GRADLE_USER_HOME:-$HOME/.gradle}/caches/modules-2/files-2.1"
LIB=$(find "$CACHE/com.android.tools.build/apksig/8.13.2" -name '*.jar' | head -1)
CP="core/build/classes/java/main:core/src/main/resources:$LIB"
OUT="$(mktemp -d "${TMPDIR:-/tmp}/creator-fixture.XXXXXX")"
trap 'rm -f "$OUT/fixture.p12"' EXIT
"$JAVA_HOME/bin/keytool" -genkeypair -alias fixture -storetype PKCS12 -keyalg RSA -keysize 2048 -validity 365 -dname CN=CreatorFixture -keystore "$OUT/fixture.p12" -storepass fixture-only -keypass fixture-only >/dev/null 2>&1
"$JAVA_HOME/bin/javac" -encoding UTF-8 -cp "$CP" -d "$OUT" tools/ExportFixture.java
# Make a distinct 256px image so that a retained template icon cannot pass.
python3 - "$OUT/fixture.png" <<'PYPNG'
import struct,sys,zlib
chunk=lambda t,d: struct.pack(">I",len(d))+t+d+struct.pack(">I",zlib.crc32(t+d)&0xffffffff)
n=256
raw=b"".join(b"\0"+b"".join(bytes((42 if x<128 else 211,73 if y<128 else 153,187,255)) for x in range(n)) for y in range(n))
open(sys.argv[1],"wb").write(b"\x89PNG\r\n\x1a\n"+chunk(b"IHDR",struct.pack(">IIBBBBB",n,n,8,6,0,0,0))+chunk(b"IDAT",zlib.compress(raw))+chunk(b"IEND",b""))
PYPNG
"$JAVA_HOME/bin/java" -cp "$CP:$OUT" ExportFixture app/build/generated/siteTemplates/shell.bin app/build/generated/siteTemplates/desktop.bin "$OUT/fixture.png" "$OUT/fixture.p12" "$OUT"
for apk in "$OUT"/*.apk; do
 "$BT/apksigner" verify --verbose --min-sdk-version 26 "$apk" | grep 'Verified using v2'
 "$BT/zipalign" -c -P 16 4 "$apk"
 "$BT/aapt" dump badging "$apk" | grep -E '^package:|^application-label:|^launchable-activity:'
 icon_path=$("$BT/aapt" dump badging "$apk" | sed -n "s/^application: .* icon='\(.*\)'$/\1/p")
 test -n "$icon_path"
 unzip -p "$apk" "$icon_path" | cmp - "$OUT/fixture.png"
 unzip -p "$apk" assets/start-url.txt; printf '\n'
 case "$apk" in
   *.offline.apk)
     if "$BT/aapt" dump permissions "$apk" | grep -q 'android.permission.INTERNET'; then echo 'Unexpected Internet permission' >&2; exit 1; fi
     python3 - "$apk" <<'PYOFF'
import sys,zipfile
with zipfile.ZipFile(sys.argv[1]) as z:
 rows=z.read("assets/offline/index.tsv").decode().splitlines()
 assert len(rows)==5
 assert {r.split("\t")[0] for r in rows}=={"https://example.net/calculator/","https://example.net/calculator/help.html","https://example.net/calculator/style.css","https://example.net/calculator/calc.js","https://example.net/calculator/values.json"}
 assert b"#9466ff" in z.read("assets/site-colors.css")
 for r in rows: assert z.read("assets/offline/"+r.split("\t")[2])
PYOFF
     ;;
   *)
     "$BT/aapt" dump permissions "$apk" | grep -q 'android.permission.INTERNET'
     ;;
 esac

done
python3 tools/check-windows.py "$OUT"
echo "Verified exports in $OUT"
