package com.example.domain

import com.example.data.ConfigMetaEntity
import com.example.data.ConfigOrcamentoEntity

/** Conversão entre o texto digitado em reais e centavos, sem Float nem Double. */
object EntradaReais {

  /** R$ 999.999.999,99: evita estouro nas contas com percentuais e multiplicadores. */
  const val MAXIMO_CENTAVOS = 99_999_999_999L

  private val COM_VIRGULA = Regex("""([0-9]+|[0-9]{1,3}(?:\.[0-9]{3})+),([0-9]{1,2})""")
  private val INTEIRO = Regex("""[0-9]+|[0-9]{1,3}(?:\.[0-9]{3})+""")

  /** Teclados sem vírgula: "12.5" e "12.50" são decimais; "1.234" é milhar. */
  private val COM_PONTO = Regex("""([0-9]+)\.([0-9]{1,2})""")

  /** null se o texto não for um valor em reais ou passar de [MAXIMO_CENTAVOS]. */
  fun paraCentavos(texto: String): Long? {
    val limpo = texto.trim().removePrefix("R$").trim()
    val decimal = COM_VIRGULA.matchEntire(limpo) ?: COM_PONTO.matchEntire(limpo)
    if (decimal == null && !INTEIRO.matches(limpo)) return null
    val reais = (decimal?.groupValues?.get(1) ?: limpo).replace(".", "").toLongOrNull()
    val fracao = decimal?.groupValues?.get(2).orEmpty().padEnd(2, '0').toLong()
    if (reais == null || reais > MAXIMO_CENTAVOS / 100L) return null
    return reais * 100L + fracao
  }

  /** Ex.: 123456 -> "1234,56". */
  fun paraTexto(centavos: Long): String =
    "${centavos / 100L},${(centavos % 100L).toString().padStart(2, '0')}"
}

/** Percentuais de alerta digitados, por exemplo "50, 80, 100". */
object EntradaLimiares {
  val ACEITOS = 1..200

  private val SEPARADORES = Regex("""[,;\s]+""")

  /** Em ordem crescente; null se algo não for percentual de [ACEITOS] ou estiver repetido. */
  fun interpretar(texto: String): List<Int>? {
    val partes = texto.replace("%", " ").split(SEPARADORES).filter { it.isNotEmpty() }
    val valores = partes.mapNotNull { it.toIntOrNull() }.filter { it in ACEITOS }.distinct()
    return valores.sorted().takeIf { valores.size == partes.size }
  }

  fun paraTexto(limiares: List<Int>): String = limiares.joinToString(", ")
}

enum class CampoLimite { NOME, VALOR, META_FIXA, TETO, LIMIARES }

/**
 * O que está digitado na tela de criar ou editar. Aceita textos inválidos; [erros] diz o que
 * corrigir e [paraLimite] só devolve um limite válido.
 */
