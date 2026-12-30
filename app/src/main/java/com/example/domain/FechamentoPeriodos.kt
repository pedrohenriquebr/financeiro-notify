package com.example.domain

import com.example.data.ConfigCategoriaEntity
import com.example.data.PeriodoLimiteEntity
import java.time.LocalDate

/** O que gravar e apagar em periodos_limite. */
data class DecisaoPeriodos(
  val gravar: List<PeriodoLimiteEntity>,
  val remover: List<PeriodoLimiteEntity>,
)

/**
 * Fecha os períodos vencidos e registra o excesso de cada um, sem Android e sem relógio. Repetir
 * com os mesmos dados não muda nada.
 *
 * - O acompanhamento começa no período corrente da primeira avaliação; nada anterior é cobrado.
 * - Cada limite tem um período aberto. Vencido, é fechado, junto com os que passaram sem o app
 *   ser aberto.
 * - Lançamento que chega atrasado aumenta o excesso registrado; nada o diminui sozinho.
 */
object FechamentoPeriodos {

  fun avaliar(
    limites: List<Limite>,
    registrados: List<PeriodoLimiteEntity>,
    lancamentos: List<LancamentoGasto>,
    categorias: List<ConfigCategoriaEntity>,
    hoje: LocalDate,
  ): DecisaoPeriodos {
    val gravar = mutableListOf<PeriodoLimiteEntity>()
    val idsAtuais = limites.map { it.id }.toSet()
    // Limite que sumiu (ex.: importação) recomeça do zero se voltar; o já fechado fica guardado.
    val remover = registrados.filter { !it.fechado && it.limiteId !in idsAtuais }.toMutableList()
    val porLimite = registrados.groupBy { it.limiteId }

    fun excesso(linha: PeriodoLimiteEntity): Long {
      if (!linha.ativo) return 0L
      val periodo = PeriodoLimite.deCodigo(linha.periodo) ?: return 0L
      val foto = Limite(
        id = linha.limiteId,
        nome = "",
        periodo = periodo,
        valorCentavos = linha.valorCentavos,
        categorias = linha.categoriaIds.split('\n')
          .filter { it.isNotEmpty() }
          .map { CategoriaLimite(it, "") },
      )
      val fim = JanelaLimite.de(periodo, LocalDate.parse(linha.inicio)).fim
      val gasto = CalculoLimites.progresso(foto, lancamentos, categorias, fim).confirmadoCentavos
      return (gasto - linha.valorCentavos).coerceAtLeast(0L)
    }

    fun fechar(linha: PeriodoLimiteEntity) =
      linha.copy(fechado = true, excessoCentavos = maxOf(linha.excessoCentavos, excesso(linha)))

    fun vencido(linha: PeriodoLimiteEntity): Boolean {
      val periodo = PeriodoLimite.deCodigo(linha.periodo) ?: return false
      return JanelaLimite.de(periodo, LocalDate.parse(linha.inicio)).fim < hoje
    }

    for (limite in limites) {
      val linhas = porLimite[limite.id].orEmpty()
      val existentes = linhas.associateBy { it.periodo to it.inicio }
      val atual = JanelaLimite.de(limite.periodo, hoje)

      linhas.filter { it.fechado && vencido(it) }.forEach { linha ->
        val novo = fechar(linha)
        if (novo != linha) gravar += novo
      }

      for (aberto in linhas.filter { !it.fechado }) {
        if (vencido(aberto)) {
          gravar += fechar(aberto)
          if (aberto.periodo != limite.periodo.codigo) continue
          var dia = JanelaLimite.de(limite.periodo, LocalDate.parse(aberto.inicio)).fim.plusDays(1)
          while (dia < atual.inicio) {
            val janela = JanelaLimite.de(limite.periodo, dia)
            if ((limite.periodo.codigo to janela.inicio.toString()) !in existentes) {
              gravar += fechar(foto(limite, janela.inicio))
            }
            dia = janela.fim.plusDays(1)
          }
        } else if (
          aberto.periodo != limite.periodo.codigo || aberto.inicio != atual.inicio.toString()
        ) {
          // Tipo de período trocado ou relógio atrasado: esse período não chegou a fechar.
          remover += aberto
        }
      }

      val daJanela = existentes[limite.periodo.codigo to atual.inicio.toString()]
      if (daJanela?.fechado != true) {
        val novo = foto(limite, atual.inicio)
        if (novo != daJanela) gravar += novo
      }
    }
    return DecisaoPeriodos(gravar, remover)
  }

  private fun foto(limite: Limite, inicio: LocalDate) = PeriodoLimiteEntity(
    limiteId = limite.id,
    periodo = limite.periodo.codigo,
    inicio = inicio.toString(),
    valorCentavos = limite.valorCentavos,
    categoriaIds = limite.categorias.map { it.id }.sorted().joinToString("\n"),
    ativo = limite.ativo,
    fechado = false,
    excessoCentavos = 0L,
    abatidoCentavos = 0L,
  )
}
