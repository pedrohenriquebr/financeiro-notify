package com.example.domain

import com.example.data.EstadoContaEntity
import com.example.data.EstadoTransacaoEntity
import com.example.data.NotificationRecordEntity
import com.example.domain.DadosFicticios.AGORA_MS
import com.example.domain.DadosFicticios.MINUTO_MS
import com.example.domain.DadosFicticios.registro
import org.junit.Assert.assertEquals
import org.junit.Test
import java.time.YearMonth
import java.time.ZoneOffset

/** Vínculo entre capturas e o retrato oficial (dados FICTICIOS). Capturas em 15/01/2030. */
class VinculoOficialTest {

  private val contas = listOf(
    EstadoContaEntity("conta-inter", "Dia a dia", "Banco Ínter", 0L, null),
    EstadoContaEntity("conta-itau", "Itaú fictícia", null, 0L, null),
    EstadoContaEntity("conta-outra", "Internacional", "Banco Fictício", 0L, null),
  )

  @Test
  fun `valor sinal data e banco iguais vinculam`() {
    verificar(mapOf("a" to "tx"), listOf(registro("a")), oficial("tx"))
  }

  @Test
  fun `data dentro de tres dias vincula e fora nao`() {
    for (data in listOf("2030-01-12", "2030-01-18")) {
      verificar(mapOf("a" to "tx"), listOf(registro("a")), oficial("tx", data = data))
    }
    for (data in listOf("2030-01-11", "2030-01-19")) {
      verificar(emptyMap(), listOf(registro("a")), oficial("tx", data = data))
    }
  }

  @Test
  fun `data da captura usa o fuso informado`() {
    // 16/01 01:00 UTC ainda é 15/01 em UTC-3, a quatro dias de 19/01.
    val captura = registro("a", quandoMs = AGORA_MS + 12 * 60 * MINUTO_MS)
    val transacoes = listOf(oficial("tx", data = "2030-01-19"))

    val emUtc = VinculoOficial.calcular(listOf(captura), transacoes, contas, ZoneOffset.UTC)
    val emUtcMenos3 =
      VinculoOficial.calcular(listOf(captura), transacoes, contas, ZoneOffset.ofHours(-3))

    assertEquals(1, emUtc.size)
    assertEquals(0, emUtcMenos3.size)
  }

  @Test
  fun `sinal trocado ou valor diferente nao vincula`() {
    verificar(emptyMap(), listOf(registro("a")), oficial("tx", valor = 1_000L))
    verificar(emptyMap(), listOf(registro("a")), oficial("tx", valor = -1_001L))
  }

  @Test
  fun `banco incompativel ou nao identificado nao vincula`() {
    verificar(emptyMap(), listOf(registro("a")), oficial("tx", conta = "conta-itau"))
    verificar(emptyMap(), listOf(registro("a")), oficial("tx", conta = "conta-outra"))
    verificar(emptyMap(), listOf(registro("a")), oficial("tx", conta = null))
    verificar(emptyMap(), listOf(registro("a").copy(banco = " ")), oficial("tx"))
  }

  @Test
  fun `apelido da conta basta e a comparacao vale nos dois sentidos`() {
    val peloApelido = registro("a").copy(banco = "itau")
    verificar(mapOf("a" to "tx"), listOf(peloApelido), oficial("tx", conta = "conta-itau"))

    val nomeMaisLongo = registro("a").copy(banco = "banco inter empresas")
    verificar(mapOf("a" to "tx"), listOf(nomeMaisLongo), oficial("tx"))
  }

  @Test
  fun `duas oficiais possiveis nao vinculam`() {
    verificar(
      emptyMap(),
      listOf(registro("a")),
      oficial("tx-1"),
      oficial("tx-2", data = "2030-01-16"),
    )
  }

  @Test
  fun `duas capturas disputando a mesma oficial nao vinculam`() {
    verificar(emptyMap(), listOf(registro("a"), registro("b")), oficial("tx"))
  }

  @Test
  fun `captura sem valor sem sinal estrangeira ou sem movimento nao vincula nem disputa`() {
    val inelegiveis = listOf(
      registro("sem-valor", valor = null),
      registro("sem-sinal", sinal = null),
      registro("dolar", moeda = "USD"),
      registro("negada", situacao = "negada"),
      registro("agendada", situacao = "agendada"),
    )
    verificar(emptyMap(), inelegiveis, oficial("tx"))
    verificar(mapOf("a" to "tx"), inelegiveis + registro("a"), oficial("tx"))
  }

  @Test
  fun `aviso repetido vincula uma vez e grupo com dois movimentos nao vincula`() {
    val primeiro = registro("a", chave = "k")
    val repetido = registro("b", chave = "k", quandoMs = AGORA_MS + MINUTO_MS)
    val outro = registro("c", chave = "k", quandoMs = AGORA_MS + 60 * MINUTO_MS)

    verificar(mapOf("a" to "tx"), listOf(primeiro, repetido), oficial("tx"))
    verificar(emptyMap(), listOf(primeiro, outro), oficial("tx"))
  }

  @Test
  fun `transferencia oficial e captura em revisao podem vincular`() {
    verificar(
      mapOf("a" to "tx"),
      listOf(registro("a", tipo = "pix_enviado", revisar = true)),
      oficial("tx", transferencia = true),
    )
  }

  @Test
  fun `grupo vinculado sai de Revisar e dos totais mas continua na lista`() {
    val registros = listOf(registro("a"), registro("b", valor = 2_500L))
    val vinculados = calcular(registros, oficial("tx")).keys

    val pendencias = Pendencias.derivar(registros, emptyMap(), vinculados)
    assertEquals(listOf("b"), pendencias.map { it.registro.id })

    val periodo = PeriodoMes.de(YearMonth.of(2030, 1), ZoneOffset.UTC)
    val resumo = ResumoMovimentos.calcular(registros, periodo, vinculados = vinculados)
    assertEquals(2_500L, resumo.saidasCentavos)
    assertEquals(2, resumo.movimentos.size)
    assertEquals(
      listOf(MotivoForaDaSoma.JA_NO_EXTRATO),
      resumo.movimentos.single { it.registro.id == "a" }.motivosForaDaSoma,
    )
  }

  /** [esperado]: id de um registro do grupo para o id da transação oficial. */
  private fun verificar(
    esperado: Map<String, String>,
    registros: List<NotificationRecordEntity>,
    vararg oficiais: EstadoTransacaoEntity,
  ) {
    val porGrupo = esperado.mapKeys { (id, _) ->
      GrupoAvisos.grupoId(registros.single { it.id == id })
    }
    assertEquals(porGrupo, calcular(registros, *oficiais).mapValues { it.value.id })
  }

  private fun calcular(
    registros: List<NotificationRecordEntity>,
    vararg oficiais: EstadoTransacaoEntity,
  ) = VinculoOficial.calcular(registros, oficiais.toList(), contas, ZoneOffset.UTC)

  private fun oficial(
    id: String,
    data: String = "2030-01-15",
    valor: Long = -1_000L,
    conta: String? = "conta-inter",
    transferencia: Boolean = false,
  ) = EstadoTransacaoEntity(
    id = id,
    data = data,
    valorCentavos = valor,
    descricao = "Transação fictícia",
    categoriaId = null,
    contaId = conta,
    transferencia = transferencia,
  )
}
