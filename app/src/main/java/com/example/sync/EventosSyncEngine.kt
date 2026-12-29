package com.example.sync

import com.example.data.AppPreferencesStore
import com.example.data.DecisoesDao
import com.example.data.EventoDecisaoEntity
import com.example.data.ReservaEnvioEventos
import com.example.domain.CifraRecusadaException
import kotlinx.coroutines.sync.Mutex

/**
 * Envia os eventos de decisão pendentes ao Drive, em arquivos próprios ([EventosContract]).
 * Independente do [SyncEngine]: tem mutex, worker e último erro separados, então a falha de um
 * envio não bloqueia o outro. Só compartilham a autorização e a pasta.
 *
 * Antes do upload, a composição do arquivo e o ID reservado no Drive são persistidos. Se o app
 * morrer entre o upload e a marcação, a retomada repete o mesmo arquivo, mesmo que haja eventos
 * novos, e o Drive responde 409 em vez de criar uma cópia.
 */
class EventosSyncEngine(
  private val dao: DecisoesDao,
  private val prefs: AppPreferencesStore,
  private val tokenProvider: DriveTokenProvider,
  private val driveApi: DriveApiClient,
  private val garantirPasta: suspend (accessToken: String) -> DriveApiResult<DriveFolderInfo>,
  private val nowProvider: () -> Long = { System.currentTimeMillis() },
  /** null = cifra desligada. Lança [CifraRecusadaException] se ligada e sem poder cifrar. */
  private val cifrador: suspend () -> ((ByteArray) -> ByteArray)? = { null },
) {

  private val mutex = Mutex()

  suspend fun enviarPendentes(): SyncRunResult {
    if (!mutex.tryLock()) return SyncRunResult.AlreadyRunning
    return try {
      enviarComTrava()
    } finally {
      mutex.unlock()
    }
  }

  private class Sessao(var token: String, var renovada: Boolean = false)

  private class Envio(val eventos: List<EventoDecisaoEntity>, val driveFileId: String?)

  private suspend fun enviarComTrava(): SyncRunResult {
    var envio = proximoEnvio() ?: return SyncRunResult.Success(batchesSent = 0, recordsSent = 0)

    val sessao = when (val t = tokenProvider.getAccessTokenSilently()) {
      is SilentTokenResult.Token -> Sessao(t.accessToken)
      is SilentTokenResult.NeedsReconnection -> return registrarFalha(DriveApiResult.Unauthorized401)
      is SilentTokenResult.Error -> {
        prefs.setEventosErro(t.userMessage)
        return SyncRunResult.Failed(t.userMessage)
      }
    }

    val pasta = when (val r = comRenovacao(sessao) { garantirPasta(it) }) {
      is DriveApiResult.Success -> r.value
      else -> return registrarFalha(r)
    }

    var arquivos = 0
    var eventos = 0
    while (true) {
      val falha = enviarArquivo(envio, pasta.id, sessao)
      if (falha != null) return falha
      arquivos++
      eventos += envio.eventos.size
      envio = proximoEnvio() ?: break
    }
    return SyncRunResult.Success(batchesSent = arquivos, recordsSent = eventos)
  }

  /** Retoma o envio interrompido, se houver; senão pega os próximos pendentes por sequência. */
  private suspend fun proximoEnvio(): Envio? {
    val reserva = prefs.getReservaEventos()
    if (reserva != null) {
      val eventos = dao.listarEventosPorIds(reserva.eventoIds)
      val completa = eventos.size == reserva.eventoIds.size
      if (completa && eventos.any { it.statusEnvio == EventoDecisaoEntity.STATUS_PENDENTE }) {
        return Envio(eventos, reserva.driveFileId)
      }
      prefs.setReservaEventos(null)
    }
    val pendentes = dao.listarPendentesEnvio(MAX_EVENTOS_POR_ARQUIVO)
    return if (pendentes.isEmpty()) null else Envio(pendentes, driveFileId = null)
  }

  /** Devolve null quando o Drive confirmou o arquivo; senão, o resultado que encerra a execução. */
  private suspend fun enviarArquivo(envio: Envio, pastaId: String, sessao: Sessao): SyncRunResult? {
    val eventoIds = envio.eventos.map { it.eventoId }
    val arquivo = EventosContract.montar(envio.eventos)
    // Cifra antes de reservar: se falhar, nada sai e os eventos continuam pendentes.
    val conteudo = try {
      val claro = EventosContract.serializar(arquivo)
      val cifrar = cifrador()
      if (cifrar == null) claro else cifrar(claro.toByteArray()).decodeToString()
    } catch (e: CifraRecusadaException) {
      val msg = e.message.orEmpty()
      prefs.setEventosErro(msg)
      return SyncRunResult.Failed(msg)
    }

    val driveFileId = envio.driveFileId
      ?: when (val r = comRenovacao(sessao) { driveApi.generateFileId(it) }) {
        is DriveApiResult.Success -> r.value
        else -> return registrarFalha(r)
      }
    prefs.setReservaEventos(ReservaEnvioEventos(eventoIds, driveFileId))

    val upload = comRenovacao(sessao) { token ->
      driveApi.uploadBatchMultipart(
        accessToken = token,
        fileId = driveFileId,
        folderId = pastaId,
        fileName = EventosContract.nomeArquivo(arquivo.arquivoId),
        jsonPayloadUtf8 = conteudo,
      )
    }

    if (upload is DriveApiResult.Conflict409) {
      // O ID já foi usado: normalmente é o upload anterior, cuja confirmação se perdeu.
      val existe = comRenovacao(sessao) { driveApi.fileExists(it, driveFileId) }
      if (existe !is DriveApiResult.Success) return registrarFalha(existe)
      if (!existe.value) {
        // Arquivo na lixeira ou excluído: a próxima tentativa usa o mesmo conteúdo e outro ID.
        prefs.setReservaEventos(ReservaEnvioEventos(eventoIds, driveFileId = null))
        return registrarFalha(upload)
      }
    } else if (upload !is DriveApiResult.Success) {
      return registrarFalha(upload)
    }

    val enviadoEmMs = nowProvider()
    dao.marcarEnviados(eventoIds, enviadoEmMs)
    prefs.setEventosEnviados(enviadoEmMs)
    return null
  }

  /** Se o Drive responder 401, renova o token e repete; no máximo uma renovação por execução. */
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

  /** Deixa o erro visível; os eventos continuam pendentes. */
  private suspend fun registrarFalha(falha: DriveApiResult<*>): SyncRunResult = when (falha) {
    is DriveApiResult.Unauthorized401 -> {
      val msg = "Reconexão necessária com o Google Drive. As decisões continuam salvas no celular."
      prefs.setDriveReconnectRequired(true)
      prefs.setEventosErro(msg)
      SyncRunResult.NeedsReconnection(msg)
    }
    is DriveApiResult.Conflict409 -> {
      val msg = "Conflito no Drive (HTTP 409). Nova tentativa agendada."
      prefs.setEventosErro(msg)
      SyncRunResult.Retry(msg)
    }
    is DriveApiResult.RetryableError -> {
      prefs.setEventosErro(falha.userMessage)
      SyncRunResult.Retry(falha.userMessage)
    }
    is DriveApiResult.FolderMissingOrTrashed -> {
      prefs.setDriveFolderError(falha.userMessage)
      prefs.setEventosErro(falha.userMessage)
      SyncRunResult.Failed(falha.userMessage)
    }
    is DriveApiResult.PermanentError -> {
      prefs.setEventosErro(falha.userMessage)
      SyncRunResult.Failed(falha.userMessage)
    }
    is DriveApiResult.Success<*> -> error("Sucesso não é falha.")
  }

  companion object {
    /** Mesmo limite dos lotes de captura; mantém o arquivo longe dos 5 MB do upload multipart. */
    const val MAX_EVENTOS_POR_ARQUIVO = 200
  }
}
