#!/usr/bin/env python3
"""Implementação de referência do contrato extrato-itau-cc v1. Dados 100% fictícios."""
import hashlib
import json
import pathlib
import unicodedata


def norm(texto):
    d = unicodedata.normalize("NFKD", texto)
    d = "".join(c for c in d if unicodedata.category(c) != "Mn")
    return " ".join(unicodedata.normalize("NFKC", d.upper()).split())


def enc(campo):
    if campo is None:
        campo = ""
    elif isinstance(campo, bool):
        campo = "true" if campo else "false"
    bruto = str(campo).encode("utf-8")
    return str(len(bruto)).encode() + b":" + bruto


def sha(campos):
    return hashlib.sha256(b"".join(enc(c) for c in campos)).hexdigest()


def content_hash(doc):
    c = [doc[k] for k in ("schema", "schema_version", "parser_version", "layout_id",
                          "norm_version", "conta_ref")]
    c += [doc["periodo"]["inicio"], doc["periodo"]["fim"],
          doc["saldo_inicial_implicito_centavos"], doc["saldo_final_centavos"], len(doc["dias"])]
    for dia in doc["dias"]:
        c += [dia["data"], dia["parcial"], dia["saldo_centavos"], len(dia["lancamentos"])]
        for l in dia["lancamentos"]:
            c += [l["tipo"], l["descricao"], l["valor_centavos"], l["ocorrencia"]]
    return "sha256:" + sha(c)


def chaves(doc):
    return [sha([doc["norm_version"], doc["conta_ref"], dia["data"], l["valor_centavos"],
                 norm(l["tipo"]), norm(l["descricao"]), l["ocorrencia"]])
            for dia in doc["dias"] for l in dia["lancamentos"]]


def lanc(tipo, descricao, valor, ocorrencia=1):
    return {"tipo": tipo, "descricao": descricao, "valor_centavos": valor,
            "ocorrencia": ocorrencia}


def documento(dias, inicial, final, emitido="2026-06-04T09:00:00"):
    doc = {
        "schema": "extrato-itau-cc", "schema_version": 1, "parser_version": "1.0.0",
        "layout_id": "itau-cc-v1", "norm_version": 1, "conta_ref": "itau-cc-principal",
        "periodo": {"inicio": "2026-06-01", "fim": "2026-06-03"}, "emitido_em": emitido,
        "saldo_inicial_implicito_centavos": inicial, "saldo_final_centavos": final,
        "dias": dias,
    }
    doc["content_hash"] = content_hash(doc)
    return doc


def dia(data, saldo, lancamentos, parcial=False):
    return {"data": data, "parcial": parcial, "saldo_centavos": saldo,
            "lancamentos": lancamentos}


basico = [
    dia("2026-06-02", 90000, [lanc("PIX ENVIADO", "PESSOA FICTICIA A", -10000)]),
    dia("2026-06-03", 110001, [lanc("PIX RECEBIDO", "PESSOA FICTICIA B", 20001)]),
]
acentos = [
    dia("2026-06-02", None, [
        lanc("PAGAMENTO", "Padaria  São João  Fictícia Nº 7", -1550),
        lanc("OUTRO", "Ａçaí da praça – loja fictícia", -900),
    ]),
]
repetidos = [
    dia("2026-06-03", 7600, [
        lanc("TARIFA", "PACOTE FICTICIO", -1200, 1),
        lanc("TARIFA", "PACOTE FICTICIO", -1200, 2),
    ]),
]

VETORES = {
    "basico": documento(basico, 100000, 110001),
    "basico-outra-emissao": documento(basico, 100000, 110001, "2026-06-05T18:30:00"),
    "acentos": documento(acentos, 10000, 7550),
    "repetidos": documento(repetidos, 10000, 7600),
}
NORMALIZACAO = ["  Padaria São  João ", "Ａçaí – nº 7", "TED\u00a0FICTÍCIA\t01", "straße ﬁm"]

if __name__ == "__main__":
    pasta = pathlib.Path(__file__).parent / "vectors"
    pasta.mkdir(exist_ok=True)
    for nome, doc in VETORES.items():
        (pasta / f"{nome}.json").write_text(
            json.dumps({"documento": doc, "chaves": chaves(doc)}, ensure_ascii=False, indent=2)
            + "\n", encoding="utf-8")
    (pasta / "normalizacao.json").write_text(
        json.dumps([{"entrada": e, "esperado": norm(e)} for e in NORMALIZACAO],
                   ensure_ascii=False, indent=2) + "\n", encoding="utf-8")
