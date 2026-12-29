package com.example.domain

import com.example.domain.Extrato.Formato
import com.example.domain.Extrato.Validacao
import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.ByteArrayInputStream
import java.io.InputStream
import java.time.Instant

/** Dados FICTICIOS. */
class ExtratoTest {

  private val csv = "data;descricao;valor\n01/01/2026;LOJA FICTICIA;-10,00\n".toByteArray()

  private fun formatoDe(bytes: ByteArray, nome: String?): Formato? =
    (Extrato.validar(bytes, nome) as? Validacao.Valido)?.formato

  @Test
  fun `nome no Drive usa hora UTC e 12 caracteres do hash`() {
    val instante = Instant.parse("2026-03-05T23:04:09Z").toEpochMilli()
    val sha = Extrato.sha256("abc".toByteArray())

    assertEquals("ba7816bf8f01cfea414140de5dae2223b00361a396177a9cb410ff61f20015ad", sha)
    assertEquals(
      "extrato-v1-20260305230409-ba7816bf8f01.ofx",
      Extrato.nomeNoDrive(instante, sha, Formato.OFX),
    )
  }

  @Test
  fun `OFX vale pelo conteudo e nao exige extensao`() {
    assertEquals(Formato.OFX, formatoDe("OFXHEADER:100\nDATA:OFXSGML\n".toByteArray(), "x.txt"))
    assertEquals(Formato.OFX, formatoDe("<?xml version=\"1.0\"?><OFX></OFX>".toByteArray(), null))
    // Byte cp1252 que não é UTF-8 válido.
    val cp1252 = "OFXHEADER:100\n<MEMO>PADARIA S".toByteArray() + 0xC3.toByte() + 'O'.code.toByte()
    assertEquals(Formato.OFX, formatoDe(cp1252, "x.ofx"))
  }

  @Test
  fun `CSV exige extensao, separador, duas linhas e nenhum NUL`() {
    assertEquals(Formato.CSV, formatoDe(csv, "Extrato.CSV"))
    assertNull(formatoDe(csv, "extrato.txt"))
    assertNull(formatoDe(csv, null))
    assertNull(formatoDe("data;valor\n\n".toByteArray(), "a.csv"))
    assertNull(formatoDe("sem separador\noutra linha\n".toByteArray(), "a.csv"))
    assertNull(formatoDe(csv + 0.toByte(), "a.csv"))
    assertNull(formatoDe(ByteArray(0), "a.csv"))
  }

  @Test
  fun `nome original so passa quando nao expoe caminho nem numero longo`() {
    assertEquals("extrato jan-2026.ofx", Extrato.nomeOriginalSeguro("extrato jan-2026.ofx"))
    assertEquals("a".repeat(80), Extrato.nomeOriginalSeguro("a".repeat(80)))
    listOf(
      null,
      "",
      "a".repeat(81),
      "pasta/extrato.ofx",
      "pasta\\extrato.ofx",
      "conta 123456.ofx",
      "extrato_março.csv",
    ).forEach { assertNull(it, Extrato.nomeOriginalSeguro(it)) }
  }

  @Test
  fun `appProperties omite o nome original inseguro`() {
    val base = mapOf("tipo" to "extrato-v1", "sha256" to "f".repeat(64), "formato" to "csv")

    assertEquals(base, Extrato.appProperties("f".repeat(64), Formato.CSV, "conta 123456.csv"))
    assertEquals(
      base + ("nomeOriginal" to "jan.csv"),
      Extrato.appProperties("f".repeat(64), Formato.CSV, "jan.csv"),
    )
  }

  @Test
  fun `limite aceita o tamanho exato e para de ler ao passar`() {
    assertArrayEquals(ByteArray(10), Extrato.lerComLimite(ByteArrayInputStream(ByteArray(10)), 10))
    assertNull(Extrato.lerComLimite(ByteArrayInputStream(ByteArray(11)), 10))

    val semFim = object : InputStream() {
      override fun read(): Int = 'a'.code
    }
    assertNull(Extrato.lerComLimite(semFim))
  }

  @Test
  fun `duplicado pelo ultimo envio ou pela busca no Drive`() {
    assertTrue(Extrato.jaEnviado("a", "a"))
    assertTrue(Extrato.jaEnviado("a", "b", listOf("id-ficticio")))
    assertFalse(Extrato.jaEnviado("a", "b"))
    assertFalse(Extrato.jaEnviado("a", null))
  }

  @Test
  fun `protecao ainda preserva os bytes`() {
    assertArrayEquals(csv, Extrato.proteger(csv))
  }
}
