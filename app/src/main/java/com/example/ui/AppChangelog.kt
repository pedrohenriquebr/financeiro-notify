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
