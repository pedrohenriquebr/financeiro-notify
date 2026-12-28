package com.example.avisos

import com.example.data.ConfigCategoriaEntity
import com.example.data.ConfigRegraEntity
import com.example.data.EventoDecisaoEntity
import com.example.data.MonitoredApp
import com.example.data.NotificationRecordEntity
import com.example.domain.DadosFicticios.AGORA_MS
import com.example.domain.DadosFicticios.MINUTO_MS
import com.example.domain.DadosFicticios.classificado
import com.example.domain.DadosFicticios.ignorado
import com.example.domain.DadosFicticios.registro
import com.example.domain.DadosFicticios.regra
import com.example.domain.GrupoAvisos
import com.example.domain.NaturezaMovimento
import com.example.domain.OpcaoCategoria
import com.example.listener.PacotesMonitorados
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/** Quando avisar e o que mostrar, sem Android (dados FICTICIOS). */
class RegrasAvisoTest {

  private val cafe = ConfigCategoriaEntity("cat-cafe", "Café", null, "despesa", "variavel", false)
  private val opcaoCafe = OpcaoCategoria("cat-cafe", "Café", "Café", 1)

  private fun deveAvisar(
    registro: NotificationRecordEntity,
    anteriores: List<NotificationRecordEntity> = emptyList(),
    decisoes: List<EventoDecisaoEntity> = emptyList(),
    ligado: Boolean = true,
  ) = RegrasAviso.deveAvisar(
    registro = registro,
    registros = anteriores + registro,
    decisoes = decisoes.associateBy { it.grupoId },
    ligado = ligado,
  )

  @Test
  fun `avisa em saida efetivada com valor`() {
    assertTrue(deveAvisar(registro("a")))
  }

  @Test
  fun `nao avisa em entrada, sem valor, outra moeda ou nao efetivada`() {
    assertFalse(deveAvisar(registro("a", sinal = 1, tipo = "pix_recebido")))
    assertFalse(deveAvisar(registro("a", sinal = null)))
    assertFalse(deveAvisar(registro("a", valor = null)))
    assertFalse(deveAvisar(registro("a", moeda = "USD")))
    assertFalse(deveAvisar(registro("a", situacao = "negada")))
    assertFalse(deveAvisar(registro("a", situacao = "agendada")))
  }

  @Test
  fun `nao avisa se o grupo ja tem decisao ou a preferencia esta desligada`() {
    val gasto = registro("a")
    assertFalse(deveAvisar(gasto, decisoes = listOf(classificado(gasto, NaturezaMovimento.GASTO))))
    assertFalse(deveAvisar(gasto, decisoes = listOf(ignorado(gasto))))
    assertFalse(deveAvisar(gasto, ligado = false))
  }

  @Test
  fun `repeticao do mesmo movimento nao avisa de novo, mas compra posterior avisa`() {
    val primeiro = registro("a", chave = "k")
    val repetido = registro("b", chave = "k", quandoMs = AGORA_MS + MINUTO_MS)
    val posterior = registro("c", chave = "k", quandoMs = AGORA_MS + 11 * MINUTO_MS)
    assertFalse(deveAvisar(repetido, anteriores = listOf(primeiro)))
    assertTrue(deveAvisar(posterior, anteriores = listOf(primeiro)))
  }

  @Test
  fun `segunda pendencia agrupa e conta so gastos`() {
    val primeiro = registro("a")
    val segundo = registro("b")
    val entrada = registro("c", sinal = 1, tipo = "pix_recebido")
    val pendentes = RegrasAviso.gastosPendentes(listOf(primeiro, segundo, entrada), emptyMap())

    val conteudo = RegrasAviso.paraCaptura(
      registro = segundo,
      pendentes = pendentes,
      ativo = AvisoAtivo.Individual("a", GrupoAvisos.grupoId(primeiro)),
      sugestao = opcaoCafe,
      ocultarValores = false,
    )

    assertEquals(ConteudoAviso.Agrupado(2), conteudo)
    assertEquals("2 gastos para revisar", conteudo.titulo)
  }

  @Test
  fun `sem aviso ativo ou com aviso ja decidido mostra so a captura nova`() {
    val antigo = registro("a")
    val novo = registro("b", valor = 800L, estabelecimento = "Café Exemplo")
    fun conteudo(pendentes: List<NotificationRecordEntity>, ativo: AvisoAtivo?) =
      RegrasAviso.paraCaptura(
        registro = novo,
        pendentes = RegrasAviso.gastosPendentes(pendentes, emptyMap()),
        ativo = ativo,
        sugestao = null,
        ocultarValores = false,
      )

    assertEquals("R$ 8,00 · Café Exemplo", conteudo(listOf(antigo, novo), ativo = null).titulo)
    // "a" ainda está na barra, mas já saiu da fila.
    val ativoDecidido = AvisoAtivo.Individual("a", GrupoAvisos.grupoId(antigo))
    assertEquals("R$ 8,00 · Café Exemplo", conteudo(listOf(novo), ativoDecidido).titulo)
  }

