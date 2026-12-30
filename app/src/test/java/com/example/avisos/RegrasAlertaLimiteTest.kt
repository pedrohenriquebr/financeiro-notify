package com.example.avisos

import com.example.data.AlertaLimiteEntity
import com.example.domain.CalculoLimites
import com.example.domain.LancamentoGasto
import com.example.domain.Limite
import com.example.domain.ModoMetaDiaria
import com.example.domain.PeriodoLimite
import com.example.domain.ProgressoLimite
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Test
import java.time.Duration
import java.time.LocalDate
import java.time.ZoneOffset
import java.time.ZonedDateTime

/** Regras dos alertas de limite com dados FICTICIOS; cada decisão guarda o estado para a próxima. */
class RegrasAlertaLimiteTest {

  private val zona = ZoneOffset.ofHours(-3)

  /** Terça-feira. */
  private val hoje = LocalDate.of(2030, 1, 15)
  private val ontem = hoje.minusDays(1)
  private val amanha = hoje.plusDays(1)

  private var limites = emptyList<Limite>()
  private val lancamentos = mutableListOf<LancamentoGasto>()
  private var registrados = emptyList<AlertaLimiteEntity>()

  // Limiares e repetição

  @Test
  fun `cruzar 80 e depois 100 avisa um de cada vez`() {
    limites = listOf(limite(PeriodoLimite.SEMANAL))

    assertEquals(listOf(80), limiares(decidir(8_000L)))
    assertNull(decidir(1_000L).aviso)
    assertEquals(listOf(100), limiares(decidir(1_000L)))
    assertNull(decidir(5_000L).aviso)
  }

  @Test
  fun `salto direto avisa so o maior e conta os menores como enviados`() {
    limites = listOf(limite(PeriodoLimite.SEMANAL))

    val decisao = decidir(12_000L)

    assertEquals(listOf(100), limiares(decisao))
    assertEquals(listOf(80, 100), decisao.gravar.map { it.limiar })
    assertEquals(setOf("enviado"), decisao.gravar.map { it.estado }.toSet())
    assertNull(decidir(1_000L).aviso)
  }

  @Test
  fun `cair abaixo e voltar a cruzar no mesmo periodo nao repete`() {
    limites = listOf(limite(PeriodoLimite.SEMANAL))
    decidir(8_000L)

    assertNull(decidir(-5_000L).aviso)
    assertNull(decidir(5_000L).aviso)
  }

  @Test
  fun `periodo novo volta a alertar`() {
    limites = listOf(limite(PeriodoLimite.SEMANAL))
    val outraSemana = hoje.plusWeeks(1)

    assertEquals(listOf(80), limiares(decidir(8_000L)))
    assertEquals(
      listOf(80),
      limiares(decidir(8_000L, data = outraSemana, agora = instante(12, outraSemana))),
    )
  }

  @Test
  fun `limiares personalizados`() {
    limites = listOf(limite(PeriodoLimite.SEMANAL).copy(limiares = listOf(100)))
    assertNull(decidir(9_000L).aviso)
    assertEquals(listOf(100), limiares(decidir(1_000L)))

    reiniciar()
    limites = listOf(limite(PeriodoLimite.SEMANAL).copy(limiares = listOf(50, 80, 100)))
    assertEquals(listOf(50), limiares(decidir(5_000L)))
    assertEquals(listOf(80), limiares(decidir(3_000L)))
    assertEquals(listOf(100), limiares(decidir(2_000L)))
  }

  @Test
  fun `pausado, alertas desligados e gasto a revisar nao alertam`() {
    limites = listOf(
      limite(PeriodoLimite.SEMANAL, "pausado").copy(ativo = false),
      limite(PeriodoLimite.SEMANAL, "desligado").copy(alertas = false),
    )
    val desligados = decidir(12_000L)
    assertNull(desligados.aviso)
    assertEquals(emptyList<AlertaLimiteEntity>(), desligados.gravar)

    reiniciar()
    limites = listOf(limite(PeriodoLimite.SEMANAL))
    assertNull(decidir(12_000L, confirmado = false).aviso)
  }

