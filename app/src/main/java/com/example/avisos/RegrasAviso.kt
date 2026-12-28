package com.example.avisos

import com.example.data.ConfigCategoriaEntity
import com.example.data.ConfigRegraEntity
import com.example.data.EstadoContaEntity
import com.example.data.EventoDecisaoEntity
import com.example.data.NotificationRecordEntity
import com.example.domain.EscolhaCategoria
import com.example.domain.EscolhaNatureza
import com.example.domain.GrupoAvisos
import com.example.domain.MotorRegras
import com.example.domain.NaturezaMovimento
import com.example.domain.OpcaoCategoria
import com.example.domain.Pendencia
import com.example.domain.Pendencias
import com.example.domain.ResumoMovimentos
import com.example.parser.SituacaoTransacao
import com.example.ui.UiFormatters

/** O aviso de categorizar que está na barra do sistema neste momento. */
sealed interface AvisoAtivo {
  data class Individual(val registroId: String, val grupoId: String) : AvisoAtivo
  data object Agrupado : AvisoAtivo
}

enum class AcaoAviso { CONFIRMAR, OUTRA, CATEGORIZAR }

sealed interface ConteudoAviso {
  val titulo: String

  data class Individual(
    override val titulo: String,
    val registroId: String,
    val grupoId: String,
    /** null = sem [AcaoAviso.CONFIRMAR]. */
    val sugestao: OpcaoCategoria?,
  ) : ConteudoAviso

  data class Agrupado(val quantidade: Int) : ConteudoAviso {
    override val titulo: String get() = "$quantidade gastos para revisar"
  }
}

/** Regras puras do aviso de categorizar (etapa 3e), sem APIs do Android. */
object RegrasAviso {

  /** Título sem valor, nome ou categoria: tela bloqueada e "Ocultar valores nos avisos". */
  const val TITULO_SEM_DADOS = "Movimento para revisar"

  private const val ANDROID_12 = 31

  /** Saída efetivada em BRL e com valor. Entradas ficam só em Revisar. */
  fun elegivel(registro: NotificationRecordEntity): Boolean =
    registro.sinal == -1 &&
      registro.situacao == SituacaoTransacao.EFETIVADA.codigo &&
      registro.moeda == "BRL" &&
      registro.valorCentavos != null

  /**
   * [registros] já inclui [registro]. Repetição do mesmo movimento, pela regra dos totais, não
   * avisa de novo. Capturas com dúvida do parser não passam por essa regra e sempre avisam.
   */
  fun deveAvisar(
    registro: NotificationRecordEntity,
    registros: List<NotificationRecordEntity>,
    decisoes: Map<String, EventoDecisaoEntity>,
    ligado: Boolean,
    vinculados: Set<String> = emptySet(),
  ): Boolean =
    ligado &&
      elegivel(registro) &&
      GrupoAvisos.grupoId(registro) !in decisoes &&
      GrupoAvisos.grupoId(registro) !in vinculados &&
      (registro.revisar || ResumoMovimentos.avisosContados(registros).any { it.id == registro.id })

  /** A fila de Revisar, só com os gastos que geram aviso; é o "N" do aviso agrupado. */
  fun gastosPendentes(
    registros: List<NotificationRecordEntity>,
    decisoes: Map<String, EventoDecisaoEntity>,
    vinculados: Set<String> = emptySet(),
  ): List<Pendencia> =
    Pendencias.derivar(registros, decisoes, vinculados).filter { elegivel(it.registro) }

  /**
   * Categoria para confirmar com um toque. Como confirmar grava "gasto", não há sugestão para
   * aplicação (é reserva) nem para captura em dúvida, e só contam decisões anteriores de gasto:
   * a categoria de uma receita da mesma pessoa não serve.
   *
   * Uma regra do desktop que casa vence as decisões anteriores. Se ela for de receita ou de
   * transferência, não há sugestão: a decisão anterior contrariaria a regra.
   */
  fun sugestao(
    registro: NotificationRecordEntity,
    categorias: List<ConfigCategoriaEntity>,
    decisoes: Map<String, EventoDecisaoEntity>,
    registros: List<NotificationRecordEntity>,
    regras: List<ConfigRegraEntity> = emptyList(),
    contas: List<EstadoContaEntity> = emptyList(),
  ): OpcaoCategoria? {
    if (registro.revisar) return null
    if (EscolhaNatureza.peloSinal(registro) != NaturezaMovimento.GASTO) return null
    if (GrupoAvisos.grupoId(registro) !in decisoes) {
      val daRegra = MotorRegras.sugerir(registro, regras, categorias, contas)
      if (daRegra != null) {
        val gasto = (daRegra.natureza ?: NaturezaMovimento.GASTO) == NaturezaMovimento.GASTO
        return daRegra.categoria.takeIf { gasto && !daRegra.transferencia }
      }
    }
    return EscolhaCategoria.sugerir(
      categorias = categorias,
      estabelecimento = registro.estabelecimento,
      decisoesVigentes = decisoes.values.filter { it.natureza == NaturezaMovimento.GASTO.codigo },
      registros = registros,
    )
  }

  /** Aviso para a captura nova; agrupa se o que está na barra é de outra pendência. */
  fun paraCaptura(
    registro: NotificationRecordEntity,
    pendentes: List<Pendencia>,
    ativo: AvisoAtivo?,
    sugestao: OpcaoCategoria?,
    ocultarValores: Boolean,
  ): ConteudoAviso {
    val grupoId = GrupoAvisos.grupoId(registro)
    val outraPendenciaAtiva = when (ativo) {
      null -> false
      AvisoAtivo.Agrupado -> true
      is AvisoAtivo.Individual ->
        ativo.grupoId != grupoId && pendentes.any { it.grupoId == ativo.grupoId }
    }
    return if (outraPendenciaAtiva && pendentes.size > 1) {
      ConteudoAviso.Agrupado(pendentes.size)
    } else {
      individual(registro, sugestao, ocultarValores)
    }
  }

  /** Com valores ocultos não há confirmação: não dá para saber qual gasto seria confirmado. */
  fun individual(
    registro: NotificationRecordEntity,
    sugestao: OpcaoCategoria?,
    ocultarValores: Boolean,
  ): ConteudoAviso.Individual = ConteudoAviso.Individual(
    titulo = if (ocultarValores) TITULO_SEM_DADOS else tituloComValor(registro),
    registroId = registro.id,
    grupoId = GrupoAvisos.grupoId(registro),
    sugestao = sugestao.takeIf { !ocultarValores },
  )

  /**
   * Só o Android 12+ consegue exigir desbloqueio para uma ação que grava. Antes disso, a única
   * ação abre o app, sem um "Confirmar" que não confirmaria.
   */
  fun acoes(sugestao: OpcaoCategoria?, sdkInt: Int): List<AcaoAviso> =
    if (sugestao != null && sdkInt >= ANDROID_12) {
      listOf(AcaoAviso.CONFIRMAR, AcaoAviso.OUTRA)
    } else {
      listOf(AcaoAviso.CATEGORIZAR)
    }

  /** Sem som entre 22h e 8h. */
  fun horarioSilencioso(hora: Int): Boolean = hora >= 22 || hora < 8

  private fun tituloComValor(registro: NotificationRecordEntity): String = listOfNotNull(
    UiFormatters.formatarCentavos(registro.valorCentavos, registro.moeda, sinal = null),
    registro.estabelecimento?.takeIf { it.isNotBlank() },
  ).joinToString(" · ")
}
