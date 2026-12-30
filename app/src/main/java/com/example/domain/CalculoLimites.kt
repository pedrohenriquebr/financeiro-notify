package com.example.domain

import com.example.data.ConfigCategoriaEntity
import com.example.data.ConfigMetaEntity
import com.example.data.ConfigOrcamentoEntity
import com.example.data.EstadoTransacaoEntity
import com.example.data.EventoDecisaoEntity
import com.example.data.NotificationRecordEntity
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneId

/**
 * Gasto na data da compra ou do lançamento oficial (não na da categorização). Confirmado é a
 * transação oficial do retrato ou a prévia confirmada no celular que ainda não está no extrato.
 */
data class LancamentoGasto(
  val data: LocalDate,
  /** Negativo quando é estorno. */
  val centavos: Long,
  val categoriaId: String?,
  /** false = ainda a revisar; nunca entra no confirmado. */
  val confirmado: Boolean,
)

sealed interface MetaDoDia {
  data class Valor(val centavos: Long) : MetaDoDia

  /** O gasto até ontem já consumiu o limite (ou o que resta não dá 1 centavo por dia). */
  data object EnvelopeEsgotado : MetaDoDia
}

data class ProgressoLimite(
  val limite: Limite,
  val janela: JanelaLimite,
  /** Gastos menos estornos; negativo se os estornos do período superam os gastos. */
  val confirmadoCentavos: Long,
  val aRevisarCentavos: Long,
  /** Parte de [confirmadoCentavos] com data de hoje. */
  val confirmadoHojeCentavos: Long,
  /** Parte de [aRevisarCentavos] com data de hoje. */
  val aRevisarHojeCentavos: Long,
  /** Inclui hoje. */
  val diasRestantes: Int,
  /** null quando o limite não tem meta por dia. */
  val metaDoDia: MetaDoDia?,
  /** Categorias escolhidas que foram arquivadas ou removidas no desktop; contam 0. */
  val categoriasAusentes: List<CategoriaLimite>,
) {
  /** Arredondado para baixo e nunca negativo; passa de 100 quando o limite foi superado. */
  val percentual: Int
    get() = (confirmadoCentavos * 100L / limite.valorCentavos)
      .coerceIn(0L, Int.MAX_VALUE.toLong())
      .toInt()

  /** Todas as categorias escolhidas saíram da configuração: não há o que contar. */
  val semCategoriaValida: Boolean
    get() = limite.categorias.isNotEmpty() && categoriasAusentes.size == limite.categorias.size

  val pausado: Boolean get() = !limite.ativo || semCategoriaValida

  /** "Dia a dia": mensal com meta por dia, exibido no topo. */
  val destaque: Boolean get() = !pausado && metaDoDia != null

  /** Base dos alertas de limite; vazio com alertas desligados ou limite pausado. */
  val limiaresAtingidos: List<Int>
    get() = if (pausado || !limite.alertas) {
      emptyList()
    } else {
      limite.limiares.filter { confirmadoCentavos * 100L >= limite.valorCentavos * it }
    }
}

/** Item do orçamento do desktop, somente leitura. */
data class OrcamentoRegistrado(
  val item: ConfigOrcamentoEntity,
  val categoriaNome: String,
  /**
   * Gasto confirmado em toda a categoria (e nas de baixo dela): oficial do mês mais prévia
   * confirmada no celular que ainda não está no extrato, sem contar duas vezes.
   */
  val registradoCentavos: Long,
  /** Outro item do mês usa a mesma categoria, e os dois mostram o mesmo registrado. */
  val categoriaCompartilhada: Boolean,
  /** Planejado de receita: não há gasto a comparar. */
  val receita: Boolean,
)

/** Meta planejada no desktop, somente leitura. */
data class MetaPlanejada(
  val meta: ConfigMetaEntity,
  /** Cópia local mais antiga feita a partir dela; null quando não há. */
  val limiteLocalId: String?,
)

/**
 * Conteúdo da tela Limites e do card do Início. Na tela, cada limite aparece em um só lugar; nunca
 * há soma entre eles.
 */
