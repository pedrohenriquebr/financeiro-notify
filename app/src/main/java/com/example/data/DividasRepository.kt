package com.example.data

import com.example.domain.CalculoLimites
import com.example.domain.FechamentoPeriodos
import com.example.domain.VinculoOficial
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import java.time.ZonedDateTime

/**
 * Dívida de períodos anteriores por limite: o excesso dos períodos fechados menos o que o usuário
 * abateu. É só registro: não desconta do envelope, não movimenta dinheiro e não vai para o Drive.
 */
class DividasRepository(
  private val dao: PeriodosLimiteDao,
  private val financeiroDao: FinanceiroDao,
  private val decisoesRepository: DecisoesRepository,
  private val configRepository: ConfigRepository,
  private val estadoRepository: EstadoRepository,
  private val limitesRepository: LimitesRepository,
  /** Data, hora e fuso do aparelho. */
  private val relogio: () -> ZonedDateTime = { ZonedDateTime.now() },
) {

  private val mutex = Mutex()

  /** ID do limite -> centavos; só quem deve algo aparece. */
  fun observarDividas(): Flow<Map<String, Long>> = dao.observar()
    .map { linhas ->
      linhas.groupBy { it.limiteId }
        .mapValues { (_, doLimite) -> doLimite.sumOf { it.dividaCentavos } }
        .filterValues { it > 0L }
    }
    .distinctUntilChanged()

  /**
   * Fecha o que venceu. Lê os dados na hora, com as mesmas contas da tela Limites; pode ser
   * chamado a qualquer momento.
   */
  suspend fun atualizar() = emSerie {
    val agora = relogio()
    val registros = financeiroDao.observarPorPeriodo(inicioMs = 0L, fimMs = Long.MAX_VALUE).first()
    val retrato = estadoRepository.observarRetrato().first()
    val categorias = configRepository.observarCategorias().first()
    val decisao = FechamentoPeriodos.avaliar(
      limites = limitesRepository.observarLimites().first(),
      registrados = dao.listar(),
      lancamentos = CalculoLimites.lancamentos(
        registros = registros,
        decisoes = decisoesRepository.observarDecisoesVigentes().first(),
        vinculados = VinculoOficial.gruposVinculados(registros, retrato),
        oficiais = retrato.transacoes,
        categorias = categorias,
        zoneId = agora.zone,
      ),
      categorias = categorias,
      hoje = agora.toLocalDate(),
    )
    if (decisao.gravar.isNotEmpty() || decisao.remover.isNotEmpty()) {
      dao.aplicar(decisao.gravar, decisao.remover)
    }
  }

  /**
   * Abate do período mais antigo para o mais novo. Devolve false, sem gravar, se o valor não for
   * positivo ou passar da dívida.
   */
  suspend fun abater(limiteId: String, centavos: Long): Boolean = emSerie {
    val devendo = devendo(limiteId)
    if (centavos <= 0L || centavos > devendo.sumOf { it.dividaCentavos }) {
      false
    } else {
      var falta = centavos
      val gravar = mutableListOf<PeriodoLimiteEntity>()
      for (linha in devendo) {
        if (falta == 0L) break
        val parte = minOf(falta, linha.dividaCentavos)
        gravar += linha.copy(abatidoCentavos = linha.abatidoCentavos + parte)
        falta -= parte
      }
      dao.salvar(gravar)
      true
    }
  }

  suspend fun zerar(limiteId: String) = emSerie {
    dao.salvar(devendo(limiteId).map { it.copy(abatidoCentavos = it.excessoCentavos) })
  }

  /** Para quando o usuário exclui o limite. */
  suspend fun excluir(limiteId: String) = emSerie { dao.excluirDoLimite(limiteId) }

  private suspend fun devendo(limiteId: String): List<PeriodoLimiteEntity> =
    dao.listar().filter { it.limiteId == limiteId && it.dividaCentavos > 0L }

  private suspend fun <T> emSerie(acao: suspend () -> T): T =
    withContext(Dispatchers.IO) { mutex.withLock { acao() } }
}
