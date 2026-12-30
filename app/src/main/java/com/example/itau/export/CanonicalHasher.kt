package com.example.itau.export

import com.example.itau.parse.Normalizer
import java.io.ByteArrayOutputStream
import java.security.MessageDigest

/** Codificação canônica do contrato (CANONICAL.md): cada campo leva o próprio tamanho. */
object CanonicalHasher {

  fun contentHash(documento: DocumentoJson): String = with(documento) {
    val campos = mutableListOf<Any?>(
      schema, schemaVersion, parserVersion, layoutId, normVersion, contaRef,
      periodo.inicio, periodo.fim, saldoInicialImplicitoCentavos, saldoFinalCentavos, dias.size,
    )
    dias.forEach { dia ->
      campos.addAll(listOf(dia.data, dia.parcial, dia.saldoCentavos, dia.lancamentos.size))
      dia.lancamentos.forEach {
        campos.addAll(listOf(it.tipo, it.descricao, it.valorCentavos, it.ocorrencia))
      }
    }
    "sha256:" + sha256(campos)
  }

  /** Chaves de dedup (D5), na ordem dos dias e dos lançamentos. */
  fun chaves(documento: DocumentoJson): List<String> = documento.dias.flatMap { dia ->
    dia.lancamentos.map {
      sha256(
        listOf(
          documento.normVersion, documento.contaRef, dia.data, it.valorCentavos,
          Normalizer.normalizar(it.tipo), Normalizer.normalizar(it.descricao), it.ocorrencia,
        )
      )
    }
  }

  private fun sha256(campos: List<Any?>): String {
    val saida = ByteArrayOutputStream()
    for (campo in campos) {
      val bytes = (campo?.toString() ?: "").toByteArray(Charsets.UTF_8)
      saida.write("${bytes.size}:".toByteArray(Charsets.US_ASCII))
      saida.write(bytes)
    }
    return MessageDigest.getInstance("SHA-256").digest(saida.toByteArray())
      .joinToString("") { "%02x".format(it) }
  }
}
