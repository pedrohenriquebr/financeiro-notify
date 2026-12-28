package com.example.avisos

import com.example.data.ConfigCategoriaEntity
import com.example.domain.CategoriaLimite
import com.example.domain.DiaSemana
import com.example.domain.LancamentoGasto
import com.example.domain.LembreteAlmoco
import com.example.domain.Limite
import com.example.domain.PeriodoLimite
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test
import java.time.LocalDate
import java.time.LocalTime
import java.time.ZoneOffset
import java.time.ZonedDateTime

/** Regras do lembrete de almoço com dados FICTICIOS. */
class RegrasLembreteAlmocoTest {

  /** Terça-feira. */
  private val terca = LocalDate.of(2030, 1, 15)
  private val segunda = terca.minusDays(1)
  private val quinta = terca.plusDays(2)

  private val padrao = LembreteAlmoco()

  private val categorias = listOf(
    categoria("alim", "Alimentação"),
    categoria("cafe", "Café", pai = "alim"),
    categoria("transporte", "Transporte"),
  )
  private val comidaFora = limite("comida-fora", "Comida fora", listOf("alim"))

  // Quando avisa

  @Test
  fun `padrao avisa ao meio-dia de seg, ter, qua e sex`() {
    val dias = (0L..6L).map { segunda.plusDays(it) }
      .filter { RegrasLembreteAlmoco.momento(padrao, instante(it, 12)) == MomentoLembrete.AVISAR }
      .map { DiaSemana.de(it) }

    assertEquals(
      listOf(DiaSemana.SEGUNDA, DiaSemana.TERCA, DiaSemana.QUARTA, DiaSemana.SEXTA),
      dias,
    )
  }

  @Test
  fun `dia fora da lista ou lembrete desligado nao avisa`() {
    assertEquals(
      MomentoLembrete.NAO_AVISAR,
      RegrasLembreteAlmoco.momento(padrao, instante(quinta, 12)),
    )
    assertEquals(
      MomentoLembrete.NAO_AVISAR,
      RegrasLembreteAlmoco.momento(padrao.copy(ligado = false), instante(terca, 12)),
    )
  }

  @Test
  fun `aceita atraso de ate 3 horas`() {
    fun momento(hora: Int, minuto: Int) =
      RegrasLembreteAlmoco.momento(padrao, instante(terca, hora, minuto))

    assertEquals(MomentoLembrete.CEDO, momento(11, 59))
    assertEquals(MomentoLembrete.AVISAR, momento(12, 0))
    assertEquals(MomentoLembrete.AVISAR, momento(15, 0))
    assertEquals(MomentoLembrete.NAO_AVISAR, momento(15, 1))
  }

  @Test
  fun `proximo disparo e hoje antes da hora e pula os dias fora da lista`() {
    assertEquals(
      instante(terca, 12),
      RegrasLembreteAlmoco.proximo(padrao, instante(terca, 11, 59)),
    )
    // Na própria hora, já é o seguinte.
    assertEquals(
      instante(terca.plusDays(1), 12),
      RegrasLembreteAlmoco.proximo(padrao, instante(terca, 12)),
    )
    assertEquals(
      instante(quinta.plusDays(1), 12),
      RegrasLembreteAlmoco.proximo(padrao, instante(terca.plusDays(1), 13)),
    )
    assertEquals(
      instante(segunda.plusWeeks(1), 12),
      RegrasLembreteAlmoco.proximo(padrao, instante(quinta.plusDays(1), 12)),
    )
  }

  @Test
  fun `proximo disparo com um so dia e com o lembrete desligado`() {
    val soTerca = padrao.copy(dias = setOf(DiaSemana.TERCA), horario = LocalTime.of(11, 30))

    assertEquals(
      instante(terca.plusWeeks(1), 11, 30),
      RegrasLembreteAlmoco.proximo(soTerca, instante(terca, 12)),
    )
    assertNull(RegrasLembreteAlmoco.proximo(padrao.copy(ligado = false), instante(terca, 10)))
    assertNull(RegrasLembreteAlmoco.proximo(padrao.copy(dias = emptySet()), instante(terca, 10)))
  }

  // O que diz

  @Test
  fun `com gasto confirmado hoje mostra o valor e o progresso, sem perguntar`() {
    val conteudo = conteudo(
      listOf(gasto(3_250L), gasto(3_550L, data = segunda)),
      limites = listOf(comidaFora),
    )

    assertEquals("Lembrete de almoço", conteudo.titulo)
    assertEquals(
      "Alimentação hoje: R$ 32,50. Comida fora: R$ 68 de R$ 100 na semana (68%).",
      conteudo.texto,
    )
  }

  @Test
  fun `sem gasto hoje pergunta com o progresso da semana`() {
    val conteudo = conteudo(listOf(gasto(3_600L, data = segunda)), limites = listOf(comidaFora))

    assertEquals("Já almoçou?", conteudo.titulo)
    assertEquals(
      "Nenhum gasto confirmado hoje em Alimentação. " +
        "Comida fora: R$ 36 de R$ 100 na semana (36%).",
      conteudo.texto,
    )
  }

