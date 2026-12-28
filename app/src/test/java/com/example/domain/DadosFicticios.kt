package com.example.domain

import com.example.data.ConfigRegraEntity
import com.example.data.EventoDecisaoEntity
import com.example.data.NotificationRecordEntity

/** Fábricas de dados FICTICIOS para os testes de pendências, totais e Revisar. */
object DadosFicticios {

  /** 15/01/2030 13:00 UTC. */
  const val AGORA_MS = 1_894_712_400_000L
  const val MINUTO_MS = 60_000L

  fun registro(
    id: String,
    chave: String = "chave-$id",
    quandoMs: Long = AGORA_MS,
    valor: Long? = 1_000L,
    moeda: String? = "BRL",
    sinal: Int? = -1,
    tipo: String = "compra",
    situacao: String = "efetivada",
    estabelecimento: String? = "LOJA FICTICIA",
    revisar: Boolean = false,
  ) = NotificationRecordEntity(
    id = id,
    conteudoHash = "hash-$id",
    chaveNotificacao = chave,
    banco = "inter",
    pacote = "br.com.exemplo",
    quandoMs = quandoMs,
    dataHora = "2030-01-15T10:00:00.000-03:00",
    valorCentavos = valor,
    moeda = moeda,
    sinal = sinal,
    tipo = tipo,
    situacao = situacao,
    estabelecimento = estabelecimento,
    titulo = "Aviso ficticio",
    texto = "Texto ficticio",
    revisar = revisar,
    motivosRevisaoJson = "[]",
    criadoEmMs = quandoMs,
  )

  /** Regra do desktop sem restrição de sinal, faixa ou conta. */
  fun regra(
    id: String,
    padrao: String,
    categoriaId: String,
    tipoPadrao: String = "wildcard",
    natureza: String? = "gasto",
    prioridade: Int = 10,
    ordem: Int = 0,
  ) = ConfigRegraEntity(
    id = id,
    padrao = padrao,
    tipoPadrao = tipoPadrao,
    categoriaId = categoriaId,
    natureza = natureza,
    sinal = null,
    prioridade = prioridade,
    ativa = true,
    minCentavos = null,
    maxCentavos = null,
    contaId = null,
    ordem = ordem,
  )

  fun classificado(
    registro: NotificationRecordEntity,
    natureza: NaturezaMovimento,
    sequencia: Long = 1L,
  ) = evento(registro, TipoEventoDecisao.CLASSIFICACAO_DEFINIDA, natureza, sequencia)

  fun ignorado(registro: NotificationRecordEntity, sequencia: Long = 1L) =
    evento(registro, TipoEventoDecisao.IGNORADO, null, sequencia)

  fun desfeito(registro: NotificationRecordEntity, sequencia: Long) =
    evento(registro, TipoEventoDecisao.DESFEITO, null, sequencia)

  private fun evento(
    registro: NotificationRecordEntity,
    tipo: TipoEventoDecisao,
    natureza: NaturezaMovimento?,
    sequencia: Long,
  ) = EventoDecisaoEntity(
    eventoId = "evento-${registro.id}-$sequencia",
    dispositivoId = "dispositivo-ficticio",
    sequencia = sequencia,
    criadoEmMs = AGORA_MS + sequencia,
    tipo = tipo.codigo,
    registroId = registro.id,
    chaveNotificacao = registro.chaveNotificacao,
    grupoId = GrupoAvisos.grupoId(registro),
    natureza = natureza?.codigo,
    categoriaId = null,
    categoriaNome = null,
    configVersao = null,
    nota = null,
  )
}
