package com.example.data

import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertThrows
import org.junit.Assert.assertTrue
import org.junit.Test

/** Leitura e validação da configuração do desktop (dados FICTICIOS). */
class ConfigContractTest {

  private val fixture = ConfigFixture.texto()

  @Test
  fun `le a fixture compartilhada com o desktop`() {
    val esperado = ConfigMobileV1(
      schemaVersion = 1,
      configVersao = 12L,
      geradoEm = "2026-12-28T12:00:00Z",
      categorias = listOf(
        CategoriaConfigV1(ALIMENTACAO, "Alimentação", null, "despesa", "variavel", false),
        CategoriaConfigV1(CAFE, "Café", ALIMENTACAO, "despesa", "variavel", false),
        CategoriaConfigV1(SALARIO, "Salário fictício", null, "receita", "fixa", false),
        CategoriaConfigV1(ANTIGA, "Categoria antiga fictícia", null, "despesa", "variavel", true),
      ),
      orcamento = listOf(OrcamentoConfigV1(ALIMENTACAO, "Alimentação", 2027, 1, 90_000L)),
      metas = listOf(MetaConfigV1("meta-1", "Reserva fictícia", 1_000_000L, "2027-12-31")),
      limites = listOf(
        LimiteConfigV1(
          id = "limite-comida-fora",
          nome = "Comida fora",
          periodo = "semanal",
          valorCentavos = 10_000L,
          categoriaIds = listOf(ALIMENTACAO),
          alertas = true,
          limiares = listOf(80, 100),
          modoMeta = "nenhuma",
          metaFixaCentavos = null,
          tetoMetaCentesimos = 150,
          pausado = false,
        ),
      ),
    )
    assertEquals(esperado, ConfigContract.interpretar(fixture))
  }

  @Test
  fun `recusa schemaVersion desconhecido mesmo com o restante em outro formato`() {
    assertRecusa("Formato 2", trocar("\"schemaVersion\": 1", "\"schemaVersion\": 2"))
    assertRecusa("Formato 2", """{"schemaVersion": 2, "outraEstrutura": []}""")
  }

  @Test
  fun `recusa conteudo que nao e uma configuracao`() {
    listOf("", "texto qualquer", "[]", "{}", fixture.take(200), """{"schemaVersion": 1}""")
      .forEach { assertRecusa("não é uma configuração", it) }
  }

  @Test
  fun `exige versao maior que a atual`() {
    ConfigContract.exigirVersaoMaisNova(nova = 1L, atual = null)
    ConfigContract.exigirVersaoMaisNova(nova = 13L, atual = 12L)
    val igual = assertThrows(ConfigRecusadaException::class.java) {
      ConfigContract.exigirVersaoMaisNova(nova = 12L, atual = 12L)
    }
    assertTrue(igual.message!!.contains("já está importada"))
    val antiga = assertThrows(ConfigRecusadaException::class.java) {
      ConfigContract.exigirVersaoMaisNova(nova = 11L, atual = 12L)
    }
    assertTrue(antiga.message!!.contains("mais antiga"))
  }

  @Test
  fun `recusa pai inexistente`() {
    assertRecusa("não existe no arquivo", trocar("\"paiId\": \"$ALIMENTACAO\"", "\"paiId\": \"x\""))
  }

  @Test
  fun `recusa ciclo de hierarquia`() {
    // Alimentação passa a ser filha de Café, que já é filha dela.
    assertRecusa(
      "ciclo",
      trocar("\"nome\": \"Alimentação\", \"paiId\": null", "\"nome\": \"Alimentação\", \"paiId\": \"$CAFE\""),
    )
    // Categoria que é pai de si mesma.
    assertRecusa("ciclo", trocar("\"paiId\": \"$ALIMENTACAO\"", "\"paiId\": \"$CAFE\""))
  }

  @Test
  fun `recusa ID de categoria repetido`() {
    assertRecusa("ID repetido", trocar("\"id\": \"$SALARIO\"", "\"id\": \"$ANTIGA\""))
  }

  @Test
  fun `recusa orcamento e metas invalidos`() {
    assertRecusa("categoria que não existe", trocar("\"categoriaId\": \"$ALIMENTACAO\"", "\"categoriaId\": \"x\""))
    assertRecusa("mês ou ano", trocar("\"mes\": 1", "\"mes\": 13"))
    assertRecusa("mês ou ano", trocar("\"mes\": 1", "\"mes\": 0"))
    assertRecusa("valor negativo", trocar("90000", "-1"))
    assertRecusa("valor negativo", trocar("1000000", "-1"))
    assertRecusa("prazo inválido", trocar("2027-12-31", "2027-02-29"))
  }

  @Test
  fun `arquivo sem limites continua valido`() {
    val antigo = fixture.substringBefore(", \"limites\"") + "}"
    assertEquals(
      ConfigContract.interpretar(fixture).copy(limites = emptyList()),
      ConfigContract.interpretar(antigo),
    )
  }

