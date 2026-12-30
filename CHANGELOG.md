# Changelog

Todas as mudanças notáveis deste projeto são documentadas neste arquivo.
O formato segue [Keep a Changelog](https://keepachangelog.com/pt-BR/1.1.0/)
e o versionamento é semântico (major.minor.patch).

Ao lançar uma versão: atualize `versionName`/`versionCode` em
`app/build.gradle.kts`, adicione a seção aqui e a entrada correspondente em
`app/src/main/java/com/example/ui/AppChangelog.kt` (changelog exibido no app).

## [1.12.0] - 2026-12-30

### Adicionado

- Dívida de períodos anteriores nos limites: quando um período (dia, semana ou mês) fecha acima do limite, o excesso fica registrado e aparece no card do limite, em Plano, e no card de limites da Principal. O período novo começa zerado, sem desconto. Em Plano dá para abater parte ou zerar a dívida; é só um registro e não movimenta dinheiro. O acompanhamento começa no período em curso na atualização

### Alterado

- Preparação interna para próximas versões, sem efeito nas telas. Os lotes enviados ao Drive passam a informar ao desktop o formato de dados que o app sabe ler (`capacidades`)

## [1.11.2] - 2026-12-30

### Corrigido

- Alertas de limite agora também disparam ao importar dados e ao abrir o app, sem repetir avisos já dados no período. Antes, só a classificação avisava, e um estouro que chegava pelo extrato ou pela configuração passava sem aviso
- Na primeira avaliação após a atualização, os limites já estourados aparecem em um único aviso; os que só passaram de um limiar menor são registrados sem aviso

## [1.11.1] - 2026-12-30

### Corrigido

- Transação do retrato com `origem` 4 (prévia legada em quarentena) passa a ser rotulada "Prévia em quarentena" em Movimentos, em vez de "Oficial"; retrato antigo sem o campo `origem` continua válido e rotulado como antes
- Limites, card do Início, orçamento do desktop, alertas de limite e lembrete de almoço passam a somar as transações oficiais do retrato importado na janela do limite (categoria/grupo, diário/semanal/mensal). Antes, só a prévia confirmada no celular contava e gasto que só existia no extrato não movia a barra. Prévia já vinculada ao extrato não conta de novo: quem conta é a transação oficial, na data e na categoria dela. Prévia sem vínculo continua contando, então uma compra que o app não consegue vincular (ex.: valores iguais em dias próximos) pode contar duas vezes. Transferência e receita oficiais continuam fora; estorno em categoria de despesa abate

## [1.11.0] - 2026-12-30

### Adicionado

- Telas Contas, Análise (categorias e meses), Decisões no desktop e Plano (Mês, Limites, Metas), somente leitura sobre o retrato
- Busca, filtros e subtotais em Movimentos
- Atalhos, "Saúde" e "Precisa de atenção" em Ajustes
- Botão para abrir a importação nos estados vazios

### Alterado

- Paleta clara e escura, tipografia e ícone do app
- Principal reorganizada como painel financeiro; prévia nunca é somada ao oficial
- Ajustes dividido em seções; a aba Limites passa a se chamar Plano
- Um só botão de mostrar e ocultar valores, na barra superior
- Revisar e Detalhe com ações fixas; formulário de limite com Salvar fixo, "Avançado" e confirmação de descarte
- Regras mostram sinal, faixa e conta; tela do PIN centralizada, com avisos anunciados
- "Conciliado até" passa a ser "Último saldo informado em"
- Importador do extrato PDF de conta corrente do Itaú em Ajustes: lê o PDF no celular, confere os saldos, mostra uma prévia e, após a confirmação, envia os lançamentos cifrados para a pasta do app no Drive. Exige a cifra do canal ligada

Ainda **não validado com um PDF real** no aparelho: um formato diferente do esperado é recusado. A importação em si depende de um desktop compatível; "enviado" não significa "importado".

## [1.10.1] - 2026-12-30

### Removido

- Bloqueio de captura de tela (`FLAG_SECURE`) removido a pedido; prints e gravação de tela voltam a funcionar

## [1.10.0] - 2026-12-28

### Adicionado

- Envio de extrato OFX/CSV (até 3 MB) do celular para a pasta do app no Drive, sem reenviar o mesmo conteúdo
- Tela de regras de categorização em Ajustes, somente para consulta, com busca e contagem de capturas recentes que casam com cada regra
- Trava por PIN, **desligada por padrão**: bloqueia ao sair do app e não tem recuperação
- Cifra do canal, **desligada por padrão**: pareamento com o desktop e, se ligada, decisões e extratos enviados cifrados. Os lotes de notificações continuam em claro
- Importação de configuração e retrato cifrados pelo desktop; os em claro continuam aceitos
- Script `scripts/check-sensitive-files.sh`, que aponta arquivos de chave e certificado no repositório (ainda não roda no CI)

O canal automático continua **desligado por padrão**.

## [1.9.0] - 2026-12-28

### Adicionado

- Situação das decisões enviadas ao desktop (aplicadas, pendentes e rejeitadas, com os motivos) no cartão do retrato em Ajustes, quando o arquivo as traz
- Aviso antes de confirmar um retrato com menos da metade das transações do atual (a partir de 20 transações)
- Canal automático em Ajustes, desligado por padrão: o app cria duas caixas na sua pasta do Google Drive e, com a chave ligada, importa a configuração e o retrato publicados nelas ao abrir e a cada 6 horas. Versão igual ou antiga é ignorada e queda brusca de transações pede confirmação. A importação manual continua disponível

### Alterado

- Limites editados no celular, e limites criados nele, não são mais sobrescritos ao importar a configuração

## [1.8.0] - 2026-12-28

### Adicionado

- Lembrete de almoço no app: aviso local às 12:00 em seg/ter/qua/sex (configurável em Ajustes), mostrando o gasto confirmado do dia em Alimentação e o progresso do limite semanal "Comida fora", ou perguntando se já almoçou
- Lembrete de almoço configurável pelo arquivo de configuração do desktop, com proteção da edição feita no celular

## [1.7.0] - 2026-12-28

### Adicionado

- Regras de categorização automática do desktop importadas no arquivo de configuração: captura de Uber já sugere Transporte, Shark/Tubarão e 99 Food sugerem Alimentação, para confirmar em um toque no aviso ou no Revisar

## [1.6.0] - 2026-12-28

### Adicionado

- Importação de limites já configurados no arquivo de configuração do desktop, com alertas prontos e sem apagar limites criados no celular

## [1.5.0] - 2026-12-28

### Adicionado

- Limites e metas configuráveis por período (diário, semanal e mensal), editáveis no celular
- Meta do dia recalculada a partir do envelope mensal, mostrada no Início com os limites mais apertados
- Alertas de limite e meta do dia ao atingir os limiares configurados (padrão 80% e 100%), uma vez por período

## [1.4.0] - 2026-12-28

### Adicionado

- Importação do estado do desktop: todas as transações oficiais e saldos por conta, com "conciliado até"
- Movimentos com seletor Prévias | Oficiais, sem somar os dois
- Vínculo "Já no extrato": captura já presente nas transações oficiais sai do Revisar e dos totais de prévia

## [1.3.0] - 2026-12-28

### Adicionado

- Quatro abas: Início, Movimentos, Revisar e Limites (Ajustes na engrenagem)
- Telas Revisar e Detalhe: categorizar capturas com natureza do movimento, sem dupla contagem nos totais
- Espelho manual do desktop: importar categorias, orçamento e metas planejados pelo seletor de arquivos
- Aviso acionável para categorizar a cada saída, um ativo por vez, com valores só com o celular desbloqueado
- Envio das decisões de categorização ao Google Drive como eventos

## [1.2.0] - 2026-12-28

### Adicionado

- Aba Movimentos: capturas do mês, com navegação entre meses
- Totais do mês com o rótulo "Prévia, não conciliado"
- Motivo visível nos itens que ficam fora da soma

### Segurança

- APK publicado não é mais depurável

## [1.1.0] - 2026-12-27

### Adicionado

- Tela de versão em Ajustes (versão, código e data do build)
- Changelog embutido na tela de versão
- Versionamento semântico major.minor.patch

## [1.0.0] - 2026-12-25

### Adicionado

- Filtro de notificações promocionais do Inter na captura
- Captura de compras do Itaú e Pix da Contabilizei
- Sincronização com o Google Drive
