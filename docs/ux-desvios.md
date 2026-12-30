# Desvios e pendências do plano de UX (1.11.0)

## Desvios

- **Custos PJ:** o contrato não marca PJ. Um item é tratado como PJ quando o `tipo` ou a `natureza` da categoria contém "pj". Conferir com a configuração real.
- **Olho único:** os botões de olho dentro das telas continuam no código e somem quando o da barra superior está presente, para manter `testTag` e testes.
- **Motivo de rejeição:** não há tabela de códigos no contrato; todo motivo aparece como veio.
- **Importação nos estados vazios:** o botão abre Ajustes → Dados, onde estão as importações, em vez de abrir o seletor de arquivo direto.
- **Conciliação:** "Conciliado até" passou a "Último saldo informado em", porque a data não prova que a conta fechou.

## Não verificado

- Nenhum build ou teste foi rodado localmente; a prova é o CI do PR.
- As imagens em `docs/screenshots/` são regeneradas pelo CI e ainda não foram revisadas, em claro e escuro.
- Ícone: recorte das máscaras e ícone temático em aparelho.
- Roteiro no aparelho: conectar, importar, enviar extrato, revisar, desfazer, bloquear, abrir notificações, TalkBack e fonte em 130%.
- Teclado: Salvar do formulário de limite acima do teclado, também em Android anterior ao 11.
