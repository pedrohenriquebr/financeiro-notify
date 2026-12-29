#!/usr/bin/env bash
# Bloqueia arquivos de chave/certificado no repositório.
#
# Uso: check-sensitive-files.sh [--staged]
#   (sem opção)  arquivos rastreados (git ls-files); sem repo git, varre o diretório
#                atual com find, ignorando build/, .gradle/ e .git/
#   --staged     arquivos adicionados/alterados no index (exige git)
#
# Saída: 0 limpo; 1 encontrou (caminhos em stdout); 2 erro de uso ou de execução.
# No git, arquivos não rastreados (ex.: debug.keystore gerada pelo CI) não contam.
set -euo pipefail

usage() {
  echo "Uso: $(basename "$0") [--staged]" >&2
  exit 2
}

staged=0
case $# in
  0) ;;
  1) [ "$1" = "--staged" ] || usage; staged=1 ;;
  *) usage ;;
esac

list=$(mktemp) || exit 2
trap 'rm -f "$list"' EXIT

if top=$(git rev-parse --show-toplevel 2>/dev/null) && [ -n "$top" ]; then
  # Na raiz, para cobrir o repo inteiro mesmo se chamado de um subdiretório.
  cd "$top" || exit 2
  if [ "$staged" -eq 1 ]; then
    # --diff-filter=d: remover uma chave já commitada não pode ser bloqueado.
    git diff --cached --name-only --diff-filter=d -z >"$list" || exit 2
  else
    git ls-files -z >"$list" || exit 2
  fi
else
  if [ "$staged" -eq 1 ]; then
    echo "Erro: --staged exige um repositório git." >&2
    exit 2
  fi
  find . -type d \( -name build -o -name .gradle -o -name .git \) -prune \
    -o ! -type d -print0 >"$list" || exit 2
fi

shopt -s nocasematch
pattern='\.(jks|keystore|p12|pfx|pem|key|pkcs12|bks|jceks|p8|ppk)$'
found=0
while IFS= read -r -d '' path; do
  if [[ $path =~ $pattern ]]; then
    printf '%s\n' "${path#./}"
    found=1
  fi
done <"$list"

exit "$found"
