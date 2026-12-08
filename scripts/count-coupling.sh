#!/usr/bin/env bash
# Diapositiva 2: cuántos archivos de tu proyecto conocen a tu proveedor. Ejecútalo en tu repositorio y anota el número.
cd "$(dirname "$0")/.."
P='gemini|nvidia|anthropic|openai|ollama|llama[0-9]|claude|\bgpt'
for d in java/src/main/java node/src; do
  total=$(find "$d" -type f \( -name '*.java' -o -name '*.ts' \) | wc -l)
  named=$(grep -rliE "$P" "$d" | wc -l)
  outside=$(grep -rliE "$P" "$d" | grep -vcE '/(infrastructure|eval)/|Demo\.java|demo\.ts')
  echo "$d: $named de $total archivos nombran un proveedor o un modelo; fuera de infrastructure, eval y demo: $outside"
done
