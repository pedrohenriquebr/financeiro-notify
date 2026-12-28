package com.example.domain

import com.example.data.CategoriaConfigV1
import com.example.data.ConfigCategoriaEntity
import com.example.data.ConfigEstadoEntity
import com.example.data.ConfigLocal
import com.example.data.ConfigMetaEntity
import com.example.data.ConfigMobileV1
import com.example.data.MetaConfigV1
import com.example.data.OrcamentoConfigV1
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

/** Resumo exibido antes de confirmar a importação (dados FICTICIOS). */
class ResumoImportacaoTest {

  @Test
  fun `primeira importacao conta tudo como novo, exceto as arquivadas`() {
    val resumo = ResumoImportacao.calcular(
      atual = ConfigLocal(null, emptyList(), emptyList(), emptyList()),
      nova = nova(categoria("a", "Casa"), categoria("b", "Antiga", arquivada = true)),
    )

    assertNull(resumo.versaoAtual)
    assertEquals(2L, resumo.versaoNova)
    assertEquals(listOf("Casa"), resumo.novas)
    assertEquals(1, resumo.totalAtivas)
    assertEquals(1, resumo.totalArquivadas)
    assertEquals(emptyList<String>(), resumo.arquivadas)
  }

  @Test
  fun `separa nova, renomeada, arquivada, removida e movida`() {
    val resumo = ResumoImportacao.calcular(
      atual = atual(
        local("igual", "Igual"),
        local("renomeada", "Nome antigo"),
        local("arquivada", "Vai arquivar"),
        local("removida", "Vai sumir"),
        local("movida", "Vai mudar de grupo"),
        local("ja-arquivada", "Já arquivada", arquivada = true),
      ),
      nova = nova(
        categoria("igual", "Igual"),
        categoria("renomeada", "Nome novo"),
        categoria("arquivada", "Vai arquivar", arquivada = true),
        categoria("movida", "Vai mudar de grupo", paiId = "igual"),
        categoria("ja-arquivada", "Já arquivada", arquivada = true),
        categoria("nova", "Categoria nova"),
      ),
    )

    assertEquals(listOf("Categoria nova"), resumo.novas)
    assertEquals(listOf(CategoriaRenomeada("Nome antigo", "Nome novo")), resumo.renomeadas)
    assertEquals(listOf("Vai arquivar"), resumo.arquivadas)
    assertEquals(listOf("Vai sumir"), resumo.removidas)
    assertEquals(listOf("Vai mudar de grupo"), resumo.outrasMudancas)
  }

  @Test
  fun `conta orcamento e metas antes e depois`() {
    val resumo = ResumoImportacao.calcular(
      atual = atual(local("a", "Casa")),
      nova = nova(categoria("a", "Casa")).copy(
        orcamento = listOf(
          OrcamentoConfigV1("a", "Casa", 2027, 1, 100L),
          OrcamentoConfigV1("a", "Casa", 2027, 2, 100L),
        ),
        metas = listOf(
          MetaConfigV1("m-1", "Meta A", 100L, "2027-12-31"),
          MetaConfigV1("m-2", "Meta B", 100L, "2027-12-31"),
        ),
      ),
    )

    assertEquals(0 to 2, resumo.orcamentoAntes to resumo.orcamentoDepois)
    assertEquals(1 to 2, resumo.metasAntes to resumo.metasDepois)
  }

  private fun atual(vararg categorias: ConfigCategoriaEntity) = ConfigLocal(
    estado = ConfigEstadoEntity(configVersao = 1L, geradoEm = "2026-12-01T12:00:00Z", importadoEmMs = 1L),
    categorias = categorias.toList(),
    orcamento = emptyList(),
    metas = listOf(ConfigMetaEntity("m-1", "Meta A", 100L, "2027-12-31")),
  )

  private fun local(id: String, nome: String, arquivada: Boolean = false) =
    ConfigCategoriaEntity(id, nome, null, "despesa", "variavel", arquivada)

  private fun nova(vararg categorias: CategoriaConfigV1) = ConfigMobileV1(
    schemaVersion = 1,
    configVersao = 2L,
    geradoEm = "2026-12-28T12:00:00Z",
    categorias = categorias.toList(),
    orcamento = emptyList(),
    metas = emptyList(),
  )

  private fun categoria(
    id: String,
    nome: String,
    paiId: String? = null,
    arquivada: Boolean = false,
  ) = CategoriaConfigV1(id, nome, paiId, "despesa", "variavel", arquivada)
}
