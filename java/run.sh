#!/usr/bin/env bash
# Compila con solo el JDK (sin Maven, sin descargas) y ejecuta pruebas o la demo.
#   ./run.sh test [filtro]      pruebas (el filtro es un trozo del nombre)
#   ./run.sh demo <comando>     vectors | eval | budget | screen
set -euo pipefail
cd "$(dirname "$0")"
JAVAC=(javac)
command -v javac >/dev/null 2>&1 || JAVAC=(java -m jdk.compiler/com.sun.tools.javac.Main)
rm -rf out && mkdir out
# Las pruebas JUnit/ArchUnit (importan org.junit o com.tngtech) solo compilan con Maven; el resto va con solo el JDK.
mapfile -t SOURCES < <(find src/main -name '*.java'; find src/test -name '*.java' \
  | while read -r f; do grep -qE 'import (org\.junit|com\.tngtech)' "$f" || echo "$f"; done)
"${JAVAC[@]}" -encoding UTF-8 -d out "${SOURCES[@]}"
case "${1:-test}" in
  test) java -cp out com.codigosintetico.llmport.AllTests "${@:2}" ;;
  demo) java -cp out com.codigosintetico.llmport.Demo "${@:2}" ;;
  *) echo "uso: ./run.sh test [filtro] | demo <comando>"; exit 2 ;;
esac
