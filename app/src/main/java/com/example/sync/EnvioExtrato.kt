package com.example.sync

import com.example.data.AppPreferencesStore
import com.example.data.ReservaExtrato
import com.example.domain.CifraRecusadaException
import com.example.domain.Extrato
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock

/** Extrato já lido e validado, ainda só na memória. */
class ExtratoLido(
  val bytes: ByteArray,
  val formato: Extrato.Formato,
  val nomeOriginal: String?,
  /** Hash do conteúdo sem os campos que mudam a cada emissão; só o JSON do Itaú tem. */
  val contentHash: String? = null,
) {
  val sha256: String = Extrato.sha256(bytes)

  /** O que decide se este conteúdo já foi enviado. */
  val identidade: String = contentHash ?: sha256
}

sealed interface ResultadoEnvioExtrato {
  data object Enviado : ResultadoEnvioExtrato
  data object JaEnviado : ResultadoEnvioExtrato
  data class Falha(val mensagem: String) : ResultadoEnvioExtrato
}

/**
 * Envia um extrato para a pasta do app no Drive. Como o canal automático, exige a pasta já
 * conectada: [garantirPasta] só a confere, e uma pasta excluída não é recriada aqui.
 */
class EnvioExtrato(
  private val prefs: AppPreferencesStore,
  private val tokenProvider: DriveTokenProvider,
  private val driveApi: DriveApiClient,
  private val garantirPasta: suspend (accessToken: String) -> DriveApiResult<DriveFolderInfo>,
  private val nowProvider: () -> Long = { System.currentTimeMillis() },
  /** null = cifra desligada. Lança [CifraRecusadaException] se ligada e sem poder cifrar. */
  private val cifrador: suspend () -> ((ByteArray) -> ByteArray)? = { null },
) {

  private val mutex = Mutex()

  private class FalhaEnvio(val mensagem: String) : Exception()

  private class Sessao(var token: String, var renovada: Boolean = false)

  suspend fun enviar(extrato: ExtratoLido): ResultadoEnvioExtrato = mutex.withLock {
    try {
      executar(extrato)
    } catch (e: CancellationException) {
      throw e
    } catch (e: FalhaEnvio) {
      falhar(extrato.formato, e.mensagem)
    } catch (e: CifraRecusadaException) {
      falhar(extrato.formato, e.message.orEmpty())
    } catch (e: Exception) {
      // A mensagem original pode trazer dados do arquivo; não repassar.
      falhar(extrato.formato, "Falha inesperada ao enviar. Tente de novo.")
    }
  }

  private suspend fun falhar(
    formato: Extrato.Formato,
    mensagem: String,
  ): ResultadoEnvioExtrato {
    prefs.editarExtrato(formato.tipo) { it.copy(erro = mensagem) }
    return ResultadoEnvioExtrato.Falha(mensagem)
  }

  private suspend fun executar(extrato: ExtratoLido): ResultadoEnvioExtrato {
    val tipo = extrato.formato.tipo
    val salvo = prefs.getExtrato(tipo)
    if (Extrato.jaEnviado(extrato.identidade, salvo.ultimoSha256)) {
      prefs.editarExtrato(tipo) { it.copy(erro = null) }
      return ResultadoEnvioExtrato.JaEnviado
    }
    if (prefs.getDriveFolderId().isNullOrBlank()) {
      throw FalhaEnvio("Conecte o Google Drive antes de enviar.")
    }
    if (extrato.formato.exigeCifra && cifrador() == null) {
      throw FalhaEnvio("Ligue a cifra do canal em Ajustes. Este extrato só é enviado cifrado.")
    }

    val sessao = when (val token = tokenProvider.getAccessTokenSilently()) {
      is SilentTokenResult.Token -> Sessao(token.accessToken)
      is SilentTokenResult.NeedsReconnection -> throw falhaDe(DriveApiResult.Unauthorized401)
      is SilentTokenResult.Error -> throw FalhaEnvio(token.userMessage)
    }
    val pasta = comRenovacao(sessao) { garantirPasta(it) }.valorOuFalha()

    val noDrive = comRenovacao(sessao) {
      driveApi.findFilesByAppProperties(
        accessToken = it,
        folderId = pasta.id,
        appProperties = mapOf(
          Extrato.PROP_TIPO to tipo,
          if (extrato.contentHash != null) {
            Extrato.PROP_CONTENT_HASH to extrato.contentHash
          } else {
            Extrato.PROP_SHA256 to extrato.sha256
          },
        ),
      )
    }.valorOuFalha()

    val anterior = salvo.reserva?.takeIf { it.sha256 == extrato.identidade }
    if (Extrato.jaEnviado(extrato.identidade, salvo.ultimoSha256, noDrive)) {
      // O envio anterior chegou, mas a resposta se perdeu.
      if (anterior != null && anterior.driveFileId in noDrive) return concluir(tipo, anterior)
      prefs.editarExtrato(tipo) { it.copy(erro = null, reserva = null) }
      return ResultadoEnvioExtrato.JaEnviado
    }

    val reserva = anterior ?: ReservaExtrato(
      sha256 = extrato.identidade,
      driveFileId = comRenovacao(sessao) { driveApi.generateFileId(it) }.valorOuFalha(),
      nome = Extrato.nomeNoDrive(nowProvider(), extrato.identidade, extrato.formato),
    ).also { nova -> prefs.editarExtrato(tipo) { it.copy(reserva = nova) } }

    val cifrar = cifrador()
    // A cifra pode ter sido desligada desde a conferência acima.
    if (extrato.formato.exigeCifra && cifrar == null) {
      throw FalhaEnvio("Ligue a cifra do canal em Ajustes. Este extrato só é enviado cifrado.")
    }
    val conteudo = Extrato.proteger(extrato.bytes, cifrar)
    val envio = comRenovacao(sessao) {
      driveApi.uploadMultipart(
        accessToken = it,
        folderId = pasta.id,
        fileName = reserva.nome,
        content = conteudo,
        mimeType = if (cifrar == null) extrato.formato.mimeType else "application/json",
        appProperties = Extrato.appProperties(
          extrato.sha256,
          extrato.formato,
          // Cifrado, o nome original também não sai do aparelho.
          extrato.nomeOriginal.takeIf { cifrar == null },
        ) + listOfNotNull(extrato.contentHash?.let { Extrato.PROP_CONTENT_HASH to it }),
        fileId = reserva.driveFileId,
      )
    }
    if (envio is DriveApiResult.Conflict409) {
      // ID já usado e a busca não achou o arquivo: está na lixeira ou fora da pasta.
      prefs.editarExtrato(tipo) { it.copy(reserva = null) }
      throw FalhaEnvio("Conflito no Google Drive. Toque em enviar de novo.")
    }
    envio.valorOuFalha()
    return concluir(tipo, reserva)
  }

  private suspend fun concluir(tipo: String, reserva: ReservaExtrato): ResultadoEnvioExtrato {
    prefs.editarExtrato(tipo) {
      it.copy(
        ultimoSha256 = reserva.sha256,
        ultimoNome = reserva.nome,
        ultimoEnvioMs = nowProvider(),
        erro = null,
        reserva = null,
      )
    }
    return ResultadoEnvioExtrato.Enviado
  }

  /** Se o Drive responder 401, renova o token e repete; no máximo uma renovação por envio. */
  private suspend fun <T> comRenovacao(
    sessao: Sessao,
    chamada: suspend (String) -> DriveApiResult<T>,
  ): DriveApiResult<T> {
    val resposta = chamada(sessao.token)
    if (resposta !is DriveApiResult.Unauthorized401 || sessao.renovada) return resposta
    sessao.renovada = true
    tokenProvider.invalidateCachedToken()
    val novo = tokenProvider.getAccessTokenSilently()
    if (novo !is SilentTokenResult.Token) return resposta
    sessao.token = novo.accessToken
    return chamada(sessao.token)
  }

  private suspend fun <T> DriveApiResult<T>.valorOuFalha(): T =
    if (this is DriveApiResult.Success) value else throw falhaDe(this)

  private suspend fun falhaDe(resposta: DriveApiResult<*>): FalhaEnvio = FalhaEnvio(
    when (resposta) {
      is DriveApiResult.Unauthorized401 -> {
        prefs.setDriveReconnectRequired(true)
        "Reconexão necessária com o Google Drive."
      }
      // A mensagem do cliente promete nova tentativa agendada, que aqui não existe.
      is DriveApiResult.RetryableError -> "Sem rede ou Drive indisponível. Tente de novo."
      is DriveApiResult.Conflict409 -> "Conflito no Google Drive. Tente de novo."
      is DriveApiResult.FolderMissingOrTrashed -> resposta.userMessage
      is DriveApiResult.PermanentError -> resposta.userMessage
      is DriveApiResult.Success<*> -> error("Sucesso não é falha.")
    }
  )
}
