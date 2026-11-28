#!/bin/bash
# Corre os testes do motor (Padroes + Motor) na JVM, sem Android.
# Uso: bash testar-motor.sh
set -e

JAVA_HOME="${JAVA_HOME:-/opt/jdk-17}"
export PATH="$JAVA_HOME/bin:$PATH"
KOTLINC_JAR="${KOTLINC_JAR:-/opt/kotlinc/lib/kotlin-compiler.jar}"
STDLIB="${STDLIB:-/opt/kotlinc/lib/kotlin-stdlib.jar}"

cd "$(dirname "$0")"
mkdir -p build/testes

echo "== A compilar motor + testes =="
java -cp "$KOTLINC_JAR" org.jetbrains.kotlin.cli.jvm.K2JVMCompiler \
    -cp "$STDLIB" \
    -d build/testes/motor-testes.jar \
    app/src/main/java/com/mestre/semaforo/motor/*.kt \
    testes/TesteMotor.kt

echo "== A correr os testes =="
java -cp "build/testes/motor-testes.jar:$STDLIB" com.mestre.semaforo.motor.TesteMotorKt
