package com.example.data

import com.example.domain.CategoriaLimite
import com.example.domain.FormularioLimite
import com.example.domain.Limite
import com.example.domain.ModoMetaDiaria
import com.example.domain.OrigemLimite
import com.example.domain.PeriodoLimite
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.map
import java.util.UUID

/**
 * Limites do celular, criados aqui ou importados do desktop (ver [ConfigRepository.importar]).
 * Não vão para o Drive nem alteram config_*.
 */
class LimitesRepository(
  private val dao: LimitesDao,
  private val nowProvider: () -> Long = { System.currentTimeMillis() },
) {

  /** Do mais antigo para o mais novo. */
  fun observarLimites(): Flow<List<Limite>> =
    dao.observarLimites().map { linhas -> linhas.map { paraDominio(it) } }

  /** Cria ou atualiza. Devolve false, sem gravar, se o formulário tiver erros. */
  suspend fun salvar(formulario: FormularioLimite): Boolean {
    val limite = formulario.paraLimite(
      novoId = UUID.randomUUID().toString(),
      agoraMs = nowProvider(),
    ) ?: return false
    dao.salvar(
      limite = paraEntidade(limite),
      categorias = limite.categorias.map { LimiteCategoriaEntity(limite.id, it.id, it.nome) },
    )
    return true
  }

  suspend fun excluir(id: String) = dao.excluir(id)

  private fun paraEntidade(limite: Limite) = LimiteEntity(
    id = limite.id,
    nome = limite.nome,
    periodo = limite.periodo.codigo,
    valorCentavos = limite.valorCentavos,
    alertas = limite.alertas,
    limiares = limite.limiares.joinToString(","),
    modoMeta = limite.modoMeta.codigo,
    metaFixaCentavos = limite.metaFixaCentavos,
    tetoMetaCentesimos = limite.tetoMetaCentesimos,
    ativo = limite.ativo,
    metaDesktopId = limite.metaDesktopId,
    prazoMeta = limite.prazoMeta,
    criadoEmMs = limite.criadoEmMs,
    origem = limite.origem.codigo,
  )

  private fun paraDominio(linha: LimiteComCategorias): Limite {
    val limite = linha.limite
    return Limite(
      id = limite.id,
      nome = limite.nome,
      periodo = PeriodoLimite.deCodigo(limite.periodo) ?: PeriodoLimite.MENSAL,
      valorCentavos = limite.valorCentavos,
      categorias = linha.categorias
        .map { CategoriaLimite(it.categoriaId, it.categoriaNome) }
        .sortedBy { it.nome },
      alertas = limite.alertas,
      limiares = limite.limiares.split(',').mapNotNull { it.toIntOrNull() },
      modoMeta = ModoMetaDiaria.deCodigo(limite.modoMeta) ?: ModoMetaDiaria.NENHUMA,
      metaFixaCentavos = limite.metaFixaCentavos,
      tetoMetaCentesimos = limite.tetoMetaCentesimos,
      ativo = limite.ativo,
      metaDesktopId = limite.metaDesktopId,
      prazoMeta = limite.prazoMeta,
      criadoEmMs = limite.criadoEmMs,
      origem = OrigemLimite.deCodigo(limite.origem) ?: OrigemLimite.MANUAL,
    )
  }
}
