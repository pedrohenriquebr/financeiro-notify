package com.example.data

import com.example.domain.CifraCanal
import com.example.domain.CifraRecusadaException
import com.example.domain.DiaSemana
import com.example.domain.EntradaLimiares
import com.example.domain.LembreteAlmoco
import com.example.domain.ModoMetaDiaria
import com.example.domain.NaturezaMovimento
import com.example.domain.PadraoRegra
import com.example.domain.PeriodoLimite
import com.example.domain.TipoPadraoRegra
import kotlinx.serialization.Serializable
import kotlinx.serialization.SerializationException
import kotlinx.serialization.json.Json

/**
 * Configuração exportada pelo desktop (schemaVersion 1); o desktop testa a mesma fixture.
 * Só traz categorias, valores planejados, limites, regras e o lembrete de almoço. Campos
 * desconhecidos são ignorados e não são gravados.
 */
@Serializable
data class ConfigMobileV1(
  val schemaVersion: Int,
  val configVersao: Long,
  val geradoEm: String,
  val categorias: List<CategoriaConfigV1>,
  val orcamento: List<OrcamentoConfigV1>,
  val metas: List<MetaConfigV1>,
  /** Opcional: arquivos gerados antes deste campo continuam válidos. */
  val limites: List<LimiteConfigV1> = emptyList(),
  /** null = arquivo anterior a este campo: mantém as regras do celular. Lista vazia apaga todas. */
  val regras: List<RegraConfigV1>? = null,
  /** null = arquivo sem o campo: mantém o lembrete do celular. */
  val lembreteAlmoco: LembreteAlmocoConfigV1? = null,
  /** Opcional: pública do desktop para a cifra do canal; só vale depois de confirmada na tela. */
  val canalCifra: CanalCifraConfigV1? = null,
)

