package com.example.ui

import androidx.compose.material3.Surface
import androidx.compose.runtime.Composable
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onRoot
import com.example.data.ConfigCategoriaEntity
import com.example.data.ConfigMetaEntity
import com.example.data.ConfigOrcamentoEntity
import com.example.data.EstadoContaEntity
import com.example.data.EstadoTransacaoEntity
import com.example.data.MonitoredApp
import com.example.data.NotificationRecordEntity
import com.example.domain.CalculoLimites
import com.example.domain.EscolhaCategoria
import com.example.domain.GastoPorCategoria
import com.example.domain.LancamentoGasto
import com.example.domain.ModeloLimite
import com.example.domain.Pendencias
import com.example.domain.PeriodoMes
import com.example.domain.ResumoMovimentos
import com.example.domain.ResumoOficial
import com.example.domain.SaldosOficiais
import com.example.ui.theme.MyApplicationTheme
import com.github.takahirom.roborazzi.RobolectricDeviceQualifiers
import com.github.takahirom.roborazzi.captureRoboImage
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode
import java.time.LocalDate
import java.time.YearMonth
import java.time.ZoneOffset

/**
 * Screenshots reais das telas Compose via Roborazzi sobre Robolectric (sem emulador).
 *
 * Todos os dados são fictícios de exemplo. As imagens são gravadas em
 * docs/screenshots/ na raiz do repositório (o working dir do teste unitário é o
 * módulo app, por isso o caminho começa com ../). A gravação acontece porque
 * gradle.properties define roborazzi.test.record=true; assim o CI
 * (testDebugUnitTest) regenera as imagens a cada run.
 */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [36], qualifiers = RobolectricDeviceQualifiers.Pixel7)
class ScreenshotTest {

  @get:Rule
  val composeRule = createComposeRule()

  @Test
  fun principalConectado() {
    composeRule.setContent {
      MyApplicationTheme {
        Surface {
          MainScreen(
            state = estadoConectado(),
            onOpenNotificationSettings = {},
            onReconnectService = {},
            onSyncNow = {},
            onReconnectDrive = {},
            onToggleSensitive = {},
          )
        }
      }
    }
    composeRule.onRoot().captureRoboImage("../docs/screenshots/principal-conectado.png")
  }

  @Test
  fun principalSemPermissao() {
    composeRule.setContent {
      MyApplicationTheme {
        Surface {
          MainScreen(
            state = AppUiState(),
            onOpenNotificationSettings = {},
            onReconnectService = {},
            onSyncNow = {},
            onReconnectDrive = {},
            onToggleSensitive = {},
          )
        }
      }
    }
    composeRule.onRoot().captureRoboImage("../docs/screenshots/principal-sem-permissao.png")
  }

  @Test
  fun ajustes() {
    composeRule.setContent {
      MyApplicationTheme {
        Surface {
          SettingsScreen(
            state = estadoConectado().copy(
              monitoredApps = MonitoredApp.PADRAO + MonitoredApp(
                pacote = "br.com.exemplo.contabilizei",
                banco = MonitoredApp.SLUG_CONTABILIZEI,
                ativo = true,
              ),
              discardCounts = mapOf("autenticacao" to 2, "sem_valor_nem_termo" to 5),
            ),
            configState = ConfigUiState(),
            onImportConfig = {},
            onConfirmImportConfig = {},
            onCancelImportConfig = {},
            estadoState = EstadoUiState(),
            onImportEstado = {},
            onConfirmImportEstado = {},
            onCancelImportEstado = {},
            onConnectDrive = {},
            onCreateNewFolder = {},
            onTestConnection = {},
            onCopyFolderId = {},
            onOpenFolderInDrive = {},
            onToggleApp = { _, _ -> },
            onAddOrUpdateApp = { _, _ -> },
            onRemoveApp = {},
            onConfirmCleanup = {},
            onOpenBatterySettings = {},
            onRefreshCleanupCount = {},
            onToggleAvisos = {},
            onToggleOcultarValoresAvisos = {},
            onPermitirAvisos = {},
            onAbrirAjustesAvisos = {},
            lembreteState = LembreteUiState(),
            onToggleLembrete = {},
            onHorarioLembrete = {},
            onAlternarDiaLembrete = {},
            onLiberarLembrete = {},
            onCriarCaixas = {},
            onToggleCanal = {},
            onConfirmarQuedaBrusca = {},
          )
        }
      }
    }
    composeRule.onRoot().captureRoboImage("../docs/screenshots/ajustes.png")
  }

