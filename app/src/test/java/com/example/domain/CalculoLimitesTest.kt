package com.example.domain

import com.example.data.ConfigCategoriaEntity
import com.example.data.ConfigMetaEntity
import com.example.data.ConfigOrcamentoEntity
import com.example.data.EstadoTransacaoEntity
import com.example.data.EventoDecisaoEntity
import com.example.data.NotificationRecordEntity
import com.example.domain.DadosFicticios.classificado
import com.example.domain.DadosFicticios.ignorado
import com.example.domain.DadosFicticios.registro
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.time.LocalDate
import java.time.ZoneOffset

/** Regras dos limites com dados FICTICIOS. */
class CalculoLimitesTest {

  private val zona = ZoneOffset.ofHours(-3)

  /** Terça-feira. */
  private val hoje = LocalDate.of(2030, 1, 15)

  private val categorias = listOf(
    categoria("alim", "Alimentação"),
    categoria("cafe", "Café", pai = "alim"),
    categoria("padaria", "Padaria", pai = "cafe"),
    categoria("transporte", "Transporte"),
    categoria("antiga", "Antiga", arquivada = true),
    categoria("salario", "Salário", tipo = "receita"),
  )

  // Janelas

  @Test
  fun `semana vai de segunda a domingo e cruza o mes`() {
    val janela = JanelaLimite.de(PeriodoLimite.SEMANAL, LocalDate.of(2030, 2, 1))

    assertEquals(JanelaLimite(LocalDate.of(2030, 1, 28), LocalDate.of(2030, 2, 3)), janela)
    assertEquals(3, janela.diasRestantes(LocalDate.of(2030, 2, 1)))
  }

  @Test
  fun `segunda e domingo pertencem a mesma semana`() {
    val esperada = JanelaLimite(LocalDate.of(2030, 1, 14), LocalDate.of(2030, 1, 20))

    assertEquals(esperada, JanelaLimite.de(PeriodoLimite.SEMANAL, LocalDate.of(2030, 1, 14)))
    assertEquals(esperada, JanelaLimite.de(PeriodoLimite.SEMANAL, LocalDate.of(2030, 1, 20)))
  }

  @Test
  fun `mes vai do dia 1 ao ultimo dia e conta hoje nos restantes`() {
    val janela = JanelaLimite.de(PeriodoLimite.MENSAL, LocalDate.of(2028, 2, 10))

    assertEquals(JanelaLimite(LocalDate.of(2028, 2, 1), LocalDate.of(2028, 2, 29)), janela)
    assertEquals(29, janela.totalDias)
    assertEquals(20, janela.diasRestantes(LocalDate.of(2028, 2, 10)))
    assertEquals(1, janela.diasRestantes(LocalDate.of(2028, 2, 29)))
  }

  @Test
  fun `diario conta so hoje no fuso informado`() {
    val registros = listOf(
      registro("inicio", quandoMs = em(hoje, hora = 0), valor = 100L),
      registro("fim", quandoMs = em(hoje, hora = 23), valor = 200L),
      registro("ontem", quandoMs = em(hoje.minusDays(1), hora = 23), valor = 400L),
      registro("amanha", quandoMs = em(hoje.plusDays(1), hora = 0), valor = 800L),
    )

    val progresso = progresso(limite(PeriodoLimite.DIARIO), registros, registros.map { gasto(it) })

    assertEquals(300L, progresso.confirmadoCentavos)
    assertEquals(1, progresso.diasRestantes)
  }

  @Test
  fun `limite semanal nao zera na virada do mes`() {
    val registros = listOf(
      registro("janeiro", quandoMs = em(LocalDate.of(2030, 1, 29)), valor = 1_000L),
      registro("fevereiro", quandoMs = em(LocalDate.of(2030, 2, 1)), valor = 500L),
      registro("semana-anterior", quandoMs = em(LocalDate.of(2030, 1, 27)), valor = 9_000L),
    )
    val decisoes = registros.map { gasto(it) }
    val hoje = LocalDate.of(2030, 2, 1)

    assertEquals(
      1_500L,
      progresso(limite(PeriodoLimite.SEMANAL), registros, decisoes, hoje = hoje).confirmadoCentavos,
    )
    assertEquals(
      500L,
      progresso(limite(PeriodoLimite.MENSAL), registros, decisoes, hoje = hoje).confirmadoCentavos,
    )
  }

