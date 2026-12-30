package com.example.itau

import com.example.itau.Fixtures.assertRecusa
import com.example.itau.Fixtures.interpretar
import com.example.itau.Fixtures.ler
import com.example.itau.Fixtures.texto
import com.example.itau.model.ErroImportacao
import com.example.itau.model.ExtratoItau
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.time.LocalDate

/** M2 e M3. Dados FICTÍCIOS. */
class ParserTest {

  private fun ExtratoItau.lancamentos() = dias.flatMap { it.lancamentos }

  private fun dia(numero: Int) = LocalDate.of(2026, 6, numero)

  private fun conferirBase(extrato: ExtratoItau) {
    assertEquals(100000L, extrato.saldoInicialImplicitoCentavos)
    assertEquals(110001L, extrato.saldoFinalCentavos)
    assertEquals(listOf(dia(2), dia(3)), extrato.dias.map { it.data })
    assertEquals(listOf<Long?>(90000, 110001), extrato.dias.map { it.saldoCentavos })
    assertEquals(listOf(-10000L, 20001L), extrato.lancamentos().map { it.valorCentavos })
  }

  @Test
  fun `F01 todos os tipos vistos`() {
    val extrato = ler("F01")
    // Dias em ordem crescente; dentro do dia, a ordem do PDF.
    assertEquals(
      listOf("PIX RECEBIDO", "PIX ENVIADO", "PIX RECEBIDO", "TED RECEBIDA", "SAQUE", "TARIFA",
        "RENDIMENTOS", "PAGAMENTO", "BOLETO", "DEPOSITO", "DEBITO AUTOMATICO", "IOF"),
      extrato.lancamentos().map { it.tipo },
    )
    assertEquals(-123456789L, extrato.lancamentos().first { it.tipo == "BOLETO" }.valorCentavos)
    assertEquals(99900L, extrato.saldoInicialImplicitoCentavos)
    assertEquals(dia(1), extrato.inicio)
    assertEquals(dia(3), extrato.fim)
  }

  @Test
  fun `F02 varias paginas com cabecalho repetido`() = conferirBase(ler("F02"))

  @Test
  fun `F03 colunas deslocadas entre paginas`() = conferirBase(ler("F03"))

  @Test
  fun `F04 nome quebrado em duas linhas`() {
    val extrato = ler("F04")
    conferirBase(extrato)
    assertEquals("PESSOA FICTICIA A SOBRENOME INVENTADO", extrato.lancamentos().first().descricao)
  }

  @Test
  fun `F05 saque com codigo na continuacao`() {
    val saque = ler("F05").lancamentos().single()
    assertEquals("SAQUE", saque.tipo)
    assertEquals("24H CAIXA 00000002", saque.descricao)
  }

  @Test
  fun `F06 data e valor dentro da descricao`() {
    val lancamento = ler("F06").lancamentos().single()
    assertEquals("LOJA 10/05 R$ 5,00 FICTICIA", lancamento.descricao)
    assertEquals(-10000L, lancamento.valorCentavos)
  }

  @Test
  fun `F07 continuacao depois da quebra de pagina`() {
    val extrato = ler("F07")
    conferirBase(extrato)
    assertEquals("PESSOA FICTICIA A SOBRENOME INVENTADO", extrato.lancamentos().first().descricao)
  }

  @Test
  fun `F08 tarifas iguais recebem ocorrencias`() {
    assertEquals(listOf(1, 2), ler("F08").lancamentos().map { it.ocorrencia })
  }

  @Test
  fun `F09 dia so com saldo e dia sem linha de saldo`() {
    val extrato = ler("F09")
    assertEquals(listOf(dia(1), dia(2), dia(3)), extrato.dias.map { it.data })
    assertEquals(listOf<Long?>(100000, null, 95000), extrato.dias.map { it.saldoCentavos })
    assertTrue(extrato.dias[0].lancamentos.isEmpty())
    assertTrue(extrato.dias[2].lancamentos.isEmpty())
  }

  @Test
  fun `F10 um centavo, saldo zero e negativo`() {
    val extrato = ler("F10")
    assertEquals(listOf<Long?>(1001, 0, -500), extrato.dias.map { it.saldoCentavos })
    assertEquals(1000L, extrato.saldoInicialImplicitoCentavos)
    assertEquals(-500L, extrato.saldoFinalCentavos)
  }

  @Test
  fun `F11 dia da emissao e parcial`() {
    assertEquals(listOf(false, true), ler("F11").dias.map { it.parcial })
  }

  @Test
  fun `F12 tipo desconhecido vira OUTRO com aviso`() {
    val extrato = ler("F12")
    assertEquals("OUTRO", extrato.lancamentos().single().tipo)
    assertEquals("OPERACAO INEDITA FICTICIA", extrato.lancamentos().single().descricao)
    assertTrue(extrato.avisos.any { "OUTRO" in it })
  }