  @Test
  fun movimentosComDados() {
    capturarMovimentos(movimentosFicticios(), showSensitive = true, arquivo = "movimentos.png")
  }

  @Test
  fun movimentosValoresOcultos() {
    capturarMovimentos(movimentosFicticios(), showSensitive = false, arquivo = "movimentos-ocultos.png")
  }

  @Test
  fun movimentosMesVazio() {
    capturarMovimentos(emptyList(), showSensitive = false, arquivo = "movimentos-vazio.png")
  }

  private fun capturarMovimentos(
    registros: List<NotificationRecordEntity>,
    showSensitive: Boolean,
    arquivo: String,
  ) {
    val mes = YearMonth.of(2026, 12)
    val periodo = PeriodoMes.de(mes, ZoneOffset.ofHours(-3))
    composeRule.setContent {
      MyApplicationTheme {
        Surface {
          MovimentosScreen(
            state = MovimentosUiState(
              mes = mes,
              resumo = ResumoMovimentos.calcular(registros, periodo),
            ),
            fonte = FonteMovimentos.PREVIAS,
            oficiais = OficiaisUiState(mes = mes),
            showSensitive = showSensitive,
            onEscolherFonte = {},
            onMesAnterior = {},
            onProximoMes = {},
            onToggleSensitive = {},
            onAbrirDetalhe = {},
          )
        }
      }
    }
    composeRule.onRoot().captureRoboImage("../docs/screenshots/$arquivo")
  }

  @Test
  fun principalComSaldos() {
    composeRule.setContent {
      MyApplicationTheme {
        Surface {
          MainScreen(
            state = estadoConectado(),
            onOpenNotificationSettings = {},
            onReconnectService = {},
            onSyncNow = {},
            onReconnectDrive = {},
            onToggleSensitive = {},
            saldos = SaldosOficiais(conciliadoAte = null, contas = contasFicticias),
          )
        }
      }
    }
    composeRule.onRoot().captureRoboImage("../docs/screenshots/principal-saldos.png")
  }

  @Test
  fun principalComLimites() {
    capturarPrincipalComLimites(
      limitesFicticios(),
      showSensitive = true,
      arquivo = "principal-limites.png",
    )
  }

  @Test
  fun principalComLimitesOcultos() {
    capturarPrincipalComLimites(
      limitesFicticios(),
      showSensitive = false,
      arquivo = "principal-limites-ocultos.png",
    )
  }

  @Test
  fun principalSemLimites() {
    capturarPrincipalComLimites(
      LimitesUiState(carregando = false),
      showSensitive = false,
      arquivo = "principal-limites-vazio.png",
    )
  }

  private fun capturarPrincipalComLimites(
    limites: LimitesUiState,
    showSensitive: Boolean,
    arquivo: String,
  ) {
    composeRule.setContent {
      MyApplicationTheme {
        Surface {
          MainScreen(
            state = estadoConectado().copy(showSensitiveValues = showSensitive),
            onOpenNotificationSettings = {},
            onReconnectService = {},
            onSyncNow = {},
            onReconnectDrive = {},
            onToggleSensitive = {},
            saldos = SaldosOficiais(conciliadoAte = null, contas = contasFicticias),
            limites = limites,
          )
        }
      }
    }
    composeRule.onRoot().captureRoboImage("../docs/screenshots/$arquivo")
  }

  @Test
  fun movimentosOficiais() {
    val transacoes = listOf(
      EstadoTransacaoEntity("tx-10", "2026-12-20", -2_590L, "Café fictício", "cafe", "conta-1", false),
      EstadoTransacaoEntity("tx-11", "2026-12-20", 50_000L, "Transferência fictícia", null, "conta-2", true),
    )
    val categorias = listOf(
      ConfigCategoriaEntity("cafe", "Café", null, "despesa", "variavel", false),
    )
    capturarOficiais(
      resumo = ResumoOficial.calcular(transacoes, contasFicticias, categorias),
      arquivo = "movimentos-oficiais.png",
    )
  }

