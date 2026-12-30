package com.example.avisos

import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.Context
import androidx.core.app.NotificationCompat
import com.example.R
import com.example.data.AlertasLimiteDao
import com.example.data.AppPreferencesStore
import com.example.data.ConfigRepository
import com.example.data.DecisoesRepository
import com.example.data.EstadoRepository
import com.example.data.EventoDecisaoEntity
import com.example.data.FinanceiroDao
import com.example.data.LimitesRepository
import com.example.domain.CalculoLimites
import com.example.domain.ProgressoLimite
import com.example.domain.TipoEventoDecisao
import com.example.domain.VinculoOficial
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import java.time.Duration
import java.time.ZonedDateTime

/**
 * Publica os alertas de limite. Existe no máximo um na barra ([ID_AVISO]), separado do aviso de
 * categorizar. As regras ficam em [RegrasAlertaLimite].
 */
class AvisosLimite(
  private val context: Context,
  private val dao: FinanceiroDao,
  private val alertasDao: AlertasLimiteDao,
  private val decisoesRepository: DecisoesRepository,
  private val configRepository: ConfigRepository,
  private val estadoRepository: EstadoRepository,
  private val limitesRepository: LimitesRepository,
  private val prefs: AppPreferencesStore,
  /** Agenda [entregarAdiados] para daqui a tantos milissegundos. */
  private val agendarEntrega: (atrasoMs: Long) -> Unit,
  /** Data, hora e fuso do aparelho. */
  private val relogio: () -> ZonedDateTime = { ZonedDateTime.now() },
) {

  private val manager = context.getSystemService(NotificationManager::class.java)
  private val mutex = Mutex()

  fun criarCanal() {
    manager.createNotificationChannel(
      NotificationChannel(ID_CANAL, "Limites", NotificationManager.IMPORTANCE_DEFAULT).apply {
        description = "Avisa quando o gasto confirmado chega aos percentuais de um limite"
      }
    )
  }

  /**
   * Avisa os limiares atingidos no período corrente que ainda não foram tratados. Pode ser chamado
   * a qualquer momento: repetir sem mudança não repete o aviso. Sem permissão ou com o canal
   * desligado nada é registrado: o que não foi mostrado não conta como enviado.
   */
  suspend fun reavaliar() = emSerie {
    if (permitidos()) avaliar(relogio())
  }

  /** Chamar só depois de [evento] estar gravado. Ignorar e desfazer não alertam. */
  suspend fun aoDecidir(evento: EventoDecisaoEntity) {
    if (evento.tipo != TipoEventoDecisao.CLASSIFICACAO_DEFINIDA.codigo) return
    reavaliar()
  }

  /**
   * Chamado no fim do silêncio. Mostra os adiados que ainda valem. Devolve false se ainda é horário
   * de silêncio (troca de fuso ou de relógio): é preciso tentar mais tarde.
   */
  suspend fun entregarAdiados(): Boolean = emSerie {
    val agora = relogio()
    if (RegrasAviso.horarioSilencioso(agora.hour)) {
      false
    } else {
      if (permitidos()) avaliar(agora)
      true
    }
  }

  /** Se o usuário passou a ocultar valores, tira-os do alerta que já está na barra, sem som. */
  suspend fun aoMudarOcultarValores() = emSerie {
    val ativo = manager.activeNotifications.any { it.id == ID_AVISO }
    if (ativo && prefs.getAvisosPrefs().ocultarValores) publicar(texto = null, silencioso = true)
  }

  /**
   * A primeira avaliação no aparelho só se conclui depois de mostrada: no silêncio nada é gravado,
   * para o que já estourou não ser descartado nem marcado sem o usuário ver.
   */
  private suspend fun avaliar(agora: ZonedDateTime) {
    val inicial = !prefs.alertasLimiteIniciados()
    if (inicial && RegrasAviso.horarioSilencioso(agora.hour)) {
      agendar(agora)
      return
    }
    val decisoes = decisoesRepository.observarDecisoesVigentes().first()
    aplicar(
      RegrasAlertaLimite.avaliar(
        atuais = progressos(decisoes, agora),
        registrados = alertasDao.listar(),
        agora = agora,
        inicial = inicial,
      ),
      agora,
    )
    if (inicial) prefs.marcarAlertasLimiteIniciados()
  }

  private fun agendar(agora: ZonedDateTime) {
    // Sem o agendamento, o que ficou para depois ainda sai ao abrir o app.
    runCatching { agendarEntrega(RegrasAlertaLimite.atrasoAteEntregaMs(agora)) }
  }

  /** Grava antes de mostrar: uma falha no meio perde um aviso, mas nunca o repete. */
  private suspend fun aplicar(decisao: DecisaoAlertas, agora: ZonedDateTime) {
    if (decisao.gravar.isEmpty() && decisao.remover.isEmpty()) return
    alertasDao.aplicar(
      gravar = decisao.gravar,
      remover = decisao.remover,
      limparAntesDeMs = agora.toInstant().minus(RETENCAO).toEpochMilli(),
    )
    if (decisao.temAdiados) agendar(agora)
    decisao.aviso?.let { aviso ->
      val ocultar = prefs.getAvisosPrefs().ocultarValores
      publicar(
        texto = if (ocultar) null else RegrasAlertaLimite.texto(aviso.itens),
        silencioso = !aviso.audivel,
      )
    }
  }

  /** As mesmas contas da tela Limites. */
  private suspend fun progressos(
    decisoes: Map<String, EventoDecisaoEntity>,
    agora: ZonedDateTime,
  ): List<ProgressoLimite> {
    val registros = dao.observarPorPeriodo(inicioMs = 0L, fimMs = Long.MAX_VALUE).first()
    val retrato = estadoRepository.observarRetrato().first()
    val vinculados = VinculoOficial.gruposVinculados(registros, retrato)
    val categorias = configRepository.observarCategorias().first()
    val lancamentos = CalculoLimites.lancamentos(
      registros = registros,
      decisoes = decisoes,
      vinculados = vinculados,
      oficiais = retrato.transacoes,
      categorias = categorias,
      zoneId = agora.zone,
    )
    return limitesRepository.observarLimites().first()
      .map { CalculoLimites.progresso(it, lancamentos, categorias, agora.toLocalDate()) }
  }

  /** Permissão do Android 13+, avisos do app e canal: qualquer um desligado impede a exibição. */
  private fun permitidos(): Boolean =
    manager.areNotificationsEnabled() &&
      manager.getNotificationChannel(ID_CANAL)?.importance != NotificationManager.IMPORTANCE_NONE

  /** NonCancellable: fechar a tela logo após confirmar não interrompe a gravação nem o aviso. */
  private suspend fun <T> emSerie(acao: suspend () -> T): T =
    withContext(NonCancellable + Dispatchers.IO) { mutex.withLock { acao() } }

  /** [texto] null = sem valor nem nome. */
  private fun publicar(texto: String?, silencioso: Boolean) {
    val builder = novoBuilder()
      .setVisibility(NotificationCompat.VISIBILITY_PRIVATE)
      .setPublicVersion(novoBuilder().build())
      .setContentIntent(abrirLimites())
      .setSilent(silencioso)
    if (texto != null) {
      builder
        .setContentText(texto)
        .setStyle(NotificationCompat.BigTextStyle().bigText(texto))
    }
    manager.notify(ID_AVISO, builder.build())
  }

  private fun novoBuilder() = NotificationCompat.Builder(context, ID_CANAL)
    .setSmallIcon(R.drawable.ic_aviso_categorizar)
    .setContentTitle(RegrasAlertaLimite.TITULO_SEM_DADOS)
    .setLocalOnly(true)
    .setAutoCancel(true)

  private fun abrirLimites(): PendingIntent = PendingIntent.getActivity(
    context,
    0,
    DestinoAviso.LIMITES.intent(context),
    PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
  )

  companion object {
    const val ID_CANAL = "limites"
    const val ID_AVISO = 3_002

    /** Bem mais que o maior período (um mês), para a limpeza nunca liberar um alerta repetido. */
    private val RETENCAO: Duration = Duration.ofDays(90)
  }
}
