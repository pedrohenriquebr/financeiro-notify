package com.example.sync

import com.example.data.AppPreferencesStore
import com.example.data.FinanceiroDao
import com.example.data.NotificationRecordEntity
import com.example.data.SyncBatchEntity
import com.example.parser.NotificationIdentity
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.serialization.json.Json
import java.nio.charset.StandardCharsets
import java.time.Instant
import java.util.UUID

sealed interface SyncRunResult {
  data class Success(val batchesSent: Int, val recordsSent: Int) : SyncRunResult
  data object AlreadyRunning : SyncRunResult
  data class NeedsReconnection(val message: String) : SyncRunResult
  data class Retry(val message: String) : SyncRunResult
  data class Failed(val message: String) : SyncRunResult
}

/**
 * Orquestrador idempotente de lotes e upload para o Google Drive.
 * Protegido por Mutex em memória para impedir execuções simultâneas.
 */
class SyncEngine(
  private val dao: FinanceiroDao,
  private val prefs: AppPreferencesStore,
  private val tokenProvider: DriveTokenProvider,
  private val driveApi: DriveApiClient,
  private val nowProvider: () -> Long = { System.currentTimeMillis() },
  private val uuidProvider: () -> String = { UUID.randomUUID().toString() },
) {

  private val mutex = Mutex()

  /** Lotes e eventos podem rodar ao mesmo tempo; sem isto, cada um poderia criar uma pasta. */
  private val pastaMutex = Mutex()
  private val json = Json { ignoreUnknownKeys = true }

  suspend fun ensureFolder(accessToken: String, forceCreateNew: Boolean = false): DriveApiResult<DriveFolderInfo> =
    pastaMutex.withLock { ensureFolderLocked(accessToken, forceCreateNew) }

  private suspend fun ensureFolderLocked(
    accessToken: String,
    forceCreateNew: Boolean,
  ): DriveApiResult<DriveFolderInfo> {
    if (!forceCreateNew) {
      val savedId = prefs.getDriveFolderId()
      if (!savedId.isNullOrBlank()) {
        when (val verify = driveApi.verifyFolderAccessible(accessToken, savedId)) {
          is DriveApiResult.Success -> {
            prefs.setDriveFolder(verify.value.id, verify.value.name)
            return verify
          }
          is DriveApiResult.FolderMissingOrTrashed -> {
            // Não recria silenciosamente!
            prefs.setDriveFolderError(verify.userMessage)
            return verify
          }
          else -> return verify
        }
      }

      when (val found = driveApi.findAppFolder(accessToken)) {
        is DriveApiResult.Success -> {
          if (found.value != null) {
            prefs.setDriveFolder(found.value.id, found.value.name)
            return DriveApiResult.Success(found.value)
          }
        }
        else -> return found as DriveApiResult<DriveFolderInfo>
      }
    }

    return when (val created = driveApi.createAppFolder(accessToken)) {
      is DriveApiResult.Success -> {
        prefs.setDriveFolder(created.value.id, created.value.name)
        created
      }
      else -> created
    }
  }

  suspend fun testConnectionWithoutResidue(): SyncRunResult {
    return when (val tokenRes = tokenProvider.getAccessTokenSilently()) {
      is SilentTokenResult.NeedsReconnection -> {
        val msg = "Reconexão necessária com o Google Drive."
        prefs.setDriveReconnectRequired(true)
        prefs.setSyncError(msg)
        SyncRunResult.NeedsReconnection(msg)
      }
      is SilentTokenResult.Error -> {
        prefs.setSyncError(tokenRes.userMessage)
        SyncRunResult.Failed(tokenRes.userMessage)
      }
      is SilentTokenResult.Token -> {
        when (val folderRes = withSingle401Retry(tokenRes.accessToken) { t -> ensureFolder(t) }) {
          is DriveApiResult.Success -> {
            prefs.setDriveReconnectRequired(false)
            prefs.setSyncError(null)
            SyncRunResult.Success(batchesSent = 0, recordsSent = 0)
          }
          is DriveApiResult.Unauthorized401 -> {
            val msg = "Autorização expirada. Reconecte o Google Drive."
            prefs.setDriveReconnectRequired(true)
            prefs.setSyncError(msg)
            SyncRunResult.NeedsReconnection(msg)
          }
          is DriveApiResult.FolderMissingOrTrashed -> {
            prefs.setDriveFolderError(folderRes.userMessage)
            prefs.setSyncError(folderRes.userMessage)
            SyncRunResult.Failed(folderRes.userMessage)
          }
          is DriveApiResult.RetryableError -> {
            prefs.setSyncError(folderRes.userMessage)
            SyncRunResult.Retry(folderRes.userMessage)
          }
          is DriveApiResult.PermanentError -> {
            prefs.setSyncError(folderRes.userMessage)
            SyncRunResult.Failed(folderRes.userMessage)
          }
          DriveApiResult.Conflict409 -> SyncRunResult.Success(0, 0)
        }
      }
    }
  }

  suspend fun syncPending(retryErrorBatches: Boolean = false): SyncRunResult {
    if (!mutex.tryLock()) return SyncRunResult.AlreadyRunning
    return try {
      executeSyncLocked(retryErrorBatches = retryErrorBatches)
    } finally {
      mutex.unlock()
    }
  }

  private suspend fun executeSyncLocked(retryErrorBatches: Boolean): SyncRunResult {
    // 1. Verifica se há trabalho antes de pedir token.
    val initialPending = dao.listarLotesPendentes()
    val initialErrors = if (retryErrorBatches) dao.listarLotesComErro() else emptyList()
    val initialUnbatched = dao.buscarRegistrosSemLote(MAX_RECORDS_PER_BATCH)

    if (initialPending.isEmpty() && initialErrors.isEmpty() && initialUnbatched.isEmpty()) {
      return SyncRunResult.Success(batchesSent = 0, recordsSent = 0)
    }

    // 2. Obtém token sem abrir UI.
    val initialToken = when (val t = tokenProvider.getAccessTokenSilently()) {
      is SilentTokenResult.Token -> t.accessToken
      is SilentTokenResult.NeedsReconnection -> {
        val msg = "Reconexão necessária com o Google Drive. A fila local foi preservada."
        prefs.setDriveReconnectRequired(true)
        prefs.setSyncError(msg)
        return SyncRunResult.NeedsReconnection(msg)
      }
      is SilentTokenResult.Error -> {
        prefs.setSyncError(t.userMessage)
        return SyncRunResult.Failed(t.userMessage)
      }
    }

    var activeToken = initialToken

    // 3. Garante pasta acessível no Drive (sem recriar silenciosamente se excluída/na lixeira).
    val folder = when (val folderRes = ensureFolder(activeToken)) {
      is DriveApiResult.Success -> folderRes.value
      is DriveApiResult.Unauthorized401 -> {
        val refreshed = refreshTokenOnce() ?: run {
          val msg = "Reconexão necessária com o Google Drive. A fila local foi preservada."
          prefs.setDriveReconnectRequired(true)
          prefs.setSyncError(msg)
          return SyncRunResult.NeedsReconnection(msg)
        }
        activeToken = refreshed
        when (val retryFolder = ensureFolder(activeToken)) {
          is DriveApiResult.Success -> retryFolder.value
          is DriveApiResult.Unauthorized401 -> {
            val msg = "Reconexão necessária com o Google Drive. A fila local foi preservada."
            prefs.setDriveReconnectRequired(true)
            prefs.setSyncError(msg)
            return SyncRunResult.NeedsReconnection(msg)
          }
          is DriveApiResult.FolderMissingOrTrashed -> {
            prefs.setSyncError(retryFolder.userMessage)
            return SyncRunResult.Failed(retryFolder.userMessage)
          }
          is DriveApiResult.RetryableError -> {
            prefs.setSyncError(retryFolder.userMessage)
            return SyncRunResult.Retry(retryFolder.userMessage)
          }
          is DriveApiResult.PermanentError -> {
            prefs.setSyncError(retryFolder.userMessage)
            return SyncRunResult.Failed(retryFolder.userMessage)
          }
          DriveApiResult.Conflict409 -> return SyncRunResult.Retry("Conflito inesperado ao validar pasta.")
        }
      }
      is DriveApiResult.FolderMissingOrTrashed -> {
        prefs.setSyncError(folderRes.userMessage)
        return SyncRunResult.Failed(folderRes.userMessage)
      }
      is DriveApiResult.RetryableError -> {
        prefs.setSyncError(folderRes.userMessage)
        return SyncRunResult.Retry(folderRes.userMessage)
      }
      is DriveApiResult.PermanentError -> {
        prefs.setSyncError(folderRes.userMessage)
        return SyncRunResult.Failed(folderRes.userMessage)
      }
      DriveApiResult.Conflict409 -> return SyncRunResult.Retry("Conflito inesperado ao validar pasta.")
    }

    var batchesSent = 0
    var recordsSent = 0

    // 4. Retoma primeiro lotes pendentes (e com erro se acionado manualmente).
    val toResume = dao.listarLotesPendentes() + if (retryErrorBatches) dao.listarLotesComErro() else emptyList()
    for (batch in toResume) {
      val uploadResult = uploadBatchIdempotently(batch, folder.id, activeToken)
      activeToken = uploadResult.updatedToken ?: activeToken
      when (val outcome = uploadResult.outcome) {
        is BatchUploadOutcome.Sent -> {
          batchesSent++
          recordsSent += dao.buscarRegistrosPorLote(batch.loteId).size
        }
        is BatchUploadOutcome.Terminal -> {
          return outcome.result
        }
      }
    }

    // 5. Cria e envia novos lotes até zerar registros sem lote.
    while (true) {
      val unbatched = dao.buscarRegistrosSemLote(MAX_RECORDS_PER_BATCH)
      if (unbatched.isEmpty()) break

      val idResult = withSingle401Retry(activeToken) { t -> driveApi.generateFileId(t) }
      val fileId = when (idResult) {
        is DriveApiResult.Success -> idResult.value
        is DriveApiResult.Unauthorized401 -> {
          val msg = "Reconexão necessária com o Google Drive. A fila local foi preservada."
          prefs.setDriveReconnectRequired(true)
          prefs.setSyncError(msg)
          return SyncRunResult.NeedsReconnection(msg)
        }
        is DriveApiResult.RetryableError -> {
          prefs.setSyncError(idResult.userMessage)
          return SyncRunResult.Retry(idResult.userMessage)
        }
        is DriveApiResult.FolderMissingOrTrashed -> {
          prefs.setDriveFolderError(idResult.userMessage)
          prefs.setSyncError(idResult.userMessage)
          return SyncRunResult.Failed(idResult.userMessage)
        }
        is DriveApiResult.PermanentError -> {
          prefs.setSyncError(idResult.userMessage)
          return SyncRunResult.Failed(idResult.userMessage)
        }
        DriveApiResult.Conflict409 -> return SyncRunResult.Retry("Conflito ao reservar ID de arquivo.")
      }

      val (batchEntity, selectedCount) = buildBatchRespectingSizeLimit(
        candidates = unbatched,
        driveFileId = fileId,
      )

      val selectedIds = unbatched.take(selectedCount).map { it.id }
      dao.criarLoteEAssociarRegistros(lote = batchEntity, registroIds = selectedIds)

      val uploadResult = uploadBatchIdempotently(batchEntity, folder.id, activeToken)
      activeToken = uploadResult.updatedToken ?: activeToken
      when (val outcome = uploadResult.outcome) {
        is BatchUploadOutcome.Sent -> {
          batchesSent++
          recordsSent += selectedCount
        }
        is BatchUploadOutcome.Terminal -> {
          return outcome.result
        }
      }
    }

    if (batchesSent > 0 || recordsSent > 0) {
      prefs.setSyncSuccess(nowProvider())
    }
    return SyncRunResult.Success(batchesSent = batchesSent, recordsSent = recordsSent)
  }

  private sealed interface BatchUploadOutcome {
    data object Sent : BatchUploadOutcome
    data class Terminal(val result: SyncRunResult) : BatchUploadOutcome
  }

  private data class UploadAttemptWrapper(
    val outcome: BatchUploadOutcome,
    val updatedToken: String? = null,
  )

  private suspend fun uploadBatchIdempotently(
    batch: SyncBatchEntity,
    folderId: String,
    initialToken: String,
  ): UploadAttemptWrapper {
    var token = initialToken
    val nextAttempt = batch.tentativas + 1

    suspend fun performUpload(currentToken: String): DriveApiResult<String> {
      return driveApi.uploadBatchMultipart(
        accessToken = currentToken,
        fileId = batch.driveFileId,
        folderId = folderId,
        fileName = batch.nomeArquivo,
        jsonPayloadUtf8 = batch.payloadJson,
      )
    }

    var response = performUpload(token)
    if (response is DriveApiResult.Unauthorized401) {
      val refreshed = refreshTokenOnce()
      if (refreshed == null) {
        val msg = "Reconexão necessária com o Google Drive. O lote ficou pendente."
        dao.atualizarStatusLote(batch.loteId, SyncBatchEntity.STATUS_PENDENTE, nextAttempt, msg, null)
        prefs.setDriveReconnectRequired(true)
        prefs.setSyncError(msg)
        return UploadAttemptWrapper(BatchUploadOutcome.Terminal(SyncRunResult.NeedsReconnection(msg)))
      }
      token = refreshed
      response = performUpload(token)
    }

    return when (response) {
      is DriveApiResult.Success -> {
        val sentAt = nowProvider()
        dao.atualizarStatusLote(batch.loteId, SyncBatchEntity.STATUS_ENVIADO, nextAttempt, null, sentAt)
        prefs.setSyncSuccess(sentAt)
        UploadAttemptWrapper(BatchUploadOutcome.Sent, token)
      }
      DriveApiResult.Conflict409 -> {
        when (val existsRes = driveApi.fileExists(token, batch.driveFileId)) {
          is DriveApiResult.Success -> {
            if (existsRes.value) {
              val sentAt = nowProvider()
              dao.atualizarStatusLote(batch.loteId, SyncBatchEntity.STATUS_ENVIADO, nextAttempt, null, sentAt)
              prefs.setSyncSuccess(sentAt)
              UploadAttemptWrapper(BatchUploadOutcome.Sent, token)
            } else {
              val msg = "Conflito no Drive (HTTP 409) sem arquivo localizado. Nova tentativa agendada."
              dao.atualizarStatusLote(batch.loteId, SyncBatchEntity.STATUS_PENDENTE, nextAttempt, msg, null)
              prefs.setSyncError(msg)
              UploadAttemptWrapper(BatchUploadOutcome.Terminal(SyncRunResult.Retry(msg)), token)
            }
          }
          is DriveApiResult.Unauthorized401 -> {
            val msg = "Reconexão necessária com o Google Drive após conflito HTTP 409."
            dao.atualizarStatusLote(batch.loteId, SyncBatchEntity.STATUS_PENDENTE, nextAttempt, msg, null)
            prefs.setDriveReconnectRequired(true)
            prefs.setSyncError(msg)
            UploadAttemptWrapper(BatchUploadOutcome.Terminal(SyncRunResult.NeedsReconnection(msg)), token)
          }
          is DriveApiResult.RetryableError -> {
            dao.atualizarStatusLote(batch.loteId, SyncBatchEntity.STATUS_PENDENTE, nextAttempt, existsRes.userMessage, null)
            prefs.setSyncError(existsRes.userMessage)
            UploadAttemptWrapper(BatchUploadOutcome.Terminal(SyncRunResult.Retry(existsRes.userMessage)), token)
          }
          is DriveApiResult.FolderMissingOrTrashed -> {
            dao.atualizarStatusLote(batch.loteId, SyncBatchEntity.STATUS_ERRO, nextAttempt, existsRes.userMessage, null)
            prefs.setDriveFolderError(existsRes.userMessage)
            prefs.setSyncError(existsRes.userMessage)
            UploadAttemptWrapper(BatchUploadOutcome.Terminal(SyncRunResult.Failed(existsRes.userMessage)), token)
          }
          is DriveApiResult.PermanentError -> {
            dao.atualizarStatusLote(batch.loteId, SyncBatchEntity.STATUS_ERRO, nextAttempt, existsRes.userMessage, null)
            prefs.setSyncError(existsRes.userMessage)
            UploadAttemptWrapper(BatchUploadOutcome.Terminal(SyncRunResult.Failed(existsRes.userMessage)), token)
          }
          DriveApiResult.Conflict409 -> {
            val msg = "Erro de conflito ao confirmar arquivo no Drive."
            dao.atualizarStatusLote(batch.loteId, SyncBatchEntity.STATUS_PENDENTE, nextAttempt, msg, null)
            prefs.setSyncError(msg)
            UploadAttemptWrapper(BatchUploadOutcome.Terminal(SyncRunResult.Retry(msg)), token)
          }
        }
      }
      is DriveApiResult.Unauthorized401 -> {
        val msg = "Reconexão necessária com o Google Drive. O lote ficou pendente."
        dao.atualizarStatusLote(batch.loteId, SyncBatchEntity.STATUS_PENDENTE, nextAttempt, msg, null)
        prefs.setDriveReconnectRequired(true)
        prefs.setSyncError(msg)
        UploadAttemptWrapper(BatchUploadOutcome.Terminal(SyncRunResult.NeedsReconnection(msg)), token)
      }
      is DriveApiResult.RetryableError -> {
        dao.atualizarStatusLote(batch.loteId, SyncBatchEntity.STATUS_PENDENTE, nextAttempt, response.userMessage, null)
        prefs.setSyncError(response.userMessage)
        UploadAttemptWrapper(BatchUploadOutcome.Terminal(SyncRunResult.Retry(response.userMessage)), token)
      }
      is DriveApiResult.FolderMissingOrTrashed -> {
        dao.atualizarStatusLote(batch.loteId, SyncBatchEntity.STATUS_ERRO, nextAttempt, response.userMessage, null)
        prefs.setDriveFolderError(response.userMessage)
        prefs.setSyncError(response.userMessage)
        UploadAttemptWrapper(BatchUploadOutcome.Terminal(SyncRunResult.Failed(response.userMessage)), token)
      }
      is DriveApiResult.PermanentError -> {
        dao.atualizarStatusLote(batch.loteId, SyncBatchEntity.STATUS_ERRO, nextAttempt, response.userMessage, null)
        prefs.setSyncError(response.userMessage)
        UploadAttemptWrapper(BatchUploadOutcome.Terminal(SyncRunResult.Failed(response.userMessage)), token)
      }
    }
  }

  private fun buildBatchRespectingSizeLimit(
    candidates: List<NotificationRecordEntity>,
    driveFileId: String,
  ): Pair<SyncBatchEntity, Int> {
    val loteId = uuidProvider()
    val geradoEmMs = nowProvider()
    val geradoEmInstant = Instant.ofEpochMilli(geradoEmMs)
    val geradoEmIso = NotificationIdentity.formatarGeradoEmUtc(geradoEmInstant)
    val nomeArquivo = NotificationIdentity.nomeArquivoLote(geradoEmInstant, loteId)

    val dtos = candidates.map { entity ->
      val motivos = runCatching {
        json.decodeFromString<List<String>>(entity.motivosRevisaoJson)
      }.getOrDefault(emptyList())

      RegistroLoteV1(
        id = entity.id,
        conteudoHash = entity.conteudoHash,
        chaveNotificacao = entity.chaveNotificacao,
        banco = entity.banco,
        pacote = entity.pacote,
        dataHora = entity.dataHora,
        valorCentavos = entity.valorCentavos,
        moeda = entity.moeda,
        sinal = entity.sinal,
        tipo = entity.tipo,
        situacao = entity.situacao,
        estabelecimento = entity.estabelecimento,
        titulo = entity.titulo,
        texto = entity.texto,
        revisar = entity.revisar,
        motivosRevisao = motivos,
      )
    }

    var count = dtos.size
    var payloadJson = BatchJsonSerializer.serialize(
      LoteNotificacoesV1(
        loteId = loteId,
        geradoEm = geradoEmIso,
        registros = dtos,
      )
    )
    while (count > 1 && payloadJson.toByteArray(StandardCharsets.UTF_8).size > MAX_BATCH_BYTES) {
      count = (count / 2).coerceAtLeast(1)
      payloadJson = BatchJsonSerializer.serialize(
        LoteNotificacoesV1(
          loteId = loteId,
          geradoEm = geradoEmIso,
          registros = dtos.take(count),
        )
      )
    }

    return SyncBatchEntity(
      loteId = loteId,
      driveFileId = driveFileId,
      nomeArquivo = nomeArquivo,
      geradoEm = geradoEmIso,
      geradoEmMs = geradoEmMs,
      status = SyncBatchEntity.STATUS_PENDENTE,
      tentativas = 0,
      ultimoErro = null,
      enviadoEmMs = null,
      payloadJson = payloadJson,
    ) to count
  }

  private suspend fun refreshTokenOnce(): String? {
    tokenProvider.invalidateCachedToken()
    return when (val t = tokenProvider.getAccessTokenSilently()) {
      is SilentTokenResult.Token -> t.accessToken
      else -> null
    }
  }

  private suspend fun <T> withSingle401Retry(
    token: String,
    block: suspend (String) -> DriveApiResult<T>,
  ): DriveApiResult<T> {
    val first = block(token)
    if (first !is DriveApiResult.Unauthorized401) return first
    val refreshed = refreshTokenOnce() ?: return DriveApiResult.Unauthorized401
    return block(refreshed)
  }

  companion object {
    const val MAX_RECORDS_PER_BATCH = 200
    const val MAX_BATCH_BYTES = 4_500_000 // abaixo de 5 MB para upload multipart simples
  }
}