  @Test
  fun movimentosOficiaisSemRetrato() {
    capturarOficiais(resumo = null, arquivo = "movimentos-oficiais-sem-retrato.png")
  }

  private fun capturarOficiais(resumo: ResumoOficial?, arquivo: String) {
    val mes = YearMonth.of(2026, 12)
    composeRule.setContent {
      MyApplicationTheme {
        Surface {
          MovimentosScreen(
            state = MovimentosUiState(mes = mes),
            fonte = FonteMovimentos.OFICIAIS,
            oficiais = OficiaisUiState(mes = mes, carregando = false, resumo = resumo),
            showSensitive = true,
            onEscolherFonte = {},
            onMesAnterior = {},
            onProximoMes = {},
            onToggleSensitive = {},
            onAbrirDetalhe = {},
          )
        }
      }
    }
    composeRule.onRoot().captureRoboImage("../docs/screenshots/$arquivo")
  }

  private val contasFicticias = listOf(
    EstadoContaEntity("conta-1", "Conta fictícia", "Banco Fictício", 100_000L, "2026-12-21"),
    EstadoContaEntity("conta-2", "Outra fictícia", "Banco Fictício", -5_000L, null),
  )

  @Test
  fun revisarComSugestao() {
    val categorias = listOf(
      ConfigCategoriaEntity("alim", "Alimentação", null, "despesa", "variavel", false),
      ConfigCategoriaEntity("mercado", "Mercado", "alim", "despesa", "variavel", false),
      ConfigCategoriaEntity("transporte", "Transporte", null, "despesa", "variavel", false),
    )
    val mercado = EscolhaCategoria.opcoes(categorias).first { it.id == "mercado" }
    capturarRevisar(
      registros = estadoConectado().recentRecords.filter { it.tipo == "compra" },
      escolha = EscolhaUiState(
        configImportada = true,
        categorias = categorias,
        sugestao = mercado,
        recentes = listOf(mercado),
      ),
      arquivo = "revisar.png",
    )
  }

  @Test
  fun revisarSemConfiguracao() {
    capturarRevisar(
      registros = estadoConectado().recentRecords.filter { it.tipo == "pagamento" },
      escolha = EscolhaUiState(),
      arquivo = "revisar-sem-configuracao.png",
    )
  }

  @Test
  fun revisarVazio() {
    capturarRevisar(
      registros = emptyList(),
      escolha = EscolhaUiState(configImportada = true),
      arquivo = "revisar-vazio.png",
    )
  }

  private fun capturarRevisar(
    registros: List<NotificationRecordEntity>,
    escolha: EscolhaUiState,
    arquivo: String,
  ) {
    val fila = Pendencias.derivar(registros, decisoes = emptyMap())
    composeRule.setContent {
      MyApplicationTheme {
        Surface {
          RevisarScreen(
            state = RevisarUiState(
              carregando = false,
              fila = fila,
              atual = fila.firstOrNull(),
              escolha = escolha,
            ),
            showSensitive = true,
            onToggleSensitive = {},
            onConfirmar = { _, _, _ -> },
            onIgnorar = {},
            onDecidirDepois = {},
            onAbrirDetalhe = {},
          )
        }
      }
    }
    composeRule.onRoot().captureRoboImage("../docs/screenshots/$arquivo")
  }

  @Test
  fun limitesComDados() {
    capturarLimites(limitesFicticios(), showSensitive = true, arquivo = "limites.png")
  }

  @Test
  fun limitesValoresOcultos() {
    capturarLimites(limitesFicticios(), showSensitive = false, arquivo = "limites-ocultos.png")
  }

  @Test
  fun limitesVazio() {
    capturarLimites(
      LimitesUiState(carregando = false),
      showSensitive = false,
      arquivo = "limites-vazio.png",
    )
  }

