package com.example.itau.pdf

import android.content.Context
import com.example.itau.model.ErroImportacao
import com.example.itau.model.ImportacaoException
import com.example.itau.model.Token
import com.tom_roush.pdfbox.android.PDFBoxResourceLoader
import com.tom_roush.pdfbox.io.MemoryUsageSetting
import com.tom_roush.pdfbox.pdmodel.PDDocument
import com.tom_roush.pdfbox.pdmodel.encryption.InvalidPasswordException
import com.tom_roush.pdfbox.text.PDFTextStripper
import com.tom_roush.pdfbox.text.TextPosition
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.withContext

/**
 * Extração com PdfBox-Android (Apache 2.0), a única classe que conhece a biblioteca. Tudo fica em
 * memória: nenhum arquivo temporário é criado.
 * [VERIFICAR no M0] ordem, posições, memória e fontes com o PDF real.
 */
class PdfBoxTextExtractor(
  context: Context,
  private val dispatcher: CoroutineDispatcher = Dispatchers.Default,
) : PdfTextExtractor {

  private val appContext = context.applicationContext

  override suspend fun extrair(pdf: ByteArray): List<Token> = withContext(dispatcher) {
    if (pdf.size > PdfTextExtractor.LIMITE_BYTES) falhar(ErroImportacao.LIMITE_EXCEDIDO)
    try {
      PDFBoxResourceLoader.init(appContext)
      PDDocument.load(pdf, "", null, null, MemoryUsageSetting.setupMainMemoryOnly())
        .use { documento ->
          if (documento.numberOfPages > PdfTextExtractor.LIMITE_PAGINAS) {
            falhar(ErroImportacao.LIMITE_EXCEDIDO)
          }
          val coletor = Coletor()
          for (pagina in 1..documento.numberOfPages) {
            ensureActive()
            coletor.ler(documento, pagina)
          }
          if (coletor.tokens.isEmpty()) falhar(ErroImportacao.PDF_SEM_TEXTO)
          coletor.tokens
        }
    } catch (e: CancellationException) {
      throw e
    } catch (e: ImportacaoException) {
      throw e
    } catch (e: InvalidPasswordException) {
      falhar(ErroImportacao.PDF_PROTEGIDO)
    } catch (e: OutOfMemoryError) {
      falhar(ErroImportacao.LIMITE_EXCEDIDO)
    } catch (e: Exception) {
      // A mensagem da biblioteca pode citar o documento: não é repassada nem registrada.
      falhar(ErroImportacao.PDF_INVALIDO)
    }
  }

  private fun falhar(erro: ErroImportacao): Nothing = throw ImportacaoException(erro)

  /** Quebra o texto em palavras pelos espaços e pelos vãos entre caracteres. */
  private class Coletor : PDFTextStripper() {

    val tokens = mutableListOf<Token>()

    init {
      sortByPosition = true
    }

    fun ler(documento: PDDocument, pagina: Int) {
      startPage = pagina
      endPage = pagina
      getText(documento)
    }

    override fun writeString(text: String, textPositions: List<TextPosition>) {
      val palavra = StringBuilder()
      var x0 = 0f
      var x1 = 0f
      var y = 0f

      fun fechar() {
        if (palavra.isNotEmpty()) tokens += Token(currentPageNo, x0, x1, y, palavra.toString())
        palavra.setLength(0)
      }

      for (posicao in textPositions) {
        val caractere = posicao.unicode
        if (caractere.isBlank()) {
          fechar()
          continue
        }
        val inicio = posicao.xDirAdj
        if (palavra.isNotEmpty() && inicio - x1 > posicao.widthOfSpace * 0.5f) fechar()
        if (palavra.isEmpty()) {
          x0 = inicio
          y = posicao.yDirAdj
        }
        palavra.append(caractere)
        x1 = inicio + posicao.widthDirAdj
      }
      fechar()
    }
  }
}