  // O que conta

  @Test
  fun `so gasto confirmado conta`() {
    val registros = NaturezaMovimento.entries.map { registro(it.codigo, quandoMs = em(hoje)) } +
      registro("ignorado", quandoMs = em(hoje))
    val decisoes = NaturezaMovimento.entries.mapIndexed { indice, natureza ->
      classificado(registros[indice], natureza)
    } + ignorado(registros.last())

    val progresso = progresso(limite(), registros, decisoes)

    assertEquals(1_000L, progresso.confirmadoCentavos)
    assertEquals(0L, progresso.aRevisarCentavos)
  }

  @Test
  fun `estorno confirmado como gasto subtrai`() {
    val compra = registro("compra", quandoMs = em(hoje), valor = 5_000L)
    val estorno =
      registro("estorno", quandoMs = em(hoje), valor = 2_000L, sinal = 1, tipo = "estorno")

    val progresso = progresso(limite(), listOf(compra, estorno), listOf(gasto(compra), gasto(estorno)))

    assertEquals(3_000L, progresso.confirmadoCentavos)
  }

  @Test
  fun `estornos acima dos gastos nao deixam percentual negativo`() {
    val estorno = registro("estorno", quandoMs = em(hoje), sinal = 1, tipo = "estorno")

    val progresso = progresso(limite(), listOf(estorno), listOf(gasto(estorno)))

    assertEquals(-1_000L, progresso.confirmadoCentavos)
    assertEquals(0, progresso.percentual)
  }

  @Test
  fun `aviso repetido conta uma vez`() {
    val primeiro = registro("a", chave = "mesma", quandoMs = em(hoje))
    val repetido = registro("b", chave = "mesma", quandoMs = em(hoje) + 60_000L)

    val progresso = progresso(limite(), listOf(primeiro, repetido), listOf(gasto(primeiro)))

    assertEquals(1_000L, progresso.confirmadoCentavos)
  }

  @Test
  fun `a mesma compra conta em varios limites`() {
    val compra = registro("compra", quandoMs = em(hoje))
    val lancamentos = lancamentos(listOf(compra), listOf(gasto(compra, "cafe")))

    val painel = painel(
      listOf(
        limite(PeriodoLimite.DIARIO, id = "dia"),
        limite(PeriodoLimite.SEMANAL, id = "semana", categorias = listOf("cafe")),
      ),
      lancamentos,
    )

    assertEquals(listOf(1_000L), painel.hoje.map { it.confirmadoCentavos })
    assertEquals(listOf(1_000L), painel.semana.map { it.confirmadoCentavos })
  }

  @Test
  fun `gasto vinculado ao extrato continua confirmado pelo oficial e nao muda a meta`() {
    val compra = registro("compra", quandoMs = em(LocalDate.of(2030, 4, 5)), valor = 70_000L)
    val decisoes = listOf(gasto(compra, "cafe"))
    val limite = diaADia.copy(categorias = listOf(CategoriaLimite("cafe", "Café")))

    val antes = progresso(limite, listOf(compra), decisoes, hoje = dia11)
    val depois = progresso(
      limite,
      listOf(compra),
      decisoes,
      vinculados = grupos(compra),
      hoje = dia11,
      oficiais = listOf(
        oficial("tx-compra", data = LocalDate.of(2030, 4, 5), valor = -70_000L, categoriaId = "cafe"),
      ),
    )

    // Uma vez só: a prévia vinculada sai e quem conta é a transação oficial.
    assertEquals(70_000L, depois.confirmadoCentavos)
    assertEquals(0L, depois.aRevisarCentavos)
    assertEquals(MetaDoDia.Valor(5_500L), depois.metaDoDia)
    assertEquals(antes, depois)
  }

