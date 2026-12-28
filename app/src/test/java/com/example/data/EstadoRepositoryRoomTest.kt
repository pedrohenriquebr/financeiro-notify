package com.example.data

import android.content.Context
import android.net.Uri
import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import com.example.domain.SaldosOficiais
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.test.runTest
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config
import java.time.YearMonth

/** Importação do retrato com Room em memória (dados FICTICIOS). */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36])
class EstadoRepositoryRoomTest {

  private lateinit var context: Context
  private lateinit var db: AppDatabase
  private lateinit var repository: EstadoRepository
  private lateinit var importador: EstadoImportador

  @Before
  fun setUp() {
    context = ApplicationProvider.getApplicationContext()
    db = Room.inMemoryDatabaseBuilder(context, AppDatabase::class.java)
      .allowMainThreadQueries()
      .build()
    repository = EstadoRepository(db.estadoDao(), nowProvider = { AGORA })
    importador = EstadoImportador(context.contentResolver, repository)
  }

  @After
  fun tearDown() {
    db.close()
  }

  @Test
  fun `previa nao grava e a confirmacao grava tudo`() = runTest {
    val previa = importador.preparar(arquivo(EstadoFixture.texto()))
    assertNull(previa.resumo.versaoAtual)
    assertEquals(7L, previa.resumo.versaoNova)
    assertEquals(0 to 2, previa.resumo.contasAntes to previa.resumo.contasDepois)
    assertEquals(0 to 2, previa.resumo.transacoesAntes to previa.resumo.transacoesDepois)
    assertNull(previa.resumo.conciliadoAte)
    assertNull(repository.observarMeta().first())
    assertNull(repository.observarSaldos().first())
    assertNull(repository.observarMes(DEZEMBRO).first())

    repository.importar(previa.estado)

    assertEquals(
      EstadoMetaEntity(
        estadoVersao = 7L,
        geradoEm = "2026-12-28T12:00:00Z",
        conciliadoAte = null,
        importadoEmMs = AGORA,
      ),
      repository.observarMeta().first(),
    )
    val contas = listOf(
      EstadoContaEntity("conta-1", "Conta fictícia", "Banco Fictício", 100_000L, "2026-12-21"),
      EstadoContaEntity("conta-2", "Outra fictícia", "Banco Fictício", -5_000L, null),
    )
    val saldos = repository.observarSaldos().first()
    assertEquals(SaldosOficiais(conciliadoAte = null, contas = contas), saldos)
    assertEquals(95_000L, saldos?.totalCentavos)
    // Categoria desconhecida (nenhuma configuração importada) é gravada como veio.
    assertEquals(
      listOf("22222222-2222-4222-8222-222222222222", null),
      repository.observarMes(DEZEMBRO).first()?.transacoes?.map { it.categoriaId },
    )
  }

  @Test
  fun `segundo retrato substitui o primeiro por inteiro`() = runTest {
    importarFixture()
    val conta = ContaEstadoV1("conta-3", "Conta nova fictícia", null, 1_000L, "2026-12-29")
    val transacao = TransacaoEstadoV1("tx-20", "2026-12-29", -100L, "Exemplo", null, "conta-3", false)
    repository.importar(
      EstadoMobileV1(
        schemaVersion = 1,
        estadoVersao = 8L,
        geradoEm = "2026-12-29T12:00:00Z",
        conciliadoAte = "2026-12-29",
        contas = listOf(conta),
        transacoes = listOf(transacao),
      )
    )

    val atual = db.estadoDao().lerRetrato()
    assertEquals(8L, atual.meta?.estadoVersao)
    assertEquals("2026-12-29", atual.meta?.conciliadoAte)
    assertEquals(listOf("conta-3"), atual.contas.map { it.id })
    assertEquals(listOf("tx-20"), atual.transacoes.map { it.id })
  }

  @Test
  fun `arquivo invalido mantem o retrato anterior`() = runTest {
    importarFixture()
    val anterior = db.estadoDao().lerRetrato()

    val invalido = EstadoFixture.texto()
      .replace("\"estadoVersao\":7", "\"estadoVersao\":8")
      .replace("\"contaId\":\"conta-2\"", "\"contaId\":\"conta-x\"")
    assertNotNull(recusa { importador.preparar(arquivo(invalido)) })

    assertEquals(anterior, db.estadoDao().lerRetrato())
  }

  @Test
  fun `versao igual ou mais antiga e recusada na previa e na gravacao`() = runTest {
    val fixture = importarFixture()
    val anterior = db.estadoDao().lerRetrato()

    listOf(7L, 6L).forEach { versao ->
      val estado = fixture.copy(estadoVersao = versao, transacoes = emptyList())
      assertNotNull(recusa { repository.resumir(estado) })
      assertNotNull(recusa { repository.importar(estado) })
    }

    assertEquals(anterior, db.estadoDao().lerRetrato())
  }

  @Test
  fun `falha no meio da troca desfaz tudo`() = runTest {
    val fixture = importarFixture()
    val anterior = db.estadoDao().lerRetrato()

    // Transação repetida, sem passar pela validação: falha depois de apagar e inserir contas.
    val comFalha = fixture.copy(
      estadoVersao = 8L,
      contas = fixture.contas.take(1),
      transacoes = fixture.transacoes + fixture.transacoes,
    )
    val erro = runCatching { repository.importar(comFalha) }.exceptionOrNull()

    assertNotNull(erro)
    assertEquals(anterior, db.estadoDao().lerRetrato())
  }

  @Test
  fun `mes inclui o primeiro e o ultimo dia e ordena do mais recente ao mais antigo`() = runTest {
    val fixture = EstadoContract.interpretar(EstadoFixture.texto())
    val modelo = fixture.transacoes.first()
    val datas = listOf("2026-11-30", "2026-12-01", "2026-12-31", "2027-01-01")
    repository.importar(fixture.copy(transacoes = datas.map { modelo.copy(id = "tx-$it", data = it) }))

    val doMes = repository.observarMes(DEZEMBRO).first()?.transacoes?.map { it.data }

    assertEquals(listOf("2026-12-31", "2026-12-01"), doMes)
  }

  private suspend fun importarFixture(): EstadoMobileV1 {
    val estado = EstadoContract.interpretar(EstadoFixture.texto())
    repository.importar(estado)
    return estado
  }

  private suspend fun recusa(bloco: suspend () -> Unit): EstadoRecusadoException? = try {
    bloco()
    null
  } catch (e: EstadoRecusadoException) {
    e
  }

  private fun arquivo(conteudo: String): Uri {
    val uri = Uri.parse("content://documentos.ficticios/estado")
    shadowOf(context.contentResolver).registerInputStream(uri, conteudo.byteInputStream())
    return uri
  }

  private companion object {
    const val AGORA = 1_894_701_800_000L
    val DEZEMBRO: YearMonth = YearMonth.of(2026, 12)
  }
}
