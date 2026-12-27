#!/usr/bin/env python3
"""Extrai a seção de uma versão do CHANGELOG.md para as notas da GitHub Release.

Uso: extrair-notas-release.py <versao> [changelog] [saida]
Falha (exit 1) se a seção não existir ou estiver vazia.
"""
import pathlib
import re
import sys


def extrair(texto: str, versao: str) -> str:
    padrao = re.compile(
        r"^## \[" + re.escape(versao) + r"\][^\n]*\n(.*?)(?=^## \[|\Z)",
        re.M | re.S,
    )
    m = padrao.search(texto)
    if not m or not m.group(1).strip():
        raise ValueError(f"CHANGELOG.md não tem seção '## [{versao}]' com conteúdo.")
    return f"## Financeiro Notificações v{versao}\n\n" + m.group(1).strip() + "\n"


def main() -> int:
    if len(sys.argv) < 2:
        print("uso: extrair-notas-release.py <versao> [changelog] [saida]", file=sys.stderr)
        return 2
    versao = sys.argv[1]
    changelog = pathlib.Path(sys.argv[2]) if len(sys.argv) > 2 else pathlib.Path("CHANGELOG.md")
    saida = pathlib.Path(sys.argv[3]) if len(sys.argv) > 3 else pathlib.Path("release-notes.md")
    try:
        notas = extrair(changelog.read_text(encoding="utf-8"), versao)
    except (OSError, ValueError) as e:
        print(f"::error title=Changelog sem seção::{e}", file=sys.stderr)
        return 1
    saida.write_text(notas, encoding="utf-8")
    print(notas)
    return 0


if __name__ == "__main__":
    raise SystemExit(main())