  @Test
  fun `vinculado sem decisao de gasto conta pelo oficial e nao fica a revisar`() {
    val pendente = registro("pendente", quandoMs = em(hoje))
    val transferencia = registro("transferencia", quandoMs = em(hoje))
    val descartado = registro("descartado", quandoMs = em(hoje))

    val progresso = progresso(
      limite(),
      listOf(pendente, transferencia, descartado),
      listOf(
        classificado(transferencia, NaturezaMovimento.TRANSFERENCIA_PROPRIA),
        ignorado(descartado),
      ),
      vinculados = grupos(pendente, transferencia, descartado),
      oficiais = listOf(
        oficial("tx-pendente", categoriaId = "cafe"),
        oficial("tx-transferencia", transferencia = true),
        oficial("tx-descartado", categoriaId = "cafe"),
      ),
    )

    // As duas oficiais de despesa contam; a transferência oficial, não.
    assertEquals(2_000L, progresso.confirmadoCentavos)
    assertEquals(0L, progresso.aRevisarCentavos)
  }

  @Test
  fun `estorno vinculado abate pelo oficial`() {
    val compra = registro("compra", quandoMs = em(hoje), valor = 5_000L)
    val estorno =
      registro("estorno", quandoMs = em(hoje), valor = 2_000L, sinal = 1, tipo = "estorno")

    val progresso = progresso(
      limite(),
      listOf(compra, estorno),
      listOf(gasto(compra, "cafe"), gasto(estorno, "cafe")),
      vinculados = grupos(compra, estorno),
      oficiais = listOf(
        oficial("tx-compra", valor = -5_000L, categoriaId = "cafe"),
        oficial("tx-estorno", valor = 2_000L, categoriaId = "cafe"),
      ),
    )

    assertEquals(3_000L, progresso.confirmadoCentavos)
    assertEquals(0L, progresso.aRevisarCentavos)
  }

  @Test
  fun `vinculado com outro motivo fora da soma conta so pelo oficial`() {
    val duvidoso = registro("duvidoso", quandoMs = em(hoje), revisar = true)
    val primeiro = registro("a", chave = "mesma", quandoMs = em(hoje))
    val repetido = registro("b", chave = "mesma", quandoMs = em(hoje) + 60_000L)

    val progresso = progresso(
      limite(),
      listOf(duvidoso, primeiro, repetido),
      listOf(gasto(duvidoso), gasto(primeiro)),
      vinculados = grupos(duvidoso, primeiro),
      oficiais = listOf(oficial("tx-duvidoso"), oficial("tx-compra")),
    )

    // As duas oficiais, uma vez cada; o aviso repetido não duplica a compra.
    assertEquals(2_000L, progresso.confirmadoCentavos)
    assertEquals(0L, progresso.aRevisarCentavos)
  }

  // Transações oficiais

  @Test
  fun `oficial sozinha move a barra nos tres periodos e atinge o limiar`() {
    val oficiais = listOf(oficial("tx", valor = -8_000L, categoriaId = "padaria"))

    for (periodo in PeriodoLimite.entries) {
      val progresso = progresso(
        limite(periodo, valor = 10_000L, categorias = listOf("alim")),
        emptyList(),
        emptyList(),
        oficiais = oficiais,
      )

      // Padaria está abaixo de Alimentação: o grupo do limite cobre a oficial.
      assertEquals(periodo.name, 8_000L, progresso.confirmadoCentavos)
      assertEquals(periodo.name, 80, progresso.percentual)
      assertEquals(periodo.name, listOf(80), progresso.limiaresAtingidos)
      assertEquals(periodo.name, 8_000L, progresso.confirmadoHojeCentavos)
    }
  }

  @Test
  fun `previa vinculada e oficial contam uma vez e vale a categoria do oficial`() {
    val compra = registro("compra", quandoMs = em(hoje))
    val registros = listOf(compra)
    val decisoes = listOf(gasto(compra, "cafe"))
    val vinculados = grupos(compra)
    val oficiais = listOf(oficial("tx", categoriaId = "transporte"))

    assertEquals(
      0L,
      progresso(limite(categorias = listOf("cafe")), registros, decisoes, vinculados, oficiais = oficiais)
        .confirmadoCentavos,
    )
    assertEquals(
      1_000L,
      progresso(
        limite(categorias = listOf("transporte")),
        registros,
        decisoes,
        vinculados,
        oficiais = oficiais,
      ).confirmadoCentavos,
    )
    assertEquals(
      1_000L,
      progresso(limite(), registros, decisoes, vinculados, oficiais = oficiais).confirmadoCentavos,
    )
  }