  @Test
  fun `79,9 por cento nao alerta e 80 alerta`() {
    limites = listOf(limite(PeriodoLimite.SEMANAL))

    assertNull(decidir(7_999L).aviso)
    assertEquals(listOf(80), limiares(decidir(1L)))
  }

  @Test
  fun `gasto que chegou sem decisao alerta na avaliacao e nao repete`() {
    lancamentos += gasto(32_300L, hoje)
    limites = listOf(limite(PeriodoLimite.SEMANAL))

    val primeira = entregar(instante(12))

    assertEquals(listOf(100), limiares(primeira))
    assertEquals(listOf(80, 100), primeira.gravar.map { it.limiar })
    assertNull(entregar(instante(13)).aviso)
  }

  @Test
  fun `primeira avaliacao mostra so o estourado e marca o resto em silencio`() {
    lancamentos += gasto(9_000L, hoje)
    limites = listOf(
      limite(PeriodoLimite.SEMANAL, "estourado", valor = 3_000L),
      limite(PeriodoLimite.SEMANAL, "outro", valor = 4_000L),
      limite(PeriodoLimite.SEMANAL, "perto"),
    )

    val decisao = RegrasAlertaLimite.avaliar(
      atuais = progressos(instante(12)),
      registrados = emptyList(),
      agora = instante(12),
      inicial = true,
    )
    aplicar(decisao)

    assertEquals(listOf("estourado", "outro"), decisao.aviso?.itens?.map { it.limiteId })
    assertEquals(false, decisao.gravar.single { it.limiteId == "perto" }.audivel)
    assertNull(entregar(instante(13)).aviso)
  }

  // Meta do dia

  @Test
  fun `meta do dia e envelope mensal sao series distintas`() {
    limites = listOf(mensalComMeta(valor = 100_000L, meta = 10_000L))

    assertEquals(listOf(SerieAlerta.META_DIA to 80), series(decidir(8_000L)))
    assertEquals(
      listOf(SerieAlerta.META_DIA to 100, SerieAlerta.PERIODO to 80),
      series(decidir(72_000L)),
    )
    // Dia novo: só a meta recomeça.
    assertEquals(
      listOf(SerieAlerta.META_DIA to 80),
      series(decidir(8_000L, data = amanha, agora = instante(12, amanha))),
    )
  }

  @Test
  fun `meta recalculada usa o valor de hoje`() {
    // Restam 17 dias em janeiro: 10.000 por dia.
    limites = listOf(
      limite(PeriodoLimite.MENSAL, valor = 170_000L)
        .copy(modoMeta = ModoMetaDiaria.RECALCULADA, tetoMetaCentesimos = null)
    )

    val item = decidir(8_000L).aviso!!.itens.single()

    assertEquals(SerieAlerta.META_DIA, item.serie)
    assertEquals(10_000L, item.baseCentavos)
    assertEquals(80, item.limiar)
  }

  @Test
  fun `compra de ontem nao entra no diario nem na meta de hoje mas entra na semana e no mes`() {
    limites = listOf(
      limite(PeriodoLimite.DIARIO, "dia"),
      limite(PeriodoLimite.SEMANAL, "semana"),
      mensalComMeta(valor = 10_000L, meta = 5_000L),
    )

    val itens = decidir(8_000L, data = ontem).aviso!!.itens

    assertEquals(listOf("semana", "mes"), itens.map { it.limiteId })
    assertEquals(setOf(SerieAlerta.PERIODO), itens.map { it.serie }.toSet())
  }

  // Teto de avisos com som

  @Test
  fun `quarto alerta do dia sai em silencio e o dia seguinte volta a ter som`() {
    limites = listOf(
      limite(PeriodoLimite.SEMANAL).copy(limiares = listOf(20, 40, 60, 80, 100))
    )

    val doDia = (9..12).map { decidir(2_000L, agora = instante(it)).aviso?.audivel }

    assertEquals(listOf(true, true, true, false), doDia)
    assertEquals(
      true,
      decidir(2_000L, data = amanha, agora = instante(9, amanha)).aviso?.audivel,
    )
  }