  @Test
  fun limiteFormulario() {
    composeRule.setContent {
      MyApplicationTheme {
        Surface {
          LimiteFormScreen(
            edicao = EdicaoLimite(ModeloLimite.DIA_A_DIA.formulario.copy(valor = "1.800,00")),
            configImportada = false,
            categorias = emptyList(),
            showSensitive = true,
            onToggleSensitive = {},
            onAlterar = {},
            onSalvar = {},
            onExcluir = {},
            onCancelar = {},
          )
        }
      }
    }
    composeRule.onRoot().captureRoboImage("../docs/screenshots/limite-formulario.png")
  }

  @Test
  fun principalEscuro() = capturar("principal-escuro.png", escuro = true) {
    MainScreen(
      state = estadoConectado(),
      onOpenNotificationSettings = {},
      onReconnectService = {},
      onSyncNow = {},
      onReconnectDrive = {},
      onToggleSensitive = {},
    )
  }

  @Test
  fun analiseClaro() = capturar("analise.png", escuro = false) { AnaliseFicticia() }

  @Test
  fun analiseEscuro() = capturar("analise-escuro.png", escuro = true) { AnaliseFicticia() }

  @Test
  fun decisoesClaro() = capturar("decisoes.png", escuro = false) { DecisoesFicticias() }

  @Test
  fun decisoesEscuro() = capturar("decisoes-escuro.png", escuro = true) { DecisoesFicticias() }

  @Composable
  private fun AnaliseFicticia() {
    AnaliseScreen(
      state = AnaliseUiState(
        mes = YearMonth.of(2030, 1),
        carregando = false,
        temRetrato = true,
        configImportada = true,
        categorias = listOf(
          GastoPorCategoria("c1", "Alimentação", 80_000L),
          GastoPorCategoria("c2", "Transporte", 20_000L),
          GastoPorCategoria(null, "Sem categoria", 5_000L),
        ),
      ),
      showSensitive = true,
      onMesAnterior = {},
      onProximoMes = {},
      onAbrirCategoria = {},
    )
  }

  @Composable
  private fun DecisoesFicticias() {
    DecisoesDesktopScreen(
      state = DecisoesDesktopUiState(
        carregando = false,
        rejeitadas = listOf(ItemDecisaoDesktop("e1", motivo = "motivo_ficticio")),
      ),
      showSensitive = false,
      onAbrirDetalhe = {},
    )
  }

  private fun capturar(arquivo: String, escuro: Boolean, conteudo: @Composable () -> Unit) {
    composeRule.setContent {
      MyApplicationTheme(darkTheme = escuro) {
        Surface { conteudo() }
      }
    }
    composeRule.onRoot().captureRoboImage("../docs/screenshots/$arquivo")
  }

  private fun capturarLimites(state: LimitesUiState, showSensitive: Boolean, arquivo: String) {
    composeRule.setContent {
      MyApplicationTheme {
        Surface {
          LimitesScreen(
            state = state,
            showSensitive = showSensitive,
            onToggleSensitive = {},
            onCriar = {},
            onEditar = {},
            onConfigurarMeta = {},
            onCriarDoOrcamento = {},
          )
        }
      }
    }
    composeRule.onRoot().captureRoboImage("../docs/screenshots/$arquivo")
  }

  private fun limitesFicticios(): LimitesUiState {
    val hoje = LocalDate.of(2026, 12, 23)
    val categorias = listOf(
      ConfigCategoriaEntity("alim", "Alimentação", null, "despesa", "variavel", false),
    )
    return LimitesUiState(
      carregando = false,
      configImportada = true,
      categorias = categorias,
      painel = CalculoLimites.painel(
        limites = listOf(
          ModeloLimite.DIA_A_DIA.formulario.copy(valor = "1800"),
          ModeloLimite.SEMANAL.formulario.copy(valor = "400"),
        ).mapIndexed { indice, formulario -> formulario.paraLimite("limite-$indice", 0L)!! },
        lancamentos = listOf(
          LancamentoGasto(hoje.minusDays(10), 110_000L, "alim", confirmado = true),
          LancamentoGasto(hoje, 4_500L, "alim", confirmado = true),
          LancamentoGasto(hoje, 1_250L, null, confirmado = false),
        ),
        categorias = categorias,
        orcamento = listOf(ConfigOrcamentoEntity("alim", "Mercado", 2026, 12, 90_000L)),
        metas = listOf(ConfigMetaEntity("m-1", "Viagem fictícia", 500_000L, "2027-12-31")),
        hoje = hoje,
      ),
    )
  }