  @Test
  fun `pendente nao conta como confirmado`() {
    val conteudo = conteudo(
      listOf(gasto(3_000L, confirmado = false)),
      limites = listOf(comidaFora),
    )

    assertEquals("Já almoçou?", conteudo.titulo)
    assertEquals(
      "Nenhum gasto confirmado hoje em Alimentação. Comida fora: R$ 0 de R$ 100 na semana (0%).",
      conteudo.texto,
    )
  }

  @Test
  fun `estorno subtrai e gasto todo estornado volta a perguntar`() {
    assertEquals(
      "Alimentação hoje: R$ 20.",
      conteudo(listOf(gasto(3_000L), gasto(-1_000L))).texto,
    )
    assertEquals("Já almoçou?", conteudo(listOf(gasto(3_000L), gasto(-3_000L))).titulo)
  }

  @Test
  fun `conta as categorias abaixo da referencia e ignora as outras`() {
    assertEquals(
      "Alimentação hoje: R$ 8.",
      conteudo(listOf(gasto(800L, categoriaId = "cafe"))).texto,
    )
    assertEquals(
      "Já almoçou?",
      conteudo(listOf(gasto(800L, categoriaId = "transporte"), gasto(800L, categoriaId = null))).titulo,
    )
  }

  @Test
  fun `sem limite de referencia mostra so a situacao de hoje`() {
    val outros = listOf(
      limite("transporte", "Transporte", listOf("transporte")),
      limite("mensal", "Mês", listOf("alim"), PeriodoLimite.MENSAL),
      comidaFora.copy(ativo = false),
    )

    assertEquals("Alimentação hoje: R$ 30.", conteudo(listOf(gasto(3_000L)), limites = outros).texto)
    assertEquals(
      "Nenhum gasto confirmado hoje em Alimentação.",
      conteudo(emptyList(), limites = outros).texto,
    )
  }

  @Test
  fun `referencias escolhidas valem no lugar das automaticas`() {
    val mensal = limite("mensal", "Mês", listOf("transporte"), PeriodoLimite.MENSAL)
    val lembrete = padrao.copy(categoriaId = "transporte", limiteId = "mensal")

    assertEquals(
      "Transporte hoje: R$ 10. Mês: R$ 10 de R$ 100 no mês (10%).",
      conteudo(
        listOf(gasto(1_000L, categoriaId = "transporte"), gasto(5_000L)),
        lembrete = lembrete,
        limites = listOf(comidaFora, mensal),
      ).texto,
    )
    // Limite escolhido e depois excluído: outro não toma o lugar dele.
    assertEquals(
      "Nenhum gasto confirmado hoje em Transporte.",
      conteudo(emptyList(), lembrete = lembrete, limites = listOf(comidaFora)).texto,
    )
  }

  @Test
  fun `sem a categoria de referencia so pergunta`() {
    val conteudo = conteudo(listOf(gasto(3_000L)), categorias = emptyList())

    assertEquals(ConteudoLembrete("Já almoçou?", texto = null), conteudo)
  }

  @Test
  fun `ocultar valores nao mostra valor, categoria nem limite`() {
    assertEquals(
      ConteudoLembrete("Lembrete de almoço", "O gasto de hoje já está registrado."),
      conteudo(listOf(gasto(3_000L)), limites = listOf(comidaFora), ocultarValores = true),
    )
    assertEquals(
      ConteudoLembrete("Já almoçou?", texto = null),
      conteudo(emptyList(), limites = listOf(comidaFora), ocultarValores = true),
    )
  }

  private fun conteudo(
    lancamentos: List<LancamentoGasto>,
    lembrete: LembreteAlmoco = padrao,
    categorias: List<ConfigCategoriaEntity> = this.categorias,
    limites: List<Limite> = emptyList(),
    ocultarValores: Boolean = false,
  ) = RegrasLembreteAlmoco.conteudo(
    lembrete = lembrete,
    lancamentos = lancamentos,
    categorias = categorias,
    limites = limites,
    hoje = terca,
    ocultarValores = ocultarValores,
  )

  private fun gasto(
    centavos: Long,
    data: LocalDate = terca,
    categoriaId: String? = "alim",
    confirmado: Boolean = true,
  ) = LancamentoGasto(data, centavos, categoriaId, confirmado)

  private fun limite(
    id: String,
    nome: String,
    categorias: List<String>,
    periodo: PeriodoLimite = PeriodoLimite.SEMANAL,
  ) = Limite(
    id = id,
    nome = nome,
    periodo = periodo,
    valorCentavos = 10_000L,
    categorias = categorias.map { CategoriaLimite(it, "Nome $it") },
  )

  private fun categoria(id: String, nome: String, pai: String? = null) =
    ConfigCategoriaEntity(id, nome, pai, "despesa", "variavel", false)

  private fun instante(data: LocalDate, hora: Int, minuto: Int = 0): ZonedDateTime =
    data.atTime(hora, minuto).atZone(ZoneOffset.ofHours(-3))
}