  @Test
  fun `aviso agrupado conta uma vez no teto`() {
    limites = listOf(
      limite(PeriodoLimite.DIARIO, "dia").copy(limiares = listOf(20, 40, 60)),
      limite(PeriodoLimite.SEMANAL, "semana").copy(limiares = listOf(20, 40, 60)),
    )

    val audiveis = (9..11).map { decidir(2_000L, agora = instante(it)).aviso?.audivel }

    assertEquals(listOf(true, true, true), audiveis)
  }

  // Silêncio

  @Test
  fun `no silencio diario e meta sao descartados e semana e mes saem as 8h`() {
    limites = listOf(
      limite(PeriodoLimite.DIARIO, "dia"),
      limite(PeriodoLimite.SEMANAL, "semana"),
      mensalComMeta(valor = 10_000L, meta = 10_000L),
    )

    val noite = decidir(8_000L, agora = instante(23))

    assertNull(noite.aviso)
    assertEquals(
      setOf(
        Triple("dia", "periodo", "descartado"),
        Triple("semana", "periodo", "adiado"),
        Triple("mes", "periodo", "adiado"),
        Triple("mes", "meta_dia", "descartado"),
      ),
      noite.gravar.map { Triple(it.limiteId, it.serie, it.estado) }.toSet(),
    )

    val manha = entregar(instante(8, amanha))
    assertEquals(listOf("semana", "mes"), manha.aviso?.itens?.map { it.limiteId })
    assertEquals(true, manha.aviso?.audivel)
    assertNull(entregar(instante(9, amanha)).aviso)
  }

  @Test
  fun `descartado de madrugada nao repete de manha`() {
    limites = listOf(limite(PeriodoLimite.DIARIO))

    assertNull(decidir(8_000L, agora = instante(1)).aviso)
    assertNull(decidir(500L, agora = instante(9)).aviso)
    assertEquals(listOf(100), limiares(decidir(1_500L, agora = instante(10))))
  }

  @Test
  fun `adiado que deixou de valer e descartado sem aviso`() {
    val base = limite(PeriodoLimite.SEMANAL)
    val mudancas = listOf<() -> Unit>(
      { lancamentos += gasto(-5_000L, hoje) },
      { limites = listOf(base.copy(ativo = false)) },
      { limites = listOf(base.copy(alertas = false)) },
      { limites = emptyList() },
    )
    for (mudar in mudancas) {
      reiniciar()
      limites = listOf(base)
      decidir(8_000L, agora = instante(23))
      mudar()

      val manha = entregar(instante(8, amanha))

      assertNull(manha.aviso)
      assertEquals(1, manha.remover.size)
      assertEquals(emptyList<AlertaLimiteEntity>(), registrados)
    }
  }

  @Test
  fun `adiado de uma semana que ja acabou nao sai`() {
    val domingo = LocalDate.of(2030, 1, 20)
    limites = listOf(limite(PeriodoLimite.SEMANAL))
    decidir(8_000L, data = domingo, agora = instante(23, domingo))

    assertNull(entregar(instante(8, domingo.plusDays(1))).aviso)
  }

  @Test
  fun `adiado sai junto com a primeira decisao da manha`() {
    limites = listOf(limite(PeriodoLimite.SEMANAL))
    decidir(8_000L, agora = instante(23))

    val manha = decidir(2_000L, data = amanha, agora = instante(8, amanha))

    assertEquals(listOf(100), limiares(manha))
    assertEquals(setOf("enviado"), registrados.map { it.estado }.toSet())
    assertNull(entregar(instante(9, amanha)).aviso)
  }

  @Test
  fun `entrega durante o silencio nao mostra nada`() {
    limites = listOf(limite(PeriodoLimite.SEMANAL))
    decidir(8_000L, agora = instante(23))

    assertNull(entregar(instante(7, amanha)).aviso)
    assertNotNull(entregar(instante(8, amanha)).aviso)
  }

