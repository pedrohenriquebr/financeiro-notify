package com.example.sync

import com.example.data.AppPreferencesStore
import com.example.data.ArmazemChaveCanal
import com.example.data.ConfigMobileV1
import com.example.domain.CifraCanal
import com.example.domain.CifraRecusadaException
import com.example.domain.ConteudoCifrado
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.put

/** Abre o que chegou: envelope é decifrado; texto em claro passa como está. */
fun interface AbridorCanal {
  /** Lança [CifraRecusadaException] se for um envelope que não se pode abrir por inteiro. */
  suspend fun abrir(texto: String, tipo: ConteudoCifrado): String

  companion object {
    /** Sem cifra: um envelope segue adiante e é recusado pelo contrato. */
    val EM_CLARO = AbridorCanal { texto, _ -> texto }
  }
}

/** Pareamento com o desktop e uso das chaves. Nada aqui registra chave ou conteúdo. */
class CifraDoCanal(
  private val prefs: AppPreferencesStore,
  private val armazem: ArmazemChaveCanal,
  private val tokenProvider: DriveTokenProvider,
  private val driveApi: DriveApiClient,
  private val garantirPasta: suspend (accessToken: String) -> DriveApiResult<DriveFolderInfo>,
  private val nowProvider: () -> Long = { System.currentTimeMillis() },
) : AbridorCanal {

  private val mutex = Mutex()

  private class FalhaPareamento(val mensagem: String) : Exception()

  /** Decifra sempre que houver chave, esteja a cifra dos envios ligada ou não. */
  override suspend fun abrir(texto: String, tipo: ConteudoCifrado): String =
    withContext(Dispatchers.Default) {
      if (!CifraCanal.pareceEnvelope(texto)) return@withContext texto
      val par = prefs.getCifra().par ?: throw CifraRecusadaException(
        "O arquivo está cifrado e este celular não tem chave. Gere o par em Ajustes."
      )
      val chave = try {
        armazem.abrir(par)
      } catch (e: Exception) {
        throw CifraRecusadaException("A chave deste celular não pôde ser usada. Troque o par.")
      }
      val bytes = CifraCanal.decifrar(texto, tipo, chave)
      try {
        bytes.decodeToString(throwOnInvalidSequence = true)
      } catch (e: CharacterCodingException) {
        throw CifraRecusadaException("O conteúdo decifrado não é um texto válido.")
      }
    }

  /**
   * null = cifra desligada, envie como está. Com ela ligada, devolve a função que cifra ou lança
   * [CifraRecusadaException]; nunca há volta para o envio em claro.
   */
  suspend fun cifrador(tipo: ConteudoCifrado): ((ByteArray) -> ByteArray)? {
    val atual = prefs.getCifra()
    if (!atual.ligada) return null
    val destino = atual.publicaDesktop
    if (!atual.pareamentoCompleto || destino == null) {
      throw CifraRecusadaException(
        "Cifra ligada com o pareamento incompleto. Nada foi enviado; veja Ajustes."
      )
    }
    return { conteudo ->
      CifraCanal.cifrar(conteudo, tipo, destino).toByteArray(Charsets.UTF_8)
    }
  }

  /** Guarda a pública do desktop como pendente; quem a adota é [confirmarDesktop]. */
  suspend fun registrarDesktop(config: ConfigMobileV1) {
    val recebida = config.canalCifra?.chavePublicaDesktop ?: return
    prefs.editarCifra {
      it.copy(publicaDesktopPendente = recebida.takeIf { chave -> chave != it.publicaDesktop })
    }
  }

  /** Só vale para a chave que o usuário viu na tela. */
  suspend fun confirmarDesktop(vista: String) {
    prefs.editarCifra {
      if (it.publicaDesktopPendente != vista) it
      else it.copy(publicaDesktop = vista, publicaDesktopPendente = null)
    }
  }

  /** A mesma chave volta a aparecer se a configuração que a traz for lida de novo. */
  suspend fun recusarDesktop(vista: String) {
    prefs.editarCifra {
      if (it.publicaDesktopPendente != vista) it else it.copy(publicaDesktopPendente = null)
    }
  }

  /** Ligar exige o pareamento completo; desligar sempre pode. */
  suspend fun setLigada(ligada: Boolean): Boolean =
    prefs.editarCifra {
      if (ligada && !it.pareamentoCompleto) it else it.copy(ligada = ligada)
    }.ligada == ligada

  /**
   * Gera o par (se não houver, ou se [trocar]) e publica a pública na pasta do app, sempre no
   * mesmo arquivo. Falha de envio fica em [com.example.data.CifraPrefs.erro].
   */
  suspend fun gerarEPublicar(trocar: Boolean = false): Boolean = mutex.withLock {
    try {
      withContext(Dispatchers.IO) { publicar(trocar) }
      true
    } catch (e: CancellationException) {
      throw e
    } catch (e: Exception) {
      val mensagem = (e as? FalhaPareamento)?.mensagem
        ?: "Falha ao preparar o pareamento. Tente de novo."
      prefs.editarCifra { it.copy(erro = mensagem) }
      false
    }
  }

  private suspend fun publicar(trocar: Boolean) {
    if (prefs.getDriveFolderId().isNullOrBlank()) {
      throw FalhaPareamento("Conecte o Google Drive antes de publicar a chave.")
    }
    val anterior = prefs.getCifra().par
    val par = if (anterior == null || trocar) {
      armazem.gerar().also { novo ->
        prefs.editarCifra { it.copy(par = novo, publicadoEmMs = null) }
        anterior?.let(armazem::apagar)
      }
    } else {
      anterior
    }

    val token = when (val t = tokenProvider.getAccessTokenSilently()) {
      is SilentTokenResult.Token -> t.accessToken
      is SilentTokenResult.NeedsReconnection -> throw falha(DriveApiResult.Unauthorized401)
      is SilentTokenResult.Error -> throw FalhaPareamento(t.userMessage)
    }
    val pasta = garantirPasta(token).valorOuFalha()
    val json = buildJsonObject {
      put("schemaVersion", 1)
      put("chavePublicaMobile", par.publicaSpki)
      put("geradoEm", par.geradoEm)
    }.toString()

    val ids = driveApi.findFilesByName(token, pasta.id, NOME_PAREAMENTO).valorOuFalha()
    val salvo = prefs.getCifra().arquivoPareamentoId
    val existente = ids.firstOrNull { it == salvo } ?: ids.firstOrNull()
    val id = if (existente != null) {
      driveApi.updateJsonContent(token, existente, json).valorOuFalha()
      existente
    } else {
      val novoId = driveApi.generateFileId(token).valorOuFalha()
      driveApi.uploadBatchMultipart(token, novoId, pasta.id, NOME_PAREAMENTO, json).valorOuFalha()
      novoId
    }
    prefs.editarCifra {
      it.copy(publicadoEmMs = nowProvider(), arquivoPareamentoId = id, erro = null)
    }
  }

  private suspend fun <T> DriveApiResult<T>.valorOuFalha(): T =
    if (this is DriveApiResult.Success) value else throw falha(this)

  private suspend fun falha(resposta: DriveApiResult<*>): FalhaPareamento = FalhaPareamento(
    when (resposta) {
      is DriveApiResult.Unauthorized401 -> {
        // O token pode só ter vencido: a próxima tentativa pede outro.
        tokenProvider.invalidateCachedToken()
        prefs.setDriveReconnectRequired(true)
        "Reconexão necessária com o Google Drive."
      }
      is DriveApiResult.RetryableError -> "Sem rede ou Drive indisponível. Tente de novo."
      is DriveApiResult.Conflict409 -> "Conflito no Google Drive. Tente de novo."
      is DriveApiResult.FolderMissingOrTrashed -> resposta.userMessage
      is DriveApiResult.PermanentError -> resposta.userMessage
      is DriveApiResult.Success<*> -> error("Sucesso não é falha.")
    }
  )

  companion object {
    const val NOME_PAREAMENTO = "pareamento-mobile-v1.json"
  }
}
