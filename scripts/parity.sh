#!/usr/bin/env bash
# Java y Node, mismos vectores, mismo resultado: compara las salidas de ambos.
set -euo pipefail
cd "$(dirname "$0")/.."
T=$(mktemp -d)
for cmd in vectors eval; do
  (cd java && ./run.sh demo "$cmd") 2>/dev/null > "$T/java-$cmd.txt"
  (cd node && npm run --silent demo -- "$cmd") > "$T/node-$cmd.txt"
  if diff -u --strip-trailing-cr "$T/java-$cmd.txt" "$T/node-$cmd.txt" > "$T/$cmd.diff"; then
    echo "PARIDAD OK  $cmd ($(wc -l < "$T/java-$cmd.txt") líneas idénticas)"
  else
    echo "PARIDAD ROTA  $cmd"; cat "$T/$cmd.diff"; exit 1
  fi
done
diff -q --strip-trailing-cr "$T/java-eval.txt" contract/expected-eval-table.txt > /dev/null && echo "La tabla coincide con contract/expected-eval-table.txt"
