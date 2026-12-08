#!/usr/bin/env bash
# Rompe la regla a propósito: mete un import prohibido en el dominio, corre la prueba de arquitectura
# y restaura el archivo. La prueba DEBE fallar. Uso: scripts/violation.sh java | node
set -u
cd "$(dirname "$0")/.."
case "${1:-}" in
  java)
    F=java/src/main/java/com/codigosintetico/llmport/domain/Money.java
    cp "$F" "$F.bak"; trap 'mv "$F.bak" "$F"' EXIT
    sed -i 's|^package com.codigosintetico.llmport.domain;|&\n\nimport java.net.http.HttpClient;|' "$F"
    echo ">>> import java.net.http.HttpClient en domain/Money.java"
    (cd java && ./run.sh test limpio) ;;
  node)
    F=node/src/domain/model.ts
    cp "$F" "$F.bak"; trap 'mv "$F.bak" "$F"' EXIT
    sed -i '1i import { readFileSync } from "node:fs";' "$F"
    echo '>>> import "node:fs" en domain/model.ts'
    (cd node && npx tsc && node --test dist/test/architecture.test.js) ;;
  *) echo "uso: scripts/violation.sh java | node"; exit 2 ;;
esac
