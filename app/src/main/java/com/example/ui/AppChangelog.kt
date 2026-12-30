package com.example.ui

/**
 * Changelog embutido exibido em Ajustes > Versão do app.
 * Espelha o CHANGELOG.md da raiz do repo (que alimenta as notas da
 * GitHub Release); ao lançar uma versão, atualize os dois.
 */
object AppChangelog {

  data class Release(
    val versao: String,
    val data: String,
    val itens: List<String>,
  )

  val releases: List<Release> = listOf(
    Release(
      versao = "1.12.0",
      data = "2026-12-30",
      itens = listOf(
        "O que passar do limite em um período fica registrado como dívida, sem descontar do " +
          "período novo; dá para abater ou zerar em Plano",
      ),
    ),
    Release(
      versao = "1.11.2",
      data = "2026-12-30",
      itens = listOf(
        "Alertas de limite agora também disparam ao importar dados e ao abrir o app, sem repetir avisos já dados no período",
        "Logo após atualizar, os limites já estourados aparecem em um único aviso",
      ),
    ),
    Release(
      versao = "1.11.1",
      data = "2026-12-30",
      itens = listOf(
        "Prévia legada em quarentena deixa de aparecer como \"Oficial\" em Movimentos e ganha o rótulo próprio",
        "Limites agora somam as transações oficiais do extrato importado, trocando a compra confirmada no celular pela oficial quando há vínculo entre elas",
      ),
    ),
    Release(
      versao = "1.11.0",
      data = "2026-12-30",
      itens = listOf(
        "Novo visual em claro e escuro e novo ícone",
        "Principal vira painel financeiro: saldo, mês oficial, prévia, pendências e limites",
        "Novas telas: Contas, Análise, Decisões no desktop e Plano (Mês, Limites, Metas)",
        "Ajustes organizado em seções, com atalhos e avisos do que precisa de atenção",
        "Busca e filtros em Movimentos; Revisar e Detalhe com as ações sempre à mão",
        "Um só botão para mostrar ou ocultar valores, na barra superior",
        "Extrato PDF do Itaú (conta corrente) em Ajustes: confere os saldos no celular, mostra uma prévia e envia os lançamentos cifrados; exige a cifra do canal",
        "Ainda não validado com um PDF real; \"enviado\" não significa importado, o que depende de um desktop compatível",
      ),
    ),
    Release(
      versao = "1.10.1",
      data = "2026-12-30",
      itens = listOf(
        "Bloqueio de captura de tela removido a pedido; prints e gravação de tela voltam a funcionar",
      ),
    ),
    Release(
      versao = "1.10.0",
      data = "2026-12-28",
      itens = listOf(
        "Envio de extrato OFX/CSV do celular para a pasta do app no Drive, sem reenviar o mesmo conteúdo",
        "Tela de regras de categorização em Ajustes, somente para consulta, com busca e acertos recentes",
        "Trava por PIN opcional, desligada por padrão, sem recuperação",
        "Cifra do canal opcional, desligada por padrão: pareamento com o desktop e importação de configuração/retrato cifrados; lotes de notificações continuam em claro",
      ),
    ),
    Release(
      versao = "1.9.0",
      data = "2026-12-28",
      itens = listOf(
        "Canal automático em Ajustes, desligado por padrão: o app cria as caixas config-mobile-atual.json e estado-mobile-atual.json na pasta do Drive e, com a chave ligada, importa o que o desktop publicar nelas",
        "Situação das decisões no cartão do retrato (aplicadas, pendentes e rejeitadas, com motivos) e aviso de queda brusca de transações antes de importar",
        "Limite editado ou criado no celular não é mais sobrescrito ao importar a configuração",
      ),
    ),
    Release(
      versao = "1.8.0",
      data = "2026-12-28",
      itens = listOf(
        "Lembrete de almoço no app às 12:00 em seg/ter/qua/sex, configurável em Ajustes e pelo arquivo de configuração",
      ),
    ),
    Release(
      versao = "1.7.0",
      data = "2026-12-28",
      itens = listOf(
        "Regras de categorização automática do desktop importadas no arquivo de configuração: captura de Uber já sugere Transporte, Shark/Tubarão e 99 Food sugerem Alimentação, para confirmar em um toque no aviso ou no Revisar",
      ),
    ),
    Release(
      versao = "1.6.0",
      data = "2026-12-28",
      itens = listOf(
        "Importação de limites já configurados no arquivo de configuração do desktop, com alertas prontos e sem apagar limites criados no celular",
      ),
    ),
    Release(
      versao = "1.5.0",
      data = "2026-12-28",
      itens = listOf(
        "Limites e metas configuráveis por período (diário, semanal e mensal), editáveis no celular",
        "Meta do dia recalculada a partir do envelope mensal, mostrada no Início com os limites mais apertados",
        "Alertas de limite e meta do dia ao atingir os limiares configurados (padrão 80% e 100%), uma vez por período",
      ),
    ),
    Release(
      versao = "1.4.0",
      data = "2026-12-28",
      itens = listOf(
        "Importação do estado do desktop: todas as transações oficiais e saldos por conta, com \"conciliado até\"",
        "Movimentos com seletor Prévias | Oficiais, sem somar os dois",
        "Vínculo \"Já no extrato\": captura já presente nas transações oficiais sai do Revisar e dos totais de prévia",
      ),
    ),
    Release(
      versao = "1.3.0",
      data = "2026-12-28",
      itens = listOf(
        "Quatro abas: Início, Movimentos, Revisar e Limites (Ajustes na engrenagem)",
        "Telas Revisar e Detalhe: categorizar capturas com natureza do movimento, sem dupla contagem nos totais",
        "Espelho manual do desktop: importar categorias, orçamento e metas planejados pelo seletor de arquivos",
        "Aviso acionável para categorizar a cada saída, um ativo por vez, com valores só com o celular desbloqueado",
        "Envio das decisões de categorização ao Google Drive como eventos",
      ),
    ),
    Release(
      versao = "1.2.0",
      data = "2026-12-28",
      itens = listOf(
        "Aba Movimentos: capturas do mês, com navegação entre meses",
        "Totais do mês com o rótulo \"Prévia, não conciliado\"",
        "Motivo visível nos itens que ficam fora da soma",
        "APK publicado não é mais depurável",
      ),
    ),
    Release(
      versao = "1.1.0",
      data = "2026-12-27",
      itens = listOf(
        "Tela de versão em Ajustes (versão, código e data do build)",
        "Changelog embutido na tela de versão",
        "Versionamento semântico major.minor.patch",
      ),
    ),
    Release(
      versao = "1.0.0",
      data = "2026-12-25",
      itens = listOf(
        "Filtro de notificações promocionais do Inter na captura",
        "Captura de compras do Itaú e Pix da Contabilizei",
        "Sincronização com o Google Drive",
      ),
    ),
  )
}
