package com.example.data

import android.content.ContentResolver
import android.net.Uri
import com.example.domain.CifraCanal
import com.example.domain.CifraRecusadaException
import com.example.domain.ConteudoCifrado
import com.example.domain.ResumoImportacao
import com.example.sync.AbridorCanal
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.ByteArrayOutputStream
import java.io.InputStream

/** Configuração validada, à espera da confirmação do usuário. Nada foi gravado ainda. */
data class PreviaImportacao(
  val config: ConfigMobileV1,
  val resumo: ResumoImportacao,
)

/**
 * Lê o arquivo escolhido no seletor do Android e prepara a prévia.
 * O tipo informado pelo provedor é ignorado (o Drive pode entregar octet-stream): vale o conteúdo.
 */
class ConfigImportador(
  private val contentResolver: ContentResolver,
  private val repository: ConfigRepository,
  private val abridor: AbridorCanal = AbridorCanal.EM_CLARO,
  /** Chamado com a configuração válida e não antiga, ainda que já esteja importada. */
  private val aoLerConfig: suspend (ConfigMobileV1) -> Unit = {},
) {

  /** Lança [ConfigRecusadaException] se o arquivo não puder ser lido ou importado. */
  suspend fun preparar(uri: Uri): PreviaImportacao {
    val recebido = withContext(Dispatchers.IO) { lerTexto(uri) }
    val texto = try {
      abridor.abrir(recebido, ConteudoCifrado.CONFIG)
    } catch (e: CifraRecusadaException) {
      throw ConfigRecusadaException(e.message.orEmpty())
    }
    val config = withContext(Dispatchers.Default) {
      if (texto.toByteArray().size > LIMITE_BYTES) {
        throw ConfigRecusadaException("O arquivo é grande demais para uma configuração.")
      }
      ConfigContract.interpretar(texto)
    }
    if (config.configVersao >= (repository.versaoAtual() ?: 0)) aoLerConfig(config)
    return PreviaImportacao(config = config, resumo = repository.resumir(config))
  }

  private fun lerTexto(uri: Uri): String {
    val bytes = try {
      contentResolver.openInputStream(uri)?.use {
        lerLimitado(it, CifraCanal.limiteCifrado(LIMITE_BYTES))
      }
    } catch (e: ConfigRecusadaException) {
      throw e
    } catch (e: Exception) {
      // Provedores de documentos podem lançar de IOException a SecurityException.
      null
    } ?: throw ConfigRecusadaException("Não foi possível ler o arquivo. Tente escolhê-lo de novo.")

    return try {
      bytes.decodeToString(throwOnInvalidSequence = true)
    } catch (e: CharacterCodingException) {
      throw ConfigRecusadaException("O arquivo não é uma configuração do desktop.")
    }
  }

  companion object {
    const val LIMITE_BYTES = 2 * 1024 * 1024

    /** Não confia no tamanho informado pelo provedor: para assim que o limite é ultrapassado. */
    internal fun lerLimitado(entrada: InputStream, limite: Int = LIMITE_BYTES): ByteArray {
      val saida = ByteArrayOutputStream()
      val buffer = ByteArray(8 * 1024)
      while (true) {
        val lidos = entrada.read(buffer)
        if (lidos < 0) return saida.toByteArray()
        if (saida.size() + lidos > limite) {
          throw ConfigRecusadaException("O arquivo é grande demais para uma configuração.")
        }
        saida.write(buffer, 0, lidos)
      }
    }
  }
}
