package com.example.avisos

import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.Context
import android.os.Build
import android.os.Bundle
import androidx.core.app.NotificationCompat
import com.example.R
import com.example.data.AppPreferencesStore
import com.example.data.ConfigCategoriaEntity
import com.example.data.ConfigRegraEntity
import com.example.data.ConfigRepository
import com.example.data.DecisoesRepository
import com.example.data.EstadoContaEntity
import com.example.data.EstadoRepository
import com.example.data.EventoDecisaoEntity
import com.example.data.FinanceiroDao
import com.example.data.NotificationRecordEntity
import com.example.domain.EscolhaCategoria
import com.example.domain.GrupoAvisos
import com.example.domain.NaturezaMovimento
import com.example.domain.VinculoOficial
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import java.util.Calendar

/**
 * Publica o aviso de categorizar. Existe no máximo um: tudo usa o mesmo [ID_AVISO], e o que está
 * ativo é lido do sistema, sem estado próprio que possa ficar desatualizado.
 *
 * As decisões de quando avisar e o que mostrar ficam em [RegrasAviso].
 */
class AvisosCategorizar(
  private val context: Context,
  private val dao: FinanceiroDao,
  private val decisoesRepository: DecisoesRepository,
  private val configRepository: ConfigRepository,
  private val estadoRepository: EstadoRepository,
  private val prefs: AppPreferencesStore,
  private val sdkInt: Int = Build.VERSION.SDK_INT,
  private val horaProvider: () -> Int = { Calendar.getInstance().get(Calendar.HOUR_OF_DAY) },
  /** Após [confirmar] gravar uma decisão; avalia os alertas de limite. */
  private val aoConfirmar: suspend (EventoDecisaoEntity) -> Unit = {},
) {

  private data class Dados(
    val registros: List<NotificationRecordEntity>,
    val decisoes: Map<String, EventoDecisaoEntity>,
    val categorias: List<ConfigCategoriaEntity>,
    /** Grupos que já têm transação oficial; não são pendência. */
    val vinculados: Set<String>,
    val regras: List<ConfigRegraEntity>,
    val contas: List<EstadoContaEntity>,
  )

  private val manager = context.getSystemService(NotificationManager::class.java)
  private val mutex = Mutex()

  fun criarCanal() {
    manager.createNotificationChannel(
      NotificationChannel(ID_CANAL, "Categorizar", NotificationManager.IMPORTANCE_DEFAULT).apply {
        description = "Avisa a cada gasto capturado, para você escolher a categoria"
      }
    )
  }

  /** Permissão do Android 13+, avisos do app e canal: qualquer um desligado impede a exibição. */
  fun permitidos(): Boolean =
    manager.areNotificationsEnabled() &&
      manager.getNotificationChannel(ID_CANAL)?.importance != NotificationManager.IMPORTANCE_NONE

  /** Chamar só depois de [registro] estar gravado. */
  suspend fun aoCapturar(registro: NotificationRecordEntity) = emSerie {
    if (!RegrasAviso.elegivel(registro) || !permitidos()) return@emSerie
    val preferencias = prefs.getAvisosPrefs()
    val dados = carregar()
    val avisar = RegrasAviso.deveAvisar(
      registro = registro,
      registros = dados.registros,
      decisoes = dados.decisoes,
      ligado = preferencias.ligado,
      vinculados = dados.vinculados,
    )
    if (!avisar) return@emSerie
    val conteudo = RegrasAviso.paraCaptura(
      registro = registro,
      pendentes = RegrasAviso.gastosPendentes(dados.registros, dados.decisoes, dados.vinculados),
      ativo = avisoAtivo(),
      sugestao = sugestao(registro, dados),
      ocultarValores = preferencias.ocultarValores,
    )
    publicar(conteudo, silencioso = RegrasAviso.horarioSilencioso(horaProvider()))
  }

  /**
   * Acerta o aviso que está na barra com as decisões, o retrato e as preferências atuais, sem
   * som. Não cria aviso se não houver um.
   */
  suspend fun atualizar() = emSerie { atualizarAtivo() }

  /**
   * Grava "gasto" na categoria sugerida. Se o grupo já tem decisão, nada é gravado e o aviso só é
   * acertado; se a categoria deixou de existir, o aviso volta sem ela.
   */
  suspend fun confirmar(registroId: String, categoriaId: String) {
    var gravado: EventoDecisaoEntity? = null
    try {
      emSerie { confirmarEmSerie(registroId, categoriaId) { gravado = it } }
    } finally {
      // A decisão gravada conta nos limites mesmo que a confirmação curta não tenha aparecido.
      gravado?.let { aoConfirmar(it) }
    }
  }

  private suspend fun confirmarEmSerie(
    registroId: String,
    categoriaId: String,
    aoGravar: (EventoDecisaoEntity) -> Unit,
  ) {
    val registro = dao.buscarRegistroPorId(registroId)
    val categoria = EscolhaCategoria.opcoes(configRepository.observarCategorias().first())
      .firstOrNull { it.id == categoriaId }
    val evento = if (registro != null && categoria != null) {
      decisoesRepository.registrarClassificacaoSeSemDecisao(
        registro = registro,
        natureza = NaturezaMovimento.GASTO,
        categoriaId = categoria.id,
        categoriaNome = categoria.nome,
        configVersao = configRepository.observarEstado().first()?.configVersao,
      )
    } else {
      null
    }
    if (evento != null) aoGravar(evento)

    // O aviso pode ter mudado para outra pendência entre o toque e a gravação: não o apaga.
    val ativo = avisoAtivo()
    val mudou = ativo != null &&
      (ativo as? AvisoAtivo.Individual)?.grupoId != registro?.let(GrupoAvisos::grupoId)
    if (evento != null && categoria != null && !mudou) {
      publicarConfirmacao(categoria.nome)
    } else {
      atualizarAtivo()
    }
  }

  private suspend fun atualizarAtivo() {
    val ativo = avisoAtivo() ?: return
    val preferencias = prefs.getAvisosPrefs()
    val dados = carregar()
    val pendentes =
      RegrasAviso.gastosPendentes(dados.registros, dados.decisoes, dados.vinculados)
    val registro = when (ativo) {
      is AvisoAtivo.Individual -> dados.registros.firstOrNull {
        it.id == ativo.registroId &&
          GrupoAvisos.grupoId(it) !in dados.decisoes &&
          GrupoAvisos.grupoId(it) !in dados.vinculados
      }
      AvisoAtivo.Agrupado -> pendentes.firstOrNull()?.registro
    }
    when {
      !preferencias.ligado || registro == null -> manager.cancel(ID_AVISO)
      ativo is AvisoAtivo.Agrupado && pendentes.size > 1 ->
        publicar(ConteudoAviso.Agrupado(pendentes.size), silencioso = true)
      else -> publicar(
        RegrasAviso.individual(registro, sugestao(registro, dados), preferencias.ocultarValores),
        silencioso = true,
      )
    }
  }

  private suspend fun emSerie(acao: suspend () -> Unit) =
    withContext(Dispatchers.IO) { mutex.withLock { acao() } }

  private suspend fun carregar(): Dados {
    val registros = dao.observarPorPeriodo(inicioMs = 0L, fimMs = Long.MAX_VALUE).first()
    val retrato = estadoRepository.observarRetrato().first()
    return Dados(
      registros = registros,
      decisoes = decisoesRepository.observarDecisoesVigentes().first(),
      categorias = configRepository.observarCategorias().first(),
      vinculados = VinculoOficial.gruposVinculados(registros, retrato),
      regras = configRepository.observarRegras().first(),
      contas = retrato.contas,
    )
  }

  private fun sugestao(registro: NotificationRecordEntity, dados: Dados) =
    RegrasAviso.sugestao(
      registro = registro,
      categorias = dados.categorias,
      decisoes = dados.decisoes,
      registros = dados.registros,
      regras = dados.regras,
      contas = dados.contas,
    )

  /** A confirmação curta ("Café salvo") não tem extras e por isso não conta como aviso ativo. */
  private fun avisoAtivo(): AvisoAtivo? {
    val extras = manager.activeNotifications
      .firstOrNull { it.id == ID_AVISO }
      ?.notification
      ?.extras
      ?: return null
    if (extras.getBoolean(EXTRA_AGRUPADO)) return AvisoAtivo.Agrupado
    return AvisoAtivo.Individual(
      registroId = extras.getString(EXTRA_REGISTRO_ID) ?: return null,
      grupoId = extras.getString(EXTRA_GRUPO_ID) ?: return null,
    )
  }

  private fun publicar(conteudo: ConteudoAviso, silencioso: Boolean) {
    val builder = base(conteudo.titulo, tituloPublico = RegrasAviso.TITULO_SEM_DADOS)
      .setSilent(silencioso)
    when (conteudo) {
      is ConteudoAviso.Agrupado -> builder
        .setContentIntent(abrir(DestinoAviso(registroId = null)))
        .addExtras(Bundle().apply { putBoolean(EXTRA_AGRUPADO, true) })

      is ConteudoAviso.Individual -> {
        builder
          .setContentIntent(abrir(DestinoAviso(conteudo.registroId)))
          .addExtras(
            Bundle().apply {
              putString(EXTRA_REGISTRO_ID, conteudo.registroId)
              putString(EXTRA_GRUPO_ID, conteudo.grupoId)
            }
          )
        RegrasAviso.acoes(conteudo.sugestao, sdkInt).forEach { builder.addAction(acao(it, conteudo)) }
      }
    }
    manager.notify(ID_AVISO, builder.build())
  }

  private fun publicarConfirmacao(categoriaNome: String) {
    manager.notify(
      ID_AVISO,
      base("$categoriaNome salvo", tituloPublico = "Movimento salvo")
        .setSilent(true)
        .setTimeoutAfter(DURACAO_CONFIRMACAO_MS)
        .setContentIntent(abrir(DestinoAviso(registroId = null)))
        .build(),
    )
  }

  private fun base(titulo: String, tituloPublico: String): NotificationCompat.Builder =
    novoBuilder(titulo)
      .setVisibility(NotificationCompat.VISIBILITY_PRIVATE)
      .setPublicVersion(versaoPublica(tituloPublico))

  private fun versaoPublica(titulo: String): Notification = novoBuilder(titulo).build()

  private fun novoBuilder(titulo: String) = NotificationCompat.Builder(context, ID_CANAL)
    .setSmallIcon(R.drawable.ic_aviso_categorizar)
    .setContentTitle(titulo)
    .setLocalOnly(true)
    .setAutoCancel(true)

  private fun acao(
    acao: AcaoAviso,
    conteudo: ConteudoAviso.Individual,
  ): NotificationCompat.Action {
    val sugestao = conteudo.sugestao
    return if (acao == AcaoAviso.CONFIRMAR && sugestao != null) {
      NotificationCompat.Action.Builder(
        0,
        "Confirmar: ${sugestao.nome}",
        PendingIntent.getBroadcast(
          context,
          0,
          ConfirmarAvisoReceiver.intent(context, conteudo.registroId, sugestao.id),
          FLAGS_PENDING_INTENT,
        ),
      )
        // Fica na ação, não no PendingIntent; o sistema só respeita a partir do Android 12.
        .setAuthenticationRequired(true)
        .build()
    } else {
      NotificationCompat.Action.Builder(
        0,
        if (acao == AcaoAviso.OUTRA) "Outra" else "Categorizar",
        abrir(DestinoAviso(conteudo.registroId)),
      ).build()
    }
  }

  private fun abrir(destino: DestinoAviso): PendingIntent =
    PendingIntent.getActivity(context, 0, destino.intent(context), FLAGS_PENDING_INTENT)

  companion object {
    const val ID_CANAL = "categorizar"
    const val ID_AVISO = 3_001

    /** Tempo de "Café salvo" na barra antes de o sistema removê-lo. */
    const val DURACAO_CONFIRMACAO_MS = 5_000L

    private const val EXTRA_AGRUPADO = "com.example.avisos.AGRUPADO"
    private const val EXTRA_REGISTRO_ID = "com.example.avisos.REGISTRO_ID"
    private const val EXTRA_GRUPO_ID = "com.example.avisos.GRUPO_ID"
    private const val FLAGS_PENDING_INTENT =
      PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
  }
}
