package com.example.itau.model

/** Motivos de recusa. As mensagens vão para a tela e nunca trazem conteúdo do PDF. */
enum class ErroImportacao(val mensagem: String) {
  PDF_PROTEGIDO("O PDF está protegido por senha. Gere um extrato sem senha no app do banco."),
  PDF_INVALIDO("O arquivo não é um PDF legível. Baixe o extrato novamente."),
  PDF_SEM_TEXTO("O PDF não tem texto (pode ser uma foto). Use o PDF gerado pelo banco."),
  LIMITE_EXCEDIDO("O PDF passa do limite de 10 MB ou 100 páginas. Gere um período menor."),
  LAYOUT_DESCONHECIDO("O formato deste extrato não é reconhecido. Só o extrato de conta corrente do Itaú é aceito."),
  LINHA_NAO_CLASSIFICADA("Há uma linha do extrato que o app não entende. Nada foi enviado."),
  PERIODO_DIVERGENTE("Há datas fora do período ou fora de ordem. Nada foi enviado."),
  SALDO_DIA_DIVERGENTE("Os lançamentos não fecham com o saldo do dia. Nada foi enviado."),
  SALDO_FINAL_DIVERGENTE("Os lançamentos não fecham com o saldo final. Nada foi enviado."),
}

/** Só leva o código e a página: a exceção original pode conter texto do documento. */
class ImportacaoException(val erro: ErroImportacao, val pagina: Int? = null) :
  Exception(erro.name)
