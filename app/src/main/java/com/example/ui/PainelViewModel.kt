package com.example.ui

import androidx.lifecycle.ViewModel
import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.viewModelScope
import com.example.data.CanalAutomaticoPrefs
import com.example.data.ConfigRepository
import com.example.data.DecisoesRepository
import com.example.data.EstadoRepository
import com.example.data.FinanceiroDao
import com.example.domain.OrcamentoOficial
import com.example.domain.PeriodoMes
import com.example.domain.ResumoMovimentos
import com.example.domain.ResumoOficial
import com.example.domain.VinculoOficial
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.flowOn
import kotlinx.coroutines.flow.stateIn
import java.time.OffsetDateTime
import java.time.YearMonth
import java.time.ZonedDateTime
import java.time.temporal.ChronoUnit

data class PainelUiState(
  val carregando: Boolean = true,
  val temRetrato: Boolean = false,
  val estadoVersao: Long? = null,
  /** Dias desde a geração do retrato; null sem retrato. */
  val idadeRetratoDias: Long? = null,
  /** Mês atual do retrato; null sem retrato (nunca vira zero). */
  val mesOficial: ResumoOficial? = null,
  val orcamento: OrcamentoOficial? = null,
  /** Capturas do mês; o que já está no extrato não soma. */
  val previa: ResumoMovimentos? = null,
  val decisoesRejeitadas: Int = 0,
)

enum class DestinoPainel { REVISAR, DECISOES, LIMITES, DADOS, CONTAS }

data class ItemPrecisa(val texto: String, val destino: DestinoPainel)

/** Bloco "Precisa de você"; lista vazia faz o cartão sumir. */
object PrecisaDeVoce {

  const val DIAS_RETRATO_ANTIGO = 7L

  fun itens(
    pendenciasRevisar: Int,
    decisoesRejeitadas: Int,
    limitesAtingidos: Int,
    idadeRetratoDias: Long?,
    canal: CanalAutomaticoPrefs,
    estadoVersao: Long?,
  ): List<ItemPrecisa> = buildList {
    if (pendenciasRevisar > 0) {
      add(ItemPrecisa("$pendenciasRevisar para revisar", DestinoPainel.REVISAR))
    }
    if (decisoesRejeitadas > 0) {
      add(ItemPrecisa("$decisoesRejeitadas decisão(ões) rejeitada(s) no desktop", DestinoPainel.DECISOES))
    }
    if (limitesAtingidos > 0) {
      add(ItemPrecisa("$limitesAtingidos limite(s) atingido(s)", DestinoPainel.LIMITES))
    }
    if (idadeRetratoDias != null && idadeRetratoDias > DIAS_RETRATO_ANTIGO) {
      add(ItemPrecisa("Retrato de $idadeRetratoDias dias atrás", DestinoPainel.DADOS))
    }
    if (PendenciasAjustes.quedaBrusca(canal, estadoVersao) != null || canal.ultimoErro != null) {
      add(ItemPrecisa("O canal automático precisa de atenção", DestinoPainel.CONTAS))
    }
  }
}

/** Dados do painel financeiro da tela Principal, só leitura. */
class PainelViewModel(
  dao: FinanceiroDao,
  decisoesRepository: DecisoesRepository,
  estadoRepository: EstadoRepository,
  configRepository: ConfigRepository,
  private val relogio: () -> ZonedDateTime = { ZonedDateTime.now() },
) : ViewModel() {

  val uiState: StateFlow<PainelUiState> = combine(
    dao.observarPorPeriodo(inicioMs = 0L, fimMs = Long.MAX_VALUE),
    decisoesRepository.observarDecisoesVigentes(),
    estadoRepository.observarRetrato(),
    combine(configRepository.observarCategorias(), configRepository.observarOrcamento()) { c, o ->
      c to o
    },
    estadoRepository.observarDecisoesDesktop(),
  ) { registros, decisoes, retrato, (categorias, orcamento), desktop ->
    val agora = relogio()
    val mes = YearMonth.from(agora)
    val meta = retrato.meta
    val doMes = retrato.transacoes.filter { it.data.startsWith(mes.toString()) }
    PainelUiState(
      carregando = false,
      temRetrato = meta != null,
      estadoVersao = meta?.estadoVersao,
      idadeRetratoDias = meta?.let { idadeEmDias(it.geradoEm, agora) },
      mesOficial = meta?.let { ResumoOficial.calcular(doMes, retrato.contas, categorias) },
      orcamento = meta?.let { OrcamentoOficial.calcular(doMes, categorias, orcamento, mes) },
      previa = ResumoMovimentos.calcular(
        registros = registros,
        periodo = PeriodoMes.de(mes, agora.zone),
        decisoes = decisoes,
        vinculados = VinculoOficial.gruposVinculados(registros, retrato),
      ),
      decisoesRejeitadas = desktop.rejeitadas.size,
    )
  }
    .flowOn(Dispatchers.Default)
    .stateIn(
      scope = viewModelScope,
      started = SharingStarted.WhileSubscribed(5_000),
      initialValue = PainelUiState(),
    )

  private fun idadeEmDias(geradoEm: String, agora: ZonedDateTime): Long? = runCatching {
    val geracao = OffsetDateTime.parse(geradoEm).atZoneSameInstant(agora.zone).toLocalDate()
    ChronoUnit.DAYS.between(geracao, agora.toLocalDate()).coerceAtLeast(0L)
  }.getOrNull()

  class Factory(
    private val dao: FinanceiroDao,
    private val decisoesRepository: DecisoesRepository,
    private val estadoRepository: EstadoRepository,
    private val configRepository: ConfigRepository,
  ) : ViewModelProvider.Factory {
    @Suppress("UNCHECKED_CAST")
    override fun <T : ViewModel> create(modelClass: Class<T>): T =
      PainelViewModel(dao, decisoesRepository, estadoRepository, configRepository) as T
  }
}
