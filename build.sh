#!/bin/bash
# Build do Semáforo de Corrida — SEM Gradle.
#
# Porquê sem Gradle? Nesta VM, as ligações TCP feitas por processos Java
# são intercetadas pela camada de rede da sandbox (o cliente recebe um
# prefixo "muse:" que parte o protocolo cliente↔daemon do Gradle —
# medido e confirmado com um programa de teste mínimo). Por isso o APK
# é montado com a cadeia manual oficial do Android SDK:
#   aapt2 compile/link -> kotlinc (em processo) -> javac (R.java)
#   -> d8 -> zipalign -> apksigner (chave de depuração)
# O resultado é um APK debug normal, instalável por sideload.
#
# Uso: bash build.sh
set -e

JAVA_HOME="${JAVA_HOME:-/opt/jdk-17}"
export PATH="$JAVA_HOME/bin:$PATH"
BT="${ANDROID_BUILD_TOOLS:-/opt/android-sdk/build-tools/34.0.0}"
AJAR="${ANDROID_JAR:-/opt/android-sdk/platforms/android-34/android.jar}"
KOTLINC_JAR="${KOTLINC_JAR:-/opt/kotlinc/lib/kotlin-compiler.jar}"
STDLIB="${STDLIB:-/opt/kotlinc/lib/kotlin-stdlib.jar}"

cd "$(dirname "$0")"
rm -rf build/app
mkdir -p build/app/gen build/app/dex build/app/res build/app/rclasses

echo "== 1/6 Recursos (aapt2 compile) =="
"$BT/aapt2" compile --dir app/src/main/res -o build/app/res/res.zip

echo "== 2/6 Ligar recursos + manifesto (aapt2 link) =="
"$BT/aapt2" link -o build/app/app-unsigned.apk \
    -I "$AJAR" \
    --manifest app/src/main/AndroidManifest.xml \
    --java build/app/gen \
    --min-sdk-version 30 --target-sdk-version 34 \
    build/app/res/res.zip

echo "== 3/6 Compilar Kotlin (em processo, sem daemon) =="
java -cp "$KOTLINC_JAR" org.jetbrains.kotlin.cli.jvm.K2JVMCompiler \
    -cp "$AJAR" \
    -d build/app/classes.jar \
    $(find app/src/main/java -name "*.kt")

echo "== 4/6 Compilar R.java e juntar tudo =="
javac -cp "$AJAR" -d build/app/rclasses $(find build/app/gen -name "*.java")
jar cf build/app/r.jar -C build/app/rclasses .

echo "== 5/6 Dex (d8) e empacotar =="
"$BT/d8" --lib "$AJAR" --output build/app/dex \
    build/app/classes.jar build/app/r.jar "$STDLIB"
cp build/app/app-unsigned.apk build/app/app-com-dex.apk
(cd build/app/dex && zip -q ../app-com-dex.apk classes.dex)
"$BT/zipalign" -f 4 build/app/app-com-dex.apk build/app/app-aligned.apk

echo "== 6/6 Assinar (chave de depuração) =="
if [ ! -f debug.keystore ]; then
    keytool -genkeypair -keystore debug.keystore -storepass android -keypass android \
        -alias androiddebugkey -keyalg RSA -keysize 2048 -validity 10000 \
        -dname "CN=Android Debug,O=Android,C=US"
fi
"$BT/apksigner" sign --ks debug.keystore --ks-pass pass:android --key-pass pass:android \
    --out semaforo-corrida.apk build/app/app-aligned.apk
"$BT/apksigner" verify semaforo-corrida.apk

echo
echo "APK pronto: $(pwd)/semaforo-corrida.apk"
ls -la semaforo-corrida.apk
sha256sum semaforo-corrida.apk
