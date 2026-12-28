package com.example.avisos

import com.example.data.AlertaLimiteEntity
import com.example.domain.Limite
import com.example.domain.MetaDoDia
import com.example.domain.PeriodoLimite
import com.example.domain.ProgressoLimite
import com.example.ui.UiFormatters
import java.time.Duration
import java.time.Instant
import java.time.LocalDate
import java.time.ZonedDateTime

/** O que o limiar mede; cada série avisa por conta própria. [codigo] é o valor gravado no banco. */
enum class SerieAlerta(val codigo: String) {
  /** Confirmado do período contra o valor do limite. */
  PERIODO("periodo"),

  /** Confirmado de hoje contra a meta de hoje; só em mensal com meta por dia. */
  META_DIA("meta_dia"),
}

/** [codigo] é o valor gravado no banco. Todos contam como já tratados no período. */
enum class EstadoAlerta(val codigo: String) {
  ENVIADO("enviado"),

  /** Atingido no silêncio; espera as 8h. */
  ADIADO("adiado"),

  /** Atingido no silêncio e sem sentido de manhã; nunca é mostrado. */
  DESCARTADO("descartado"),
}

/** Uma frase do aviso. */
data class ItemAlerta(
  val limiteId: String,
  val nome: String,
  val periodo: PeriodoLimite,
  val serie: SerieAlerta,
  /** O maior limiar novo. */
  val limiar: Int,
  val gastoCentavos: Long,
  /** Valor do limite ou da meta de hoje. */
  val baseCentavos: Long,
) {
  /** Arredondado para baixo, como na tela Limites. */
  val percentual: Long get() = gastoCentavos * 100L / baseCentavos

  val estourado: Boolean get() = gastoCentavos >= baseCentavos
}

/** [itens] já na ordem de exibição, nunca vazio. */
data class AvisoLimites(val itens: List<ItemAlerta>, val audivel: Boolean)

data class DecisaoAlertas(
  /** null = nada a mostrar agora. */
  val aviso: AvisoLimites?,
  val gravar: List<AlertaLimiteEntity>,
  /** Adiados que deixaram de valer. */
  val remover: List<AlertaLimiteEntity>,
) {
  val temAdiados: Boolean get() = gravar.any { it.estado == EstadoAlerta.ADIADO.codigo }
}

/** Regras puras dos alertas de limite (etapa 3f), sem APIs do Android e sem relógio próprio. */
object RegrasAlertaLimite {

  /** Sem valor nem nome: tela bloqueada e "Ocultar valores nos avisos". */
  const val TITULO_SEM_DADOS = "Alerta de limite"

  const val MAXIMO_AUDIVEIS_POR_DIA = 3

  private const val HORA_FIM_SILENCIO = 8

  private data class Medida(
    val limite: Limite,
    val serie: SerieAlerta,
    val janelaInicio: String,
    val gastoCentavos: Long,
    val baseCentavos: Long,
    val atingidos: List<Int>,
    /** A decisão avaliada aumentou este gasto. */
    val cresceu: Boolean,
  ) {
    /** Limite diário e meta do dia não interessam na manhã seguinte. */
    val valeSoHoje: Boolean
      get() = serie == SerieAlerta.META_DIA || limite.periodo == PeriodoLimite.DIARIO

    fun mesmaSerie(alerta: AlertaLimiteEntity): Boolean =
      alerta.limiteId == limite.id &&
        alerta.serie == serie.codigo &&
        alerta.janelaInicio == janelaInicio
  }