  @Test
  fun `aceita meta fixa mensal, qualquer categoria e alertas desligados sem percentual`() {
    val texto = trocar("\"semanal\"", "\"mensal\"")
      .replace("\"nenhuma\"", "\"fixa\"")
      .replace("\"metaFixaCentavos\": null", "\"metaFixaCentavos\": 500")
      .replace("\"tetoMetaCentesimos\": 150", "\"tetoMetaCentesimos\": null")
      .replace("[\"$ALIMENTACAO\"]", "[]")
      .replace("\"alertas\": true, \"limiares\": [80, 100]", "\"alertas\": false, \"limiares\": []")
    val limite = ConfigContract.interpretar(texto).limites.single()
    assertEquals(500L, limite.metaFixaCentavos)
    assertEquals(null, limite.tetoMetaCentesimos)
    assertEquals(emptyList<String>(), limite.categoriaIds)
    assertEquals(emptyList<Int>(), limite.limiares)
  }

  @Test
  fun `recusa limites invalidos`() {
    assertRecusa("limite sem ID", trocar("\"limite-comida-fora\"", "\" \""))
    assertRecusa("limite sem ID", trocar("\"Comida fora\"", "\"\""))
    assertRecusa("período inválido", trocar("\"semanal\"", "\"anual\""))
    assertRecusa("maior que zero", trocar("\"valorCentavos\": 10000", "\"valorCentavos\": 0"))
    assertRecusa("usa uma categoria que não existe", trocar("[\"$ALIMENTACAO\"]", "[\"x\"]"))
    assertRecusa(
      "categoria repetida",
      trocar("[\"$ALIMENTACAO\"]", "[\"$ALIMENTACAO\", \"$ALIMENTACAO\"]"),
    )
    // Falta de campo obrigatório, inclusive o teto, que não pode virar "sem teto" em silêncio.
    assertRecusa("incompleto", trocar(", \"tetoMetaCentesimos\": 150", ""))
  }

  @Test
  fun `recusa ID de limite repetido`() {
    val limite = fixture.substringAfter("\"limites\": [").substringBeforeLast("]}")
    assertRecusa("limites com ID repetido", trocar(limite, "$limite, $limite"))
  }

  @Test
  fun `recusa percentuais de alerta invalidos`() {
    assertRecusa("fora de 1 a 200", trocar("[80, 100]", "[0, 100]"))
    assertRecusa("fora de 1 a 200", trocar("[80, 100]", "[80, 201]"))
    assertRecusa("fora de ordem", trocar("[80, 100]", "[100, 80]"))
    assertRecusa("repetidos", trocar("[80, 100]", "[80, 80]"))
    assertRecusa("sem nenhum percentual", trocar("[80, 100]", "[]"))
  }

  @Test
  fun `recusa meta diaria invalida`() {
    assertRecusa("modo de meta diária", trocar("\"nenhuma\"", "\"outra\""))
    assertRecusa("só existe em limite mensal", trocar("\"nenhuma\"", "\"recalculada\""))
    assertRecusa(
      "fora do modo fixa",
      trocar("\"metaFixaCentavos\": null", "\"metaFixaCentavos\": 500"),
    )
    val fixaSemValor = trocar("\"semanal\"", "\"mensal\"").replace("\"nenhuma\"", "\"fixa\"")
    assertRecusa("meta fixa maior que zero", fixaSemValor)
    assertRecusa(
      "meta fixa maior que zero",
      fixaSemValor.replace("\"metaFixaCentavos\": null", "\"metaFixaCentavos\": 0"),
    )
  }

  @Test
  fun `leitura para no limite de tamanho`() {
    val bytes = ByteArray(10) { it.toByte() }
    assertArrayEquals(bytes, ConfigImportador.lerLimitado(bytes.inputStream(), limite = 10))
    assertThrows(ConfigRecusadaException::class.java) {
      ConfigImportador.lerLimitado(bytes.inputStream(), limite = 9)
    }
  }

  /** Garante que o trecho existe uma única vez, para o teste não passar por engano. */
  private fun trocar(de: String, para: String): String {
    assertEquals("Trecho deve ser único na fixture: $de", 2, fixture.split(de).size)
    return fixture.replace(de, para)
  }

  private fun assertRecusa(trecho: String, texto: String) {
    val erro = assertThrows(ConfigRecusadaException::class.java) { ConfigContract.interpretar(texto) }
    assertTrue("Mensagem inesperada: ${erro.message}", erro.message!!.contains(trecho))
  }

  private companion object {
    const val ALIMENTACAO = "11111111-1111-4111-8111-111111111111"
    const val CAFE = "22222222-2222-4222-8222-222222222222"
    const val SALARIO = "33333333-3333-4333-8333-333333333333"
    const val ANTIGA = "44444444-4444-4444-8444-444444444444"
  }
}

/** Fixture idêntica à do repositório do desktop. */
internal object ConfigFixture {
  fun texto(): String =
    checkNotNull(javaClass.classLoader?.getResource("config_mobile_v1_ficticia.json")).readText()
}
