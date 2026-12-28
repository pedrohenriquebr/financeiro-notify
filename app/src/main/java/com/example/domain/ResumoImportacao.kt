package com.example.domain

import com.example.data.ConfigLocal
import com.example.data.ConfigMobileV1
import com.example.data.paraDominio
import com.example.data.paraLinha
import com.example.data.paraLinhas
import com.example.data.protegidoDaImportacao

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
  val limitesNoArquivo: Int,
  val limitesCriados: Int,
  /** Já existem com o mesmo ID e algo muda; os idênticos não contam. */
  val limitesAtualizados: Int,
  /**
   * Nomes, como estão no celular, dos limites manuais ou editados nele que o arquivo traz
   * diferentes: não serão sobrescritos.
   */
  val limitesPreservados: List<String>,
  /** null = o arquivo não traz o campo e as regras do celular ficam como estão. */
  val regrasNoArquivo: Int?,
  /** Lembrete do arquivo; null = o arquivo não traz o campo e o do celular fica como está. */
  val lembreteNoArquivo: LembreteAlmoco?,
  /** Editado em Ajustes e diferente do arquivo: continua valendo. null = vale o do arquivo. */
  val lembreteMantido: LembreteAlmoco?,
) {
  /** Ex.: "Lembrete de almoço: seg/ter/qua/sex 12:00". null se o arquivo não traz o campo. */
  val textoLembrete: String?
    get() = when {
      lembreteNoArquivo == null -> null
      lembreteMantido == null -> "Lembrete de almoço: ${lembreteNoArquivo.resumo}"
      else ->
        "Lembrete de almoço: mantido o alterado no celular (${lembreteMantido.resumo}). " +
          "O do arquivo (${lembreteNoArquivo.resumo}) não será aplicado."
    }

  /** Ex.: "3 regras importadas". null se o arquivo não traz o campo; zero apaga as atuais. */
  val textoRegras: String?
    get() = regrasNoArquivo?.let { if (it == 1) "1 regra importada" else "$it regras importadas" }

  /**
   * Ex.: "2 limites criados, 1 atualizado. Limites mantidos como estão no celular (1): Lazer".
   * null se o arquivo não traz limites.
   */
  val textoLimites: String?
    get() {
      if (limitesNoArquivo == 0) return null
      val mudancas = listOf(limitesCriados to "criado", limitesAtualizados to "atualizado")
        .filter { (total, _) -> total > 0 }
        .mapIndexed { indice, (total, acao) ->
          val plural = if (total == 1) "" else "s"
          val substantivo = if (indice == 0) " limite$plural" else ""
          "$total$substantivo $acao$plural"
        }
        .joinToString()
      val restantes = limitesPreservados.size - MAX_PRESERVADOS
      val preservados = if (limitesPreservados.isEmpty()) {
        ""
      } else {
        "Limites mantidos como estão no celular (${limitesPreservados.size}): " +
          limitesPreservados.take(MAX_PRESERVADOS).joinToString() +
          if (restantes > 0) " e mais $restantes" else ""
      }
      return listOf(mudancas, preservados)
        .filter { it.isNotEmpty() }
        .joinToString(". ")
        .ifEmpty { "Nenhuma mudança nos limites." }
    }

  companion object {
    private const val MAX_PRESERVADOS = 5

    /** Compara sempre pelo ID da categoria, nunca pelo nome. */
    fun calcular(atual: ConfigLocal, nova: ConfigMobileV1): ResumoImportacao {
      val atuais = atual.categorias.associateBy { it.id }
      val idsNoArquivo = nova.categorias.map { it.id }.toSet()
      val comuns = nova.categorias.mapNotNull { depois ->
        atuais[depois.id]?.let { antes -> antes to depois }
      }

      val limitesAtuais = atual.limites.associateBy { it.limite.id }
      val nomesCategorias = nova.categorias.associate { it.id to it.nome }

      // Limites que já existem e que o arquivo traz diferentes, protegidos ou não.
      val diferentes = nova.limites.mapNotNull { limite ->
        val antes = limitesAtuais[limite.id] ?: return@mapNotNull null
        val depois = limite.paraLinhas(antes.limite, nomesCategorias, antes.limite.criadoEmMs)
        // Num limite protegido, só conta diferença de conteúdo, não de origem ou de marca.
        val doArquivo = if (antes.limite.protegidoDaImportacao) {
          depois.limite.copy(
            origem = antes.limite.origem,
            editadoNoCelular = antes.limite.editadoNoCelular,
          )
        } else {
          depois.limite
        }
        antes.limite.takeIf {
          it != doArquivo || antes.categorias.toSet() != depois.categorias.toSet()
        }
      }
      val (preservados, atualizados) = diferentes.partition { it.protegidoDaImportacao }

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
        limitesNoArquivo = nova.limites.size,
        limitesCriados = nova.limites.count { it.id !in limitesAtuais },
        limitesAtualizados = atualizados.size,
        limitesPreservados = preservados.map { it.nome },
        regrasNoArquivo = nova.regras?.size,
        lembreteNoArquivo = nova.lembreteAlmoco?.paraDominio(),
        lembreteMantido = nova.lembreteAlmoco
          ?.paraLinha(atual.lembreteAlmoco)
          ?.takeIf { it.editadoNoCelular }
          ?.paraDominio(),
      )
    }
  }
}
