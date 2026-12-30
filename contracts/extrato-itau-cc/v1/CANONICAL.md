# Contrato `extrato-itau-cc` v1

Gerado pelo celular a partir do PDF do extrato de conta corrente do Itaú. O consumidor (VM)
valida `schema.json`, **recusa** `schema`, `schema_version`, `layout_id` ou `norm_version`
desconhecidos, e recalcula `content_hash`, somas e ocorrências. Não confia no celular.

## Transporte no Google Drive

- Nome: `extrato-itau-cc-v1-AAAAMMDDHHMMSS-<hash12>.json` (hora do envio em UTC; `hash12` são os
  12 primeiros hex do `content_hash`).
- Conteúdo: envelope `canal-cifrado-v1` com `conteudoTipo = "extrato"`. **Sempre cifrado**: com a
  cifra desligada o celular não envia.
- `appProperties`: `tipo=extrato-itau-cc-v1`, `formato=json`, `contentHash=<64 hex>`,
  `sha256=<SHA-256 do JSON antes de cifrar>`. Não há `nomeOriginal`.
- O `tipo` é diferente de `extrato-v1`: o leitor de OFX/CSV não enxerga estes arquivos.

## Campos

- Dinheiro é inteiro em centavos, com sinal. Datas `AAAA-MM-DD`.
- `dias`: ordem cronológica crescente. Um dia existe se tem lançamento ou linha de saldo.
- `saldo_centavos`: `null` quando o PDF não traz saldo para o dia.
- `lancamentos`: na ordem em que aparecem no PDF.
- `parcial`: `data >= data de emitido_em`.
- `tipo`: um dos prefixos reconhecidos, já em forma normalizada, ou `OUTRO`. Com `OUTRO`,
  `descricao` traz o texto inteiro da linha.
- `descricao`: texto do PDF, continuações unidas por um espaço, com CPF, CNPJ, agência e conta
  substituídos por `***`. Pode ser vazia.
- `saldo_inicial_implicito_centavos`: derivado do saldo mais antigo menos os lançamentos até ele.
  **O dia mais antigo não é validado**: a VM precisa ancorar esse saldo em um checkpoint.

## Normalização (`norm_version` 1)

Aplicada a `tipo` e `descricao` só para calcular a chave, nesta ordem:

1. decomposição NFKD;
2. remove os caracteres da categoria Unicode `Mn`;
3. maiúsculas sem dependência de localidade;
4. NFKC;
5. cada sequência de espaços em branco Unicode vira um espaço; remove das pontas.

Dígitos e pontuação são mantidos.

## Codificação

`enc(campo)` = tamanho em bytes do campo em UTF-8, em decimal, seguido de `:` e dos bytes do
campo. Campos são concatenados sem outro separador. Inteiros em decimal (`-10000`), booleanos
`true`/`false`, `null` como campo vazio (`0:`).

## Chave de lançamento

```text
chave = hex(SHA-256( enc(norm_version) enc(conta_ref) enc(data) enc(valor_centavos)
                     enc(norm(tipo)) enc(norm(descricao)) enc(ocorrencia) ))
```

`ocorrencia` numera, a partir de 1 e na ordem do array, os lançamentos do mesmo dia com o mesmo
valor, `norm(tipo)` e `norm(descricao)`.

## `content_hash`

`"sha256:" + hex(SHA-256(...))` sobre `enc` de, em ordem:

```text
schema, schema_version, parser_version, layout_id, norm_version, conta_ref,
periodo.inicio, periodo.fim, saldo_inicial_implicito_centavos, saldo_final_centavos,
quantidade de dias,
  para cada dia: data, parcial, saldo_centavos, quantidade de lancamentos,
    para cada lancamento: tipo, descricao, valor_centavos, ocorrencia
```

`emitido_em` **não** entra. `tipo` e `descricao` entram como estão no JSON, sem normalizar.

## Vetores

`vectors/` traz documentos com as chaves esperadas e casos de normalização, gerados por
`gerar_vetores.py` (implementação de referência, só biblioteca padrão). Todos os dados são
fictícios. Celular e VM precisam reproduzir os mesmos valores.