  @Test
  fun `previa nao vinculada conta junto da oficial`() {
    val compra = registro("compra", quandoMs = em(hoje))

    val progresso = progresso(
      limite(categorias = listOf("cafe")),
      listOf(compra),
      listOf(gasto(compra, "cafe")),
      oficiais = listOf(oficial("tx-outra", valor = -2_500L, categoriaId = "cafe")),
    )

    assertEquals(3_500L, progresso.confirmadoCentavos)
  }

  @Test
  fun `oficial fora da janela ou da categoria nao conta`() {
    val oficiais = listOf(
      oficial("tx-mes-passado", data = LocalDate.of(2029, 12, 31), valor = -9_000L, categoriaId = "cafe"),
      oficial("tx-ontem", data = hoje.minusDays(1), valor = -9_000L, categoriaId = "cafe"),
      oficial("tx-outra-categoria", valor = -9_000L, categoriaId = "transporte"),
      oficial("tx-hoje", categoriaId = "cafe"),
    )

    // Mensal de café: ontem ainda é janeiro e conta; dezembro e transporte, não.
    assertEquals(
      10_000L,
      progresso(limite(categorias = listOf("cafe")), emptyList(), emptyList(), oficiais = oficiais)
        .confirmadoCentavos,
    )
    // Diário de café: só a de hoje.
    assertEquals(
      1_000L,
      progresso(
        limite(PeriodoLimite.DIARIO, categorias = listOf("cafe")),
        emptyList(),
        emptyList(),
        oficiais = oficiais,
      ).confirmadoCentavos,
    )
  }

  @Test
  fun `oficial receita transferencia e entrada sem categoria nao contam`() {
    val oficiais = listOf(
      oficial("tx-salario", valor = 500_000L, categoriaId = "salario"),
      oficial("tx-transferencia", valor = -3_000L, transferencia = true),
      oficial("tx-entrada", valor = 2_000L),
      oficial("tx-sem-categoria", valor = -700L),
      oficial("tx-compra", valor = -4_000L, categoriaId = "cafe"),
      oficial("tx-estorno", valor = 500L, categoriaId = "cafe"),
    )

    // Saída sem categoria conta no limite sem filtro; estorno em despesa abate.
    assertEquals(
      4_200L,
      progresso(limite(), emptyList(), emptyList(), oficiais = oficiais).confirmadoCentavos,
    )
    assertEquals(
      3_500L,
      progresso(limite(categorias = listOf("cafe")), emptyList(), emptyList(), oficiais = oficiais)
        .confirmadoCentavos,
    )
  }

  // Pendentes

  @Test
  fun `pendente sem categoria so aparece em limite sem filtro`() {
    val confirmada = registro("confirmada", quandoMs = em(hoje), valor = 3_000L)
    val pendente = registro("pendente", quandoMs = em(hoje), valor = 700L)
    val registros = listOf(confirmada, pendente)
    val decisoes = listOf(gasto(confirmada, "cafe"))

    val semFiltro = progresso(limite(), registros, decisoes)
    assertEquals(3_000L, semFiltro.confirmadoCentavos)
    assertEquals(700L, semFiltro.aRevisarCentavos)

    val comFiltro = progresso(limite(categorias = listOf("cafe")), registros, decisoes)
    assertEquals(3_000L, comFiltro.confirmadoCentavos)
    assertEquals(0L, comFiltro.aRevisarCentavos)
  }

  @Test
  fun `gasto classificado em aviso duvidoso fica a revisar na sua categoria`() {
    val duvidoso = registro("duvidoso", quandoMs = em(hoje), revisar = true)
    val decisoes = listOf(gasto(duvidoso, "cafe"))

    val cafe = progresso(limite(categorias = listOf("cafe")), listOf(duvidoso), decisoes)
    assertEquals(0L, cafe.confirmadoCentavos)
    assertEquals(1_000L, cafe.aRevisarCentavos)

    val transporte = progresso(limite(categorias = listOf("transporte")), listOf(duvidoso), decisoes)
    assertEquals(0L, transporte.aRevisarCentavos)
  }