data class PainelLimites(
  val destaques: List<ProgressoLimite> = emptyList(),
  val hoje: List<ProgressoLimite> = emptyList(),
  val semana: List<ProgressoLimite> = emptyList(),
  val mes: List<ProgressoLimite> = emptyList(),
  val orcamento: List<OrcamentoRegistrado> = emptyList(),
  val metas: List<MetaPlanejada> = emptyList(),
) {
  val limites: List<ProgressoLimite> get() = destaques + hoje + semana + mes

  /** Meta do dia mostrada no Início: a mesma que abre a tela Limites (a mais antiga). */
  val destaqueDoDia: ProgressoLimite? get() = destaques.firstOrNull()

  /**
   * Ativos com maior percentual confirmado primeiro; no empate, vale a ordem da tela Limites. Pode
   * incluir o [destaqueDoDia], pois aqui conta o período inteiro.
   */
  val maisApertados: List<ProgressoLimite>
    get() = limites
      .filter { !it.pausado }
      .sortedByDescending { it.percentual }
      .take(MAXIMO_MAIS_APERTADOS)

  private companion object {
    const val MAXIMO_MAIS_APERTADOS = 3
  }
}

/**
 * Cálculo dos limites, sem Android e sem relógio próprio: "hoje" e o fuso são parâmetros. Serve à
 * tela Limites, ao card do Início e aos alertas de limite.
 */
object CalculoLimites {

  private const val TIPO_RECEITA = "receita"

  private val TODO_O_PERIODO = PeriodoMes(inicioMs = 0L, fimMs = Long.MAX_VALUE)

  private val DUVIDA_DO_AVISO =
    setOf(MotivoForaDaSoma.MARCADA_PARA_REVISAO, MotivoForaDaSoma.NAO_EFETIVADA)

  /**
   * Gastos confirmados e saídas a revisar. Confirmado soma duas fontes; a repetição entre elas só
   * é evitada quando há vínculo ([VinculoOficial] exige par único):
   *
   * - oficial: transação do retrato do desktop ([oficiais]) que é gasto, pelas regras de
   *   [AnaliseOficial]: transferência e receita ficam fora; sem categoria conhecida, só saídas
   *   contam; estorno em categoria de despesa abate. Conta mesmo sem captura nem decisão no
   *   celular, na data e na categoria do lançamento oficial;
   * - prévia: captura que entra na soma de [ResumoMovimentos] e tem decisão vigente de gasto; o
   *   estorno abate. Captura já vinculada ao extrato ([vinculados]) não entra: quem conta é a
   *   transação oficial dela, então importar o extrato não duplica nem faz o gasto cair. Se a
   *   oficial vinculada é transferência ou receita, o gasto sai dos limites, como no desktop;
   * - a revisar: saída em BRL ainda sem decisão, ou com dúvida do próprio aviso (mesmo que já
   *   classificada como gasto). Entradas, estornos e aplicações sem decisão não aparecem, pois não
   *   dá para supor que sejam gasto;
   * - repetidos, ignorados, negados e agendados ficam fora dos dois.
   *
   * [registros] deve trazer todas as capturas, como em Revisar, e [vinculados] e [oficiais] devem
   * vir do mesmo retrato.
   */
  fun lancamentos(
    registros: List<NotificationRecordEntity>,
    decisoes: Map<String, EventoDecisaoEntity>,
    vinculados: Set<String>,
    oficiais: List<EstadoTransacaoEntity>,
    categorias: List<ConfigCategoriaEntity>,
    zoneId: ZoneId,
  ): List<LancamentoGasto> {
    val movimentos = ResumoMovimentos
      .calcular(registros, TODO_O_PERIODO, decisoes, vinculados)
      .movimentos

    // Como em Pendencias: a versão em dúvida não conta se outro aviso do grupo já é elegível, e
    // várias versões em dúvida valem uma só (a mais recente, que vem primeiro).
    val gruposResolvidos = movimentos
      .filter { ResumoMovimentos.motivosDoRegistro(it.registro).isEmpty() }
      .map { GrupoAvisos.grupoId(it.registro) }
      .toMutableSet()

    val lancamentos = mutableListOf<LancamentoGasto>()
    for (movimento in movimentos) {
      val registro = movimento.registro
      val valor = registro.valorCentavos ?: continue
      val confirmado = gastoConfirmado(movimento)
      if (!confirmado && !saidaARevisar(movimento)) continue
      val emDuvida = !confirmado && !movimento.somado
      if (emDuvida && !gruposResolvidos.add(GrupoAvisos.grupoId(registro))) continue
      lancamentos += LancamentoGasto(
        data = Instant.ofEpochMilli(registro.quandoMs).atZone(zoneId).toLocalDate(),
        centavos = if (movimento.estorno) -valor else valor,
        categoriaId = movimento.decisao?.categoriaId,
        confirmado = confirmado,
      )
    }
    lancamentos += lancamentosOficiais(oficiais, categorias)
    return lancamentos
  }