data class FormularioLimite(
  /** null = limite novo. */
  val id: String? = null,
  val criadoEmMs: Long? = null,
  val nome: String = "",
  val periodo: PeriodoLimite = PeriodoLimite.MENSAL,
  val valor: String = "",
  val categorias: List<CategoriaLimite> = emptyList(),
  val modoMeta: ModoMetaDiaria = ModoMetaDiaria.NENHUMA,
  val metaFixa: String = "",
  val tetoLigado: Boolean = true,
  /** Multiplicador da base diária, por exemplo "1,5". */
  val teto: String = textoDoTeto(Limite.TETO_PADRAO_CENTESIMOS),
  val alertas: Boolean = true,
  val limiares: String = EntradaLimiares.paraTexto(Limite.LIMIARES_PADRAO),
  val ativo: Boolean = true,
  val metaDesktopId: String? = null,
  val prazoMeta: String? = null,
  /** Não é editável: limite importado continua importado, e a próxima importação o sobrescreve. */
  val origem: OrigemLimite = OrigemLimite.MANUAL,
) {
  /** A meta por dia só existe em limite mensal. */
  private val modoEfetivo: ModoMetaDiaria
    get() = if (periodo == PeriodoLimite.MENSAL) modoMeta else ModoMetaDiaria.NENHUMA

  fun erros(): Map<CampoLimite, String> = buildMap {
    if (nome.isBlank()) put(CampoLimite.NOME, "Dê um nome ao limite.")
    if (valorPositivo(valor) == null) put(CampoLimite.VALOR, ERRO_VALOR)
    if (modoEfetivo == ModoMetaDiaria.FIXA && valorPositivo(metaFixa) == null) {
      put(CampoLimite.META_FIXA, ERRO_VALOR)
    }
    if (modoEfetivo == ModoMetaDiaria.RECALCULADA && tetoLigado && tetoCentesimos() == null) {
      put(CampoLimite.TETO, "Use um multiplicador de 1 a 10, por exemplo 1,5.")
    }
    val percentuais = EntradaLimiares.interpretar(limiares)
    if (percentuais == null) {
      put(CampoLimite.LIMIARES, "Use percentuais inteiros de 1 a 200, sem repetir.")
    } else if (alertas && percentuais.isEmpty()) {
      put(CampoLimite.LIMIARES, "Informe ao menos um percentual ou desligue os alertas.")
    }
  }

  /** null enquanto houver [erros]. [novoId] e [agoraMs] só são usados em limite novo. */
  fun paraLimite(novoId: String, agoraMs: Long): Limite? {
    if (erros().isNotEmpty()) return null
    return Limite(
      id = id ?: novoId,
      nome = nome.trim(),
      periodo = periodo,
      valorCentavos = valorPositivo(valor) ?: return null,
      categorias = categorias.distinctBy { it.id },
      alertas = alertas,
      limiares = EntradaLimiares.interpretar(limiares) ?: return null,
      modoMeta = modoEfetivo,
      metaFixaCentavos = if (modoEfetivo == ModoMetaDiaria.FIXA) valorPositivo(metaFixa) else null,
      tetoMetaCentesimos = when {
        modoEfetivo != ModoMetaDiaria.RECALCULADA -> Limite.TETO_PADRAO_CENTESIMOS
        tetoLigado -> tetoCentesimos()
        else -> null
      },
      ativo = ativo,
      metaDesktopId = metaDesktopId,
      prazoMeta = prazoMeta,
      criadoEmMs = criadoEmMs ?: agoraMs,
      origem = origem,
    )
  }

  /** "1,5" tem o mesmo formato de um valor em reais: 1,50 são 150 centésimos. */
  private fun tetoCentesimos(): Int? =
    EntradaReais.paraCentavos(teto)?.takeIf { it in TETO_ACEITO }?.toInt()

  companion object {
    private const val ERRO_VALOR = "Informe um valor em reais maior que zero, por exemplo 1.800,00."
    private val TETO_ACEITO = 100L..1_000L

    private fun valorPositivo(texto: String): Long? =
      EntradaReais.paraCentavos(texto)?.takeIf { it > 0L }

    /** Zero vira campo vazio, para o usuário preencher. */
    private fun textoDoValor(centavos: Long): String =
      if (centavos > 0L) EntradaReais.paraTexto(centavos) else ""

    private fun textoDoTeto(centesimos: Int): String = EntradaReais.paraTexto(centesimos.toLong())

    fun de(limite: Limite): FormularioLimite = FormularioLimite(
      id = limite.id,
      criadoEmMs = limite.criadoEmMs,
      nome = limite.nome,
      periodo = limite.periodo,
      valor = textoDoValor(limite.valorCentavos),
      categorias = limite.categorias,
      modoMeta = limite.modoMeta,
      metaFixa = textoDoValor(limite.metaFixaCentavos ?: 0L),
      tetoLigado = limite.tetoMetaCentesimos != null,
      teto = textoDoTeto(limite.tetoMetaCentesimos ?: Limite.TETO_PADRAO_CENTESIMOS),
      alertas = limite.alertas,
      limiares = EntradaLimiares.paraTexto(limite.limiares),
      ativo = limite.ativo,
      metaDesktopId = limite.metaDesktopId,
      prazoMeta = limite.prazoMeta,
      origem = limite.origem,
    )

    /** Cópia local editável; a meta do desktop não é alterada. */
    fun daMeta(meta: ConfigMetaEntity): FormularioLimite = FormularioLimite(
      nome = meta.nome,
      valor = textoDoValor(meta.alvoCentavos),
      metaDesktopId = meta.id,
      prazoMeta = meta.prazo,
    )

    /** Limite local a partir de um item do orçamento, que não é alterado. */
    fun doOrcamento(item: ConfigOrcamentoEntity, categoriaNome: String): FormularioLimite =
      FormularioLimite(
        nome = item.itemNome,
        valor = textoDoValor(item.planejadoCentavos),
        categorias = listOf(CategoriaLimite(item.categoriaId, categoriaNome)),
      )
  }
}

/** Atalhos de criação: só preenchem o formulário, e tudo continua editável. */
enum class ModeloLimite(val rotulo: String, val formulario: FormularioLimite) {
  DIA_A_DIA(
    "Dia a dia",
    FormularioLimite(nome = "Dia a dia", modoMeta = ModoMetaDiaria.RECALCULADA),
  ),
  DIARIO("Por dia", FormularioLimite(nome = "Gastos do dia", periodo = PeriodoLimite.DIARIO)),
  SEMANAL(
    "Por semana",
    FormularioLimite(nome = "Gastos da semana", periodo = PeriodoLimite.SEMANAL),
  ),
  EM_BRANCO("Em branco", FormularioLimite()),
}