  @Test
  fun `versoes do mesmo aviso nao somam duas vezes no a revisar`() {
    val rascunho = registro("rascunho", chave = "mesma", quandoMs = em(hoje), revisar = true)
    val outroRascunho =
      registro("outro", chave = "mesma", quandoMs = em(hoje) + 1_000L, revisar = true)
    val efetivado = registro("efetivado", chave = "mesma", quandoMs = em(hoje) + 2_000L)

    assertEquals(
      1_000L,
      progresso(limite(), listOf(rascunho, outroRascunho), emptyList()).aRevisarCentavos,
    )
    assertEquals(
      1_000L,
      progresso(limite(), listOf(rascunho, outroRascunho, efetivado), emptyList()).aRevisarCentavos,
    )
  }

  @Test
  fun `entrada estorno aplicacao e negada sem decisao nao sao a revisar`() {
    val registros = listOf(
      registro("entrada", quandoMs = em(hoje), sinal = 1, tipo = "pix_recebido"),
      registro("estorno", quandoMs = em(hoje), sinal = 1, tipo = "estorno"),
      registro("aplicacao", quandoMs = em(hoje), tipo = "aplicacao"),
      registro("negada", quandoMs = em(hoje), situacao = "negada", revisar = true),
      registro("agendada", quandoMs = em(hoje), situacao = "agendada"),
    )

    assertEquals(0L, progresso(limite(), registros, emptyList()).aRevisarCentavos)
  }

  // Categorias

  @Test
  fun `grupo escolhido inclui filhas de qualquer nivel`() {
    val registros = listOf("alim", "cafe", "padaria", "transporte")
      .map { registro(it, quandoMs = em(hoje)) }
    val decisoes = registros.map { gasto(it, it.id) }

    assertEquals(
      3_000L,
      progresso(limite(categorias = listOf("alim")), registros, decisoes).confirmadoCentavos,
    )
    assertEquals(
      2_000L,
      progresso(limite(categorias = listOf("cafe")), registros, decisoes).confirmadoCentavos,
    )
    // Pai e filha escolhidos juntos não contam em dobro.
    assertEquals(
      3_000L,
      progresso(limite(categorias = listOf("alim", "cafe")), registros, decisoes).confirmadoCentavos,
    )
    assertEquals(4_000L, progresso(limite(), registros, decisoes).confirmadoCentavos)
  }

  @Test
  fun `limite sem categorias conta gasto sem categoria`() {
    val compra = registro("compra", quandoMs = em(hoje))

    assertEquals(
      1_000L,
      progresso(limite(), listOf(compra), listOf(gasto(compra))).confirmadoCentavos,
    )
    assertEquals(
      0L,
      progresso(limite(categorias = listOf("cafe")), listOf(compra), listOf(gasto(compra)))
        .confirmadoCentavos,
    )
  }

  @Test
  fun `categoria arquivada ou removida conta zero e gera aviso`() {
    val registros = listOf("antiga", "removida", "cafe").map { registro(it, quandoMs = em(hoje)) }
    val decisoes = registros.map { gasto(it, it.id) }

    val parcial =
      progresso(limite(categorias = listOf("antiga", "removida", "cafe")), registros, decisoes)
    assertEquals(1_000L, parcial.confirmadoCentavos)
    assertEquals(listOf("antiga", "removida"), parcial.categoriasAusentes.map { it.id })
    assertFalse(parcial.pausado)

    val unica = progresso(limite(categorias = listOf("removida")), registros, decisoes)
    assertEquals(0L, unica.confirmadoCentavos)
    assertTrue(unica.semCategoriaValida)
    assertTrue(unica.pausado)
  }

  // Meta por dia

  /** Abril tem 30 dias; no dia 11 restam 20, contando hoje. */
  private val dia11 = LocalDate.of(2030, 4, 11)
  private val dia21 = LocalDate.of(2030, 4, 21)

  private val diaADia = limite(valor = 180_000L).copy(modoMeta = ModoMetaDiaria.RECALCULADA)

