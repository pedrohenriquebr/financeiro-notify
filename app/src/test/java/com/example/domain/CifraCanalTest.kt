package com.example.domain

import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertThrows
import org.junit.Assert.assertTrue
import org.junit.Test

/** Cifra do canal com chaves só em software (dados FICTICIOS); o AndroidKeyStore fica de fora. */
class CifraCanalTest {

  private val par = CifraCanal.gerarParSoftware()
  private val publica = CifraCanal.base64(par.public.encoded)
  private val chave = CifraCanal.chaveSoftware(par.private)
  private val conteudo = """{"descricao":"FICTICIO ção"}""".toByteArray()

  private fun cifrar(tipo: ConteudoCifrado = ConteudoCifrado.CONFIG) =
    CifraCanal.cifrar(conteudo, tipo, publica)

  private fun campos(envelope: String) = Json.parseToJsonElement(envelope).jsonObject

  private fun trocar(envelope: String, campo: String, valor: String) =
    JsonObject(campos(envelope) + (campo to JsonPrimitive(valor))).toString()

  private fun recusa(envelope: String, tipo: ConteudoCifrado = ConteudoCifrado.CONFIG) {
    assertThrows(CifraRecusadaException::class.java) {
      CifraCanal.decifrar(envelope, tipo, chave)
    }
  }

  @Test
  fun `ida e volta nos quatro tipos`() {
    ConteudoCifrado.entries.forEach {
      assertArrayEquals(conteudo, CifraCanal.decifrar(cifrar(it), it, chave))
    }
  }

  @Test
  fun `envelope tem exatamente os campos do contrato`() {
    val envelope = campos(cifrar(ConteudoCifrado.EXTRATO))
    assertEquals(
      listOf(
        "schemaVersion", "tipo", "algoritmo", "conteudoTipo",
        "chavePublicaEfemera", "salt", "iv", "ciphertext",
      ),
      envelope.keys.toList(),
    )
    assertEquals("1", envelope["schemaVersion"]!!.jsonPrimitive.content)
    assertFalse(envelope["schemaVersion"]!!.jsonPrimitive.isString)
    assertEquals("canal-cifrado-v1", envelope["tipo"]!!.jsonPrimitive.content)
    assertEquals("ECDH-P256+HKDF-SHA256+AES-256-GCM", envelope["algoritmo"]!!.jsonPrimitive.content)
    assertEquals("extrato", envelope["conteudoTipo"]!!.jsonPrimitive.content)
    fun bytes(campo: String) = CifraCanal.deBase64(envelope[campo]!!.jsonPrimitive.content).size
    assertEquals(91, bytes("chavePublicaEfemera"))
    assertEquals(16, bytes("salt"))
    assertEquals(12, bytes("iv"))
    assertEquals(conteudo.size + 16, bytes("ciphertext"))
  }

  @Test
  fun `alteracao em qualquer parte binaria e recusada`() {
    val envelope = cifrar()
    listOf("ciphertext", "iv", "salt").forEach { campo ->
      val bytes = CifraCanal.deBase64(campos(envelope)[campo]!!.jsonPrimitive.content)
      bytes[0] = (bytes[0].toInt() xor 1).toByte()
      recusa(trocar(envelope, campo, CifraCanal.base64(bytes)))
    }
    val outra = CifraCanal.base64(CifraCanal.gerarParSoftware().public.encoded)
    recusa(trocar(envelope, "chavePublicaEfemera", outra))
  }

  @Test
  fun `tipo de conteudo, cabecalho ou campos errados sao recusados`() {
    val envelope = cifrar()
    recusa(envelope, ConteudoCifrado.ESTADO)
    // Trocar só o rótulo também falha: o tipo entra na derivação da chave.
    recusa(trocar(envelope, "conteudoTipo", "estado"), ConteudoCifrado.ESTADO)
    recusa(trocar(envelope, "tipo", "canal-cifrado-v2"))
    recusa(trocar(envelope, "algoritmo", "AES"))
    recusa(trocar(envelope, "schemaVersion", "1"))
    recusa(trocar(envelope, "extra", "x"))
    recusa(JsonObject(campos(envelope) - "salt").toString())
    recusa(envelope.dropLast(2))
  }

  @Test
  fun `base64 e curva invalidos sao recusados`() {
    val envelope = cifrar()
    recusa(trocar(envelope, "iv", "@@@@"))
    recusa(trocar(envelope, "salt", campos(envelope)["salt"]!!.jsonPrimitive.content.trimEnd('=')))
    recusa(trocar(envelope, "iv", CifraCanal.base64(ByteArray(16))))

    val foraDaCurva = par.public.encoded.also { it[it.size - 1] = (it.last().toInt() xor 1).toByte() }
    recusa(trocar(envelope, "chavePublicaEfemera", CifraCanal.base64(foraDaCurva)))
    assertThrows(CifraRecusadaException::class.java) {
      CifraCanal.lerPublica(CifraCanal.base64(ByteArray(91)))
    }
    assertThrows(CifraRecusadaException::class.java) {
      CifraCanal.cifrar(conteudo, ConteudoCifrado.CONFIG, "nao-e-chave")
    }
  }

  @Test
  fun `texto em claro nao parece envelope`() {
    assertTrue(CifraCanal.pareceEnvelope(cifrar()))
    assertFalse(CifraCanal.pareceEnvelope("""{"schemaVersion":1,"descricao":"ciphertext"}"""))
    assertFalse(CifraCanal.pareceEnvelope("""{"schemaVersion":1,"transacoes":[]}"""))
  }

  @Test
  fun `hkdf confere com o caso 1 da RFC 5869`() {
    fun hex(t: String) = t.chunked(2).map { it.toInt(16).toByte() }.toByteArray()
    assertArrayEquals(
      hex("3cb25f25faacd57a90434f64d0362f2a2d2d0a90cf1a5a4c5db02d56ecc4c5bf34007208d5b887185865"),
      CifraCanal.hkdf(
        segredo = ByteArray(22) { 0x0b },
        salt = hex("000102030405060708090a0b0c"),
        info = hex("f0f1f2f3f4f5f6f7f8f9"),
        tamanho = 42,
      ),
    )
  }

  @Test
  fun `fingerprint em grupos de quatro`() {
    val grupos = CifraCanal.fingerprint(publica).split(" ")
    assertEquals(16, grupos.size)
    assertTrue(grupos.all { Regex("[0-9a-f]{4}").matches(it) })
  }
}
