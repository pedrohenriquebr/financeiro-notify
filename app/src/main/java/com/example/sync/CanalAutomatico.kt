package com.example.sync

import com.example.data.AppPreferencesStore
import com.example.data.CanalAutomaticoPrefs
import com.example.data.ConfigContract
import com.example.data.ConfigImportador
import com.example.data.ConfigMobileV1
import com.example.data.ConfigRecusadaException
import com.example.data.ConfigRepository
import com.example.data.EstadoContract
import com.example.data.EstadoImportador
import com.example.data.EstadoMobileV1
import com.example.data.EstadoRecusadoException
import com.example.data.EstadoRepository
import com.example.data.QuedaBruscaPendente
import com.example.data.ResultadoImportacaoConfig
import com.example.data.ResultadoImportacaoEstado
import com.example.domain.CifraCanal
import com.example.domain.CifraRecusadaException
import com.example.domain.ConteudoCifrado
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext

sealed interface ResultadoCanal {
  data object Concluido : ResultadoCanal

  /** Rede ou autorização: vale repetir a mesma operação mais tarde. */
  data class TentarDeNovo(val mensagem: String) : ResultadoCanal

  /** Repetir logo não resolve: arquivo recusado, caixa excluída ou sem permissão. */
  data class Falha(val mensagem: String) : ResultadoCanal
}

/**
 * Canal automático: cria as caixas no Drive e importa o que for publicado nelas.
 *
 * Travas:
 * - com a chave desligada, ou sem caixas, nenhuma requisição é feita ([CanalAutomaticoPrefs.ativo]);
 * - o conteúdo passa pelos mesmos contratos da importação manual, e quem decide se grava é
 *   importarAutomatico dos repositórios (versão igual ou antiga e queda brusca não gravam);
 * - nenhuma falha apaga dados, caixas ou a configuração do canal.
 */
