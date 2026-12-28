package com.example.domain

import com.example.data.ConfigLocal
import com.example.data.ConfigMobileV1

data class CategoriaRenomeada(val de: String, val para: String)

/** O que muda se a configuração for importada; exibido antes da confirmação. */
data class ResumoImportacao(
  val versaoAtual: Long?,
  val versaoNova: Long,
  /** Categorias não arquivadas do arquivo. */
  val totalAtivas: Int,
  val totalArquivadas: Int,
  /** Entram nas opções; categoria nova que já vem arquivada só conta em [totalArquivadas]. */
  val novas: List<String>,
  val renomeadas: List<CategoriaRenomeada>,
  /** Estavam nas opções e saem por terem sido arquivadas. */
  val arquivadas: List<String>,
  /** Existem no celular e não vieram no arquivo. */
  val removidas: List<String>,
  /** Mudaram de grupo, tipo ou natureza, ou foram reativadas; podem também estar em [renomeadas]. */
  val outrasMudancas: List<String>,
  val orcamentoAntes: Int,
  val orcamentoDepois: Int,
  val metasAntes: Int,
  val metasDepois: Int,
) {
  companion object {
    /** Compara sempre pelo ID da categoria, nunca pelo nome. */
    fun calcular(atual: ConfigLocal, nova: ConfigMobileV1): ResumoImportacao {
      val atuais = atual.categorias.associateBy { it.id }
      val idsNoArquivo = nova.categorias.map { it.id }.toSet()
      val comuns = nova.categorias.mapNotNull { depois ->
        atuais[depois.id]?.let { antes -> antes to depois }
      }

      return ResumoImportacao(
        versaoAtual = atual.estado?.configVersao,
        versaoNova = nova.configVersao,
        totalAtivas = nova.categorias.count { !it.arquivada },
        totalArquivadas = nova.categorias.count { it.arquivada },
        novas = nova.categorias.filter { it.id !in atuais && !it.arquivada }.map { it.nome },
        renomeadas = comuns
          .filter { (antes, depois) -> antes.nome != depois.nome }
          .map { (antes, depois) -> CategoriaRenomeada(de = antes.nome, para = depois.nome) },
        arquivadas = comuns
          .filter { (antes, depois) -> !antes.arquivada && depois.arquivada }
          .map { (_, depois) -> depois.nome },
        removidas = atual.categorias.filter { it.id !in idsNoArquivo }.map { it.nome },
        outrasMudancas = comuns
          .filter { (antes, depois) ->
            antes.paiId != depois.paiId ||
              antes.tipo != depois.tipo ||
              antes.natureza != depois.natureza ||
              (antes.arquivada && !depois.arquivada)
          }
          .map { (_, depois) -> depois.nome },
        orcamentoAntes = atual.orcamento.size,
        orcamentoDepois = nova.orcamento.size,
        metasAntes = atual.metas.size,
        metasDepois = nova.metas.size,
      )
    }
  }
}
