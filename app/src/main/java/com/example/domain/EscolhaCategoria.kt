package com.example.domain

import com.example.data.ConfigCategoriaEntity
import com.example.data.EventoDecisaoEntity
import com.example.data.NotificationRecordEntity
import com.example.parser.TextNormalizer

/** Categoria que pode ser escolhida (nunca arquivada). */
data class OpcaoCategoria(
  val id: String,
  val nome: String,
  /** Nomes da raiz até a categoria, por exemplo "A › B › C". */
  val caminho: String,
  /** 1 = raiz. */
  val nivel: Int,
) {
  /** Texto na lista em 2 níveis: a partir do terceiro nível, o caminho completo. */
  val rotulo: String get() = if (nivel <= 2) nome else caminho
}

/** Grupo (raiz) da lista em 2 níveis. */
data class GrupoCategorias(
  val id: String,
  val nome: String,
  /** null quando a raiz está arquivada: ela serve só de título para as filhas ainda ativas. */
  val opcaoRaiz: OpcaoCategoria?,
  /** Todos os descendentes ativos, de qualquer nível. */
  val filhas: List<OpcaoCategoria>,
)

/**
 * Lógica pura da escolha de categoria (tela Revisar, etapa 3).
 *
 * Só a própria categoria arquivada sai das opções: uma filha ativa de grupo arquivado continua
 * disponível, para que nada suma sem ter sido arquivado no desktop.
 */
object EscolhaCategoria {

  const val LIMITE_RECENTES = 6
  private const val SEPARADOR = " › "

  private val MAIS_RECENTE_PRIMEIRO =
    compareByDescending<EventoDecisaoEntity> { it.criadoEmMs }.thenByDescending { it.sequencia }

  /** Todas as categorias ativas, em ordem alfabética de caminho. */
  fun opcoes(categorias: List<ConfigCategoriaEntity>): List<OpcaoCategoria> {
    val porId = categorias.associateBy { it.id }
    return categorias
      .filter { !it.arquivada }
      .map { paraOpcao(linhagem(it, porId)) }
      .sortedBy { chaveBusca(it.caminho) }
  }

  fun grupos(categorias: List<ConfigCategoriaEntity>): List<GrupoCategorias> {
    val porId = categorias.associateBy { it.id }
    return categorias
      .filter { !it.arquivada }
      .map { linhagem(it, porId) }
      .groupBy { it.first() }
      .map { (raiz, linhagens) ->
        val opcoes = linhagens.map { paraOpcao(it) }
        GrupoCategorias(
          id = raiz.id,
          nome = raiz.nome,
          opcaoRaiz = opcoes.firstOrNull { it.id == raiz.id },
          filhas = opcoes.filter { it.id != raiz.id }.sortedBy { chaveBusca(it.caminho) },
        )
      }
      .sortedBy { chaveBusca(it.nome) }
  }

  /**
   * Busca sem acento nem caixa por nome e caminho. Todas as palavras precisam aparecer no caminho;
   * quem casa pelo próprio nome vem antes. Termo em branco devolve todas as opções.
   */
  fun buscar(categorias: List<ConfigCategoriaEntity>, termo: String): List<OpcaoCategoria> {
    val palavras = chaveBusca(termo).split(' ').filter { it.isNotEmpty() }
    return opcoes(categorias)
      .filter { contemTodas(it.caminho, palavras) }
      .sortedByDescending { contemTodas(it.nome, palavras) }
  }

  /**
   * Categoria do uso mais recente no mesmo estabelecimento, comparado sem acento nem caixa.
   * Decisões sem categoria, ou com categoria arquivada ou removida, são puladas.
   */
  fun sugerir(
    categorias: List<ConfigCategoriaEntity>,
    estabelecimento: String?,
    decisoesVigentes: Collection<EventoDecisaoEntity>,
    registros: List<NotificationRecordEntity>,
  ): OpcaoCategoria? {
    val procurado = chaveBusca(estabelecimento)
    if (procurado.isEmpty()) return null
    val idsDoEstabelecimento = registros
      .filter { chaveBusca(it.estabelecimento) == procurado }
      .map { it.id }
      .toSet()
    val decisoes = decisoesVigentes.filter { it.registroId in idsDoEstabelecimento }
    return usadasRecentemente(categorias, decisoes).firstOrNull()
  }

  /** Até [LIMITE_RECENTES] categorias distintas, da usada por último para a mais antiga. */
  fun recentes(
    categorias: List<ConfigCategoriaEntity>,
    decisoesVigentes: Collection<EventoDecisaoEntity>,
  ): List<OpcaoCategoria> =
    usadasRecentemente(categorias, decisoesVigentes).take(LIMITE_RECENTES)

  /** O nome vem da configuração atual, não do evento: categoria renomeada mostra o nome novo. */
  private fun usadasRecentemente(
    categorias: List<ConfigCategoriaEntity>,
    decisoes: Collection<EventoDecisaoEntity>,
  ): List<OpcaoCategoria> {
    val disponiveis = opcoes(categorias).associateBy { it.id }
    return decisoes
      .filter { it.tipo == TipoEventoDecisao.CLASSIFICACAO_DEFINIDA.codigo }
      .sortedWith(MAIS_RECENTE_PRIMEIRO)
      .mapNotNull { it.categoriaId }
      .distinct()
      .mapNotNull { disponiveis[it] }
  }

  /** Da raiz até [categoria]. A importação já recusa ciclos; a conferência evita laço infinito. */
  private fun linhagem(
    categoria: ConfigCategoriaEntity,
    porId: Map<String, ConfigCategoriaEntity>,
  ): List<ConfigCategoriaEntity> {
    val caminho = mutableListOf<ConfigCategoriaEntity>()
    var atual: ConfigCategoriaEntity? = categoria
    while (atual != null && atual !in caminho) {
      caminho.add(0, atual)
      atual = atual.paiId?.let { porId[it] }
    }
    return caminho
  }

  private fun paraOpcao(linhagem: List<ConfigCategoriaEntity>): OpcaoCategoria {
    val categoria = linhagem.last()
    return OpcaoCategoria(
      id = categoria.id,
      nome = categoria.nome,
      caminho = linhagem.joinToString(SEPARADOR) { it.nome },
      nivel = linhagem.size,
    )
  }

  private fun contemTodas(texto: String, palavras: List<String>): Boolean {
    val chave = chaveBusca(texto)
    return palavras.all { it in chave }
  }

  private fun chaveBusca(texto: String?): String = TextNormalizer.paraBuscaSemAcento(texto)
}
