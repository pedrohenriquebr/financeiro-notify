package com.example.domain

import java.io.ByteArrayOutputStream
import java.io.InputStream
import java.security.MessageDigest
import java.time.Instant
import java.time.ZoneOffset
import java.time.format.DateTimeFormatter

/** Lógica pura do envio de extrato (contrato extrato-v1): sem Android, Drive ou disco. */
object Extrato {

  const val TIPO = "extrato-v1"
  const val LIMITE_BYTES = 3 * 1024 * 1024

  const val PROP_TIPO = "tipo"
  const val PROP_SHA256 = "sha256"
  const val PROP_FORMATO = "formato"
  const val PROP_NOME_ORIGINAL = "nomeOriginal"

  const val TIPO_ITAU_CC = "extrato-itau-cc-v1"
  const val PROP_CONTENT_HASH = "contentHash"

  enum class Formato(
    val extensao: String,
    val mimeType: String,
    /** Prefixo do nome no Drive e valor da propriedade "tipo". */
    val tipo: String = TIPO,
    /** Sem a cifra do canal ligada, o envio é recusado. */
    val exigeCifra: Boolean = false,
  ) {
    OFX("ofx", "application/x-ofx"),
    CSV("csv", "text/csv"),
    /** Gerado pelo importador de PDF; [validar] nunca o devolve. */
    ITAU_CC_JSON("json", "application/json", TIPO_ITAU_CC, exigeCifra = true),
  }

  sealed interface Validacao {
    data class Valido(val formato: Formato) : Validacao
    data class Invalido(val mensagem: String) : Validacao
  }

  private val dataNoNome = DateTimeFormatter.ofPattern("yyyyMMddHHmmss").withZone(ZoneOffset.UTC)
  private val nomePermitido = Regex("[A-Za-z0-9._ -]{1,80}")
  private val seisDigitos = Regex("[0-9]{6}")

  /** Lê até [limite] bytes; devolve null, sem terminar a leitura, se houver mais que isso. */
  fun lerComLimite(entrada: InputStream, limite: Int = LIMITE_BYTES): ByteArray? {
    val saida = ByteArrayOutputStream()
    val bloco = ByteArray(8 * 1024)
    while (true) {
      val lidos = entrada.read(bloco)
      if (lidos < 0) return saida.toByteArray()
      if (saida.size() + lidos > limite) return null
      saida.write(bloco, 0, lidos)
    }
  }

  /** Só confere o formato. Os bytes não são convertidos: OFX pode vir em cp1252. */
  fun validar(bytes: ByteArray, nomeArquivo: String?): Validacao {
    if (bytes.isEmpty()) return Validacao.Invalido("O arquivo está vazio.")
    if (bytes.size > LIMITE_BYTES) return Validacao.Invalido(MENSAGEM_GRANDE)
    if (bytes.any { it == 0.toByte() }) return Validacao.Invalido(MENSAGEM_FORMATO)

    // ISO-8859-1 aceita qualquer byte; serve apenas para procurar as marcas em ASCII.
    val texto = bytes.toString(Charsets.ISO_8859_1)
    if (texto.contains("OFXHEADER") || texto.contains("<OFX")) return Validacao.Valido(Formato.OFX)

    if (nomeArquivo?.endsWith(".csv", ignoreCase = true) != true) {
      return Validacao.Invalido(MENSAGEM_FORMATO)
    }
    val linhas = texto.lineSequence().filter { it.isNotBlank() }.take(2).toList()
    val temSeparador = linhas.firstOrNull()?.any { it == ';' || it == ',' || it == '\t' } == true
    return if (linhas.size >= 2 && temSeparador) {
      Validacao.Valido(Formato.CSV)
    } else {
      Validacao.Invalido("O CSV precisa de cabeçalho ou dados separados e ao menos 2 linhas.")
    }
  }

  fun sha256(bytes: ByteArray): String =
    MessageDigest.getInstance("SHA-256").digest(bytes).joinToString("") { "%02x".format(it) }

  /** extrato-v1-AAAAMMDDHHMMSS-<12 primeiros do sha256>.<ofx|csv>, com a hora em UTC. */
  fun nomeNoDrive(instanteMs: Long, sha256: String, formato: Formato): String =
    "${formato.tipo}-${dataNoNome.format(Instant.ofEpochMilli(instanteMs))}-${sha256.take(12)}.${formato.extensao}"

  /** null se o nome puder expor caminho, conta ou outro número longo. */
  fun nomeOriginalSeguro(nome: String?): String? =
    nome?.takeIf { nomePermitido.matches(it) && !seisDigitos.containsMatchIn(it) }

  fun appProperties(sha256: String, formato: Formato, nomeOriginal: String?): Map<String, String> =
    buildMap {
      put(PROP_TIPO, formato.tipo)
      put(PROP_SHA256, sha256)
      put(PROP_FORMATO, formato.extensao)
      nomeOriginalSeguro(nomeOriginal)?.let { put(PROP_NOME_ORIGINAL, it) }
    }

  /** O mesmo conteúdo não é reenviado, conste ele neste aparelho ou no Drive. */
  fun jaEnviado(sha256: String, ultimoSha256: String?, idsNoDrive: List<String> = emptyList()): Boolean =
    sha256 == ultimoSha256 || idsNoDrive.isNotEmpty()

  /**
   * Transforma o conteúdo logo antes do envio: com [cifrar], sai o envelope; sem, o arquivo sobe
   * como está. O sha256 do contrato é sempre o do conteúdo original.
   */
  fun proteger(bytes: ByteArray, cifrar: ((ByteArray) -> ByteArray)? = null): ByteArray =
    cifrar?.invoke(bytes) ?: bytes

  const val MENSAGEM_GRANDE = "O arquivo passa do limite de 3 MB."
  const val MENSAGEM_FORMATO = "Escolha um extrato OFX ou um CSV de texto."
}