  @Test
  fun `ocultar valores tira valor, nome e confirmacao`() {
    val conteudo = RegrasAviso.individual(registro("a"), opcaoCafe, ocultarValores = true)
    assertEquals("Movimento para revisar", conteudo.titulo)
    assertNull(conteudo.sugestao)
  }

  @Test
  fun `confirmar so existe no Android 12 ou superior e com sugestao`() {
    assertEquals(listOf(AcaoAviso.CONFIRMAR, AcaoAviso.OUTRA), RegrasAviso.acoes(opcaoCafe, 31))
    assertEquals(listOf(AcaoAviso.CATEGORIZAR), RegrasAviso.acoes(opcaoCafe, 30))
    assertEquals(listOf(AcaoAviso.CATEGORIZAR), RegrasAviso.acoes(null, 36))
  }

  @Test
  fun `sugestao usa apenas decisoes de gasto e nao vale para aplicacao ou duvida`() {
    val anterior = registro("a")
    fun sugestao(registro: NotificationRecordEntity, natureza: NaturezaMovimento): OpcaoCategoria? {
      val evento = classificado(anterior, natureza).copy(categoriaId = cafe.id)
      return RegrasAviso.sugestao(
        registro = registro,
        categorias = listOf(cafe),
        decisoes = mapOf(evento.grupoId to evento),
        registros = listOf(anterior, registro),
      )
    }

    assertEquals("cat-cafe", sugestao(registro("b"), NaturezaMovimento.GASTO)?.id)
    assertNull(sugestao(registro("b"), NaturezaMovimento.RECEITA))
    assertNull(sugestao(registro("b", tipo = "aplicacao"), NaturezaMovimento.GASTO))
    assertNull(sugestao(registro("b", revisar = true), NaturezaMovimento.GASTO))
    assertNull(sugestao(registro("b", estabelecimento = null), NaturezaMovimento.GASTO))
  }

  @Test
  fun `regra do desktop vence a ultima decisao e so gera botao para gasto`() {
    val transporte = ConfigCategoriaEntity("cat-t", "Transporte", null, "despesa", "variavel", false)
    val entreContas = ConfigCategoriaEntity("cat-e", "Entre contas", null, "transferencia", "variavel", false)
    val anterior = registro("a")
    val novo = registro("b")
    val decisao = classificado(anterior, NaturezaMovimento.GASTO).copy(categoriaId = cafe.id)
    fun sugestao(
      regra: ConfigRegraEntity,
      registro: NotificationRecordEntity = novo,
      decisoes: List<EventoDecisaoEntity> = listOf(decisao),
    ) = RegrasAviso.sugestao(
      registro = registro,
      categorias = listOf(cafe, transporte, entreContas),
      decisoes = decisoes.associateBy { it.grupoId },
      registros = listOf(anterior, novo),
      regras = listOf(regra),
    )?.id

    val gasto = regra("r", "*loja*", "cat-t")
    assertEquals("cat-t", sugestao(gasto))
    assertEquals("cat-t", sugestao(gasto.copy(natureza = null)))
    // Receita e transferência não geram botão, nem com a decisão anterior.
    assertNull(sugestao(gasto.copy(natureza = "receita")))
    assertNull(sugestao(gasto.copy(natureza = null, categoriaId = "cat-e")))
    // Sem regra que case, vale a última decisão.
    assertEquals("cat-cafe", sugestao(gasto.copy(padrao = "*outra*")))
    assertEquals("cat-cafe", sugestao(gasto.copy(ativa = false)))
    // As proteções do aviso continuam valendo.
    assertNull(sugestao(gasto, registro("c", revisar = true)))
    assertNull(sugestao(gasto, registro("c", tipo = "aplicacao")))
    // Grupo já decidido não recebe a sugestão da regra.
    assertNull(sugestao(gasto, decisoes = listOf(ignorado(novo))))
  }

  @Test
  fun `silencio das 22h as 8h`() {
    assertTrue(RegrasAviso.horarioSilencioso(22))
    assertTrue(RegrasAviso.horarioSilencioso(0))
    assertTrue(RegrasAviso.horarioSilencioso(7))
    assertFalse(RegrasAviso.horarioSilencioso(8))
    assertFalse(RegrasAviso.horarioSilencioso(21))
  }

  @Test
  fun `proprio pacote e ignorado mesmo na lista de monitorados`() {
    val apps = listOf(
      MonitoredApp("br.com.exemplo", "inter"),
      MonitoredApp("br.com.desligado", "itau", ativo = false),
      MonitoredApp("app.proprio", "inter"),
    )
    assertEquals(setOf("br.com.exemplo"), PacotesMonitorados.ativos(apps, "app.proprio"))
  }
}
