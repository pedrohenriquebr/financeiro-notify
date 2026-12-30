package com.example.itau

import com.example.domain.Extrato
import com.example.itau.export.CanonicalHasher
import com.example.itau.export.DocumentoJson
import com.example.itau.export.EnvioItau
import com.example.itau.export.StatementJsonV1
import com.example.itau.parse.Normalizer
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File

/** M5 e vetores de C1. Dados FICTÍCIOS. */
class ExportacaoTest {

  private val vetores = File("../contracts/extrato-itau-cc/v1/vectors")

  private fun vetor(nome: String): Pair<DocumentoJson, List<String>> {
    val raiz = Json.parseToJsonElement(File(vetores, "$nome.json").readText()).jsonObject
    return Json.decodeFromJsonElement(DocumentoJson.serializer(), raiz.getValue("documento")) to
      raiz.getValue("chaves").jsonArray.map { it.jsonPrimitive.content }
  }

  @Test
  fun `hash e chaves batem com os vetores do contrato`() {
    listOf("basico", "basico-outra-emissao", "acentos", "repetidos").forEach { nome ->
      val (documento, chaves) = vetor(nome)
      assertEquals(nome, documento.contentHash, CanonicalHasher.contentHash(documento))
      assertEquals(nome, chaves, CanonicalHasher.chaves(documento))
    }
  }

  @Test
  fun `mudar so a emissao mantem o hash e repetidos tem chaves diferentes`() {
    val (original) = vetor("basico")
    val (outra) = vetor("basico-outra-emissao")
    assertNotEquals(original.emitidoEm, outra.emitidoEm)
    assertEquals(original.contentHash, outra.contentHash)
    val (_, repetidas) = vetor("repetidos")
    assertEquals(2, repetidas.toSet().size)
  }

  @Test
  fun `normalizacao bate com os vetores`() {
    Json.parseToJsonElement(File(vetores, "normalizacao.json").readText()).jsonArray.forEach {
      val caso = it.jsonObject
      assertEquals(
        caso.getValue("esperado").jsonPrimitive.content,
        Normalizer.normalizar(caso.getValue("entrada").jsonPrimitive.content),
      )
    }
  }

  @Test
  fun `documento gerado do PDF reproduz o vetor basico`() {
    // Sem a linha do sobrenome, a fixture F04 é exatamente o extrato do vetor.
    val texto = Fixtures.texto("F04").lines()
      .filterNot { "SOBRENOME" in it }
      .joinToString("\n")
    val documento = StatementJsonV1.documento(Fixtures.interpretar(texto))
    val (esperado) = vetor("basico")
    assertEquals(esperado, documento)
    assertEquals(
      documento,
      Json.decodeFromString(DocumentoJson.serializer(), StatementJsonV1.serializar(documento)),
    )
  }

  @Test
  fun `dia parcial que fecha muda o hash`() {
    val fechado = EnvioItau.preparar(Fixtures.ler("F04"))
    val parcial = EnvioItau.preparar(Fixtures.ler("F11"))
    val jaFechado = EnvioItau.preparar(
      Fixtures.interpretar(Fixtures.texto("F11").replace("03/06/2026 14:30", "04/06/2026 14:30"))
    )
    assertNotEquals(parcial.contentHash, jaFechado.contentHash)
    assertNotEquals(fechado.contentHash, parcial.contentHash)
  }

  @Test
  fun `dados sentinela do cabecalho e da descricao nao chegam ao payload`() {
    val lido = EnvioItau.preparar(Fixtures.ler("sentinela"))
    val payload = lido.bytes.toString(Charsets.UTF_8)
    listOf("SENTINELA", "ZULU", "111.222.333-44", "11122233344", "9876", "54321", "saldo em conta")
      .forEach { assertFalse(it, payload.contains(it, ignoreCase = true)) }
    assertTrue(payload.contains("***"))
    assertEquals(Extrato.Formato.ITAU_CC_JSON, lido.formato)
    assertNull(lido.nomeOriginal)
  }

  @Test
  fun `apelido da conta nao aceita numero de conta`() {
    assertTrue(StatementJsonV1.contaRefValida("itau-cc-principal"))
    assertTrue(StatementJsonV1.contaRefValida("conta-2"))
    listOf("", "12345-6", "cc-12345", "Conta", "a".repeat(41))
      .forEach { assertFalse(it, StatementJsonV1.contaRefValida(it)) }
  }
}