  /** Prévia confirmada só fora do extrato: vinculada, quem conta é a transação oficial. */
  private fun gastoConfirmado(movimento: Movimento): Boolean =
    movimento.natureza == NaturezaMovimento.GASTO && movimento.motivosForaDaSoma.isEmpty()

  private fun lancamentosOficiais(
    oficiais: List<EstadoTransacaoEntity>,
    categorias: List<ConfigCategoriaEntity>,
  ): List<LancamentoGasto> {
    val porId = categorias.associateBy { it.id }
    return oficiais.mapNotNull { oficial ->
      val categoria = oficial.categoriaId?.let { porId[it] }
      if (AnaliseOficial.ehTransferencia(oficial, categoria)) return@mapNotNull null
      if (categoria?.tipo == TIPO_RECEITA) return@mapNotNull null
      // Sem categoria conhecida, não dá para saber se uma entrada é estorno.
      if (categoria == null && oficial.valorCentavos >= 0L) return@mapNotNull null
      LancamentoGasto(
        data = LocalDate.parse(oficial.data),
        centavos = -oficial.valorCentavos,
        categoriaId = oficial.categoriaId,
        confirmado = true,
      )
    }
  }

  private fun saidaARevisar(movimento: Movimento): Boolean {
    val registro = movimento.registro
    return registro.sinal == -1 &&
      !movimento.estorno &&
      !movimento.aplicacao &&
      registro.situacao !in Pendencias.SITUACOES_SEM_MOVIMENTO &&
      movimento.motivosForaDaSoma.all { it in DUVIDA_DO_AVISO } &&
      (movimento.decisao == null || movimento.natureza == NaturezaMovimento.GASTO)
  }

  /**
   * Lançamento sem categoria só aparece em limite sem filtro: com filtro, não dá para saber se
   * pertence a ele.
   */
  fun progresso(
    limite: Limite,
    lancamentos: List<LancamentoGasto>,
    categorias: List<ConfigCategoriaEntity>,
    hoje: LocalDate,
  ): ProgressoLimite {
    val ativas = categorias.filter { !it.arquivada }.map { it.id }.toSet()
    val (validas, ausentes) = limite.categorias.partition { it.id in ativas }
    val cobertas = comDescendentes(validas.map { it.id }.toSet(), categorias)

    val janela = JanelaLimite.de(limite.periodo, hoje)
    val (confirmados, aRevisar) = lancamentos
      .filter { it.data in janela }
      .filter { limite.categorias.isEmpty() || it.categoriaId in cobertas }
      .partition { it.confirmado }

    return ProgressoLimite(
      limite = limite,
      janela = janela,
      confirmadoCentavos = confirmados.sumOf { it.centavos },
      aRevisarCentavos = aRevisar.sumOf { it.centavos },
      confirmadoHojeCentavos = confirmados.filter { it.data == hoje }.sumOf { it.centavos },
      aRevisarHojeCentavos = aRevisar.filter { it.data == hoje }.sumOf { it.centavos },
      diasRestantes = janela.diasRestantes(hoje),
      metaDoDia = metaDoDia(
        limite = limite,
        gastoAteOntemCentavos = confirmados.filter { it.data < hoje }.sumOf { it.centavos },
        hoje = hoje,
      ),
      categoriasAusentes = ausentes,
    )
  }