  @Test
  fun `meta recalculada divide o que resta pelos dias restantes`() {
    assertEquals(MetaDoDia.Valor(5_500L), CalculoLimites.metaDoDia(diaADia, 70_000L, dia11))
  }

  @Test
  fun `gasto de hoje nao muda a meta de hoje`() {
    val registros = listOf(
      registro("antes", quandoMs = em(LocalDate.of(2030, 4, 5)), valor = 70_000L),
      registro("hoje", quandoMs = em(dia11), valor = 4_000L),
    )

    val progresso = progresso(diaADia, registros, registros.map { gasto(it) }, hoje = dia11)

    assertEquals(MetaDoDia.Valor(5_500L), progresso.metaDoDia)
    assertEquals(4_000L, progresso.confirmadoHojeCentavos)
    assertEquals(74_000L, progresso.confirmadoCentavos)
    assertTrue(progresso.destaque)
  }

  @Test
  fun `teto padrao personalizado e desligado`() {
    // Sem gasto, no dia 21 sobrariam 18.000 por dia; a base diária é 6.000.
    assertEquals(MetaDoDia.Valor(9_000L), CalculoLimites.metaDoDia(diaADia, 0L, dia21))
    assertEquals(
      MetaDoDia.Valor(12_000L),
      CalculoLimites.metaDoDia(diaADia.copy(tetoMetaCentesimos = 200), 0L, dia21),
    )
    assertEquals(
      MetaDoDia.Valor(18_000L),
      CalculoLimites.metaDoDia(diaADia.copy(tetoMetaCentesimos = null), 0L, dia21),
    )
  }

  @Test
  fun `envelope esgotado nunca vira meta zero ou negativa`() {
    val esgotado = MetaDoDia.EnvelopeEsgotado
    assertEquals(esgotado, CalculoLimites.metaDoDia(diaADia, 180_000L, dia11))
    assertEquals(esgotado, CalculoLimites.metaDoDia(diaADia, 200_000L, dia11))
    // Restam 5 centavos para 20 dias.
    assertEquals(esgotado, CalculoLimites.metaDoDia(diaADia, 179_995L, dia11))
  }

  @Test
  fun `meta fixa usa o valor proprio e nenhuma nao tem meta`() {
    val fixa = diaADia.copy(modoMeta = ModoMetaDiaria.FIXA, metaFixaCentavos = 4_000L)
    assertEquals(MetaDoDia.Valor(4_000L), CalculoLimites.metaDoDia(fixa, 70_000L, dia11))
    assertEquals(MetaDoDia.EnvelopeEsgotado, CalculoLimites.metaDoDia(fixa, 180_000L, dia11))

    assertNull(CalculoLimites.metaDoDia(diaADia.copy(modoMeta = ModoMetaDiaria.NENHUMA), 0L, dia11))
    assertNull(CalculoLimites.metaDoDia(diaADia.copy(periodo = PeriodoLimite.SEMANAL), 0L, dia11))
  }

  // Alertas futuros e painel

  @Test
  fun `limiares atingidos respeitam a lista alertas e pausa`() {
    val compra = registro("compra", quandoMs = em(hoje), valor = 8_000L)
    val base = limite(valor = 10_000L).copy(limiares = listOf(50, 80, 100))
    fun atingidos(limite: Limite) =
      progresso(limite, listOf(compra), listOf(gasto(compra))).limiaresAtingidos

    assertEquals(listOf(50, 80), atingidos(base))
    assertEquals(emptyList<Int>(), atingidos(base.copy(limiares = listOf(100))))
    assertEquals(emptyList<Int>(), atingidos(base.copy(alertas = false)))
    assertEquals(emptyList<Int>(), atingidos(base.copy(ativo = false)))
  }

  @Test
  fun `todos os mensais com meta vao para o topo e o pausado fica no mes`() {
    val painel = painel(
      listOf(
        diaADia.copy(id = "um"),
        diaADia.copy(id = "dois", modoMeta = ModoMetaDiaria.FIXA, metaFixaCentavos = 100L),
        diaADia.copy(id = "pausado", ativo = false),
        limite(id = "comum"),
      ),
      emptyList(),
    )

    assertEquals(listOf("um", "dois"), painel.destaques.map { it.limite.id })
    assertEquals(listOf("pausado", "comum"), painel.mes.map { it.limite.id })
  }

