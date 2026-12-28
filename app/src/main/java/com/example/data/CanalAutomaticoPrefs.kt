package com.example.data

import kotlinx.serialization.Serializable

/**
 * Estado do canal automático neste aparelho. Só guarda IDs, versões, contagens e mensagens; nunca
 * o conteúdo das caixas. O valor padrão, usado também se o texto salvo não puder ser lido, é
 * desligado.
 */
@Serializable
data class CanalAutomaticoPrefs(
  /** Só o usuário liga, em Ajustes. */
  val ligado: Boolean = false,
  val caixaConfigId: String? = null,
  val caixaEstadoId: String? = null,
  val caixasVerificadasEmMs: Long? = null,
  val erroCaixas: String? = null,
  /** Última vez em que as duas caixas foram lidas sem erro, com ou sem novidade. */
  val ultimaVerificacaoMs: Long? = null,
  /** Última vez em que algo foi importado pelo canal. */
  val ultimaImportacaoMs: Long? = null,
  /** Ex.: "versão 13 importada". */
  val resultadoConfig: String? = null,
  val resultadoEstado: String? = null,
  val ultimoErro: String? = null,
  val quedaBrusca: QuedaBruscaPendente? = null,
) {
  val caixasCriadas: Boolean get() = caixaConfigId != null && caixaEstadoId != null

  /** Única condição em que o canal pode baixar algo. */
  val ativo: Boolean get() = ligado && caixasCriadas
}

/** Retrato que o canal não importou por ter bem menos transações; espera a confirmação na tela. */
@Serializable
data class QuedaBruscaPendente(
  val estadoVersao: Long,
  val transacoesAntes: Int,
  val transacoesDepois: Int,
)
