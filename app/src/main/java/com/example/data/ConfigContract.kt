package com.example.data

import kotlinx.serialization.Serializable
import kotlinx.serialization.SerializationException
import kotlinx.serialization.json.Json

/**
 * Configuração exportada pelo desktop (schemaVersion 1); o desktop testa a mesma fixture.
 * Só traz categorias e valores planejados. Campos desconhecidos são ignorados e não são gravados.
 */
@Serializable
data class ConfigMobileV1(
  val schemaVersion: Int,
  val configVersao: Long,
  val geradoEm: String,
  val categorias: List<CategoriaConfigV1>,
  val orcamento: List<OrcamentoConfigV1>,
  val metas: List<MetaConfigV1>,
)

@Serializable
data class CategoriaConfigV1(
  val id: String,
  val nome: String,
  val paiId: String? = null,
  val tipo: String,
  val natureza: String,
  val arquivada: Boolean,
)

@Serializable
data class OrcamentoConfigV1(
  val categoriaId: String,
  val itemNome: String,
  val ano: Int,
  val mes: Int,
  val planejadoCentavos: Long,
)

@Serializable
data class MetaConfigV1(
  val id: String,
  val nome: String,
  val alvoCentavos: Long,
  val prazo: String,
)

/** Arquivo recusado. A mensagem é exibida ao usuário; nada foi alterado. */
class ConfigRecusadaException(mensagem: String) : Exception(mensagem)

/** Leitura e validação do arquivo, sem Android nem banco. */
object ConfigContract {
  const val SCHEMA_VERSION = 1

  private val ANOS_ACEITOS = 2000..2100
  private val REGEX_DATA = Regex("""(\d{4})-(\d{2})-(\d{2})""")
  private val REGEX_INSTANTE =
    Regex("""(\d{4}-\d{2}-\d{2})T\d{2}:\d{2}:\d{2}(?:\.\d+)?(?:Z|[+-]\d{2}:\d{2})""")

  private val json = Json { ignoreUnknownKeys = true }

  /** Lido antes do restante, para que um formato futuro receba a mensagem certa. */
  @Serializable
  private data class Cabecalho(val schemaVersion: Int? = null)

  /** Devolve a configuração já validada ou lança [ConfigRecusadaException]. */
  fun interpretar(texto: String): ConfigMobileV1 {
    val conteudo = texto.removePrefix("\uFEFF")
    val config = try {
      val schema = json.decodeFromString<Cabecalho>(conteudo).schemaVersion
        ?: recusar("O arquivo não é uma configuração do desktop.")
      if (schema != SCHEMA_VERSION) {
        recusar("Formato $schema não suportado: este app lê somente o formato $SCHEMA_VERSION.")
      }
      json.decodeFromString<ConfigMobileV1>(conteudo)
    } catch (e: SerializationException) {
      // A mensagem original traz trechos do arquivo; não repassar.
      recusar("O arquivo não é uma configuração do desktop ou está incompleto.")
    }
    validar(config)
    return config
  }

  /** [atual] é null antes da primeira importação. */
  fun exigirVersaoMaisNova(nova: Long, atual: Long?) {
    if (atual == null || nova > atual) return
    recusar(
      if (nova == atual) {
        "A versão $nova já está importada."
      } else {
        "O arquivo é da versão $nova, mais antiga que a atual ($atual)."
      }
    )
  }

  private fun validar(config: ConfigMobileV1) {
    exigir(config.configVersao > 0) { "A versão da configuração é inválida." }
    exigir(instanteValido(config.geradoEm)) { "A data de geração do arquivo é inválida." }
    validarCategorias(config.categorias)
    validarOrcamento(config)
    validarMetas(config.metas)
  }

  private fun validarCategorias(categorias: List<CategoriaConfigV1>) {
    categorias.forEach {
      exigir(it.id.isNotBlank() && it.nome.isNotBlank()) { "Há categoria sem ID ou sem nome." }
      exigir(it.tipo.isNotBlank() && it.natureza.isNotBlank()) {
        "A categoria \"${it.nome}\" está sem tipo ou natureza."
      }
    }
    val porId = categorias.associateBy { it.id }
    exigir(porId.size == categorias.size) { "Há categorias com ID repetido." }
    categorias.forEach {
      exigir(it.paiId == null || porId.containsKey(it.paiId)) {
        "O grupo da categoria \"${it.nome}\" não existe no arquivo."
      }
    }

    // Sobe de cada categoria até a raiz ou até um trecho já conferido.
    val semCiclo = HashSet<String>()
    for (inicio in categorias) {
      val percurso = HashSet<String>()
      var atual: CategoriaConfigV1? = inicio
      while (atual != null && atual.id !in semCiclo) {
        exigir(percurso.add(atual.id)) {
          "A hierarquia da categoria \"${inicio.nome}\" forma um ciclo."
        }
        atual = atual.paiId?.let { porId[it] }
      }
      semCiclo.addAll(percurso)
    }
  }

  private fun validarOrcamento(config: ConfigMobileV1) {
    val idsCategorias = config.categorias.map { it.id }.toSet()
    val chaves = HashSet<List<Any>>()
    config.orcamento.forEach {
      exigir(it.itemNome.isNotBlank()) { "Há item de orçamento sem nome." }
      exigir(it.categoriaId in idsCategorias) {
        "O orçamento \"${it.itemNome}\" usa uma categoria que não existe no arquivo."
      }
      exigir(it.mes in 1..12 && it.ano in ANOS_ACEITOS) {
        "O orçamento \"${it.itemNome}\" tem mês ou ano inválido."
      }
      exigir(it.planejadoCentavos >= 0) { "O orçamento \"${it.itemNome}\" tem valor negativo." }
      exigir(chaves.add(listOf(it.categoriaId, it.itemNome, it.ano, it.mes))) {
        "O orçamento \"${it.itemNome}\" está repetido em ${it.mes}/${it.ano}."
      }
    }
  }

  private fun validarMetas(metas: List<MetaConfigV1>) {
    val ids = HashSet<String>()
    metas.forEach {
      exigir(it.id.isNotBlank() && it.nome.isNotBlank()) { "Há meta sem ID ou sem nome." }
      exigir(ids.add(it.id)) { "Há metas com ID repetido." }
      exigir(it.alvoCentavos >= 0) { "A meta \"${it.nome}\" tem valor negativo." }
      exigir(dataValida(it.prazo)) { "A meta \"${it.nome}\" tem prazo inválido." }
    }
  }

  private fun instanteValido(texto: String): Boolean {
    val partes = REGEX_INSTANTE.matchEntire(texto) ?: return false
    return dataValida(partes.groupValues[1])
  }

  private fun dataValida(texto: String): Boolean {
    val partes = REGEX_DATA.matchEntire(texto) ?: return false
    val ano = partes.groupValues[1].toInt()
    val mes = partes.groupValues[2].toInt()
    val dia = partes.groupValues[3].toInt()
    val bissexto = ano % 4 == 0 && (ano % 100 != 0 || ano % 400 == 0)
    val ultimoDia = when (mes) {
      2 -> if (bissexto) 29 else 28
      4, 6, 9, 11 -> 30
      in 1..12 -> 31
      else -> return false
    }
    return dia in 1..ultimoDia
  }

  private inline fun exigir(condicao: Boolean, mensagem: () -> String) {
    if (!condicao) recusar(mensagem())
  }

  private fun recusar(mensagem: String): Nothing = throw ConfigRecusadaException(mensagem)
}
