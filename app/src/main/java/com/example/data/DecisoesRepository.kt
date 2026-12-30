package com.example.data

import com.example.domain.DecisoesVigentes
import com.example.domain.GrupoAvisos
import com.example.domain.NaturezaMovimento
import com.example.domain.TipoEventoDecisao
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.flowOn
import kotlinx.coroutines.flow.map
import java.util.UUID

/**
 * Decisões do usuário sobre as capturas, gravadas como eventos imutáveis.
 * Cada decisão vale para todos os registros do mesmo grupo ([GrupoAvisos.grupoId]).
 */
class DecisoesRepository(
  private val dao: DecisoesDao,
  private val prefs: AppPreferencesStore,
  private val nowProvider: () -> Long = { System.currentTimeMillis() },
  /** Chamado após cada evento gravado, para agendar o envio; uma falha aqui não afeta a decisão. */
  private val aoGravarEvento: () -> Unit = {},
) {

  /** Define ou corrige a classificação; a categoria é opcional até a primeira importação. */
  suspend fun registrarClassificacao(
    registro: NotificationRecordEntity,
    natureza: NaturezaMovimento,
    categoriaId: String? = null,
    categoriaNome: String? = null,
    configVersao: Long? = null,
    nota: String? = null,
  ): EventoDecisaoEntity = gravar(
    rascunho(
      registro = registro,
      tipo = TipoEventoDecisao.CLASSIFICACAO_DEFINIDA,
      natureza = natureza,
      categoriaId = categoriaId,
      categoriaNome = categoriaNome,
      configVersao = configVersao,
      nota = nota,
    )
  )

  /**
   * Para confirmações fora da tela (aviso), que podem chegar atrasadas: não substitui uma decisão
   * vigente. Devolve null se o grupo já tinha decisão.
   */
  suspend fun registrarClassificacaoSeSemDecisao(
    registro: NotificationRecordEntity,
    natureza: NaturezaMovimento,
    categoriaId: String?,
    categoriaNome: String?,
    configVersao: Long?,
  ): EventoDecisaoEntity? = dao.inserirSeGrupoSemDecisao(
    rascunho(
      registro = registro,
      tipo = TipoEventoDecisao.CLASSIFICACAO_DEFINIDA,
      natureza = natureza,
      categoriaId = categoriaId,
      categoriaNome = categoriaNome,
      configVersao = configVersao,
    )
  )?.also { avisarGravacao() }

  suspend fun registrarIgnorado(registro: NotificationRecordEntity): EventoDecisaoEntity =
    gravar(rascunho(registro, TipoEventoDecisao.IGNORADO))

  suspend fun registrarDesfeito(registro: NotificationRecordEntity): EventoDecisaoEntity =
    gravar(rascunho(registro, TipoEventoDecisao.DESFEITO))

  /** Todos os eventos gravados neste celular, somente leitura. */
  fun observarEventos(): Flow<List<EventoDecisaoEntity>> = dao.observarEventos()

  /**
   * Mapa grupoId -> decisão vigente. É um mapa para que a tela Revisar (etapa 3) consulte cada
   * registro por [GrupoAvisos.grupoId]: grupo ausente significa pendência.
   */
  fun observarDecisoesVigentes(): Flow<Map<String, EventoDecisaoEntity>> =
    dao.observarEventos()
      .map { DecisoesVigentes.derivar(it) }
      .flowOn(Dispatchers.Default)

  /**
   * Decisões vigentes logo antes de [evento] e as de agora, para medir o que ele mudou. Os eventos
   * posteriores a ele só aparecem no segundo mapa. A ordem é a da sequência, pois criadoEmMs pode
   * recuar com o relógio do aparelho.
   */
  suspend fun vigentesAntesEAgora(
    evento: EventoDecisaoEntity,
  ): Pair<Map<String, EventoDecisaoEntity>, Map<String, EventoDecisaoEntity>> {
    val eventos = dao.observarEventos().first()
    val anteriores = eventos.filter {
      it.dispositivoId != evento.dispositivoId || it.sequencia < evento.sequencia
    }
    return DecisoesVigentes.derivar(anteriores) to DecisoesVigentes.derivar(eventos)
  }

  private suspend fun gravar(rascunho: EventoDecisaoEntity): EventoDecisaoEntity =
    dao.inserirComProximaSequencia(rascunho).also { avisarGravacao() }

  private fun avisarGravacao() {
    // Sem agendamento, o evento continua pendente e sai no envio periódico.
    runCatching { aoGravarEvento() }
  }

  private suspend fun rascunho(
    registro: NotificationRecordEntity,
    tipo: TipoEventoDecisao,
    natureza: NaturezaMovimento? = null,
    categoriaId: String? = null,
    categoriaNome: String? = null,
    configVersao: Long? = null,
    nota: String? = null,
  ): EventoDecisaoEntity = EventoDecisaoEntity(
    eventoId = UUID.randomUUID().toString(),
    dispositivoId = prefs.obterOuCriarDispositivoId(),
    sequencia = 0L, // definida pelo DAO dentro da transação
    criadoEmMs = nowProvider(),
    tipo = tipo.codigo,
    registroId = registro.id,
    chaveNotificacao = registro.chaveNotificacao,
    grupoId = GrupoAvisos.grupoId(registro),
    natureza = natureza?.codigo,
    categoriaId = categoriaId,
    categoriaNome = categoriaNome,
    configVersao = configVersao,
    nota = nota,
  )
}
