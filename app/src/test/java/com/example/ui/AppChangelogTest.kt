package com.example.ui

import com.example.BuildConfig
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class AppChangelogTest {

  @Test
  fun primeiraReleaseEhVersaoDoBuild() {
    assertEquals(BuildConfig.VERSION_NAME, AppChangelog.releases.first().versao)
  }

  @Test
  fun versoesSaoSemanticasEOrdemDecrescente() {
    val versoes = AppChangelog.releases.map { it.versao }
    versoes.forEach { versao ->
      assertTrue(
        "Versão fora do padrão major.minor.patch: $versao",
        versao.matches(Regex("""\d+\.\d+\.\d+""")),
      )
    }
    val ordenadas = versoes.sortedWith { a, b -> compararSemver(b, a) }
    assertEquals("Releases devem estar em ordem decrescente", ordenadas, versoes)
  }

  @Test
  fun nenhumaReleaseTemItensVazios() {
    AppChangelog.releases.forEach { release ->
      assertTrue(
        "Release ${release.versao} tem lista de itens vazia",
        release.itens.isNotEmpty(),
      )
      release.itens.forEach { item ->
        assertTrue("Release ${release.versao} tem item em branco", item.isNotBlank())
      }
    }
  }

  private fun compararSemver(a: String, b: String): Int {
    val pa = a.split(".").map { it.toInt() }
    val pb = b.split(".").map { it.toInt() }
    for (i in 0 until maxOf(pa.size, pb.size)) {
      val va = pa.getOrElse(i) { 0 }
      val vb = pb.getOrElse(i) { 0 }
      if (va != vb) return va.compareTo(vb)
    }
    return 0
  }
}
