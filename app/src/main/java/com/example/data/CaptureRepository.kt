package com.example.data

import com.example.BuildConfig
import com.example.listener.PacotesMonitorados
import com.example.listener.RawNotificationPayload
import com.example.parser.MotivosRevisao
import com.example.parser.NotificationIdentity
import com.example.parser.NotificationParser
import com.example.parser.ResultadoProcessamento
import com.example.parser.TextNormalizer
import kotlinx.coroutines.CancellationException
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json
import java.time.ZoneId

sealed interface CaptureOutcome {
  data object IgnoredUnmonitored : CaptureOutcome
  data object IgnoredGroupSummaryWithChild : CaptureOutcome
  data object IgnoredDuplicateOrUnchanged : CaptureOutcome
  data class DiscardedByFilter(val motivoCodigo: String) : CaptureOutcome
  data class Saved(val id: String) : CaptureOutcome
}

/**
 * Orquestra o pipeline completo de captura fora da main thread:
 * pacote monitorado -> grupo -> filtro -> parser -> mascaramento CPF -> deduplicação -> Room.
 */
class CaptureRepository(
  private val dao: FinanceiroDao,
  private val prefs: AppPreferencesStore,
  private val zoneIdProvider: () -> ZoneId = { ZoneId.systemDefault() },
  private val nowProvider: () -> Long = { System.currentTimeMillis() },
  private val pacoteProprio: String = BuildConfig.APPLICATION_ID,
  private val onRecordSaved: () -> Unit = {},
  /** Recebe a captura já gravada; uma falha aqui não afeta a captura. */
  private val avisarCaptura: suspend (NotificationRecordEntity) -> Unit = {},
) {

  private val json = Json { encodeDefaults = true }

  suspend fun processIncoming(payload: RawNotificationPayload): CaptureOutcome {
    // 1. Verifica pacote monitorado ativo; se fora da lista ou do próprio app, retorna imediatamente.
    val apps = prefs.getMonitoredApps()
    if (payload.pacote !in PacotesMonitorados.ativos(apps, pacoteProprio)) {
      return CaptureOutcome.IgnoredUnmonitored
    }
    val appMonitorado = apps.first { it.ativo && it.pacote == payload.pacote }

    // 2. Resumo de grupo com filha ativa é descartado silenciosamente.
    if (payload.isGroupSummary && payload.hasActiveChildInGroup) {
      return CaptureOutcome.IgnoredGroupSummaryWithChild
    }

    // 3. Filtro de segurança + mascaramento de CPF + parser puro.
    val resultado = NotificationParser.processar(
      banco = appMonitorado.banco,
      titulo = payload.titulo,
      texto = payload.texto,
    )

    if (resultado is ResultadoProcessamento.Descartada) {
      prefs.incrementDiscardCounter(resultado.motivo)
      return CaptureOutcome.DiscardedByFilter(resultado.motivo.codigo)
    }

    val tx = (resultado as ResultadoProcessamento.Aceita).transacao

    val motivos = tx.motivosRevisao.toMutableList()
    if (payload.isGroupSummary && !payload.hasActiveChildInGroup) {
      if (MotivosRevisao.RESUMO_GRUPO_SEM_FILHA !in motivos) {
        motivos.add(MotivosRevisao.RESUMO_GRUPO_SEM_FILHA)
      }
    }
    val revisar = motivos.isNotEmpty()

    val quandoMs = NotificationIdentity.resolverQuandoMs(
      notificationWhenMs = payload.notificationWhenMs,
      postTimeMs = payload.postTimeMs,
    )
    val chaveHash = NotificationIdentity.gerarChaveNotificacaoHash(payload.sbnKey)

    // 4. Atualização com a mesma chave: conteúdo igual é ignorado; diferente gera novo registro.
    val ultimoMesmaChave = dao.buscarUltimoRegistroPorChave(chaveHash)
    if (ultimoMesmaChave != null) {
      val mesmoConteudo =
        TextNormalizer.normalizar(ultimoMesmaChave.titulo) == TextNormalizer.normalizar(tx.tituloMascarado) &&
          TextNormalizer.normalizar(ultimoMesmaChave.texto) == TextNormalizer.normalizar(tx.textoMascarado)
      if (mesmoConteudo) {
        return CaptureOutcome.IgnoredDuplicateOrUnchanged
      }
    }

    val id = NotificationIdentity.gerarId(
      pacote = appMonitorado.pacote,
      sbnKey = payload.sbnKey,
      quandoMs = quandoMs,
      titulo = tx.tituloMascarado,
      texto = tx.textoMascarado,
    )
    val conteudoHash = NotificationIdentity.gerarConteudoHash(
      banco = appMonitorado.banco,
      valorCentavos = tx.valorCentavos,
      texto = tx.textoMascarado,
    )
    val dataHora = NotificationIdentity.formatarDataHoraIso(
      quandoMs = quandoMs,
      zoneId = zoneIdProvider(),
    )
    val criadoEmMs = nowProvider()

    val entity = NotificationRecordEntity(
      id = id,
      conteudoHash = conteudoHash,
      chaveNotificacao = chaveHash,
      banco = appMonitorado.banco,
      pacote = appMonitorado.pacote,
      quandoMs = quandoMs,
      dataHora = dataHora,
      valorCentavos = tx.valorCentavos,
      moeda = tx.moeda,
      sinal = tx.sinal,
      tipo = tx.tipo.codigo,
      situacao = tx.situacao.codigo,
      estabelecimento = tx.estabelecimento,
      titulo = tx.tituloMascarado,
      texto = tx.textoMascarado,
      revisar = revisar,
      motivosRevisaoJson = json.encodeToString(motivos),
      criadoEmMs = criadoEmMs,
      loteId = null,
    )

    val rowId = dao.inserirRegistro(entity)
    if (rowId == -1L) {
      return CaptureOutcome.IgnoredDuplicateOrUnchanged
    }

    prefs.setLastCaptureAt(criadoEmMs)
    onRecordSaved()
    try {
      avisarCaptura(entity)
    } catch (e: CancellationException) {
      throw e
    } catch (e: Exception) {
      // Sem aviso, a pendência continua em Revisar.
    }
    return CaptureOutcome.Saved(id)
  }

  suspend fun countOldSentForCleanup(nowMs: Long = nowProvider()): Int {
    val cutoff = nowMs - NOVENTA_DIAS_MS
    return dao.contarEnviadosAnterioresA(cutoff)
  }

  suspend fun cleanupOldSent(nowMs: Long = nowProvider()): Int {
    val cutoff = nowMs - NOVENTA_DIAS_MS
    return dao.limparEnviadosAntigos(cutoff)
  }

  companion object {
    const val NOVENTA_DIAS_MS = 90L * 24L * 60L * 60L * 1000L
  }
}