  @Test
  fun `atraso vai ate as proximas 8h`() {
    fun horas(agora: ZonedDateTime) =
      Duration.ofMillis(RegrasAlertaLimite.atrasoAteEntregaMs(agora)).toHours()

    assertEquals(10L, horas(instante(22)))
    assertEquals(8L, horas(instante(0)))
    assertEquals(1L, horas(instante(7)))
  }

  // Agrupamento e texto

  @Test
  fun `agrupa com estourados primeiro e depois o periodo mais curto`() {
    limites = listOf(
      limite(PeriodoLimite.MENSAL, "mes", valor = 10_000L),
      limite(PeriodoLimite.DIARIO, "dia", valor = 19_000L),
      limite(PeriodoLimite.SEMANAL, "semana", valor = 12_000L),
    )

    assertEquals(
      listOf("semana", "mes", "dia"),
      decidir(15_500L).aviso?.itens?.map { it.limiteId },
    )
  }

  @Test
  fun `texto do aviso agrupado`() {
    limites = listOf(
      mensalComMeta(valor = 1_000_000L, meta = 18_900L).copy(nome = "Dia a dia"),
      limite(PeriodoLimite.SEMANAL, valor = 15_000L).copy(nome = "Almoço fora"),
    )

    assertEquals(
      "Almoço fora passou do limite da semana: R$ 155 de R$ 150. " +
        "Dia a dia: 82% da meta de hoje.",
      RegrasAlertaLimite.texto(decidir(15_500L).aviso!!.itens),
    )
  }

  @Test
  fun `texto de limite exatamente atingido mostra centavos quando ha`() {
    limites = listOf(limite(PeriodoLimite.DIARIO, valor = 1_050L).copy(nome = "Café"))

    assertEquals(
      "Café chegou ao limite do dia: R$ 10,50 de R$ 10,50.",
      RegrasAlertaLimite.texto(decidir(1_050L).aviso!!.itens),
    )
  }

  private fun decidir(
    centavos: Long,
    data: LocalDate = hoje,
    agora: ZonedDateTime = instante(12),
    confirmado: Boolean = true,
  ): DecisaoAlertas {
    lancamentos += gasto(centavos, data).copy(confirmado = confirmado)
    return entregar(agora)
  }

  private fun entregar(agora: ZonedDateTime): DecisaoAlertas =
    RegrasAlertaLimite.avaliar(progressos(agora), registrados, agora).also { aplicar(it) }

  /** O mesmo que AlertasLimiteDao.aplicar, sem a limpeza. */
  private fun aplicar(decisao: DecisaoAlertas) {
    fun chave(alerta: AlertaLimiteEntity) =
      listOf(alerta.limiteId, alerta.serie, alerta.janelaInicio, alerta.limiar)

    val substituidos = (decisao.remover + decisao.gravar).map { chave(it) }.toSet()
    registrados = registrados.filter { chave(it) !in substituidos } + decisao.gravar
  }

  private fun reiniciar() {
    lancamentos.clear()
    registrados = emptyList()
  }

  private fun progressos(agora: ZonedDateTime): List<ProgressoLimite> =
    limites.map {
      CalculoLimites.progresso(it, lancamentos.toList(), emptyList(), agora.toLocalDate())
    }

  private fun limiares(decisao: DecisaoAlertas) = decisao.aviso?.itens?.map { it.limiar }

  private fun series(decisao: DecisaoAlertas) = decisao.aviso?.itens?.map { it.serie to it.limiar }

  private fun instante(hora: Int, data: LocalDate = hoje): ZonedDateTime =
    data.atTime(hora, 0).atZone(zona)

  private fun gasto(centavos: Long, data: LocalDate) =
    LancamentoGasto(data = data, centavos = centavos, categoriaId = null, confirmado = true)

  private fun limite(periodo: PeriodoLimite, id: String = "limite", valor: Long = 10_000L) =
    Limite(id = id, nome = "Limite fictício", periodo = periodo, valorCentavos = valor)

  private fun mensalComMeta(valor: Long, meta: Long) =
    limite(PeriodoLimite.MENSAL, "mes", valor)
      .copy(modoMeta = ModoMetaDiaria.FIXA, metaFixaCentavos = meta)
}