  /**
   * Compara o progresso antes da decisão ([anteriores]) e com ela ([atuais]), os dois em [agora].
   *
   * Só avisa a série cujo gasto a decisão aumentou. Por isso, a compra de ontem não alerta o limite
   * diário nem a meta de hoje, mesmo que eles já estejam acima de um limiar. Limiar atingido sem
   * decisão (limite recém-criado ou editado) só é avisado no próximo gasto que entrar nele.
   *
   * Fora do silêncio, os adiados que ainda valem saem no mesmo aviso.
   */
  fun avaliar(
    anteriores: List<ProgressoLimite>,
    atuais: List<ProgressoLimite>,
    registrados: List<AlertaLimiteEntity>,
    agora: ZonedDateTime,
  ): DecisaoAlertas {
    val antesPorId = anteriores.associateBy { it.limite.id }
    val medidas = atuais.flatMap { medidas(it, antesPorId[it.limite.id], agora.toLocalDate()) }
    val agoraMs = agora.toInstant().toEpochMilli()

    if (RegrasAviso.horarioSilencioso(agora.hour)) {
      val gravar = medidas.flatMap { medida ->
        val estado = if (medida.valeSoHoje) EstadoAlerta.DESCARTADO else EstadoAlerta.ADIADO
        limiaresNovos(medida, registrados)
          .map { registro(medida, it, estado, agoraMs, audivel = false) }
      }
      return DecisaoAlertas(aviso = null, gravar = gravar, remover = emptyList())
    }

    // Vale só se o limite segue ativo e com alertas, no mesmo período e com o limiar atingido.
    val (adiados, vencidos) = registrados
      .filter { it.estado == EstadoAlerta.ADIADO.codigo }
      .partition { alerta ->
        medidas.any { it.mesmaSerie(alerta) && alerta.limiar in it.atingidos }
      }
    val validos = registrados - vencidos.toSet()
    val audivel = audiveisNoDia(registrados, agora) < MAXIMO_AUDIVEIS_POR_DIA

    val itens = mutableListOf<ItemAlerta>()
    val gravar = mutableListOf<AlertaLimiteEntity>()
    for (medida in medidas) {
      val limiares = limiaresNovos(medida, validos) +
        adiados.filter { medida.mesmaSerie(it) }.map { it.limiar }
      val maior = limiares.maxOrNull() ?: continue
      itens += ItemAlerta(
        limiteId = medida.limite.id,
        nome = medida.limite.nome,
        periodo = medida.limite.periodo,
        serie = medida.serie,
        limiar = maior,
        gastoCentavos = medida.gastoCentavos,
        baseCentavos = medida.baseCentavos,
      )
      gravar += limiares.map { registro(medida, it, EstadoAlerta.ENVIADO, agoraMs, audivel) }
    }
    return DecisaoAlertas(
      aviso = if (itens.isEmpty()) null else AvisoLimites(itens.sortedWith(ORDEM), audivel),
      gravar = gravar,
      remover = vencidos,
    )
  }

  /** Só os adiados: sem decisão nova, nada cresceu. */
  fun entregarAdiados(
    atuais: List<ProgressoLimite>,
    registrados: List<AlertaLimiteEntity>,
    agora: ZonedDateTime,
  ): DecisaoAlertas =
    avaliar(anteriores = atuais, atuais = atuais, registrados = registrados, agora = agora)

  /** Tempo até as próximas 8h. */
  fun atrasoAteEntregaMs(agora: ZonedDateTime): Long {
    val dia = agora.toLocalDate().plusDays(if (agora.hour < HORA_FIM_SILENCIO) 0L else 1L)
    val entrega = dia.atTime(HORA_FIM_SILENCIO, 0).atZone(agora.zone)
    return Duration.between(agora, entrega).toMillis()
  }

  /** Ex.: "Almoço passou do limite da semana: R$ 155 de R$ 150. Dia a dia: 82% da meta de hoje." */
  fun texto(itens: List<ItemAlerta>): String = itens.joinToString(" ") { "${frase(it)}." }

  private val ORDEM: Comparator<ItemAlerta> =
    compareByDescending<ItemAlerta> { it.estourado }
      .thenBy { it.periodo.ordinal }
      .thenByDescending { it.percentual }

