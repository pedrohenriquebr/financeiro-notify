package com.example.itau.export

import com.example.domain.Extrato
import com.example.itau.model.ErroImportacao
import com.example.itau.model.ExtratoItau
import com.example.itau.model.ImportacaoException
import com.example.sync.ExtratoLido

/** Monta o que vai para o canal de extratos. O JSON existe só na memória. */
object EnvioItau {

  fun preparar(extrato: ExtratoItau): ExtratoLido {
    val documento = StatementJsonV1.documento(extrato)
    val bytes = StatementJsonV1.serializar(documento).toByteArray(Charsets.UTF_8)
    if (bytes.size > Extrato.LIMITE_BYTES) {
      throw ImportacaoException(ErroImportacao.LIMITE_EXCEDIDO)
    }
    return ExtratoLido(
      bytes = bytes,
      formato = Extrato.Formato.ITAU_CC_JSON,
      // O nome do PDF pode trazer a conta: nunca sai do aparelho.
      nomeOriginal = null,
      contentHash = documento.contentHash.removePrefix("sha256:"),
    )
  }
}
