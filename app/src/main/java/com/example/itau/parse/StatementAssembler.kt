package com.example.itau.parse

import com.example.itau.model.ErroImportacao
import com.example.itau.model.ImportacaoException
import java.time.LocalDate
import java.time.LocalDateTime
import java.time.LocalTime

data class MovimentoLido(val data: LocalDate, val texto: String, val centavos: Long)

data class SaldoLido(val data: LocalDate, val centavos: Long)

/** O que está escrito no PDF, na ordem dele, antes da conferência. */
data class Documento(
  val inicio: LocalDate,
  val fim: LocalDate,
  val emitidoEm: LocalDateTime,
  val movimentos: List<MovimentoLido>,
  val saldos: List<SaldoLido>,
  val saldoFinalCentavos: Long,
)

/** Percorre as páginas, classifica a tabela e une as continuações. */
object StatementAssembler {

  private const val MAX_CONTINUACOES = 2

  private val periodo = Regex(
    "PERIODO:? (?:DE )?([0-9]{2}/[0-9]{2}/[0-9]{4}) (?:A|ATE|-) ([0-9]{2}/[0-9]{2}/[0-9]{4})"
  )
  private val emissao = Regex(
    "EMITIDO EM:? ([0-9]{2}/[0-9]{2}/[0-9]{4})(?:(?: AS)? ([0-9]{2}):([0-9]{2})(?::([0-9]{2}))?)?"
  )
  private val comecaComData = Regex("[0-9]{2}/[0-9]{2}/[0-9]{4} .*")
  private val pareceMovimento = Regex("[0-9]{2}/[0-9]{2}/[0-9]{4} .*[0-9],[0-9]{2}")

  fun montar(linhas: List<Linha>): Documento {
    var periodoLido: Pair<LocalDate, LocalDate>? = null
    var emitidoEm: LocalDateTime? = null
    var rodape: Long? = null
    var tabelaAberta = false
    val movimentos = mutableListOf<MovimentoLido>()
    val saldos = mutableListOf<SaldoLido>()
    /** Continuações ainda aceitas pelo último movimento; -1 = não há a quem juntar. */
    var continuacoes = -1

    fun recusar(erro: ErroImportacao, pagina: Int? = null): Nothing =
      throw ImportacaoException(erro, pagina)

    for ((pagina, daPagina) in linhas.groupBy { it.pagina }) {
      var colunas: Colunas? = null
      for (linha in daPagina) {
        val cabecalho = LayoutDetector.colunas(linha)
        if (cabecalho != null) {
          colunas = cabecalho
          tabelaAberta = true
          continue
        }
        val atual = colunas
        if (atual == null) {
          // Fora da tabela: o texto é lido só para período e emissão, e descartado.
          if (!tabelaAberta) {
            periodo.find(linha.normalizado)?.let {
              val inicio = DateParser.data(it.groupValues[1])
              val fim = DateParser.data(it.groupValues[2])
              if (inicio == null || fim == null || fim < inicio) {
                recusar(ErroImportacao.PERIODO_DIVERGENTE, pagina)
              }
              periodoLido = inicio to fim
            }
            emissao.find(linha.normalizado)?.let { emitidoEm = instante(it, pagina) }
          } else if (pareceMovimento.matches(linha.normalizado)) {
            recusar(ErroImportacao.LINHA_NAO_CLASSIFICADA, pagina)
          }
          continue
        }
        if (rodape != null) {
          // Depois do saldo final só cabem avisos; um lançamento ali seria perdido.
          if (comecaComData.matches(linha.normalizado)) {
            recusar(ErroImportacao.LINHA_NAO_CLASSIFICADA, pagina)
          }
          continue
        }
        when (val registro = RowClassifier.classificar(linha, atual)) {
          is Registro.Movimento -> {
            movimentos += MovimentoLido(registro.data, registro.texto, registro.centavos)
            continuacoes = MAX_CONTINUACOES
          }
          is Registro.Continuacao -> {
            if (continuacoes <= 0) recusar(ErroImportacao.LINHA_NAO_CLASSIFICADA, pagina)
            val ultimo = movimentos.last()
            movimentos[movimentos.lastIndex] = ultimo.copy(texto = "${ultimo.texto} ${registro.texto}")
            continuacoes--
          }
          is Registro.Saldo -> {
            saldos += SaldoLido(registro.data, registro.centavos)
            continuacoes = -1
          }
          is Registro.Rodape -> {
            rodape = registro.centavos
            continuacoes = -1
          }
          Registro.Ignorada -> Unit
        }
      }
      // Uma página sem cabeçalho no meio da tabela esconderia lançamentos.
      if (colunas == null && tabelaAberta) {
        if (rodape == null && !daPagina.all(RowClassifier::ehNumeroDePagina)) {
          recusar(ErroImportacao.LAYOUT_DESCONHECIDO, pagina)
        }
        if (rodape != null && daPagina.any { comecaComData.matches(it.normalizado) }) {
          recusar(ErroImportacao.LINHA_NAO_CLASSIFICADA, pagina)
        }
      }
    }

    val (inicio, fim) = periodoLido ?: recusar(ErroImportacao.LAYOUT_DESCONHECIDO)
    return Documento(
      inicio = inicio,
      fim = fim,
      emitidoEm = emitidoEm ?: recusar(ErroImportacao.LAYOUT_DESCONHECIDO),
      movimentos = movimentos,
      saldos = saldos,
      saldoFinalCentavos = rodape ?: recusar(ErroImportacao.LAYOUT_DESCONHECIDO),
    )
  }

  private fun instante(partes: MatchResult, pagina: Int): LocalDateTime {
    val invalido = ImportacaoException(ErroImportacao.LAYOUT_DESCONHECIDO, pagina)
    val data = DateParser.data(partes.groupValues[1]) ?: throw invalido
    val (hora, minuto, segundo) = partes.groupValues.drop(2).map { it.ifEmpty { "0" }.toInt() }
    if (hora > 23 || minuto > 59 || segundo > 59) throw invalido
    return data.atTime(LocalTime.of(hora, minuto, segundo))
  }
}
