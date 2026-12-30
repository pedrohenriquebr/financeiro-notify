package com.example.avisos

import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.Context
import androidx.core.app.NotificationCompat
import com.example.R
import com.example.data.AppPreferencesStore
import com.example.data.ConfigRepository
import com.example.data.DecisoesRepository
import com.example.data.EstadoRepository
import com.example.data.FinanceiroDao
import com.example.data.LembreteAlmocoRepository
import com.example.data.LimitesRepository
import com.example.domain.CalculoLimites
import com.example.domain.LembreteAlmoco
import com.example.domain.VinculoOficial
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import java.time.LocalDate
import java.time.ZonedDateTime

/** Agenda dos disparos; a implementação do app é [LembreteAlmocoWorker]. */
interface AgendaLembrete {
  /** Agenda o disparo de [quando]. Repetir para o mesmo dia não muda nada. */
  fun agendar(quando: ZonedDateTime, agora: ZonedDateTime)

  fun cancelarTudo()
}

/**
 * Publica e agenda o lembrete de almoço. Tem canal próprio, para que dê para silenciá-lo no
 * Android sem perder os alertas de limite. As regras ficam em [RegrasLembreteAlmoco].
 */
class AvisoAlmoco(
  private val context: Context,
  private val dao: FinanceiroDao,
  private val lembreteRepository: LembreteAlmocoRepository,
  private val decisoesRepository: DecisoesRepository,
  private val configRepository: ConfigRepository,
  private val estadoRepository: EstadoRepository,
  private val limitesRepository: LimitesRepository,
  private val prefs: AppPreferencesStore,
  private val agenda: AgendaLembrete,
  /** Data, hora e fuso do aparelho. */
  private val relogio: () -> ZonedDateTime = { ZonedDateTime.now() },
) {

  private val manager = context.getSystemService(NotificationManager::class.java)
  private val mutex = Mutex()

  fun criarCanal() {
    manager.createNotificationChannel(
      NotificationChannel(ID_CANAL, "Almoço", NotificationManager.IMPORTANCE_DEFAULT).apply {
        description = "Pergunta se você já almoçou, nos dias e no horário escolhidos em Ajustes"
      }
    )
  }

  /** Ao abrir o app: não mexe no disparo já agendado, que pode estar só atrasado. */
  suspend fun garantirAgendamento() = emSerie {
    agendarProximo(lembreteRepository.ler(), relogio())
  }

  /** Depois de mudar o lembrete em Ajustes ou pela importação. */
  suspend fun reprogramar() = emSerie {
    val lembrete = lembreteRepository.ler()
    agenda.cancelarTudo()
    agendarProximo(lembrete, relogio())
  }

  /**
   * Executa o disparo agendado para [dia] e agenda o seguinte. Devolve false se ainda é cedo no
   * próprio dia (troca de fuso ou de relógio): é preciso tentar mais tarde.
   */
  suspend fun disparar(dia: LocalDate): Boolean = emSerie {
    val agora = relogio()
    val lembrete = lembreteRepository.ler()
    agendarProximo(lembrete, agora)
    val momento = RegrasLembreteAlmoco.momento(lembrete, agora)
    if (momento == MomentoLembrete.AVISAR && permitidos()) {
      publicar(
        conteudo = conteudo(lembrete, agora, prefs.getAvisosPrefs().ocultarValores),
        silencioso = RegrasAviso.horarioSilencioso(agora.hour),
      )
    }
    momento != MomentoLembrete.CEDO || dia != agora.toLocalDate()
  }

  /** Se o usuário passou a ocultar valores, tira-os do lembrete que já está na barra, sem som. */
  suspend fun aoMudarOcultarValores() = emSerie {
    val ativo = manager.activeNotifications.any { it.id == ID_AVISO }
    if (ativo && prefs.getAvisosPrefs().ocultarValores) {
      publicar(
        conteudo = conteudo(lembreteRepository.ler(), relogio(), ocultarValores = true),
        silencioso = true,
      )
    }
  }

  /** Permissão do Android 13+, avisos do app e canal: qualquer um desligado impede a exibição. */
  fun permitidos(): Boolean =
    manager.areNotificationsEnabled() &&
      manager.getNotificationChannel(ID_CANAL)?.importance != NotificationManager.IMPORTANCE_NONE

  private fun agendarProximo(lembrete: LembreteAlmoco, agora: ZonedDateTime) {
    RegrasLembreteAlmoco.proximo(lembrete, agora)?.let { agenda.agendar(it, agora) }
  }

  /** Com os mesmos lançamentos da tela Limites. */
  private suspend fun conteudo(
    lembrete: LembreteAlmoco,
    agora: ZonedDateTime,
    ocultarValores: Boolean,
  ): ConteudoLembrete {
    val registros = dao.observarPorPeriodo(inicioMs = 0L, fimMs = Long.MAX_VALUE).first()
    val retrato = estadoRepository.observarRetrato().first()
    val vinculados = VinculoOficial.gruposVinculados(registros, retrato)
    val decisoes = decisoesRepository.observarDecisoesVigentes().first()
    val categorias = configRepository.observarCategorias().first()
    return RegrasLembreteAlmoco.conteudo(
      lembrete = lembrete,
      lancamentos = CalculoLimites.lancamentos(
        registros = registros,
        decisoes = decisoes,
        vinculados = vinculados,
        oficiais = retrato.transacoes,
        categorias = categorias,
        zoneId = agora.zone,
      ),
      categorias = categorias,
      limites = limitesRepository.observarLimites().first(),
      hoje = agora.toLocalDate(),
      ocultarValores = ocultarValores,
    )
  }

  private suspend fun <T> emSerie(acao: suspend () -> T): T =
    withContext(Dispatchers.IO) { mutex.withLock { acao() } }

  private fun publicar(conteudo: ConteudoLembrete, silencioso: Boolean) {
    val builder = novoBuilder(conteudo.titulo)
      .setVisibility(NotificationCompat.VISIBILITY_PRIVATE)
      .setPublicVersion(novoBuilder(RegrasLembreteAlmoco.TITULO_SEM_DADOS).build())
      .setContentIntent(abrirLimites())
      .setSilent(silencioso)
    if (conteudo.texto != null) {
      builder
        .setContentText(conteudo.texto)
        .setStyle(NotificationCompat.BigTextStyle().bigText(conteudo.texto))
    }
    manager.notify(ID_AVISO, builder.build())
  }

  private fun novoBuilder(titulo: String) = NotificationCompat.Builder(context, ID_CANAL)
    .setSmallIcon(R.drawable.ic_aviso_categorizar)
    .setContentTitle(titulo)
    .setLocalOnly(true)
    .setAutoCancel(true)

  private fun abrirLimites(): PendingIntent = PendingIntent.getActivity(
    context,
    0,
    DestinoAviso.LIMITES.intent(context),
    PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
  )

  companion object {
    const val ID_CANAL = "almoco"
    const val ID_AVISO = 3_003
  }
}
