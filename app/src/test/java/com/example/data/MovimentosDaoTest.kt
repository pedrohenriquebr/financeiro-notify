package com.example.data

import android.content.Context
import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.test.runTest
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/** Consulta por período da aba Movimentos com Room em memória (dados FICTICIOS). */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36])
class MovimentosDaoTest {

  private lateinit var db: AppDatabase
  private lateinit var dao: FinanceiroDao

  private val inicioMs = 1_893_466_800_000L
  private val fimMs = inicioMs + 31L * 24L * 60L * 60L * 1000L

  @Before
  fun setUp() {
    val context = ApplicationProvider.getApplicationContext<Context>()
    db = Room.inMemoryDatabaseBuilder(context, AppDatabase::class.java)
      .allowMainThreadQueries()
      .build()
    dao = db.financeiroDao()
  }

  @After
  fun tearDown() {
    db.close()
  }

  @Test
  fun `inclui o inicio exclui o fim e ordena do mais recente ao mais antigo`() = runTest {
    dao.inserirRegistro(registro("antes", inicioMs - 1))
    dao.inserirRegistro(registro("primeiro", inicioMs))
    dao.inserirRegistro(registro("ultimo", fimMs - 1))
    dao.inserirRegistro(registro("depois", fimMs))

    val ids = dao.observarPorPeriodo(inicioMs, fimMs).first().map { it.id }

    assertEquals(listOf("ultimo", "primeiro"), ids)
  }

  @Test
  fun `retorna mais de 50 registros`() = runTest {
    repeat(120) { i -> dao.inserirRegistro(registro("r-$i", inicioMs + i)) }

    assertEquals(120, dao.observarPorPeriodo(inicioMs, fimMs).first().size)
    assertEquals(50, dao.observarUltimos50().first().size)
  }

  @Test
  fun `recentes respeitam o inicio e o limite, do mais novo ao mais antigo`() = runTest {
    dao.inserirRegistro(registro("antigo", inicioMs - 1))
    dao.inserirRegistro(registro("a", inicioMs))
    dao.inserirRegistro(registro("b", inicioMs + 1))
    dao.inserirRegistro(registro("c", inicioMs + 2))

    assertEquals(listOf("c", "b", "a"), dao.observarRecentes(inicioMs, 300).first().map { it.id })
    assertEquals(listOf("c", "b"), dao.observarRecentes(inicioMs, 2).first().map { it.id })
  }

  private fun registro(id: String, quandoMs: Long) = NotificationRecordEntity(
    id = id,
    conteudoHash = "h-$id",
    chaveNotificacao = "c-$id",
    banco = "inter",
    pacote = "br.com.intermedium",
    quandoMs = quandoMs,
    dataHora = "2030-01-15T10:00:00.000-03:00",
    valorCentavos = 1000L,
    moeda = "BRL",
    sinal = -1,
    tipo = "compra",
    situacao = "efetivada",
    estabelecimento = "LOJA FICTICIA",
    titulo = "Compra",
    texto = "Compra R$ 10,00",
    revisar = false,
    motivosRevisaoJson = "[]",
    criadoEmMs = quandoMs,
  )
}
