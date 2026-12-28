package com.example.domain

import com.example.data.ConfigCategoriaEntity
import com.example.data.ConfigRegraEntity
import com.example.data.EstadoContaEntity
import com.example.data.NotificationRecordEntity
import com.example.parser.TextNormalizer
import kotlin.math.abs

/** O que a regra do desktop propõe para uma captura. Só sugestão: quem decide é o usuário. */
data class SugestaoRegra(
  val categoria: OpcaoCategoria,
  /** null = a regra não diz; vale o padrão do app pelo tipo e sinal. */
  val natureza: NaturezaMovimento?,
  /**
   * A categoria é de transferência no desktop, que nesse caso não informa natureza. Não pode virar
   * atalho: o padrão pelo sinal gravaria "gasto", contando em dobro.
   */
  val transferencia: Boolean,
)

/**
 * Regras de categorização do desktop aplicadas às capturas, com a semântica do RuleEngine de lá:
 * a menor prioridade vence, com desempate pela ordem do arquivo.
 *
 * Diferenças em relação ao desktop, porque a captura não é uma transação do extrato:
 * - Texto: a regra pode casar com o estabelecimento OU com título e texto. O push de cartão traz o
 *   comerciante no texto, e o estabelecimento pode não ter sido reconhecido.
 * - Conta: a captura só conhece o banco. Uma regra com conta vale quando o banco da captura
 *   corresponde a essa conta no retrato importado, pelo critério de [VinculoOficial]. Sem retrato,
 *   ou sem a conta nele, não casa. Duas contas no mesmo banco não são distinguidas.
 */
object MotorRegras {

  /**
   * Sugestão da regra vencedora; null se nenhuma casa ou se a categoria dela não está disponível
   * (arquivada ou fora da configuração atual). A regra seguinte não é tentada nesse caso.
   */
  fun sugerir(
    registro: NotificationRecordEntity,
    regras: List<ConfigRegraEntity>,
    categorias: List<ConfigCategoriaEntity>,
    contas: List<EstadoContaEntity>,
  ): SugestaoRegra? {
    val regra = vencedora(registro, regras, contas) ?: return null
    val opcao = EscolhaCategoria.opcoes(categorias).firstOrNull { it.id == regra.categoriaId }
      ?: return null
    val natureza = NaturezaMovimento.deCodigo(regra.natureza)
    return SugestaoRegra(
      categoria = opcao,
      natureza = natureza,
      transferencia = natureza == null &&
        categorias.first { it.id == opcao.id }.tipo == TIPO_TRANSFERENCIA,
    )
  }

  /** A primeira regra ativa que casa, ou null. */
  fun vencedora(
    registro: NotificationRecordEntity,
    regras: List<ConfigRegraEntity>,
    contas: List<EstadoContaEntity>,
  ): ConfigRegraEntity? {
    val textos = textos(registro)
    return regras
      .filter { it.ativa }
      .sortedWith(compareBy({ it.prioridade }, { it.ordem }))
      .firstOrNull { regra ->
        contaCombina(regra, registro, contas) &&
          sinalCombina(regra, registro) &&
          faixaCombina(regra, registro) &&
          padraoCombina(regra, textos)
      }
  }

  private fun textos(registro: NotificationRecordEntity): List<String> = listOf(
    registro.estabelecimento.orEmpty().trim(),
    TextNormalizer.combinarTituloETexto(registro.titulo, registro.texto),
  ).filter { it.isNotEmpty() }

  private fun contaCombina(
    regra: ConfigRegraEntity,
    registro: NotificationRecordEntity,
    contas: List<EstadoContaEntity>,
  ): Boolean {
    if (regra.contaId == null) return true
    val conta = contas.firstOrNull { it.id == regra.contaId } ?: return false
    return VinculoOficial.contaCompativel(registro.banco, conta)
  }

  /** Valor zero, valor ausente ou sinal desconhecido não casam com regra de sinal. */
  private fun sinalCombina(regra: ConfigRegraEntity, registro: NotificationRecordEntity): Boolean {
    val exigido = regra.sinal ?: return true
    val valorAssinado = (registro.valorCentavos ?: 0L) * (registro.sinal ?: 0)
    return if (exigido < 0) valorAssinado < 0L else valorAssinado > 0L
  }

  private fun faixaCombina(regra: ConfigRegraEntity, registro: NotificationRecordEntity): Boolean {
    if (regra.minCentavos == null && regra.maxCentavos == null) return true
    val valor = abs(registro.valorCentavos ?: return false)
    return valor >= (regra.minCentavos ?: 0L) && valor <= (regra.maxCentavos ?: Long.MAX_VALUE)
  }

  private fun padraoCombina(regra: ConfigRegraEntity, textos: List<String>): Boolean {
    val tipo = TipoPadraoRegra.deCodigo(regra.tipoPadrao) ?: return false
    val padrao = PadraoRegra.compilar(tipo, regra.padrao) ?: return false
    return textos.any { padrao.casa(it) }
  }

  /** ConfigCategoriaEntity.tipo das categorias de transferência do desktop. */
  private const val TIPO_TRANSFERENCIA = "transferencia"
}
