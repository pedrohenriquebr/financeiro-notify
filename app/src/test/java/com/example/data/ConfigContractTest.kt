package com.example.data

import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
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
        CategoriaConfigV1(TRANSPORTE, "Transporte", null, "despesa", "variavel", false),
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
      regras = listOf(
        regra("regra-1", "*UBER*", "wildcard", TRANSPORTE, prioridade = 10),
        regra("regra-2", "shark|tubarao", "regex", ALIMENTACAO, prioridade = 20),
        regra("regra-3", "*99 FOOD*", "wildcard", ALIMENTACAO, prioridade = 30),
      ),
      lembreteAlmoco = LembreteAlmocoConfigV1(
        ligado = true,
        horario = "12:00",
        dias = listOf("seg", "ter", "qua", "sex"),
        categoriaId = ALIMENTACAO,
        limiteId = "limite-comida-fora",
      ),
    )
    assertEquals(esperado, ConfigContract.interpretar(fixture))
  }

  @Test
  fun `arquivo sem regras continua valido e difere de lista vazia`() {
    val semCampo = fixture.substringBefore(", \"regras\"") + "}"
    assertNull(ConfigContract.interpretar(semCampo).regras)
    assertEquals(
      // O corte leva junto o lembrete, que vem depois das regras.
      ConfigContract.interpretar(fixture).copy(regras = null, lembreteAlmoco = null),
      ConfigContract.interpretar(semCampo),
    )

    val vazia = fixture.substringBefore(", \"regras\"") + ", \"regras\": []}"
    assertEquals(emptyList<RegraConfigV1>(), ConfigContract.interpretar(vazia).regras)
  }

  @Test
  fun `aceita regra com todos os campos opcionais preenchidos ou nulos`() {
    val completa = comRegra(
      """"natureza": "receita", "sinal": 1, "minCentavos": 100, "maxCentavos": 100, "contaId": "conta-42""""
    )
    val regra = ConfigContract.interpretar(completa).regras!!.single()
    assertEquals("receita", regra.natureza)
    assertEquals(1, regra.sinal)
    assertEquals(100L, regra.minCentavos)
    assertEquals(100L, regra.maxCentavos)
    assertEquals("conta-42", regra.contaId)

    val qualquer = comRegra(
      """"natureza": null, "sinal": null, "minCentavos": null, "maxCentavos": null, "contaId": null"""
    )
    val livre = ConfigContract.interpretar(qualquer).regras!!.single()
    assertNull(livre.natureza)
    assertNull(livre.sinal)
  }

  @Test
  fun `recusa regras invalidas`() {
    assertRecusa("regra sem ID", trocar("\"regra-1\"", "\" \""))
    assertRecusa("regras com ID repetido", trocar("\"regra-1\"", "\"regra-2\""))
    assertRecusa("sem padrão", trocar("\"*UBER*\"", "\" \""))
    assertRecusa("tipo de padrão", trocar("\"regex\"", "\"glob\""))
    assertRecusa(
      "categoria que não existe",
      trocar("\"wildcard\", \"categoriaId\": \"$TRANSPORTE\"", "\"wildcard\", \"categoriaId\": \"x\""),
    )

    val validos = mapOf(
      "natureza" to "\"gasto\"",
      "sinal" to "-1",
      "minCentavos" to "null",
      "maxCentavos" to "null",
      "contaId" to "null",
    )
    fun com(vararg trocas: Pair<String, String>): String =
      comRegra((validos + trocas).entries.joinToString { "\"${it.key}\": ${it.value}" })
    // O texto de base é válido: cada recusa abaixo vem só do campo trocado.
    ConfigContract.interpretar(com())

    assertRecusa("natureza inválida", com("natureza" to "\"transferencia_propria\""))
    assertRecusa("sinal inválido", com("sinal" to "0"))
    assertRecusa("sinal inválido", com("sinal" to "2"))
    assertRecusa("faixa de valor negativa", com("minCentavos" to "-1"))
    assertRecusa("faixa de valor negativa", com("maxCentavos" to "-1"))
    assertRecusa("mínimo maior", com("minCentavos" to "200", "maxCentavos" to "100"))
    assertRecusa("conta inválida", com("contaId" to "\"conta-\""))
    assertRecusa("conta inválida", com("contaId" to "\"42\""))
    // Sem o campo, a regra valeria para qualquer conta sem ninguém perceber.
    assertRecusa("incompleto", com("contaId" to "null").replace(", \"contaId\": null", ""))
  }

  @Test
  fun `recusa regex invalida sem mostrar o padrao, mas wildcard sempre compila`() {
    val invalida = trocar("\"shark|tubarao\"", "\"sigilo[a-\"")
    assertRecusa("expressão", invalida)
    val erro = assertThrows(ConfigRecusadaException::class.java) { ConfigContract.interpretar(invalida) }
    assertTrue(erro.message!!.contains("regra-2"))
    assertFalse(erro.message!!.contains("sigilo"))

    ConfigContract.interpretar(trocar("\"*UBER*\"", "\"*[a-(*\""))
  }

  @Test
  fun `lembrete de almoco e opcional, e o limite dele tambem`() {
    val semCampo = fixture.substringBefore(", \"lembreteAlmoco\"") + "}"
    assertEquals(
      ConfigContract.interpretar(fixture).copy(lembreteAlmoco = null),
      ConfigContract.interpretar(semCampo),
    )

    val limite = "\"limiteId\": \"limite-comida-fora\""
    listOf(trocar(limite, "\"limiteId\": null"), trocar(", $limite", "")).forEach {
      assertNull(ConfigContract.interpretar(it).lembreteAlmoco!!.limiteId)
    }

    // Desligado, os dias não fazem falta.
    val desligado = trocar(DIAS, "[]").replace("\"ligado\": true", "\"ligado\": false")
    assertFalse(ConfigContract.interpretar(desligado).lembreteAlmoco!!.ligado)
  }

  @Test
  fun `recusa lembrete de almoco invalido`() {
    listOf("24:00", "12:60", "9:00", "12h", "12:00:00", "").forEach {
      assertRecusa("horário inválido", trocar("\"12:00\"", "\"$it\""))
    }
    assertRecusa("dia da semana inválido", trocar("\"seg\"", "\"segunda\""))
    assertRecusa("dia da semana repetido", trocar("\"seg\"", "\"ter\""))
    assertRecusa("sem nenhum dia", trocar(DIAS, "[]"))
    assertRecusa(
      "usa uma categoria que não existe",
      trocar("$DIAS, \"categoriaId\": \"$ALIMENTACAO\"", "$DIAS, \"categoriaId\": \"x\""),
    )
    assertRecusa(
      "usa um limite que não existe",
      trocar("\"limiteId\": \"limite-comida-fora\"", "\"limiteId\": \"x\""),
    )
    assertRecusa("incompleto", trocar("\"ligado\": true, ", ""))
  }

  private fun regra(
    id: String,
    padrao: String,
    tipo: String,
    categoriaId: String,
    prioridade: Int,
  ) = RegraConfigV1(
    id = id,
    padrao = padrao,
    tipoPadrao = tipo,
    categoriaId = categoriaId,
    natureza = "gasto",
    sinal = -1,
    prioridade = prioridade,
    ativa = true,
    minCentavos = null,
    maxCentavos = null,
    contaId = null,
  )

  /** A fixture com uma única regra; [campos] são os que aceitam null. */
  private fun comRegra(campos: String): String =
    fixture.substringBefore(", \"regras\"") +
      ", \"regras\": [{\"id\": \"regra-9\", \"padrao\": \"*a*\", \"tipoPadrao\": \"wildcard\", " +
      "\"categoriaId\": \"$ALIMENTACAO\", \"prioridade\": 1, \"ativa\": true, $campos}]}"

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
    assertRecusa(
      "categoria que não existe",
      trocar("\"categoriaId\": \"$ALIMENTACAO\", \"itemNome\"", "\"categoriaId\": \"x\", \"itemNome\""),
    )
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
      ConfigContract.interpretar(fixture)
        .copy(limites = emptyList(), regras = null, lembreteAlmoco = null),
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
    assertRecusa("limite sem ID", trocar("\"id\": \"limite-comida-fora\"", "\"id\": \" \""))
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
    val limite = fixture.substringAfter("\"limites\": [").substringBefore("], \"regras\"")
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
    const val TRANSPORTE = "55555555-5555-4555-8555-555555555555"

    /** Os dias do lembrete, como estão na fixture. */
    const val DIAS = "[\"seg\", \"ter\", \"qua\", \"sex\"]"
  }
}

/** Fixture idêntica à do repositório do desktop. */
internal object ConfigFixture {
  fun texto(): String =
    checkNotNull(javaClass.classLoader?.getResource("config_mobile_v1_ficticia.json")).readText()
}
