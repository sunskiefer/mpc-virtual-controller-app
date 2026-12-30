#!/bin/sh
# Builds the Android app without Gradle. Needs: JDK, aapt, dalvik-exchange, zipalign, libandroid-23-java, libbcprov-java
# (Debian/Ubuntu packages) and the JSch 0.2.26 source (https://github.com/mwiede/jsch) in $JSCH.
#   sh build.sh <out.apk> [debug]     -> an aligned, unsigned APK
set -e
cd "$(dirname "$0")"
OUT="$1"; B=${B:-/tmp/fvc-android-build}; JAR=/usr/lib/android-sdk/platforms/android-23/android.jar; BC=/usr/share/java/bcprov.jar
ROOT=..; mkdir -p "$B/gen" "$B/cls" "$B/jsch" "$B/assets/force/inside" "$B/assets/force/beside"
cp assets/*.png assets/*.json assets/Inter-Bold.otf "$B/assets/"
cp $ROOT/addin-inside/install.sh $ROOT/addin-inside/uninstall.sh $ROOT/addin-inside/addin-lib.sh $ROOT/addin-inside/addin.manifest $ROOT/addin-inside/mpc-plugin.json $ROOT/addin-inside/mpc_remote_addin.conf "$B/assets/force/inside/"
cp $ROOT/addin-inside/mpc_remote_addin.so "$B/assets/force/inside/"
cp $ROOT/addin-crossfader/mpc_remote_addin.so "$B/assets/force/beside/"
cp $ROOT/buttons_force.conf $ROOT/usbmon_reader "$B/assets/force/"
cp $ROOT/LICENSE THIRD_PARTY-ANDROID.txt "$B/assets/"
DBG=""; [ "$2" = debug ] && DBG="--debug-mode"
aapt package -f -m -J "$B/gen" -M AndroidManifest.xml -S res -I $JAR
if [ ! -f "$B/lib.dex.jar" ]; then
  cp -r "$JSCH/src/main/java/com" "$B/jsch/"
  sed 's/\${versionWithoutMinus}/0.2.26/' "$JSCH/src/main/java-templates/com/jcraft/jsch/Version.java" > "$B/jsch/com/jcraft/jsch/Version.java"
  for f in Log4j2Logger Slf4jLogger PageantConnector JUnixSocketFactory SSHAgentConnector UnixDomainSocketFactory bc/MLKEM bc/MLKEM768 bc/MLKEM1024 bc/SNTRUP761; do mv "$B/jsch/com/jcraft/jsch/$f.java" "$B/jsch/$(basename $f).off"; done
  mv "$B/jsch/com/jcraft/jsch/jgss" "$B/jsch/jgss.off"
  python3 tools/jsch_for_android.py "$B/jsch/com/jcraft/jsch"
  mkdir -p "$B/libcls"; javac -nowarn --release 8 -cp $BC -d "$B/libcls" $(find "$B/jsch/com" -name '*.java')
  # only the parts of BouncyCastle that JSch uses are packed (its low-level crypto, not the JCE provider)
  (cd "$B/libcls" && unzip -qo $BC 'org/bouncycastle/crypto/*' 'org/bouncycastle/math/*' 'org/bouncycastle/util/*' 'org/bouncycastle/asn1/*' 'org/bouncycastle/internal/*' 'org/bouncycastle/pqc/crypto/*' 'org/bouncycastle/pqc/math/*')
  dalvik-exchange --dex --multi-dex --min-sdk-version=24 --output="$B/lib.zip" "$B/libcls"
  mv "$B/lib.zip" "$B/lib.dex.jar"
fi
mv "$B/cls" "$B/cls.old.$$"; mkdir "$B/cls"
javac -nowarn --release 8 -cp "$JAR:$B/libcls" -d "$B/cls" "$B/gen/com/lcronx/fvc/R.java" src/com/lcronx/fvc/*.java
mkdir -p "$B/dex"; dalvik-exchange --dex --min-sdk-version=24 --output="$B/dex/classes.dex" "$B/cls"
(cd "$B" && n=2; for d in $(unzip -Z1 lib.dex.jar | grep dex$ | sort); do unzip -p lib.dex.jar $d > dex/classes$n.dex; n=$((n+1)); done)
aapt package -f $DBG -M AndroidManifest.xml -S res -A "$B/assets" -I $JAR -F "$B/u.apk" -0 otf
(cd "$B/dex" && aapt add ../u.apk classes*.dex >/dev/null)
zipalign -f 4 "$B/u.apk" "$OUT"
echo "built $OUT"