  private fun medidas(
    atual: ProgressoLimite,
    anterior: ProgressoLimite?,
    hoje: LocalDate,
  ): List<Medida> {
    val limite = atual.limite
    if (atual.pausado || !limite.alertas) return emptyList()
    val periodo = Medida(
      limite = limite,
      serie = SerieAlerta.PERIODO,
      janelaInicio = atual.janela.inicio.toString(),
      gastoCentavos = atual.confirmadoCentavos,
      baseCentavos = limite.valorCentavos,
      atingidos = atual.limiaresAtingidos,
      cresceu = anterior != null && atual.confirmadoCentavos > anterior.confirmadoCentavos,
    )
    // Com o envelope esgotado não há meta a comparar; o alerta do período já cobre o caso.
    val meta = (atual.metaDoDia as? MetaDoDia.Valor)?.let { meta ->
      Medida(
        limite = limite,
        serie = SerieAlerta.META_DIA,
        janelaInicio = hoje.toString(),
        gastoCentavos = atual.confirmadoHojeCentavos,
        baseCentavos = meta.centavos,
        atingidos = limite.limiares.filter {
          atual.confirmadoHojeCentavos * 100L >= meta.centavos * it
        },
        cresceu = anterior != null &&
          atual.confirmadoHojeCentavos > anterior.confirmadoHojeCentavos,
      )
    }
    return listOfNotNull(periodo, meta)
  }

  /** Abaixo do maior já tratado nada é novo, nem um limiar incluído depois na lista. */
  private fun limiaresNovos(medida: Medida, registrados: List<AlertaLimiteEntity>): List<Int> {
    if (!medida.cresceu) return emptyList()
    val maiorTratado = registrados.filter { medida.mesmaSerie(it) }.maxOfOrNull { it.limiar } ?: 0
    return medida.atingidos.filter { it > maiorTratado }
  }

  private fun registro(
    medida: Medida,
    limiar: Int,
    estado: EstadoAlerta,
    agoraMs: Long,
    audivel: Boolean,
  ) = AlertaLimiteEntity(
    limiteId = medida.limite.id,
    serie = medida.serie.codigo,
    janelaInicio = medida.janelaInicio,
    limiar = limiar,
    estado = estado.codigo,
    enviadoEmMs = agoraMs,
    audivel = audivel,
  )

  /** As linhas de um mesmo aviso têm a mesma hora: conta avisos, não limiares. */
  private fun audiveisNoDia(registrados: List<AlertaLimiteEntity>, agora: ZonedDateTime): Int =
    registrados
      .filter { it.audivel }
      .map { it.enviadoEmMs }
      .distinct()
      .count { Instant.ofEpochMilli(it).atZone(agora.zone).toLocalDate() == agora.toLocalDate() }

  private fun frase(item: ItemAlerta): String {
    val valores = "${reais(item.gastoCentavos)} de ${reais(item.baseCentavos)}"
    val meta = item.serie == SerieAlerta.META_DIA
    val doPeriodo = when (item.periodo) {
      PeriodoLimite.DIARIO -> "do dia"
      PeriodoLimite.SEMANAL -> "da semana"
      PeriodoLimite.MENSAL -> "do mês"
    }
    return when {
      item.gastoCentavos > item.baseCentavos ->
        "${item.nome} passou ${if (meta) "da meta de hoje" else "do limite $doPeriodo"}: $valores"
      item.estourado ->
        "${item.nome} chegou ${if (meta) "à meta de hoje" else "ao limite $doPeriodo"}: $valores"
      else ->
        "${item.nome}: ${item.percentual}% ${if (meta) "da meta de hoje" else "do limite $doPeriodo"}"
    }
  }

  /** Sem centavos quando o valor é redondo. */
  internal fun reais(centavos: Long): String =
    UiFormatters.formatarCentavos(centavos, "BRL", sinal = null).removeSuffix(",00")
}