  // Início

  @Test
  fun `mais apertados sao ate tres ativos por percentual e nao por valor`() {
    val painel = painel(
      listOf(
        limite(id = "folgado", valor = 100_000L),
        limite(id = "medio", valor = 20_000L),
        limite(PeriodoLimite.SEMANAL, id = "superado", valor = 5_000L),
        limite(PeriodoLimite.DIARIO, id = "quase", valor = 12_000L),
        limite(id = "pausado", valor = 1_000L).copy(ativo = false),
        limite(id = "sem-categoria", valor = 1_000L, categorias = listOf("removida")),
      ),
      listOf(
        LancamentoGasto(hoje, 10_000L, null, confirmado = true),
        LancamentoGasto(hoje, 90_000L, null, confirmado = false),
      ),
    )

    assertEquals(listOf("superado", "quase", "medio"), painel.maisApertados.map { it.limite.id })
    assertEquals(listOf(200, 83, 50), painel.maisApertados.map { it.percentual })
    assertNull(painel.destaqueDoDia)
  }

  @Test
  fun `empate entre mais apertados segue a ordem da tela`() {
    val painel = painel(
      listOf(
        limite(id = "mes"),
        limite(PeriodoLimite.DIARIO, id = "dia"),
        diaADia.copy(id = "destaque"),
      ),
      emptyList(),
    )

    assertEquals(listOf("destaque", "dia", "mes"), painel.maisApertados.map { it.limite.id })
  }

  @Test
  fun `destaque do dia e o primeiro mensal ativo com meta`() {
    val painel = painel(
      listOf(
        limite(id = "comum"),
        diaADia.copy(id = "pausado", ativo = false),
        diaADia.copy(id = "primeiro", modoMeta = ModoMetaDiaria.FIXA, metaFixaCentavos = 4_000L),
        diaADia.copy(id = "segundo"),
      ),
      emptyList(),
    )

    assertEquals("primeiro", painel.destaqueDoDia?.limite?.id)
    assertEquals(MetaDoDia.Valor(4_000L), painel.destaqueDoDia?.metaDoDia)
  }

  @Test
  fun `a revisar de hoje nao inclui o dos outros dias`() {
    val painel = painel(
      listOf(diaADia),
      listOf(
        LancamentoGasto(hoje, 700L, null, confirmado = false),
        LancamentoGasto(hoje.minusDays(1), 2_000L, null, confirmado = false),
      ),
    )

    assertEquals(700L, painel.destaqueDoDia?.aRevisarHojeCentavos)
    assertEquals(2_700L, painel.destaqueDoDia?.aRevisarCentavos)
  }

  @Test
  fun `sem limite ativo nao ha destaque nem mais apertados`() {
    val painel = painel(listOf(diaADia.copy(ativo = false)), emptyList())

    assertNull(painel.destaqueDoDia)
    assertEquals(emptyList<ProgressoLimite>(), painel.maisApertados)
  }

  // Desktop

  @Test
  fun `orcamento mostra so o mes atual com o confirmado do celular`() {
    val cafe = registro("cafe", quandoMs = em(hoje), valor = 1_500L)
    val pendente = registro("pendente", quandoMs = em(hoje))
    val lancamentos = lancamentos(listOf(cafe, pendente), listOf(gasto(cafe, "cafe")))
    val orcamento = listOf(
      ConfigOrcamentoEntity("alim", "Mercado", 2030, 1, 90_000L),
      ConfigOrcamentoEntity("alim", "Restaurante", 2030, 1, 20_000L),
      ConfigOrcamentoEntity("transporte", "Ônibus", 2030, 1, 10_000L),
      ConfigOrcamentoEntity("salario", "Salário", 2030, 1, 500_000L),
      ConfigOrcamentoEntity("alim", "Mercado", 2030, 2, 90_000L),
    )

    val itens = CalculoLimites.orcamentoRegistrado(orcamento, lancamentos, categorias, hoje)

    assertEquals(
      listOf("Mercado", "Restaurante", "Ônibus", "Salário"),
      itens.map { it.item.itemNome },
    )
    assertEquals(listOf(1_500L, 1_500L, 0L, 0L), itens.map { it.registradoCentavos })
    assertEquals(listOf(true, true, false, false), itens.map { it.categoriaCompartilhada })
    assertEquals(listOf(false, false, false, true), itens.map { it.receita })
  }

