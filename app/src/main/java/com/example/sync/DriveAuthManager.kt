package com.example.sync

import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import com.google.android.gms.auth.api.identity.AuthorizationRequest
import com.google.android.gms.auth.api.identity.AuthorizationResult
import com.google.android.gms.auth.api.identity.Identity
import com.google.android.gms.common.api.ApiException
import com.google.android.gms.common.api.CommonStatusCodes
import com.google.android.gms.common.api.Scope
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlin.coroutines.resume

sealed interface SilentTokenResult {
  data class Token(val accessToken: String) : SilentTokenResult
  data object NeedsReconnection : SilentTokenResult
  data class Error(val userMessage: String) : SilentTokenResult
}

sealed interface InteractiveAuthResult {
  data class Token(val accessToken: String) : InteractiveAuthResult
  data class NeedsResolution(val pendingIntent: PendingIntent) : InteractiveAuthResult
  data class Error(val userMessage: String) : InteractiveAuthResult
}

interface DriveTokenProvider {
  suspend fun getAccessTokenSilently(): SilentTokenResult
  fun invalidateCachedToken()
}

/**
 * Gerenciador de autorização OAuth via Google Identity Services AuthorizationClient.
 * Escopo exclusivo: https://www.googleapis.com/auth/drive.file.
 * Nunca persiste nem registra o access token em log.
 */
class DriveAuthManager(private val context: Context) : DriveTokenProvider {

  @Volatile
  private var cachedToken: String? = null

  private val client = Identity.getAuthorizationClient(context.applicationContext)

  private fun buildRequest(): AuthorizationRequest {
    return AuthorizationRequest.builder()
      .setRequestedScopes(listOf(Scope(DRIVE_FILE_SCOPE)))
      .build()
  }

  override fun invalidateCachedToken() {
    cachedToken = null
  }

  override suspend fun getAccessTokenSilently(): SilentTokenResult {
    cachedToken?.takeIf { it.isNotBlank() }?.let { return SilentTokenResult.Token(it) }

    return when (val result = requestAuthorization()) {
      is InteractiveAuthResult.Token -> {
        cachedToken = result.accessToken
        SilentTokenResult.Token(result.accessToken)
      }
      is InteractiveAuthResult.NeedsResolution -> SilentTokenResult.NeedsReconnection
      is InteractiveAuthResult.Error -> SilentTokenResult.Error(result.userMessage)
    }
  }

  suspend fun authorizeForUserAction(): InteractiveAuthResult {
    val result = requestAuthorization()
    if (result is InteractiveAuthResult.Token) {
      cachedToken = result.accessToken
    }
    return result
  }

  fun parseIntentResult(data: Intent?): InteractiveAuthResult {
    if (data == null) {
      return InteractiveAuthResult.Error("Autorização cancelada.")
    }
    return runCatching {
      val result: AuthorizationResult = client.getAuthorizationResultFromIntent(data)
      val token = result.accessToken
      if (!token.isNullOrBlank()) {
        cachedToken = token
        InteractiveAuthResult.Token(token)
      } else {
        InteractiveAuthResult.Error("Não foi possível obter autorização do Google Drive.")
      }
    }.getOrElse { error ->
      InteractiveAuthResult.Error(describeAuthError("Falha ao concluir a autorização do Google Drive", error))
    }
  }

  private suspend fun requestAuthorization(): InteractiveAuthResult =
    suspendCancellableCoroutine { continuation ->
      runCatching {
        client.authorize(buildRequest())
          .addOnSuccessListener { authResult ->
            if (!continuation.isActive) return@addOnSuccessListener
            if (authResult.hasResolution()) {
              val pendingIntent = authResult.pendingIntent
              if (pendingIntent != null) {
                continuation.resume(InteractiveAuthResult.NeedsResolution(pendingIntent))
              } else {
                continuation.resume(
                  InteractiveAuthResult.Error("Autorização requer interação, mas não pôde ser aberta.")
                )
              }
            } else {
              val token = authResult.accessToken
              if (!token.isNullOrBlank()) {
                continuation.resume(InteractiveAuthResult.Token(token))
              } else {
                continuation.resume(
                  InteractiveAuthResult.Error("O Google não retornou permissão de acesso ao Drive.")
                )
              }
            }
          }
          .addOnFailureListener { error ->
            if (!continuation.isActive) return@addOnFailureListener
            continuation.resume(
              InteractiveAuthResult.Error(describeAuthError("Não foi possível autorizar o Google Drive", error))
            )
          }
      }.onFailure { error ->
        if (continuation.isActive) {
          continuation.resume(
            InteractiveAuthResult.Error(describeAuthError("Serviço de autorização do Google indisponível neste aparelho", error))
          )
        }
      }
    }

  /**
   * Monta mensagem diagnóstica sem vazar token: expõe statusCode da ApiException
   * (ex.: 10 = DEVELOPER_ERROR, cliente OAuth/SHA-1 não configurado) e a
   * mensagem da exceção, para a tela de ajustes mostrar o erro real.
   */
  private fun describeAuthError(prefix: String, error: Throwable): String {
    val detail = when (error) {
      is ApiException -> {
        val name = CommonStatusCodes.getStatusCodeString(error.statusCode)
        val hint = when (error.statusCode) {
          CommonStatusCodes.DEVELOPER_ERROR ->
            " Cliente OAuth Android ausente ou SHA-1/applicationId divergente no Google Cloud."
          CommonStatusCodes.CANCELED -> " Autorização cancelada pelo usuário."
          CommonStatusCodes.NETWORK_ERROR -> " Sem rede ou Google Play Services indisponível."
          else -> ""
        }
        "código ${error.statusCode} ($name).$hint"
      }
      else -> error.message?.takeIf { it.isNotBlank() } ?: error.javaClass.simpleName
    }
    return "$prefix: $detail"
  }

  companion object {
    const val DRIVE_FILE_SCOPE = "https://www.googleapis.com/auth/drive.file"
  }
}
