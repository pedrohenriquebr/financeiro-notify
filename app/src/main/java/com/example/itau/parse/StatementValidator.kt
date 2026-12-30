package com.example.itau.parse

import com.example.itau.model.Dia
import com.example.itau.model.ErroImportacao
import com.example.itau.model.ExtratoItau
import com.example.itau.model.ImportacaoException
import com.example.itau.model.Lancamento

/** Conferência D4, com tolerância zero, e montagem do extrato final. */
object StatementValidator {

  const val OUTRO = "OUTRO"

  // Prefixos reconhecidos, do mais longo ao mais curto quando um contém o outro.
  private val tipos = listOf(
    "PIX ENVIADO", "PIX RECEBIDO", "PIX QRS", "TED ENVIADA", "TED RECEBIDA", "TED", "DOC",
    "SAQUE", "DEPOSITO", "TARIFA", "RENDIMENTOS", "PAGAMENTO", "PAG BOLETO", "BOLETO",
    "DEBITO AUTOMATICO", "COMPRA", "ESTORNO", "IOF", "JUROS",
  ).sortedByDescending { it.length }

  fun validar(documento: Documento, contaRef: String): ExtratoItau {
    conferirDatas(documento)
    val saldos = saldosPorDia(documento)
    val porDia = documento.movimentos.groupBy { it.data }
    val datas = (porDia.keys + saldos.keys).sorted()

    var acumulado = 0L
    var saldoInicial: Long? = null
    var anterior = 0L
    for (data in datas) {
      porDia[data].orEmpty().forEach { acumulado = somar(acumulado, it.centavos) }
      val saldo = saldos[data] ?: continue
      if (saldoInicial == null) {
        // O trecho mais antigo não tem saldo anterior: quem o confere é a VM.
        saldoInicial = somar(saldo, -acumulado)
      } else if (somar(anterior, acumulado) != saldo) {
        throw ImportacaoException(ErroImportacao.SALDO_DIA_DIVERGENTE)
      }
      anterior = saldo
      acumulado = 0
    }
    val rodape = documento.saldoFinalCentavos
    if (saldoInicial == null) {
      saldoInicial = somar(rodape, -acumulado)
    } else if (somar(anterior, acumulado) != rodape) {
      // [VERIFICAR no M0] Presume que o rodapé é o saldo ao fim do período.
      throw ImportacaoException(ErroImportacao.SALDO_FINAL_DIVERGENTE)
    }

    val emissao = documento.emitidoEm.toLocalDate()
    var outros = 0
    var onzeDigitos = false
    val dias = datas.map { data ->
      val contagem = mutableMapOf<Triple<Long, String, String>, Int>()
      Dia(
        data = data,
        parcial = data >= emissao,
        saldoCentavos = saldos[data],
        lancamentos = porDia[data].orEmpty().map { lido ->
          val (tipo, descricao) = separar(Normalizer.mascarar(Normalizer.colapsar(lido.texto)))
          if (tipo == OUTRO) outros++
          if (Normalizer.temOnzeDigitos(descricao)) onzeDigitos = true
          val chave = Triple(
            lido.centavos,
            Normalizer.normalizar(tipo),
            Normalizer.normalizar(descricao),
          )
          val ocorrencia = (contagem[chave] ?: 0) + 1
          contagem[chave] = ocorrencia
          Lancamento(tipo, descricao, lido.centavos, ocorrencia)
        },
      )
    }

    val avisos = buildList {
      if (outros > 0) add("$outros lançamento(s) de tipo desconhecido, marcado(s) como OUTRO.")
      if (onzeDigitos) add("Há descrição com 11 dígitos seguidos (código ou CPF); confira antes de enviar.")
      if (dias.any { it.parcial }) add("O dia da emissão está incompleto e será marcado como parcial.")
      add("O saldo do início do período só é conferido no desktop.")
    }

    return ExtratoItau(
      contaRef = contaRef,
      inicio = documento.inicio,
      fim = documento.fim,
      emitidoEm = documento.emitidoEm,
      saldoInicialImplicitoCentavos = saldoInicial,
      saldoFinalCentavos = rodape,
      dias = dias,
      avisos = avisos,
    )
  }

  private fun conferirDatas(documento: Documento) {
    val divergente = ImportacaoException(ErroImportacao.PERIODO_DIVERGENTE)
    for (datas in listOf(documento.movimentos.map { it.data }, documento.saldos.map { it.data })) {
      if (datas.any { it < documento.inicio || it > documento.fim }) throw divergente
      // O extrato lista do mais recente ao mais antigo.
      if (datas.zipWithNext().any { (antes, depois) -> depois > antes }) throw divergente
    }
  }

  private fun saldosPorDia(documento: Documento) =
    documento.saldos.groupBy { it.data }.mapValues { (_, lidos) ->
      if (lidos.size > 1) {
        val erro = if (lidos.map { it.centavos }.distinct().size > 1) {
          ErroImportacao.SALDO_DIA_DIVERGENTE
        } else {
          ErroImportacao.LINHA_NAO_CLASSIFICADA
        }
        throw ImportacaoException(erro)
      }
      lidos.single().centavos
    }

  private fun separar(texto: String): Pair<String, String> {
    val palavras = texto.split(' ')
    for (tipo in tipos) {
      val quantas = tipo.count { it == ' ' } + 1
      if (palavras.size >= quantas &&
        Normalizer.normalizar(palavras.take(quantas).joinToString(" ")) == tipo
      ) {
        return tipo to palavras.drop(quantas).joinToString(" ")
      }
    }
    return OUTRO to texto
  }

  private fun somar(a: Long, b: Long): Long = try {
    Math.addExact(a, b)
  } catch (e: ArithmeticException) {
    throw ImportacaoException(ErroImportacao.LIMITE_EXCEDIDO)
  }
}
