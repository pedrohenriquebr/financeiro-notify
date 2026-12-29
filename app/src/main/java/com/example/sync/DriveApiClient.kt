package com.example.sync

import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlinx.serialization.Serializable
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.buildJsonArray
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import kotlinx.serialization.json.put
import okhttp3.HttpUrl.Companion.toHttpUrl
import okhttp3.MediaType
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.MultipartBody
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody
import java.io.IOException
import java.nio.charset.StandardCharsets
import java.util.concurrent.TimeUnit

data class DriveFolderInfo(
  val id: String,
  val name: String,
)

sealed interface DriveApiResult<out T> {
  data class Success<T>(val value: T) : DriveApiResult<T>
  data object Conflict409 : DriveApiResult<Nothing>
  data object Unauthorized401 : DriveApiResult<Nothing>
  data class RetryableError(val userMessage: String) : DriveApiResult<Nothing>
  data class FolderMissingOrTrashed(val userMessage: String) : DriveApiResult<Nothing>
  data class PermanentError(val userMessage: String) : DriveApiResult<Nothing>
}

@Serializable
private data class DriveErrorEnvelope(
  val error: DriveErrorBody? = null,
)

@Serializable
private data class DriveErrorBody(
  val code: Int? = null,
  val errors: List<DriveErrorReason> = emptyList(),
)

@Serializable
private data class DriveErrorReason(
  val reason: String? = null,
)

/**
 * Cliente REST da API Google Drive v3 usando exclusivamente OkHttp.
 * Nunca registra tokens, títulos, textos ou corpos HTTP em log.
 */
