package com.example.domain

import com.example.data.ConfigCategoriaEntity
import com.example.data.EventoDecisaoEntity
import com.example.data.NotificationRecordEntity
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

/** Lista, busca, sugestão e recentes na escolha de categoria (dados FICTICIOS). */
class EscolhaCategoriaTest {

  private val categorias = listOf(
    categoria("alim", "Alimentação"),
    categoria("fora", "Fora de casa", pai = "alim"),
    categoria("cafe", "Café", pai = "fora"),
    categoria("mercado", "Mercado", pai = "alim"),
    categoria("velha", "Categoria velha", pai = "alim", arquivada = true),
    categoria("transporte", "Transporte"),
  )

  @Test
  fun `busca ignora acento e caixa e encontra pelo caminho`() {
    // O próprio grupo vem primeiro; as filhas casam pelo caminho.
    assertEquals(
      listOf("alim", "fora", "cafe", "mercado"),
      EscolhaCategoria.buscar(categorias, "alimentacao").map { it.id },
    )
    assertEquals(listOf("cafe"), EscolhaCategoria.buscar(categorias, "CAFE").map { it.id })
    assertEquals(listOf("cafe"), EscolhaCategoria.buscar(categorias, "alimentacao cafe").map { it.id })
    assertEquals(emptyList<OpcaoCategoria>(), EscolhaCategoria.buscar(categorias, "velha"))
  }

  @Test
  fun `lista tem dois niveis e o terceiro aparece como caminho`() {
    val grupos = EscolhaCategoria.grupos(categorias)

    assertEquals(listOf("Alimentação", "Transporte"), grupos.map { it.nome })
    assertEquals(
      listOf("Fora de casa", "Alimentação › Fora de casa › Café", "Mercado"),
      grupos.first().filhas.map { it.rotulo },
    )
    assertEquals("alim", grupos.first().opcaoRaiz?.id)
    assertEquals(emptyList<OpcaoCategoria>(), grupos.last().filhas)
  }

  @Test
  fun `arquivada fica fora de todas as opcoes`() {
    val vigentes = listOf(decisao(1, categoriaId = "velha"))
    val registros = listOf(registro(1, "Loja Exemplo"))

    assertEquals(false, EscolhaCategoria.opcoes(categorias).any { it.id == "velha" })
    assertEquals(false, EscolhaCategoria.grupos(categorias).flatMap { it.filhas }.any { it.id == "velha" })
    assertEquals(emptyList<OpcaoCategoria>(), EscolhaCategoria.recentes(categorias, vigentes))
    assertNull(EscolhaCategoria.sugerir(categorias, "Loja Exemplo", vigentes, registros))
  }

  @Test
  fun `filha ativa de grupo arquivado continua disponivel`() {
    val grupo = EscolhaCategoria.grupos(
      listOf(
        categoria("g", "Grupo", arquivada = true),
        categoria("f", "Filha", pai = "g"),
      )
    ).single()

    assertNull(grupo.opcaoRaiz)
    assertEquals(listOf("f"), grupo.filhas.map { it.id })
  }

  @Test
  fun `sugere a ultima categoria usada no mesmo estabelecimento`() {
    val registros = listOf(
      registro(1, "PADARIA FICTÍCIA"),
      registro(2, "Padaria Ficticia"),
      registro(3, "Outra Loja"),
      registro(4, "Padaria Fictícia"),
    )
    val vigentes = listOf(
      decisao(2, categoriaId = "cafe"),
      decisao(1, categoriaId = "mercado"),
      decisao(3, categoriaId = "transporte"),
      decisao(4, categoriaId = null),
    )

    assertEquals("cafe", EscolhaCategoria.sugerir(categorias, " padaria  fictícia ", vigentes, registros)?.id)
    assertNull(EscolhaCategoria.sugerir(categorias, "Loja desconhecida", vigentes, registros))
    assertNull(EscolhaCategoria.sugerir(categorias, null, vigentes, registros))
  }

  @Test
  fun `recentes sao distintas, da mais nova para a mais antiga, no maximo seis`() {
    val oito = (1..8).map { categoria("c$it", "Categoria $it") }
    val vigentes = (1..8).map { decisao(it, categoriaId = "c$it") } +
      decisao(9, categoriaId = "c1") +
      decisao(10, categoriaId = null, tipo = TipoEventoDecisao.IGNORADO)

    assertEquals(
      listOf("c1", "c8", "c7", "c6", "c5", "c4"),
      EscolhaCategoria.recentes(oito, vigentes).map { it.id },
    )
  }

  private fun categoria(
    id: String,
    nome: String,
    pai: String? = null,
    arquivada: Boolean = false,
  ) = ConfigCategoriaEntity(id, nome, pai, "despesa", "variavel", arquivada)

  /** [n] define o registro de origem e a ordem cronológica. */
  private fun decisao(
    n: Int,
    categoriaId: String?,
    tipo: TipoEventoDecisao = TipoEventoDecisao.CLASSIFICACAO_DEFINIDA,
  ) = EventoDecisaoEntity(
    eventoId = "e-$n",
    dispositivoId = "dispositivo-ficticio",
    sequencia = n.toLong(),
    criadoEmMs = 1_000L * n,
    tipo = tipo.codigo,
    registroId = "r-$n",
    chaveNotificacao = "chave-$n",
    grupoId = "chave-$n",
    natureza = null,
    categoriaId = categoriaId,
    categoriaNome = null,
    configVersao = null,
    nota = null,
  )

  private fun registro(n: Int, estabelecimento: String?) = NotificationRecordEntity(
    id = "r-$n",
    conteudoHash = "h-$n",
    chaveNotificacao = "chave-$n",
    banco = "inter",
    pacote = "br.com.exemplo",
    quandoMs = 1_000L * n,
    dataHora = "2030-01-15T10:00:00-03:00",
    valorCentavos = null,
    moeda = null,
    sinal = null,
    tipo = "compra",
    situacao = "efetivada",
    estabelecimento = estabelecimento,
    titulo = "Compra",
    texto = "Compra de exemplo",
    revisar = false,
    motivosRevisaoJson = "[]",
    criadoEmMs = 1_000L * n,
  )
}