class CanalAutomatico(
  private val prefs: AppPreferencesStore,
  private val tokenProvider: DriveTokenProvider,
  private val driveApi: DriveApiClient,
  private val garantirPasta: suspend (accessToken: String) -> DriveApiResult<DriveFolderInfo>,
  private val configRepository: ConfigRepository,
  private val estadoRepository: EstadoRepository,
  private val aoImportarConfig: suspend () -> Unit,
  private val aoImportarEstado: suspend () -> Unit,
  private val nowProvider: () -> Long = { System.currentTimeMillis() },
  private val abridor: AbridorCanal = AbridorCanal.EM_CLARO,
  /** Chamado com a configuração válida e não antiga, ainda que já esteja importada. */
  private val aoLerConfig: suspend (ConfigMobileV1) -> Unit = {},
) {

  /** Uma operação por vez; a segunda espera, para não criar caixa em dobro. */
  private val mutex = Mutex()

  private class FalhaCanal(val resultado: ResultadoCanal) : Exception()

  private class Sessao(var token: String, var renovada: Boolean = false)

  /** Devolve false, sem mudar nada, se faltam as caixas. */
  suspend fun setLigado(ligado: Boolean): Boolean {
    val salvo = prefs.editarCanal {
      when {
        // A pendência some da tela, mas reaparece ao religar: a caixa continua com o arquivo.
        !ligado -> it.copy(ligado = false, quedaBrusca = null, ultimoErro = null)
        it.caixasCriadas -> it.copy(ligado = true)
        else -> it
      }
    }
    return salvo.ligado == ligado
  }

  /** Reaproveita as caixas que já existem na pasta e cria só as que faltam. Pode ser repetido. */
  suspend fun garantirCaixas(): ResultadoCanal = mutex.withLock {
    val falha = tentar {
      if (prefs.getDriveFolderId().isNullOrBlank()) {
        throw FalhaCanal(ResultadoCanal.Falha("Conecte o Google Drive antes de criar as caixas."))
      }
      val salvas = prefs.getCanal()
      val sessao = abrirSessao()
      val pasta = comRenovacao(sessao) { garantirPasta(it) }.valorOuFalha()
      val configId = garantirCaixa(sessao, pasta.id, CaixaCanal.CONFIG, salvas.caixaConfigId)
      val estadoId = garantirCaixa(sessao, pasta.id, CaixaCanal.ESTADO, salvas.caixaEstadoId)
      prefs.editarCanal {
        val mesmas = it.caixaConfigId == configId && it.caixaEstadoId == estadoId
        it.copy(
          // Caixa nova ainda não foi compartilhada: é preciso compartilhar e ligar de novo.
          ligado = it.ligado && mesmas,
          quedaBrusca = it.quedaBrusca.takeIf { mesmas },
          caixaConfigId = configId,
          caixaEstadoId = estadoId,
          caixasVerificadasEmMs = nowProvider(),
          erroCaixas = null,
        )
      }
    }
    if (falha != null) prefs.editarCanal { it.copy(erroCaixas = falha.mensagem()) }
    falha ?: ResultadoCanal.Concluido
  }

  private suspend fun garantirCaixa(
    sessao: Sessao,
    pastaId: String,
    caixa: CaixaCanal,
    idSalvo: String?,
  ): String {
    suspend fun buscar(): String? {
      val ids = comRenovacao(sessao) { driveApi.findFilesByName(it, pastaId, caixa.nomeArquivo) }
        .valorOuFalha()
      // Se houver mais de uma, a salva é a que o usuário já compartilhou.
      return ids.firstOrNull { it == idSalvo } ?: ids.firstOrNull()
    }
    buscar()?.let { return it }

    // Com o ID reservado antes, repetir o mesmo envio dá 409 em vez de criar uma segunda caixa.
    val novoId = comRenovacao(sessao) { driveApi.generateFileId(it) }.valorOuFalha()
    val envio = comRenovacao(sessao) {
      driveApi.uploadBatchMultipart(
        accessToken = it,
        fileId = novoId,
        folderId = pastaId,
        fileName = caixa.nomeArquivo,
        jsonPayloadUtf8 = caixa.conteudoInicial,
      )
    }
    if (envio is DriveApiResult.Conflict409) buscar()?.let { return it }
    return envio.valorOuFalha()
  }

  /** Baixa as duas caixas e importa o que for novo. A falha de uma não impede a outra. */
  suspend fun atualizar(): ResultadoCanal = mutex.withLock {
    val canal = prefs.getCanal()
    val configId = canal.caixaConfigId
    val estadoId = canal.caixaEstadoId
    if (!canal.ativo || configId == null || estadoId == null) return@withLock ResultadoCanal.Concluido

    val sessao = try {
      abrirSessao()
    } catch (e: FalhaCanal) {
      return@withLock encerrar(listOf(e.resultado))
    }
    encerrar(
      listOfNotNull(
        tentar { atualizarConfig(sessao, configId) }?.comPrefixo("Configuração"),
        tentar { atualizarEstado(sessao, estadoId) }?.comPrefixo("Retrato"),
      )
    )
  }

  /**
   * Importa o retrato que o canal segurou por queda brusca. Só vale para o que o usuário viu na
   * tela: se a caixa mudou desde então, o arquivo segue o caminho automático, com as suas travas.
   */
  suspend fun confirmarQuedaBrusca(vista: QuedaBruscaPendente): ResultadoCanal = mutex.withLock {
    val canal = prefs.getCanal()
    val estadoId = canal.caixaEstadoId
    if (!canal.ativo || estadoId == null || canal.quedaBrusca != vista) {
      return@withLock ResultadoCanal.Falha("Não há mais retrato aguardando confirmação.")
    }
    var mudou = false
    val falha = tentar {
      val sessao = abrirSessao()
      val novo = baixarEstado(sessao, estadoId)
      val atual = novo?.let {
        val resumo = estadoRepository.resumir(it)
        QuedaBruscaPendente(it.estadoVersao, resumo.transacoesAntes, resumo.transacoesDepois)
      }
      when {
        novo == null -> mudou = true
        atual != vista -> {
          mudou = true
          importarEstado(novo)
        }
        else -> withContext(NonCancellable) {
          estadoRepository.importar(novo)
          concluirImportacaoEstado(novo.estadoVersao)
        }
      }
    }
    val resultado = encerrar(listOfNotNull(falha))
    if (mudou && falha == null) {
      ResultadoCanal.Falha("O retrato no Drive mudou. Confira a situação atual do canal.")
    } else {
      resultado
    }
  }

  private suspend fun atualizarConfig(sessao: Sessao, caixaId: String) {
    val recebido = baixar(sessao, caixaId, CifraCanal.limiteCifrado(ConfigImportador.LIMITE_BYTES))
    if (CaixaCanal.aguardandoPublicacao(recebido)) {
      prefs.editarCanal { it.copy(resultadoConfig = AGUARDANDO) }
      return
    }
    val texto = abridor.abrir(recebido, ConteudoCifrado.CONFIG)
    val nova = withContext(Dispatchers.Default) {
      if (texto.toByteArray().size > ConfigImportador.LIMITE_BYTES) {
        throw ConfigRecusadaException("O arquivo é grande demais para uma configuração.")
      }
      ConfigContract.interpretar(texto)
    }
    // O usuário pode ter desligado durante o download.
    if (!prefs.getCanal().ativo) return

    if (nova.configVersao >= (configRepository.versaoAtual() ?: 0)) aoLerConfig(nova)

    // Um cancelamento no meio não pode deixar a importação feita sem o lembrete reprogramado.
    withContext(NonCancellable) {
      val resultado = configRepository.importarAutomatico(nova)
      val importou = resultado == ResultadoImportacaoConfig.IMPORTADO
      prefs.editarCanal {
        it.copy(
          resultadoConfig = when (resultado) {
            ResultadoImportacaoConfig.IMPORTADO -> textoImportada(nova.configVersao)
            ResultadoImportacaoConfig.IGNORADO_VERSAO_IGUAL -> textoIgual(nova.configVersao)
            ResultadoImportacaoConfig.IGNORADO_VERSAO_ANTIGA -> textoAntiga(nova.configVersao)
          },
          ultimaImportacaoMs = if (importou) nowProvider() else it.ultimaImportacaoMs,
        )
      }
      if (importou) semDesfazer(aoImportarConfig)
    }
  }

  private suspend fun atualizarEstado(sessao: Sessao, caixaId: String) {
    val novo = baixarEstado(sessao, caixaId) ?: return
    if (prefs.getCanal().ativo) importarEstado(novo)
  }

  /** null se nada foi publicado ainda. */
  private suspend fun baixarEstado(sessao: Sessao, caixaId: String): EstadoMobileV1? {
    val recebido = baixar(sessao, caixaId, CifraCanal.limiteCifrado(EstadoImportador.LIMITE_BYTES))
    if (CaixaCanal.aguardandoPublicacao(recebido)) {
      prefs.editarCanal { it.copy(resultadoEstado = AGUARDANDO, quedaBrusca = null) }
      return null
    }
    val texto = abridor.abrir(recebido, ConteudoCifrado.ESTADO)
    return withContext(Dispatchers.Default) {
      if (texto.toByteArray().size > EstadoImportador.LIMITE_BYTES) {
        throw EstadoRecusadoException("O arquivo é grande demais para um retrato.")
      }
      EstadoContract.interpretar(texto)
    }
  }

  private suspend fun importarEstado(novo: EstadoMobileV1) = withContext(NonCancellable) {
    val versao = novo.estadoVersao
    when (val resultado = estadoRepository.importarAutomatico(novo)) {
      ResultadoImportacaoEstado.Importado -> concluirImportacaoEstado(versao)
      ResultadoImportacaoEstado.IgnoradoVersaoIgual -> registrarEstado(textoIgual(versao))
      ResultadoImportacaoEstado.IgnoradoVersaoAntiga -> registrarEstado(textoAntiga(versao))
      is ResultadoImportacaoEstado.PrecisaConfirmacaoQuedaBrusca -> registrarEstado(
        texto = "versão $versao não importada, aguardando sua confirmação",
        queda = QuedaBruscaPendente(versao, resultado.transacoesAntes, resultado.transacoesDepois),
      )
    }
  }

  private suspend fun registrarEstado(texto: String, queda: QuedaBruscaPendente? = null) {
    prefs.editarCanal { it.copy(resultadoEstado = texto, quedaBrusca = queda) }
  }

  private suspend fun concluirImportacaoEstado(versao: Long) {
    prefs.editarCanal {
      it.copy(
        resultadoEstado = textoImportada(versao),
        quedaBrusca = null,
        ultimaImportacaoMs = nowProvider(),
      )
    }
    semDesfazer(aoImportarEstado)
  }

  /** A importação já está gravada; falhar em acertar lembrete ou aviso não a torna um erro. */
  private suspend fun semDesfazer(acao: suspend () -> Unit) {
    try {
      acao()
    } catch (e: CancellationException) {
      throw e
    } catch (e: Exception) {
      // Nada a desfazer.
    }
  }

  private suspend fun baixar(sessao: Sessao, caixaId: String, limite: Int): String =
    comRenovacao(sessao) { driveApi.downloadText(it, caixaId, limite) }.valorOuFalha()

  /** Guarda o erro para a tela, ou o limpa se deu tudo certo. */
  private suspend fun encerrar(falhas: List<ResultadoCanal>): ResultadoCanal {
    if (falhas.isEmpty()) {
      prefs.editarCanal { it.copy(ultimoErro = null, ultimaVerificacaoMs = nowProvider()) }
      return ResultadoCanal.Concluido
    }
    val mensagem = falhas.mapNotNull { it.mensagem() }.joinToString("\n")
    prefs.editarCanal { it.copy(ultimoErro = mensagem) }
    return if (falhas.any { it is ResultadoCanal.TentarDeNovo }) {
      ResultadoCanal.TentarDeNovo(mensagem)
    } else {
      ResultadoCanal.Falha(mensagem)
    }
  }

  /** Devolve null se [acao] terminou; senão, a falha, com texto que pode ir para a tela. */
  private suspend fun tentar(acao: suspend () -> Unit): ResultadoCanal? = try {
    acao()
    null
  } catch (e: CancellationException) {
    throw e
  } catch (e: FalhaCanal) {
    e.resultado
  } catch (e: ConfigRecusadaException) {
    ResultadoCanal.Falha(e.message.orEmpty())
  } catch (e: EstadoRecusadoException) {
    ResultadoCanal.Falha(e.message.orEmpty())
  } catch (e: CifraRecusadaException) {
    ResultadoCanal.Falha(e.message.orEmpty())
  } catch (e: Exception) {
    // A mensagem original pode trazer dados do arquivo; não repassar.
    ResultadoCanal.Falha("Falha inesperada. O que havia antes foi mantido.")
  }

  private suspend fun abrirSessao(): Sessao =
    when (val token = tokenProvider.getAccessTokenSilently()) {
      is SilentTokenResult.Token -> Sessao(token.accessToken)
      is SilentTokenResult.NeedsReconnection -> throw falhaDe(DriveApiResult.Unauthorized401)
      is SilentTokenResult.Error -> throw FalhaCanal(ResultadoCanal.TentarDeNovo(token.userMessage))
    }

  /** Se o Drive responder 401, renova o token e repete; no máximo uma renovação por operação. */
  private suspend fun <T> comRenovacao(
    sessao: Sessao,
    chamada: suspend (String) -> DriveApiResult<T>,
  ): DriveApiResult<T> {
    val resposta = chamada(sessao.token)
    if (resposta !is DriveApiResult.Unauthorized401 || sessao.renovada) return resposta
    sessao.renovada = true
    tokenProvider.invalidateCachedToken()
    val novo = tokenProvider.getAccessTokenSilently()
    if (novo !is SilentTokenResult.Token) return resposta
    sessao.token = novo.accessToken
    return chamada(sessao.token)
  }

  private suspend fun <T> DriveApiResult<T>.valorOuFalha(): T =
    if (this is DriveApiResult.Success) value else throw falhaDe(this)

  private suspend fun falhaDe(resposta: DriveApiResult<*>): FalhaCanal = FalhaCanal(
    when (resposta) {
      is DriveApiResult.Unauthorized401 -> {
        prefs.setDriveReconnectRequired(true)
        ResultadoCanal.TentarDeNovo("Reconexão necessária com o Google Drive.")
      }
      is DriveApiResult.RetryableError -> ResultadoCanal.TentarDeNovo(resposta.userMessage)
      is DriveApiResult.Conflict409 ->
        ResultadoCanal.TentarDeNovo("Conflito no Drive (HTTP 409). Tente de novo.")
      is DriveApiResult.FolderMissingOrTrashed -> ResultadoCanal.Falha(resposta.userMessage)
      is DriveApiResult.PermanentError -> ResultadoCanal.Falha(resposta.userMessage)
      is DriveApiResult.Success<*> -> error("Sucesso não é falha.")
    }
  )

  private fun ResultadoCanal.mensagem(): String? = when (this) {
    ResultadoCanal.Concluido -> null
    is ResultadoCanal.TentarDeNovo -> mensagem
    is ResultadoCanal.Falha -> mensagem
  }

  private fun ResultadoCanal.comPrefixo(prefixo: String): ResultadoCanal = when (this) {
    ResultadoCanal.Concluido -> this
    is ResultadoCanal.TentarDeNovo -> copy(mensagem = "$prefixo: $mensagem")
    is ResultadoCanal.Falha -> copy(mensagem = "$prefixo: $mensagem")
  }

  private fun textoImportada(versao: Long) = "versão $versao importada"
  private fun textoIgual(versao: Long) = "versão $versao ignorada, já estava importada"
  private fun textoAntiga(versao: Long) = "versão $versao ignorada, mais antiga que a atual"

  private companion object {
    const val AGUARDANDO = "aguardando a primeira publicação"
  }
}
