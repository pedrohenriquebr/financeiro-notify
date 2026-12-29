package com.example.data

import kotlinx.serialization.Serializable
import kotlinx.serialization.Transient

/**
 * Par deste aparelho. A privada ou está no AndroidKeyStore ([alias]), ou está aqui em PKCS#8
 * cifrado por uma chave não exportável de lá. Nunca em claro.
 */
@Serializable
data class ParCanal(
  val publicaSpki: String,
  val alias: String,
  val protegidaPeloAndroid: Boolean,
  val geradoEm: String,
  val iv: String? = null,
  val privadaCifrada: String? = null,
)

@Serializable
data class CifraPrefs(
  val par: ParCanal? = null,
  /** null enquanto a pública de [par] não chegou ao Drive. */
  val publicadoEmMs: Long? = null,
  val arquivoPareamentoId: String? = null,
  /** Só muda quando o usuário confirma. */
  val publicaDesktop: String? = null,
  val publicaDesktopPendente: String? = null,
  val erro: String? = null,
  /**
   * Cifrar os envios. Gravada em chave própria: se o resto ficar ilegível, continua ligada e os
   * envios param, em vez de saírem em claro.
   */
  @Transient val ligada: Boolean = false,
) {
  val pareamentoCompleto: Boolean
    get() = par != null && publicadoEmMs != null && publicaDesktop != null
}
