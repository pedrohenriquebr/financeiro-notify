package com.example.data

import android.content.ContentResolver
import android.net.Uri
import com.example.domain.ResumoImportacaoEstado
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

/** Retrato validado, à espera da confirmação do usuário. Nada foi gravado ainda. */
data class PreviaImportacaoEstado(
  val estado: EstadoMobileV1,
  val resumo: ResumoImportacaoEstado,
)

/** Mesmo caminho de [ConfigImportador]: o tipo informado é ignorado e vale o conteúdo. */
class EstadoImportador(
  private val contentResolver: ContentResolver,
  private val repository: EstadoRepository,
) {

  /** Lança [EstadoRecusadoException] se o arquivo não puder ser lido ou importado. */
  suspend fun preparar(uri: Uri): PreviaImportacaoEstado {
    val estado = withContext(Dispatchers.IO) { EstadoContract.interpretar(lerTexto(uri)) }
    return PreviaImportacaoEstado(estado = estado, resumo = repository.resumir(estado))
  }

  private fun lerTexto(uri: Uri): String {
    val bytes = try {
      contentResolver.openInputStream(uri)?.use { ConfigImportador.lerLimitado(it, LIMITE_BYTES) }
    } catch (e: ConfigRecusadaException) {
      // lerLimitado só recusa por tamanho, mas a mensagem de lá fala em configuração.
      throw EstadoRecusadoException("O arquivo é grande demais para um retrato.")
    } catch (e: Exception) {
      // Provedores de documentos podem lançar de IOException a SecurityException.
      null
    } ?: throw EstadoRecusadoException("Não foi possível ler o arquivo. Tente escolhê-lo de novo.")

    return try {
      bytes.decodeToString(throwOnInvalidSequence = true)
    } catch (e: CharacterCodingException) {
      throw EstadoRecusadoException("O arquivo não é um retrato do desktop.")
    }
  }

  companion object {
    /** Maior que o da configuração: o retrato traz todas as transações. */
    const val LIMITE_BYTES = 10 * 1024 * 1024
  }
}