  private fun movimentosFicticios(): List<NotificationRecordEntity> {
    val base = estadoConectado().recentRecords
    val compra = base.first { it.tipo == "compra" }
    return base + listOf(
      compra.copy(
        id = "exemplo-4",
        chaveNotificacao = "chave-ficticia-exemplo-4",
        quandoMs = compra.quandoMs - 3_600_000L,
        situacao = "negada",
        titulo = "Compra negada",
        texto = "Compra de R$ 123,45 em Mercado Exemplo negada.",
      ),
      compra.copy(
        id = "exemplo-5",
        chaveNotificacao = "chave-ficticia-exemplo-5",
        quandoMs = compra.quandoMs - 7_200_000L,
        valorCentavos = 20_000L,
        tipo = "aplicacao",
        estabelecimento = null,
        titulo = "Porquinho",
        texto = "R$ 200,00 guardados no Porquinho.",
      ),
    )
  }

  private fun estadoConectado(): AppUiState {
    // Instante fixo fictício para imagem determinística: 23/12/2026 15:00 UTC.
    val agora = 1_798_035_600_000L
    return AppUiState(
      permissionGranted = true,
      listenerConnected = true,
      serviceStatus = ServiceStatusKind.CONNECTED,
      lastConnectedAtMs = agora - 3_600_000L,
      lastCaptureAtMs = agora - 300_000L,
      pendingCount = 1,
      sentCount = 42,
      errorCount = 0,
      lastSyncSuccessAtMs = agora - 240_000L,
      driveFolderId = "pasta-ficticia-de-exemplo",
      driveFolderName = "Financeiro Notificações",
      recentRecords = listOf(
        registroFicticio(
          id = "exemplo-1",
          banco = "inter",
          pacote = "br.com.intermedium",
          quandoMs = agora - 300_000L,
          valorCentavos = 500_000L,
          sinal = 1,
          tipo = "pix_recebido",
          titulo = "Pix recebido",
          texto = "EMPRESA EXEMPLO LTDA te enviou um Pix de R$ 5.000,00 creditado na sua conta.",
        ),
        registroFicticio(
          id = "exemplo-2",
          banco = "inter",
          pacote = "br.com.intermedium",
          quandoMs = agora - 7_200_000L,
          valorCentavos = 12_345L,
          sinal = -1,
          tipo = "compra",
          estabelecimento = "Mercado Exemplo",
          titulo = "Compra aprovada",
          texto = "Compra de R$ 123,45 em Mercado Exemplo aprovada no cartão final 0000.",
        ),
        registroFicticio(
          id = "exemplo-3",
          banco = "contabilizei",
          pacote = "br.com.exemplo.contabilizei",
          quandoMs = agora - 86_400_000L,
          valorCentavos = 45_500L,
          sinal = -1,
          tipo = "pagamento",
          titulo = "Pix enviado",
          texto = "Pix de R$ 455,00 enviado para Fornecedor Exemplo.",
        ),
      ),
      showSensitiveValues = true,
    )
  }

  private fun registroFicticio(
    id: String,
    banco: String,
    pacote: String,
    quandoMs: Long,
    valorCentavos: Long,
    sinal: Int,
    tipo: String,
    estabelecimento: String? = null,
    titulo: String,
    texto: String,
  ): NotificationRecordEntity = NotificationRecordEntity(
    id = id,
    conteudoHash = "hash-ficticio-$id",
    chaveNotificacao = "chave-ficticia-$id",
    banco = banco,
    pacote = pacote,
    quandoMs = quandoMs,
    dataHora = "2026-12-23T12:00:00-03:00",
    valorCentavos = valorCentavos,
    moeda = "BRL",
    sinal = sinal,
    tipo = tipo,
    situacao = "efetivada",
    estabelecimento = estabelecimento,
    titulo = titulo,
    texto = texto,
    revisar = false,
    motivosRevisaoJson = "[]",
    criadoEmMs = quandoMs,
  )
}
