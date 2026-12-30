package com.example.itau

import com.example.itau.parse.DateParser
import com.example.itau.parse.MoneyParser
import com.example.itau.parse.Normalizer
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test
import java.time.LocalDate

/** M1. */
class PrimitivasTest {

  @Test
  fun `dinheiro vira centavos inteiros`() {
    assertEquals(-10000L, MoneyParser.centavos("-100,00"))
    assertEquals(20001L, MoneyParser.centavos("200,01"))
    assertEquals(123456789L, MoneyParser.centavos("1.234.567,89"))
    assertEquals(1L, MoneyParser.centavos("0,01"))
    assertEquals(-10000L, MoneyParser.centavos("- 100,00"))
  }

  @Test
  fun `formato invalido e numero grande demais sao recusados`() {
    listOf("", "100", "100,0", "1,000.00", "1234,00", "12.34,00", "R$ 1,00", "100,00-",
      "99.999.999.999.999,00", "999.999.999.999.999.999.999,00")
      .forEach { assertNull(it, MoneyParser.centavos(it)) }
  }

  @Test
  fun `data inexistente e recusada`() {
    assertEquals(LocalDate.of(2028, 2, 29), DateParser.data("29/02/2028"))
    assertNull(DateParser.data("29/02/2026"))
    assertNull(DateParser.data("31/04/2026"))
    assertNull(DateParser.data("1/06/2026"))
  }

  @Test
  fun `identificadores sao mascarados e codigos ficam`() {
    assertEquals(
      "TED *** *** ***",
      Normalizer.mascarar("TED 111.222.333-44 AG 9876 11.222.333/0001-44"),
    )
    assertEquals("*** ***", Normalizer.mascarar("C/C 54321-0 54321-X"))
    assertEquals("TED ***", Normalizer.mascarar("TED 0000/00000-0"))
    assertEquals("SAQUE 24H 00000002", Normalizer.mascarar("SAQUE 24H 00000002"))
  }
}
