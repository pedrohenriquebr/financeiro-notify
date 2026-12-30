package com.example.ui

import com.example.data.CanalAutomaticoPrefs
import com.example.data.CifraPrefs
import com.example.data.QuedaBruscaPendente

/** Na ordem em que aparecem em "Precisa de atenção". */
enum class TipoPendenciaAjuste {
  DRIVE,
  CIFRA_INCOMPLETA,
  CHAVE_DESKTOP,
  QUEDA_BRUSCA,
  ERRO_ENVIO,
  PERMISSAO,
}

/** Uma linha de "Precisa de atenção"; tocar abre [secao], onde está o cartão completo. */
data class PendenciaAjuste(
  val tipo: TipoPendenciaAjuste,
  val titulo: String,
  val texto: String,
  val secao: SecaoAjustes,
)

object PendenciasAjustes {

  /** A queda brusca que ainda espera confirmação; uma importação manual pode já tê-la resolvido. */
  fun quedaBrusca(canal: CanalAutomaticoPrefs, estadoVersaoAtual: Long?): QuedaBruscaPendente? =
    canal.quedaBrusca?.takeIf { estadoVersaoAtual == null || it.estadoVersao > estadoVersaoAtual }

  fun calcular(
    state: AppUiState,
    estadoVersaoAtual: Long?,
    cifra: CifraPrefs,
    erroExtrato: String?,
  ): List<PendenciaAjuste> = buildList {
    fun incluir(tipo: TipoPendenciaAjuste, titulo: String, texto: String, secao: SecaoAjustes) {
      add(PendenciaAjuste(tipo, titulo, texto, secao))
    }

    val drive = when {
      state.driveReconnectRequired -> "Reconecte o Google Drive para retomar o envio."
      !state.driveFolderError.isNullOrBlank() -> state.driveFolderError
      state.driveFolderId.isNullOrBlank() -> "Google Drive não conectado."
      else -> null
    }
    if (drive != null) {
      incluir(TipoPendenciaAjuste.DRIVE, "Google Drive", drive, SecaoAjustes.CONTAS)
    }
    if (cifra.ligada && !cifra.pareamentoCompleto) {
      incluir(
        TipoPendenciaAjuste.CIFRA_INCOMPLETA,
        "Cifra incompleta",
        "Pareamento incompleto: decisões e extratos não estão sendo enviados.",
        SecaoAjustes.SEGURANCA,
      )
    }
    if (cifra.publicaDesktopPendente != null) {
      incluir(
        TipoPendenciaAjuste.CHAVE_DESKTOP,
        "Chave do desktop",
        "Chegou uma chave do desktop. Confira o código antes de confirmar.",
        SecaoAjustes.SEGURANCA,
      )
    }
    quedaBrusca(state.canal, estadoVersaoAtual)?.let {
      incluir(
        TipoPendenciaAjuste.QUEDA_BRUSCA,
        "Retrato não importado",
        "O retrato versão ${it.estadoVersao} tem bem menos transações.",
        SecaoAjustes.CONTAS,
      )
    }
    val erro = listOfNotNull(
      state.lastSyncError,
      state.decisoesEnvio.ultimoErro,
      erroExtrato,
    ).firstOrNull { it.isNotBlank() }
      ?: "${state.errorCount} registro(s) com erro de envio.".takeIf { state.errorCount > 0 }
    if (erro != null) {
      incluir(TipoPendenciaAjuste.ERRO_ENVIO, "Erro de envio", erro, SecaoAjustes.CONTAS)
    }
    if (!state.permissionGranted) {
      incluir(
        TipoPendenciaAjuste.PERMISSAO,
        "Permissão ausente",
        "Sem acesso às notificações, nada é capturado.",
        SecaoAjustes.CAPTURA,
      )
    } else if (state.avisos.ligado && !state.avisosPermitidos) {
      incluir(
        TipoPendenciaAjuste.PERMISSAO,
        "Avisos bloqueados",
        "O Android está bloqueando os avisos do app.",
        SecaoAjustes.AVISOS,
      )
    }
  }
}
