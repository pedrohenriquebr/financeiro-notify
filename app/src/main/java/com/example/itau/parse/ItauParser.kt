package com.example.itau.parse

import com.example.itau.model.ErroImportacao
import com.example.itau.model.ExtratoItau
import com.example.itau.model.ImportacaoException
import com.example.itau.model.Token

/** Entrada do parser puro: devolve o extrato completo ou lança [ImportacaoException]. */
object ItauParser {

  const val VERSAO = "1.0.0"

  fun interpretar(tokens: List<Token>, contaRef: String): ExtratoItau {
    if (tokens.none { it.texto.isNotBlank() }) {
      throw ImportacaoException(ErroImportacao.PDF_SEM_TEXTO)
    }
    val documento = StatementAssembler.montar(LineBuilder.linhas(tokens))
    return StatementValidator.validar(documento, contaRef)
  }
}