  @Test
  fun `F13 coluna renomeada ou ausente`() {
    assertRecusa(ErroImportacao.LAYOUT_DESCONHECIDO, texto("F13"))
    assertRecusa(ErroImportacao.LAYOUT_DESCONHECIDO, texto("F01").replace("Saldo (R$)", ""))
  }

  @Test
  fun `F14 saldo diario errado em um centavo`() {
    assertRecusa(ErroImportacao.SALDO_DIA_DIVERGENTE, texto("F14"))
  }

  @Test
  fun `F15 rodape divergente`() {
    assertRecusa(ErroImportacao.SALDO_FINAL_DIVERGENTE, texto("F15"))
  }

  @Test
  fun `F16 data fora do periodo`() {
    assertRecusa(ErroImportacao.PERIODO_DIVERGENTE, texto("F16"))
  }

  @Test
  fun `F17 virada de ano e periodo sem lancamentos`() {
    val virada = ler("F17")
    assertEquals(10000L, virada.saldoInicialImplicitoCentavos)
    assertEquals(listOf(2026, 2027), virada.dias.map { it.data.year })

    val vazio = ler("F17-sem-lancamentos")
    assertTrue(vazio.dias.isEmpty())
    assertEquals(5000L, vazio.saldoInicialImplicitoCentavos)
    assertEquals(5000L, vazio.saldoFinalCentavos)
  }

  @Test
  fun `F18 linha estranha dentro da tabela`() {
    assertRecusa(ErroImportacao.LINHA_NAO_CLASSIFICADA, texto("F18"))
  }

  @Test
  fun `linhas fora do padrao nunca sao ignoradas`() {
    val base = texto("F04")
    val continuacao = "            SOBRENOME INVENTADO"
    listOf(
      // Continuações demais.
      "$continuacao\n$continuacao\n$continuacao",
      // Texto fora da coluna de lançamentos.
      "                    TEXTO SOLTO",
      // Valor desalinhado.
      "02/06/2026  IOF FICTICIO                     -1,00",
      // Total não previsto.
      "            TOTAL",
    ).forEach {
      assertRecusa(ErroImportacao.LINHA_NAO_CLASSIFICADA, base.replace(continuacao, it))
    }
  }

  @Test
  fun `continuacao sem movimento anterior e recusada`() {
    val saldo = texto("F02").lines().first { "SALDO DO DIA" in it }
    assertRecusa(
      ErroImportacao.LINHA_NAO_CLASSIFICADA,
      texto("F02").replaceFirst(saldo, "$saldo\n            SOLTA"),
    )
  }

  @Test
  fun `pagina sem cabecalho ou lancamento depois do rodape recusam`() {
    assertRecusa(
      ErroImportacao.LAYOUT_DESCONHECIDO,
      texto("F04").replace("saldo final", "=== pagina ===\ncontinua\nsaldo final"),
    )
    assertRecusa(
      ErroImportacao.LINHA_NAO_CLASSIFICADA,
      texto("F04") + "01/06/2026  IOF FICTICIO   -1,00\n",
    )
  }

  @Test
  fun `sem rodape, periodo ou emissao nao ha extrato`() {
    listOf("saldo final", "período", "emitido em").forEach { marca ->
      val sem = texto("F04").lines().filterNot { it.startsWith(marca) }.joinToString("\n")
      assertRecusa(ErroImportacao.LAYOUT_DESCONHECIDO, sem)
    }
  }

  @Test
  fun `PDF sem palavras`() = assertRecusa(ErroImportacao.PDF_SEM_TEXTO, "")

  @Test
  fun `sinal separado do numero`() {
    conferirBase(interpretar(texto("F04").replace(" -100,00", "- 100,00")))
  }

  @Test
  fun `remover ou alterar lancamento depois do trecho mais antigo falha`() {
    val base = texto("F04")
    val recente = base.lines().first { "PIX RECEBIDO" in it }
    assertRecusa(ErroImportacao.SALDO_DIA_DIVERGENTE, base.replace("$recente\n", ""))
    assertRecusa(ErroImportacao.SALDO_DIA_DIVERGENTE, base.replace("200,01", "200,02"))
  }

  @Test
  fun `no trecho mais antigo a deteccao cabe a VM`() {
    // Limite conhecido: o saldo inicial é derivado da própria soma, então a conta fecha.
    val alterado = interpretar(texto("F04").replace("-100,00", "-100,01"))
    assertEquals(100001L, alterado.saldoInicialImplicitoCentavos)
    assertNull(alterado.avisos.firstOrNull { "OUTRO" in it })
  }
}
