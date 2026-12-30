package com.example.itau

import android.content.Context
import androidx.test.core.app.ApplicationProvider
import com.example.itau.model.ErroImportacao
import com.example.itau.model.ImportacaoException
import com.example.itau.parse.ItauParser
import com.example.itau.pdf.PdfBoxTextExtractor
import com.example.itau.pdf.PdfTextExtractor
import com.tom_roush.pdfbox.android.PDFBoxResourceLoader
import com.tom_roush.pdfbox.pdmodel.PDDocument
import com.tom_roush.pdfbox.pdmodel.PDPage
import com.tom_roush.pdfbox.pdmodel.PDPageContentStream
import com.tom_roush.pdfbox.pdmodel.encryption.AccessPermission
import com.tom_roush.pdfbox.pdmodel.encryption.StandardProtectionPolicy
import com.tom_roush.pdfbox.pdmodel.font.PDType1Font
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.fail
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import java.io.ByteArrayOutputStream

/** M4 com PDFs SINTÉTICOS gerados aqui mesmo. Não substitui a conferência no aparelho (M0). */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36])
class PdfBoxTextExtractorTest {

  private lateinit var extrator: PdfBoxTextExtractor

  @Before
  fun setUp() {
    val context = ApplicationProvider.getApplicationContext<Context>()
    PDFBoxResourceLoader.init(context)
    extrator = PdfBoxTextExtractor(context)
  }

  /** Cada item é o texto de uma página, escrito em fonte monoespaçada. */
  private fun pdf(paginas: List<String>, senha: String? = null): ByteArray =
    PDDocument().use { documento ->
      paginas.forEach { texto ->
        val pagina = PDPage()
        documento.addPage(pagina)
        PDPageContentStream(documento, pagina).use { conteudo ->
          texto.lines().forEachIndexed { numero, linha ->
            if (linha.isBlank()) return@forEachIndexed
            conteudo.beginText()
            conteudo.setFont(PDType1Font.COURIER, 8f)
            conteudo.newLineAtOffset(30f, 750f - numero * 14f)
            conteudo.showText(linha)
            conteudo.endText()
          }
        }
      }
      if (senha != null) {
        documento.protect(StandardProtectionPolicy("dono-ficticio", senha, AccessPermission()))
      }
      ByteArrayOutputStream().also(documento::save).toByteArray()
    }

  private fun assertRecusa(esperado: ErroImportacao, bytes: ByteArray) = runBlocking {
    try {
      extrator.extrair(bytes)
      fail("Deveria recusar com $esperado")
    } catch (e: ImportacaoException) {
      assertEquals(esperado, e.erro)
    }
  }

  @Test
  fun `PDF de varias paginas chega ao mesmo extrato da fixture`() = runBlocking {
    val paginas = Fixtures.texto("F02").split("=== pagina ===").map { it.trim('\n') }

    val extrato = ItauParser.interpretar(extrator.extrair(pdf(paginas)), "itau-cc-principal")

    assertEquals(Fixtures.ler("F02"), extrato)
  }

  @Test
  fun `protegido por senha`() =
    assertRecusa(ErroImportacao.PDF_PROTEGIDO, pdf(listOf("texto ficticio"), senha = "senha-ficticia"))

  @Test
  fun `corrompido`() =
    assertRecusa(ErroImportacao.PDF_INVALIDO, "isto nao e um pdf".toByteArray())

  @Test
  fun `pagina sem texto`() = assertRecusa(ErroImportacao.PDF_SEM_TEXTO, pdf(listOf("")))

  @Test
  fun `limites de paginas e de tamanho`() {
    assertRecusa(
      ErroImportacao.LIMITE_EXCEDIDO,
      pdf(List(PdfTextExtractor.LIMITE_PAGINAS + 1) { "" }),
    )
    assertRecusa(ErroImportacao.LIMITE_EXCEDIDO, ByteArray(PdfTextExtractor.LIMITE_BYTES + 1))
  }
}
