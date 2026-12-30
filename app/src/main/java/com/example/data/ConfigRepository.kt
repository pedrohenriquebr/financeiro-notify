package com.example.data

import com.example.domain.EscolhaCategoria
import com.example.domain.OpcaoCategoria
import com.example.domain.ResumoImportacao
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.flowOn

/** Resultado de [ConfigRepository.importarAutomatico]. Só [IMPORTADO] grava. */
enum class ResultadoImportacaoConfig { IMPORTADO, IGNORADO_VERSAO_IGUAL, IGNORADO_VERSAO_ANTIGA }

/**
 * Configuração importada do desktop. Só desce: o celular não cria, renomeia nem apaga categorias.
 * A lista em grupos e a busca vêm de [EscolhaCategoria] sobre [observarCategorias].
 */
class ConfigRepository(
  private val dao: ConfigDao,
  private val decisoesDao: DecisoesDao,
  private val decisoesRepository: DecisoesRepository,
  private val nowProvider: () -> Long = { System.currentTimeMillis() },
  /** Chamado depois de cada configuração gravada. Falhar nele não desfaz nada. */
  private val aoImportar: suspend () -> Unit = {},
) {

  /** Inclui as arquivadas, necessárias para exibir decisões antigas. */
  fun observarCategorias(): Flow<List<ConfigCategoriaEntity>> = dao.observarCategorias()

  fun observarOrcamento(): Flow<List<ConfigOrcamentoEntity>> = dao.observarOrcamento()

  fun observarMetas(): Flow<List<ConfigMetaEntity>> = dao.observarMetas()

  /** Inclui as inativas; quem aplica é o MotorRegras. */
  fun observarRegras(): Flow<List<ConfigRegraEntity>> = dao.observarRegras()

  /** null antes da primeira importação. */
  fun observarEstado(): Flow<ConfigEstadoEntity?> = dao.observarEstado()

  /** Ver [EscolhaCategoria.sugerir]. */
  fun observarSugestao(estabelecimento: String?): Flow<OpcaoCategoria?> = combine(
    dao.observarCategorias(),
    decisoesRepository.observarDecisoesVigentes(),
    decisoesDao.observarRegistrosComDecisao(),
  ) { categorias, vigentes, registros ->
    EscolhaCategoria.sugerir(categorias, estabelecimento, vigentes.values, registros)
  }.flowOn(Dispatchers.Default)

  /** Ver [EscolhaCategoria.recentes]. */
  fun observarRecentes(): Flow<List<OpcaoCategoria>> = combine(
    dao.observarCategorias(),
    decisoesRepository.observarDecisoesVigentes(),
  ) { categorias, vigentes ->
    EscolhaCategoria.recentes(categorias, vigentes.values)
  }.flowOn(Dispatchers.Default)

  /** null antes da primeira importação. */
  suspend fun versaoAtual(): Long? = dao.buscarEstado()?.configVersao

  /** Compara [nova] com a configuração atual, sem gravar. Recusa versão igual ou mais antiga. */
  suspend fun resumir(nova: ConfigMobileV1): ResumoImportacao {
    val atual = dao.lerConfiguracao()
    ConfigContract.exigirVersaoMaisNova(nova.configVersao, atual.estado?.configVersao)
    return ResumoImportacao.calcular(atual, nova)
  }

  /**
   * Para o canal automático (CanalAutomatico). [nova] já deve ter passado por
   * [ConfigContract.interpretar]. Versão igual ou mais antiga não lança nem grava; versão nova
   * segue o mesmo caminho de [importar], com as mesmas proteções. Depois de
   * [ResultadoImportacaoConfig.IMPORTADO], cabe ao chamador reprogramar o lembrete
   * (AvisoAlmoco.reprogramar).
   */
  suspend fun importarAutomatico(nova: ConfigMobileV1): ResultadoImportacaoConfig {
    versaoIgnorada(nova.configVersao)?.let { return it }
    return try {
      importar(nova)
      ResultadoImportacaoConfig.IMPORTADO
    } catch (e: ConfigRecusadaException) {
      // Outra importação pode ter gravado entre a conferência acima e a transação.
      versaoIgnorada(nova.configVersao) ?: throw e
    }
  }

  private suspend fun versaoIgnorada(nova: Long): ResultadoImportacaoConfig? {
    val atual = dao.buscarEstado()?.configVersao ?: return null
    return when {
      nova == atual -> ResultadoImportacaoConfig.IGNORADO_VERSAO_IGUAL
      nova < atual -> ResultadoImportacaoConfig.IGNORADO_VERSAO_ANTIGA
      else -> null
    }
  }

  /**
   * Troca atômica, incluindo os limites, as regras e o lembrete de almoço do arquivo; em caso de
   * exceção, tudo o que havia antes permanece. Ver em [ConfigDao.trocarConfiguracao] o que acontece
   * com cada um. Depois, é preciso reprogramar o lembrete (AvisoAlmoco.reprogramar).
   */
  suspend fun importar(nova: ConfigMobileV1) {
    dao.trocarConfiguracao(
      estado = ConfigEstadoEntity(
        configVersao = nova.configVersao,
        geradoEm = nova.geradoEm,
        importadoEmMs = nowProvider(),
      ),
      categorias = nova.categorias.map {
        ConfigCategoriaEntity(
          id = it.id,
          nome = it.nome,
          paiId = it.paiId,
          tipo = it.tipo,
          natureza = it.natureza,
          arquivada = it.arquivada,
        )
      },
      orcamento = nova.orcamento.map {
        ConfigOrcamentoEntity(
          categoriaId = it.categoriaId,
          itemNome = it.itemNome,
          ano = it.ano,
          mes = it.mes,
          planejadoCentavos = it.planejadoCentavos,
        )
      },
      metas = nova.metas.map {
        ConfigMetaEntity(
          id = it.id,
          nome = it.nome,
          alvoCentavos = it.alvoCentavos,
          prazo = it.prazo,
        )
      },
      limites = nova.limites,
      regras = nova.regras?.mapIndexed { indice, regra ->
        ConfigRegraEntity(
          id = regra.id,
          padrao = regra.padrao,
          tipoPadrao = regra.tipoPadrao,
          categoriaId = regra.categoriaId,
          natureza = regra.natureza,
          sinal = regra.sinal,
          prioridade = regra.prioridade,
          ativa = regra.ativa,
          minCentavos = regra.minCentavos,
          maxCentavos = regra.maxCentavos,
          contaId = regra.contaId,
          ordem = indice,
        )
      },
      lembreteAlmoco = nova.lembreteAlmoco,
    )
    try {
      aoImportar()
    } catch (e: CancellationException) {
      throw e
    } catch (e: Exception) {
      // A configuração já está gravada.
    }
  }
}
