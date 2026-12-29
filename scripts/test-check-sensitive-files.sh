#!/usr/bin/env bash
# Testes de check-sensitive-files.sh, só com arquivos vazios sintéticos.
set -euo pipefail

script="$(cd "$(dirname "$0")" && pwd)/check-sensitive-files.sh"
tmp=$(mktemp -d)
trap 'rm -rf "$tmp"' EXIT

# Isola do git do usuário/CI.
unset GIT_DIR GIT_WORK_TREE GIT_INDEX_FILE
export GIT_CONFIG_GLOBAL=/dev/null GIT_CONFIG_NOSYSTEM=1
export GIT_CEILING_DIRECTORIES="$tmp"

pass=0
fail=0
n=0

new_dir() {
  n=$((n + 1))
  mkdir "$tmp/$n"
  cd "$tmp/$n"
}
new_repo() {
  new_dir
  git init -q .
}
commit() {
  git -c user.name=teste -c user.email=teste@example.invalid commit -q --allow-empty -m t
}

# check NOME CODIGO_ESPERADO STDOUT_ESPERADO [args...]
check() {
  local name=$1 want_rc=$2 want_out=$3 rc=0 out
  shift 3
  out=$(bash "$script" "$@" 2>/dev/null) || rc=$?
  if [ "$rc" -eq "$want_rc" ] && [ "$out" = "$want_out" ]; then
    pass=$((pass + 1))
  else
    fail=$((fail + 1))
    printf 'FALHOU: %s (rc=%s esperado=%s; saida=[%s] esperada=[%s])\n' \
      "$name" "$rc" "$want_rc" "$out" "$want_out"
  fi
}

for ext in jks keystore p12 pfx pem key pkcs12 bks jceks p8 ppk; do
  upper=$(printf '%s' "$ext" | tr '[:lower:]' '[:upper:]')
  for e in "$ext" "$upper"; do
    new_repo
    : >"fake.$e"
    git add -f "fake.$e"
    check "staged .$e" 1 "fake.$e" --staged
    commit
    check "rastreado .$e" 1 "fake.$e"
  done
done

new_repo
mkdir "dir com espaco"
: >"dir com espaco/chave falsa.Pem"
git add .
check "espaco, staged" 1 "dir com espaco/chave falsa.Pem" --staged
check "espaco, rastreado" 1 "dir com espaco/chave falsa.Pem"
cd "dir com espaco"
check "chamado de subdiretorio" 1 "dir com espaco/chave falsa.Pem"

new_repo
: >README.md
: >monkey
: >chave.pem.example
: >keystore.properties
git add .
check "limpo, staged" 0 "" --staged
commit
check "limpo, rastreado" 0 ""

new_repo
echo 'debug.keystore' >.gitignore
: >debug.keystore
: >solta.jks
git add .gitignore
check "ignorada e nao rastreada, staged" 0 "" --staged
commit
check "ignorada e nao rastreada, rastreado" 0 ""

new_repo
: >velha.key
git add velha.key
commit
git rm -q velha.key
check "remocao staged passa" 0 "" --staged

new_dir
: >ok.txt
mkdir -p build .gradle .git app/build
: >build/a.jks
: >.gradle/b.p12
: >.git/c.pem
: >app/build/d.key
check "sem git, limpo (pastas ignoradas)" 0 ""
: >"app/com espaco.PFX"
check "sem git, achou" 1 "app/com espaco.PFX"
check "sem git, --staged" 2 "" --staged

new_repo
check "opcao desconhecida" 2 "" --xyz
check "argumentos demais" 2 "" --staged extra

echo "$pass passaram, $fail falharam"
[ "$fail" -eq 0 ]