  @Test
  fun `meta do desktop aponta para a copia local mais antiga`() {
    val metas = listOf(
      ConfigMetaEntity("m-1", "Viagem", 500_000L, "2030-12-31"),
      ConfigMetaEntity("m-2", "Reserva", 100_000L, "2030-06-30"),
    )
    val painel = CalculoLimites.painel(
      limites = listOf(
        limite(id = "nova").copy(metaDesktopId = "m-1", criadoEmMs = 20L),
        limite(id = "antiga").copy(metaDesktopId = "m-1", criadoEmMs = 10L),
      ),
      lancamentos = emptyList(),
      categorias = categorias,
      orcamento = emptyList(),
      metas = metas,
      hoje = hoje,
    )

    assertEquals(listOf("antiga", null), painel.metas.map { it.limiteLocalId })
  }

  private fun em(data: LocalDate, hora: Int = 12): Long =
    data.atTime(hora, 30).toInstant(zona).toEpochMilli()

  private fun gasto(registro: NotificationRecordEntity, categoriaId: String? = null) =
    classificado(registro, NaturezaMovimento.GASTO).copy(categoriaId = categoriaId)

  private fun grupos(vararg registros: NotificationRecordEntity): Set<String> =
    registros.map { GrupoAvisos.grupoId(it) }.toSet()

  private fun lancamentos(
    registros: List<NotificationRecordEntity>,
    decisoes: List<EventoDecisaoEntity>,
    vinculados: Set<String> = emptySet(),
    oficiais: List<EstadoTransacaoEntity> = emptyList(),
  ) = CalculoLimites.lancamentos(
    registros = registros,
    decisoes = DecisoesVigentes.derivar(decisoes),
    vinculados = vinculados,
    oficiais = oficiais,
    categorias = categorias,
    zoneId = zona,
  )

  private fun progresso(
    limite: Limite,
    registros: List<NotificationRecordEntity>,
    decisoes: List<EventoDecisaoEntity>,
    vinculados: Set<String> = emptySet(),
    hoje: LocalDate = this.hoje,
    oficiais: List<EstadoTransacaoEntity> = emptyList(),
  ) = CalculoLimites.progresso(
    limite,
    lancamentos(registros, decisoes, vinculados, oficiais),
    categorias,
    hoje,
  )

  /** Transação oficial fictícia; [valor] com sinal, negativo = saída. */
  private fun oficial(
    id: String,
    data: LocalDate = hoje,
    valor: Long = -1_000L,
    categoriaId: String? = null,
    transferencia: Boolean = false,
  ) = EstadoTransacaoEntity(
    id = id,
    data = data.toString(),
    valorCentavos = valor,
    descricao = "Lançamento fictício $id",
    categoriaId = categoriaId,
    contaId = null,
    transferencia = transferencia,
  )

  private fun painel(limites: List<Limite>, lancamentos: List<LancamentoGasto>) =
    CalculoLimites.painel(limites, lancamentos, categorias, emptyList(), emptyList(), hoje)

  private fun limite(
    periodo: PeriodoLimite = PeriodoLimite.MENSAL,
    id: String = "limite-ficticio",
    valor: Long = 100_000L,
    categorias: List<String> = emptyList(),
  ) = Limite(
    id = id,
    nome = "Limite fictício",
    periodo = periodo,
    valorCentavos = valor,
    categorias = categorias.map { CategoriaLimite(it, "Nome $it") },
  )

  private fun categoria(
    id: String,
    nome: String,
    pai: String? = null,
    tipo: String = "despesa",
    arquivada: Boolean = false,
  ) = ConfigCategoriaEntity(id, nome, pai, tipo, "variavel", arquivada)
}
