package com.example.domain

import com.example.data.EventoDecisaoEntity
import com.example.data.NotificationRecordEntity
import com.example.parser.SituacaoTransacao

enum class TipoPendencia {
  /** Movimento efetivado, com valor, sinal e BRL: falta só dizer o que é. */
  CLASSIFICAR,

  /** O aviso tem dúvida própria (em revisão, sem valor, sem sinal etc.). */
  CONFERIR,
}

/** Grupo de avisos ([GrupoAvisos.grupoId]) ainda sem decisão. */
data class Pendencia(
  val grupoId: String,
  /** Aviso que representa o grupo na tela e origina a decisão. */
  val registro: NotificationRecordEntity,
  /** O que precisa ser conferido; vazio em [TipoPendencia.CLASSIFICAR]. */
  val motivos: List<MotivoForaDaSoma>,
) {
  val tipo: TipoPendencia
    get() = if (motivos.isEmpty()) TipoPendencia.CLASSIFICAR else TipoPendencia.CONFERIR
}

/**
 * Fila da tela Revisar. Critério, por grupo sem decisão vigente e sem transação oficial
 * correspondente ([VinculoOficial]):
 *
 * 1. Se algum aviso conta nos totais, o grupo é [TipoPendencia.CLASSIFICAR] e o representante é o
 *    primeiro aviso contado ([ResumoMovimentos.avisosContados]). Repetições não geram outra
 *    pendência.
 * 2. Senão, se algum aviso está em revisão pelo parser ou tem dado faltando, o grupo é
 *    [TipoPendencia.CONFERIR] e o representante é o aviso mais recente nessa condição.
 * 3. Avisos negados ou agendados que o parser entendeu sem dúvida não são pendência: não houve
 *    movimento. Eles continuam visíveis em Movimentos.
 *
 * Como a decisão vale para o grupo inteiro, um grupo gera no máximo uma pendência, mesmo que tenha
 * avisos contados separadamente, a mais de 10 minutos um do outro.
 */
object Pendencias {

  internal val SITUACOES_SEM_MOVIMENTO =
    setOf(SituacaoTransacao.NEGADA.codigo, SituacaoTransacao.AGENDADA.codigo)

  private val MAIS_RECENTE_PRIMEIRO =
    compareByDescending<NotificationRecordEntity> { it.quandoMs }.thenByDescending { it.criadoEmMs }

  /** Mais recentes primeiro. A ordem de [registros] não importa. */
  fun derivar(
    registros: List<NotificationRecordEntity>,
    decisoes: Map<String, EventoDecisaoEntity>,
    vinculados: Set<String> = emptySet(),
  ): List<Pendencia> {
    val semDecisao = registros.filter {
      val grupoId = GrupoAvisos.grupoId(it)
      grupoId !in decisoes && grupoId !in vinculados
    }

    val aClassificar = ResumoMovimentos.avisosContados(semDecisao)
      .distinctBy { GrupoAvisos.grupoId(it) }
      .map { Pendencia(GrupoAvisos.grupoId(it), it, motivos = emptyList()) }
    val gruposAClassificar = aClassificar.map { it.grupoId }.toSet()

    val aConferir = semDecisao
      .filter { GrupoAvisos.grupoId(it) !in gruposAClassificar && precisaConferir(it) }
      .sortedWith(MAIS_RECENTE_PRIMEIRO)
      .distinctBy { GrupoAvisos.grupoId(it) }
      .map { Pendencia(GrupoAvisos.grupoId(it), it, ResumoMovimentos.motivosDoRegistro(it)) }

    return (aClassificar + aConferir)
      .sortedWith { a, b -> MAIS_RECENTE_PRIMEIRO.compare(a.registro, b.registro) }
  }

  /** Manda para o fim da fila os grupos adiados, na ordem em que foram adiados. */
  fun ordenarFila(pendencias: List<Pendencia>, adiados: List<String>): List<Pendencia> =
    pendencias.sortedBy { adiados.indexOf(it.grupoId) }

  private fun precisaConferir(registro: NotificationRecordEntity): Boolean =
    registro.revisar || registro.situacao !in SITUACOES_SEM_MOVIMENTO
}