  /**
   * Recalculada: (limite − gasto até ontem) ÷ dias restantes com hoje, até o teto. O gasto de hoje
   * não muda a meta de hoje. Fixa: o valor escolhido. Nas duas, limite consumido até ontem mostra
   * "envelope esgotado", nunca zero nem negativo. Divisões arredondam para baixo.
   */
  fun metaDoDia(limite: Limite, gastoAteOntemCentavos: Long, hoje: LocalDate): MetaDoDia? {
    if (limite.periodo != PeriodoLimite.MENSAL) return null
    val restante = limite.valorCentavos - gastoAteOntemCentavos
    return when (limite.modoMeta) {
      ModoMetaDiaria.NENHUMA -> null
      ModoMetaDiaria.FIXA ->
        if (restante <= 0L) {
          MetaDoDia.EnvelopeEsgotado
        } else {
          limite.metaFixaCentavos?.let { MetaDoDia.Valor(it) }
        }
      ModoMetaDiaria.RECALCULADA -> {
        val janela = JanelaLimite.de(limite.periodo, hoje)
        val porDia = restante / janela.diasRestantes(hoje)
        val teto = limite.tetoMetaCentesimos?.let { centesimos ->
          (limite.valorCentavos * centesimos / (100L * janela.totalDias)).coerceAtLeast(1L)
        }
        when {
          porDia <= 0L -> MetaDoDia.EnvelopeEsgotado
          teto != null -> MetaDoDia.Valor(minOf(porDia, teto))
          else -> MetaDoDia.Valor(porDia)
        }
      }
    }
  }

  fun painel(
    limites: List<Limite>,
    lancamentos: List<LancamentoGasto>,
    categorias: List<ConfigCategoriaEntity>,
    orcamento: List<ConfigOrcamentoEntity>,
    metas: List<ConfigMetaEntity>,
    hoje: LocalDate,
  ): PainelLimites {
    val (destaques, demais) = limites
      .map { progresso(it, lancamentos, categorias, hoje) }
      .partition { it.destaque }
    val porPeriodo = demais.groupBy { it.limite.periodo }
    return PainelLimites(
      destaques = destaques,
      hoje = porPeriodo[PeriodoLimite.DIARIO].orEmpty(),
      semana = porPeriodo[PeriodoLimite.SEMANAL].orEmpty(),
      mes = porPeriodo[PeriodoLimite.MENSAL].orEmpty(),
      orcamento = orcamentoRegistrado(orcamento, lancamentos, categorias, hoje),
      metas = metas.map { meta ->
        MetaPlanejada(
          meta = meta,
          limiteLocalId = limites
            .filter { it.metaDesktopId == meta.id }
            .minByOrNull { it.criadoEmMs }
            ?.id,
        )
      },
    )
  }

  /** Itens do mês de [hoje], com o gasto confirmado (oficial mais prévia fora do extrato). */
  fun orcamentoRegistrado(
    orcamento: List<ConfigOrcamentoEntity>,
    lancamentos: List<LancamentoGasto>,
    categorias: List<ConfigCategoriaEntity>,
    hoje: LocalDate,
  ): List<OrcamentoRegistrado> {
    val janela = JanelaLimite.de(PeriodoLimite.MENSAL, hoje)
    val doMes = lancamentos.filter { it.confirmado && it.data in janela }
    val itens = orcamento.filter { it.ano == hoje.year && it.mes == hoje.monthValue }
    val porId = categorias.associateBy { it.id }
    return itens.map { item ->
      val cobertas = comDescendentes(setOf(item.categoriaId), categorias)
      val categoria = porId[item.categoriaId]
      OrcamentoRegistrado(
        item = item,
        categoriaNome = categoria?.nome ?: item.itemNome,
        registradoCentavos = doMes.filter { it.categoriaId in cobertas }.sumOf { it.centavos },
        categoriaCompartilhada = itens.count { it.categoriaId == item.categoriaId } > 1,
        receita = categoria?.tipo == TIPO_RECEITA,
      )
    }
  }

  /**
   * [ids] e tudo o que está abaixo deles, em qualquer nível. Filha arquivada também conta: o gasto
   * já classificado nela continua sendo do grupo.
   */
  private fun comDescendentes(
    ids: Set<String>,
    categorias: List<ConfigCategoriaEntity>,
  ): Set<String> {
    val filhasPorPai = categorias.groupBy { it.paiId }
    val cobertas = ids.toMutableSet()
    var nivel: Collection<String> = ids
    while (nivel.isNotEmpty()) {
      // add devolve false para quem já entrou, o que também encerra um eventual ciclo.
      nivel = nivel
        .flatMap { filhasPorPai[it].orEmpty() }
        .map { it.id }
        .filter { cobertas.add(it) }
    }
    return cobertas
  }
}