class DriveApiClient(
  private val baseUrl: String = DEFAULT_BASE_URL,
  private val httpClient: OkHttpClient = defaultOkHttpClient(),
) {

  private val json = Json { ignoreUnknownKeys = true }
  private val jsonMediaType = "application/json; charset=UTF-8".toMediaType()
  private val relatedMediaType = "multipart/related".toMediaType()

  suspend fun findAppFolder(accessToken: String): DriveApiResult<DriveFolderInfo?> =
    withContext(Dispatchers.IO) {
      val query = "mimeType = '$FOLDER_MIME_TYPE' and trashed = false and appProperties has { key='$APP_PROPERTY_KEY' and value='$APP_PROPERTY_VALUE' }"
      val url = "$baseUrl/drive/v3/files".toHttpUrl().newBuilder()
        .addQueryParameter("q", query)
        .addQueryParameter("spaces", "drive")
        .addQueryParameter("fields", "files(id,name,trashed)")
        .addQueryParameter("pageSize", "10")
        .build()

      val request = Request.Builder()
        .url(url)
        .header("Authorization", "Bearer $accessToken")
        .get()
        .build()

      execute(request) { body ->
        val obj = json.parseToJsonElement(body).jsonObject
        val files = obj["files"]?.jsonArray ?: JsonArray(emptyList())
        val first = files.firstOrNull()?.jsonObject ?: return@execute null
        val id = first["id"]?.jsonPrimitive?.contentOrNull ?: return@execute null
        val name = first["name"]?.jsonPrimitive?.contentOrNull ?: DEFAULT_FOLDER_NAME
        DriveFolderInfo(id = id, name = name)
      }
    }

  suspend fun createAppFolder(
    accessToken: String,
    folderName: String = DEFAULT_FOLDER_NAME,
  ): DriveApiResult<DriveFolderInfo> = withContext(Dispatchers.IO) {
    val url = "$baseUrl/drive/v3/files".toHttpUrl().newBuilder()
      .addQueryParameter("fields", "id,name")
      .build()

    val metadata = buildJsonObject {
      put("name", folderName)
      put("mimeType", FOLDER_MIME_TYPE)
      put(
        "appProperties",
        buildJsonObject {
          put(APP_PROPERTY_KEY, APP_PROPERTY_VALUE)
        },
      )
    }

    val request = Request.Builder()
      .url(url)
      .header("Authorization", "Bearer $accessToken")
      .post(json.encodeToString(metadata).toRequestBody(jsonMediaType))
      .build()

    execute(request) { body ->
      val obj = json.parseToJsonElement(body).jsonObject
      val id = obj["id"]?.jsonPrimitive?.contentOrNull
        ?: throw IllegalStateException("Resposta do Drive sem id da pasta.")
      val name = obj["name"]?.jsonPrimitive?.contentOrNull ?: folderName
      DriveFolderInfo(id = id, name = name)
    }
  }

  suspend fun verifyFolderAccessible(
    accessToken: String,
    folderId: String,
  ): DriveApiResult<DriveFolderInfo> = withContext(Dispatchers.IO) {
    val url = "$baseUrl/drive/v3/files/$folderId".toHttpUrl().newBuilder()
      .addQueryParameter("fields", "id,name,trashed,mimeType")
      .build()

    val request = Request.Builder()
      .url(url)
      .header("Authorization", "Bearer $accessToken")
      .get()
      .build()

    execute(request, isFolderEndpoint = true) { body ->
      val obj = json.parseToJsonElement(body).jsonObject
      val trashed = obj["trashed"]?.jsonPrimitive?.contentOrNull?.toBooleanStrictOrNull() ?: false
      if (trashed) {
        throw FolderTrashedException()
      }
      val id = obj["id"]?.jsonPrimitive?.contentOrNull ?: folderId
      val name = obj["name"]?.jsonPrimitive?.contentOrNull ?: DEFAULT_FOLDER_NAME
      DriveFolderInfo(id = id, name = name)
    }
  }

  suspend fun generateFileId(accessToken: String): DriveApiResult<String> =
    withContext(Dispatchers.IO) {
      val url = "$baseUrl/drive/v3/files/generateIds".toHttpUrl().newBuilder()
        .addQueryParameter("count", "1")
        .addQueryParameter("space", "drive")
        .build()

      val request = Request.Builder()
        .url(url)
        .header("Authorization", "Bearer $accessToken")
        .get()
        .build()

      execute(request) { body ->
        val obj = json.parseToJsonElement(body).jsonObject
        val ids = obj["ids"]?.jsonArray
          ?: throw IllegalStateException("Resposta de generateIds sem lista de ids.")
        ids.firstOrNull()?.jsonPrimitive?.contentOrNull
          ?: throw IllegalStateException("Resposta de generateIds vazia.")
      }
    }

  suspend fun uploadBatchMultipart(
    accessToken: String,
    fileId: String,
    folderId: String,
    fileName: String,
    jsonPayloadUtf8: String,
  ): DriveApiResult<String> = uploadMultipart(
    accessToken = accessToken,
    folderId = folderId,
    fileName = fileName,
    // UTF-8 sem BOM garantido por StandardCharsets.UTF_8.
    content = jsonPayloadUtf8.toByteArray(StandardCharsets.UTF_8),
    mimeType = "application/json",
    contentType = jsonMediaType,
    fileId = fileId,
  )

  /** Troca o conteúdo de um arquivo que o app já criou; o ID não muda. */
  suspend fun updateJsonContent(
    accessToken: String,
    fileId: String,
    jsonPayloadUtf8: String,
  ): DriveApiResult<Unit> = withContext(Dispatchers.IO) {
    val url = "$baseUrl/upload/drive/v3/files".toHttpUrl().newBuilder()
      .addPathSegment(fileId)
      .addQueryParameter("uploadType", "media")
      .addQueryParameter("fields", "id")
      .build()

    val request = Request.Builder()
      .url(url)
      .header("Authorization", "Bearer $accessToken")
      .patch(jsonPayloadUtf8.toByteArray(StandardCharsets.UTF_8).toRequestBody(jsonMediaType))
      .build()

    execute(request) { }
  }

  /**
   * Envia os bytes como estão. Com [fileId] reservado antes, repetir o envio dá 409 em vez de
   * criar um segundo arquivo.
   */
  suspend fun uploadMultipart(
    accessToken: String,
    folderId: String,
    fileName: String,
    content: ByteArray,
    mimeType: String,
    appProperties: Map<String, String> = emptyMap(),
    fileId: String? = null,
    contentType: MediaType = mimeType.toMediaType(),
  ): DriveApiResult<String> = withContext(Dispatchers.IO) {
    val url = "$baseUrl/upload/drive/v3/files".toHttpUrl().newBuilder()
      .addQueryParameter("uploadType", "multipart")
      .addQueryParameter("fields", "id,name")
      .build()

    val metadata = buildJsonObject {
      if (fileId != null) put("id", fileId)
      put("name", fileName)
      put("mimeType", mimeType)
      put(
        "parents",
        buildJsonArray {
          add(kotlinx.serialization.json.JsonPrimitive(folderId))
        },
      )
      if (appProperties.isNotEmpty()) {
        put(
          "appProperties",
          buildJsonObject { appProperties.forEach { (chave, valor) -> put(chave, valor) } },
        )
      }
    }

    val multipartBody = MultipartBody.Builder()
      .setType(relatedMediaType)
      .addPart(
        json.encodeToString(metadata).toRequestBody(jsonMediaType)
      )
      .addPart(
        content.toRequestBody(contentType)
      )
      .build()

    val request = Request.Builder()
      .url(url)
      .header("Authorization", "Bearer $accessToken")
      .post(multipartBody)
      .build()

    execute(request, isFolderEndpoint = false) { body ->
      val obj: JsonObject = json.parseToJsonElement(body).jsonObject
      obj["id"]?.jsonPrimitive?.contentOrNull ?: fileId
        ?: throw IllegalStateException("Resposta do Drive sem id do arquivo.")
    }
  }

  /** IDs dos arquivos da pasta, fora da lixeira, com todas estas appProperties. */
  suspend fun findFilesByAppProperties(
    accessToken: String,
    folderId: String,
    appProperties: Map<String, String>,
  ): DriveApiResult<List<String>> = withContext(Dispatchers.IO) {
    val filtros = appProperties.entries.joinToString("") { (chave, valor) ->
      " and appProperties has { key='${escaparTextoDaBusca(chave)}' and " +
        "value='${escaparTextoDaBusca(valor)}' }"
    }
    val query = "'${escaparTextoDaBusca(folderId)}' in parents and trashed = false$filtros"
    val url = "$baseUrl/drive/v3/files".toHttpUrl().newBuilder()
      .addQueryParameter("q", query)
      .addQueryParameter("spaces", "drive")
      .addQueryParameter("fields", "files(id)")
      .addQueryParameter("pageSize", "10")
      .build()

    val request = Request.Builder()
      .url(url)
      .header("Authorization", "Bearer $accessToken")
      .get()
      .build()

    execute(request) { body ->
      val files = json.parseToJsonElement(body).jsonObject["files"]?.jsonArray
        ?: throw IllegalStateException("Resposta do Drive sem lista de arquivos.")
      files.mapNotNull { it.jsonObject["id"]?.jsonPrimitive?.contentOrNull }
    }
  }

  suspend fun fileExists(
    accessToken: String,
    fileId: String,
  ): DriveApiResult<Boolean> = withContext(Dispatchers.IO) {
    val url = "$baseUrl/drive/v3/files/$fileId".toHttpUrl().newBuilder()
      .addQueryParameter("fields", "id,trashed")
      .build()

    val request = Request.Builder()
      .url(url)
      .header("Authorization", "Bearer $accessToken")
      .get()
      .build()

    try {
      httpClient.newCall(request).execute().use { response ->
        val code = response.code
        val body = response.body?.string().orEmpty()
        when {
          response.isSuccessful -> {
            val obj = runCatching { json.parseToJsonElement(body).jsonObject }.getOrNull()
            val trashed = obj?.get("trashed")?.jsonPrimitive?.contentOrNull?.toBooleanStrictOrNull() ?: false
            DriveApiResult.Success(!trashed)
          }
          code == 404 -> DriveApiResult.Success(false)
          code == 401 -> DriveApiResult.Unauthorized401
          else -> classifyHttpFailure(code = code, errorBody = body, isFolderEndpoint = false)
        }
      }
    } catch (_: IOException) {
      DriveApiResult.RetryableError("Falha de rede ao verificar arquivo no Google Drive.")
    }
  }

  /**
   * IDs dos arquivos com exatamente este nome na pasta, do mais antigo ao mais novo, sem os da
   * lixeira. Com drive.file, só aparecem os criados pelo próprio app.
   */
  suspend fun findFilesByName(
    accessToken: String,
    folderId: String,
    fileName: String,
  ): DriveApiResult<List<String>> = withContext(Dispatchers.IO) {
    val query = "'${escaparTextoDaBusca(folderId)}' in parents and " +
      "name = '${escaparTextoDaBusca(fileName)}' and trashed = false"
    val url = "$baseUrl/drive/v3/files".toHttpUrl().newBuilder()
      .addQueryParameter("q", query)
      .addQueryParameter("spaces", "drive")
      .addQueryParameter("orderBy", "createdTime")
      .addQueryParameter("fields", "files(id,name)")
      .addQueryParameter("pageSize", "10")
      .build()

    val request = Request.Builder()
      .url(url)
      .header("Authorization", "Bearer $accessToken")
      .get()
      .build()

    execute(request) { body ->
      // Sem a lista, não dá para afirmar que o arquivo não existe: quem chama criaria outro.
      val files = json.parseToJsonElement(body).jsonObject["files"]?.jsonArray
        ?: throw IllegalStateException("Resposta do Drive sem lista de arquivos.")
      files.map { it.jsonObject }
        // O Drive compara nomes sem diferenciar maiúsculas; aqui o nome precisa ser idêntico.
        .filter { it["name"]?.jsonPrimitive?.contentOrNull == fileName }
        .mapNotNull { it["id"]?.jsonPrimitive?.contentOrNull }
    }
  }

  /**
   * Baixa um arquivo de texto UTF-8. Acima de [maxBytes], para de ler e devolve erro permanente;
   * o tamanho informado pelo servidor não é suficiente, porque pode faltar.
   */
  suspend fun downloadText(
    accessToken: String,
    fileId: String,
    maxBytes: Int = MAX_DOWNLOAD_BYTES,
  ): DriveApiResult<String> = withContext(Dispatchers.IO) {
    val url = "$baseUrl/drive/v3/files".toHttpUrl().newBuilder()
      .addPathSegment(fileId)
      .addQueryParameter("alt", "media")
      .build()

    val request = Request.Builder()
      .url(url)
      .header("Authorization", "Bearer $accessToken")
      .get()
      .build()

    try {
      httpClient.newCall(request).execute().use { response ->
        val body = response.body
        when {
          response.code == 404 -> DriveApiResult.PermanentError(
            "Arquivo não encontrado no Google Drive (HTTP 404)."
          )
          !response.isSuccessful -> classifyHttpFailure(
            code = response.code,
            errorBody = body?.string().orEmpty(),
            isFolderEndpoint = false,
          )
          body == null -> DriveApiResult.RetryableError("Resposta inesperada do Google Drive.")
          else -> {
            val source = body.source()
            // request() devolve true se houver ao menos um byte além do limite.
            if (body.contentLength() > maxBytes || source.request(maxBytes + 1L)) {
              DriveApiResult.PermanentError("O arquivo no Google Drive é grande demais.")
            } else {
              decodificarUtf8(source.readByteArray())
            }
          }
        }
      }
    } catch (_: IOException) {
      DriveApiResult.RetryableError("Sem conexão ou falha de rede ao falar com o Google Drive.")
    }
  }

  private fun decodificarUtf8(bytes: ByteArray): DriveApiResult<String> = try {
    DriveApiResult.Success(bytes.decodeToString(throwOnInvalidSequence = true))
  } catch (_: CharacterCodingException) {
    // É uma IOException: sem este catch, conteúdo inválido pareceria falha de rede.
    DriveApiResult.PermanentError("O arquivo no Google Drive não é um texto válido.")
  }

  private fun escaparTextoDaBusca(texto: String): String =
    texto.replace("\\", "\\\\").replace("'", "\\'")

  private class FolderTrashedException : Exception()

  private fun <T> execute(
    request: Request,
    isFolderEndpoint: Boolean = false,
    parser: (String) -> T,
  ): DriveApiResult<T> {
    return try {
      httpClient.newCall(request).execute().use { response ->
        val code = response.code
        val body = response.body?.string().orEmpty()
        if (response.isSuccessful) {
          return try {
            DriveApiResult.Success(parser(body))
          } catch (_: FolderTrashedException) {
            DriveApiResult.FolderMissingOrTrashed(
              "A pasta do Google Drive está na lixeira. Crie uma nova pasta em Ajustes."
            )
          } catch (_: Exception) {
            DriveApiResult.RetryableError("Resposta inesperada do Google Drive.")
          }
        }
        classifyHttpFailure(code = code, errorBody = body, isFolderEndpoint = isFolderEndpoint)
      }
    } catch (_: IOException) {
      DriveApiResult.RetryableError("Sem conexão ou falha de rede ao falar com o Google Drive.")
    }
  }

  private fun classifyHttpFailure(
    code: Int,
    errorBody: String,
    isFolderEndpoint: Boolean,
  ): DriveApiResult<Nothing> {
    if (code == 401) return DriveApiResult.Unauthorized401
    if (code == 409) return DriveApiResult.Conflict409
    if (code == 429 || code in 500..599) {
      return DriveApiResult.RetryableError(
        "Google Drive temporariamente indisponível (HTTP $code). Nova tentativa agendada."
      )
    }

    val reasons = extractErrorReasons(errorBody)

    if (code == 403) {
      val isRateLimit = reasons.any {
        it.equals("rateLimitExceeded", ignoreCase = true) ||
          it.equals("userRateLimitExceeded", ignoreCase = true)
      }
      return if (isRateLimit) {
        DriveApiResult.RetryableError("Limite temporário de requisições do Drive (HTTP 403). Tentaremos novamente.")
      } else {
        val isQuota = reasons.any { it.equals("storageQuotaExceeded", ignoreCase = true) }
        val msg = if (isQuota) {
          "Espaço insuficiente no Google Drive (HTTP 403)."
        } else {
          "Sem permissão no Google Drive (HTTP 403). Reconecte a conta em Ajustes."
        }
        DriveApiResult.PermanentError(msg)
      }
    }

    if (code == 404) {
      val msg = if (isFolderEndpoint) {
        "Pasta do Google Drive não encontrada ou excluída. Crie outra em Ajustes."
      } else {
        "Pasta de destino não encontrada no Google Drive (HTTP 404)."
      }
      return DriveApiResult.FolderMissingOrTrashed(msg)
    }

    return DriveApiResult.PermanentError("Falha ao enviar para o Google Drive (HTTP $code).")
  }

  private fun extractErrorReasons(errorBody: String): List<String> {
    if (errorBody.isBlank()) return emptyList()
    return runCatching {
      json.decodeFromString<DriveErrorEnvelope>(errorBody)
        .error?.errors?.mapNotNull { it.reason }.orEmpty()
    }.getOrDefault(emptyList())
  }

  companion object {
    const val DEFAULT_BASE_URL = "https://www.googleapis.com"
    const val DEFAULT_FOLDER_NAME = "Financeiro Notificações"
    const val FOLDER_MIME_TYPE = "application/vnd.google-apps.folder"
    const val APP_PROPERTY_KEY = "financeiroNotificacoesFolder"
    const val APP_PROPERTY_VALUE = "v1"
    const val MAX_DOWNLOAD_BYTES = 10 * 1024 * 1024

    fun defaultOkHttpClient(): OkHttpClient {
      return OkHttpClient.Builder()
        .connectTimeout(20, TimeUnit.SECONDS)
        .readTimeout(45, TimeUnit.SECONDS)
        .writeTimeout(45, TimeUnit.SECONDS)
        .build()
    }
  }
}
