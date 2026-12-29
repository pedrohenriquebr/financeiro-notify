package com.example.trava

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/** PINs fictícios; iterações baixas só para o teste ser rápido. */
class RegrasPinTest {

  private fun criar(pin: String) = RegrasPin.criar(pin, iteracoes = 1_000)

  @Test
  fun hashConfereSoComOPinCerto() {
    val prefs = criar("2468")
    assertTrue(RegrasPin.confere("2468", prefs))
    assertFalse(RegrasPin.confere("2469", prefs))
    assertFalse(RegrasPin.confere("", prefs))
  }

  @Test
  fun mesmoPinGeraSalEHashDiferentes() {
    val a = criar("2468")
    val b = criar("2468")
    assertNotEquals(a.sal, b.sal)
    assertNotEquals(a.hash, b.hash)
    assertFalse(RegrasPin.confere("2468", a.copy(sal = b.sal)))
  }

  @Test
  fun formato() {
    listOf("1234", "12345678", "0000").forEach { assertTrue(it, RegrasPin.formatoValido(it)) }
    listOf("", "123", "123456789", "12a4", "12 4", "-123", "١٢٣٤").forEach {
      assertFalse(it, RegrasPin.formatoValido(it))
    }
  }

  @Test
  fun bloqueioNosLimitesExatos() {
    assertTrue(RegrasPin.deveBloquear(0, 0))
    listOf(1, 5, 15).forEach { minutos ->
      val limite = minutos * 60_000L
      assertFalse(RegrasPin.deveBloquear(limite - 1, minutos))
      assertTrue(RegrasPin.deveBloquear(limite, minutos))
    }
  }

  @Test
  fun esperaProgressiva() {
    val esperado = listOf(0L, 0, 0, 0, 0, 30_000, 60_000, 300_000, 900_000, 1_800_000, 1_800_000)
    assertEquals(esperado, (0..10).map { RegrasPin.esperaAposFalhas(it) })
    assertEquals(1_800_000, RegrasPin.esperaAposFalhas(Int.MAX_VALUE))
  }

  @Test
  fun esperaRestanteSobreviveAReinicio() {
    val prefs = criar("2468").copy(esperaMs = 30_000, esperaInicioMs = 100_000, esperaBoot = 3)
    assertEquals(20_000, RegrasPin.esperaRestanteMs(prefs, 110_000, 3))
    assertEquals(0, RegrasPin.esperaRestanteMs(prefs, 130_000, 3))
    // Aparelho reiniciado: recomeça inteira.
    assertEquals(30_000, RegrasPin.esperaRestanteMs(prefs, 5_000, 4))
    assertEquals(30_000, RegrasPin.esperaRestanteMs(prefs, 500_000, 4))
  }
}