@Serializable
data class CanalCifraConfigV1(
  /** SPKI P-256 em base64. */
  val chavePublicaDesktop: String,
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

@Serializable
data class LimiteConfigV1(
  /** Estável e escolhido por quem configura: é por ele que uma nova importação atualiza o limite. */
  val id: String,
  val nome: String,
  /** Código de [PeriodoLimite]. */
  val periodo: String,
  val valorCentavos: Long,
  /** Categorias do próprio arquivo; vazia = qualquer gasto. */
  val categoriaIds: List<String>,
  val alertas: Boolean,
  val limiares: List<Int>,
  /** Código de [ModoMetaDiaria]. */
  val modoMeta: String,
  /** Só em [ModoMetaDiaria.FIXA]. */
  val metaFixaCentavos: Long? = null,
  /** null = sem teto. Sem valor padrão, para que a falta do campo não vire "sem teto". */
  val tetoMetaCentesimos: Int?,
  val pausado: Boolean,
)

/**
 * Regra de categorização do desktop; ver a semântica em MotorRegras. Os campos que aceitam null não
 * têm valor padrão: se um deles faltasse, a regra passaria a valer para mais capturas em silêncio.
 */
@Serializable
data class RegraConfigV1(
  val id: String,
  val padrao: String,
  /** Código de [TipoPadraoRegra]. */
  val tipoPadrao: String,
  val categoriaId: String,
  /** "gasto", "receita" ou null = sem natureza sugerida. */
  val natureza: String?,
  /** -1 = só saída, 1 = só entrada, null = qualquer. */
  val sinal: Int?,
  /** A menor vence; empate segue a ordem do arquivo. */
  val prioridade: Int,
  val ativa: Boolean,
  /** Faixa sobre o valor absoluto. */
  val minCentavos: Long?,
  val maxCentavos: Long?,
  /** "conta-<número>", o ID da conta no retrato do desktop; null = qualquer conta. */
  val contaId: String?,
)

/** Lembrete de almoço; ver em [paraLinha] o que acontece se ele foi editado no celular. */
@Serializable
data class LembreteAlmocoConfigV1(
  val ligado: Boolean,
  /** "HH:mm", de 00:00 a 23:59. */
  val horario: String,
  /** Códigos de [DiaSemana]: "seg", "ter", "qua", "qui", "sex", "sab", "dom". */
  val dias: List<String>,
  /** Categoria do próprio arquivo cujo gasto conta como almoço, com as que estão abaixo dela. */
  val categoriaId: String,
  /** Limite do próprio arquivo; null = o celular usa o semanal que tem a categoria. */
  val limiteId: String? = null,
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

  private val REGEX_CONTA = Regex("conta-[0-9]+")
  private val NATUREZAS_DE_REGRA =
    setOf(null, NaturezaMovimento.GASTO.codigo, NaturezaMovimento.RECEITA.codigo)
  private val SINAIS_DE_REGRA = setOf(null, -1, 1)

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
    validarLimites(config)
    validarRegras(config)
    validarLembreteAlmoco(config)
    config.canalCifra?.let {
      try {
        CifraCanal.lerPublica(it.chavePublicaDesktop)
      } catch (e: CifraRecusadaException) {
        recusar("A chave pública do desktop no arquivo é inválida.")
      }
    }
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

  private fun validarLimites(config: ConfigMobileV1) {
    val idsCategorias = config.categorias.map { it.id }.toSet()
    val ids = HashSet<String>()
    config.limites.forEach {
      exigir(it.id.isNotBlank() && it.nome.isNotBlank()) { "Há limite sem ID ou sem nome." }
      exigir(ids.add(it.id)) { "Há limites com ID repetido." }

      val periodo = PeriodoLimite.deCodigo(it.periodo)
      exigir(periodo != null) { "O limite \"${it.nome}\" tem período inválido." }
      exigir(it.valorCentavos > 0) { "O limite \"${it.nome}\" precisa de valor maior que zero." }

      exigir(it.limiares.all { limiar -> limiar in EntradaLimiares.ACEITOS }) {
        "O limite \"${it.nome}\" tem percentual de alerta fora de 1 a 200."
      }
      exigir(it.limiares.zipWithNext().all { (antes, depois) -> antes < depois }) {
        "O limite \"${it.nome}\" tem percentuais de alerta repetidos ou fora de ordem."
      }
      exigir(!it.alertas || it.limiares.isNotEmpty()) {
        "O limite \"${it.nome}\" tem alertas ligados sem nenhum percentual."
      }

      val modo = ModoMetaDiaria.deCodigo(it.modoMeta)
      exigir(modo != null) { "O limite \"${it.nome}\" tem modo de meta diária inválido." }
      exigir(modo == ModoMetaDiaria.NENHUMA || periodo == PeriodoLimite.MENSAL) {
        "O limite \"${it.nome}\" tem meta diária, que só existe em limite mensal."
      }
      val metaFixa = it.metaFixaCentavos
      if (modo == ModoMetaDiaria.FIXA) {
        exigir(metaFixa != null && metaFixa > 0) {
          "O limite \"${it.nome}\" precisa de meta fixa maior que zero."
        }
      } else {
        exigir(metaFixa == null) { "O limite \"${it.nome}\" tem meta fixa fora do modo fixa." }
      }

      exigir(it.categoriaIds.all { id -> id in idsCategorias }) {
        "O limite \"${it.nome}\" usa uma categoria que não existe no arquivo."
      }
      exigir(it.categoriaIds.toSet().size == it.categoriaIds.size) {
        "O limite \"${it.nome}\" tem categoria repetida."
      }
    }
  }

  /** As mensagens citam só o ID: o padrão pode conter nome de pessoa ou de estabelecimento. */
  private fun validarRegras(config: ConfigMobileV1) {
    val idsCategorias = config.categorias.map { it.id }.toSet()
    val ids = HashSet<String>()
    config.regras.orEmpty().forEach {
      exigir(it.id.isNotBlank()) { "Há regra sem ID." }
      exigir(ids.add(it.id)) { "Há regras com ID repetido." }

      val tipo = TipoPadraoRegra.deCodigo(it.tipoPadrao)
        ?: recusar("A regra \"${it.id}\" tem tipo de padrão inválido.")
      exigir(it.padrao.isNotBlank()) { "A regra \"${it.id}\" está sem padrão." }
      exigir(PadraoRegra.compilar(tipo, it.padrao) != null) {
        "A regra \"${it.id}\" tem uma expressão que este celular não consegue ler."
      }

      exigir(it.categoriaId in idsCategorias) {
        "A regra \"${it.id}\" usa uma categoria que não existe no arquivo."
      }
      exigir(it.natureza in NATUREZAS_DE_REGRA) { "A regra \"${it.id}\" tem natureza inválida." }
      exigir(it.sinal in SINAIS_DE_REGRA) { "A regra \"${it.id}\" tem sinal inválido." }

      val min = it.minCentavos
      val max = it.maxCentavos
      exigir((min == null || min >= 0) && (max == null || max >= 0)) {
        "A regra \"${it.id}\" tem faixa de valor negativa."
      }
      exigir(min == null || max == null || min <= max) {
        "A regra \"${it.id}\" tem valor mínimo maior que o máximo."
      }
      exigir(it.contaId == null || REGEX_CONTA.matches(it.contaId)) {
        "A regra \"${it.id}\" tem conta inválida."
      }
    }
  }

  private fun validarLembreteAlmoco(config: ConfigMobileV1) {
    val lembrete = config.lembreteAlmoco ?: return
    exigir(LembreteAlmoco.lerHorario(lembrete.horario) != null) {
      "O lembrete de almoço tem horário inválido."
    }
    exigir(lembrete.dias.all { DiaSemana.deCodigo(it) != null }) {
      "O lembrete de almoço tem dia da semana inválido."
    }
    exigir(lembrete.dias.toSet().size == lembrete.dias.size) {
      "O lembrete de almoço tem dia da semana repetido."
    }
    exigir(!lembrete.ligado || lembrete.dias.isNotEmpty()) {
      "O lembrete de almoço está ligado sem nenhum dia da semana."
    }
    exigir(config.categorias.any { it.id == lembrete.categoriaId }) {
      "O lembrete de almoço usa uma categoria que não existe no arquivo."
    }
    exigir(lembrete.limiteId == null || config.limites.any { it.id == lembrete.limiteId }) {
      "O lembrete de almoço usa um limite que não existe no arquivo."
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
