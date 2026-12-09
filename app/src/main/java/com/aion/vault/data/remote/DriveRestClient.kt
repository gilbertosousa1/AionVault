package com.aion.vault.data.remote

import com.aion.vault.core.error.VaultError
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json
import okhttp3.HttpUrl.Companion.toHttpUrl
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.MultipartBody
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody

/** Metadados mínimos de um arquivo/pasta no Drive. */
data class DriveFileMeta(
    /** Id do arquivo. */
    val id: String,
    /** Nome do arquivo. */
    val name: String?,
    /** ETag devolvido pelo Drive; usado como condição otimista de atualização. */
    val etag: String?,
    /** Horário de modificação informado pelo Drive. */
    val modifiedTime: String?,
    /** Tamanho em bytes, quando informado. */
    val size: Long?
)

/** DTO interno da resposta de listagem do Drive. */
@Serializable
private data class DriveFileList(
    val files: List<DriveFileDto> = emptyList()
)

/** DTO interno de um item do Drive. */
@Serializable
private data class DriveFileDto(
    val id: String? = null,
    val name: String? = null,
    val mimeType: String? = null,
    val modifiedTime: String? = null,
    val size: String? = null
)

/**
 * Cliente REST da API v3 do Google Drive.
 *
 * Usa OkHttp diretamente em vez do cliente gerado pelo Google para manter poucas
 * dependências e controle total sobre `Authorization`, `If-Match` e upload multipart.
 * Todo conteúdo enviado já chega cifrado; este cliente nunca vê senha.
 */
class DriveRestClient(
    private val tokenProvider: DriveTokenProvider,
    private val client: OkHttpClient = OkHttpClient()
) {

    companion object {
        /** URL base de metadados. */
        private const val FILES_URL = "https://www.googleapis.com/drive/v3/files"

        /** URL base de upload. */
        private const val UPLOAD_URL = "https://www.googleapis.com/upload/drive/v3/files"

        /** MIME type de uma pasta do Drive. */
        private const val FOLDER_MIME = "application/vnd.google-apps.folder"

        /** Campos devolvidos nas consultas. */
        private const val FIELDS = "id,name,mimeType,modifiedTime,size"
    }

    /** JSON compartilhado para parse das respostas. */
    private val json = Json { ignoreUnknownKeys = true }

    /** Localiza uma pasta pelo nome exato, sem depender de ids gravados localmente. */
    suspend fun findFolder(name: String): Result<String?> = withContext(Dispatchers.IO) {
        runCatching {
            val query = "name = '$name' and mimeType = '$FOLDER_MIME' and trashed = false"
            val url = FILES_URL.toHttpUrl().newBuilder()
                .addQueryParameter("q", query)
                .addQueryParameter("fields", "files(id,name)")
                .addQueryParameter("pageSize", "10")
                .build()
            val request = authorizedBuilder(url).get().build()
            val body = execute(request)
            json.decodeFromString<DriveFileList>(body).files.firstOrNull()?.id
        }
    }

    /** Cria a pasta do cofre e devolve o id. */
    suspend fun createFolder(name: String): Result<String> = withContext(Dispatchers.IO) {
        runCatching {
            val metadata = """{"name":"$name","mimeType":"$FOLDER_MIME"}"""
                .toRequestBody("application/json; charset=UTF-8".toMediaType())
            val url = FILES_URL.toHttpUrl().newBuilder()
                .addQueryParameter("fields", "id")
                .build()
            val request = authorizedBuilder(url)
                .post(metadata)
                .build()
            val created = json.decodeFromString<DriveFileDto>(execute(request))
            created.id ?: throw VaultError.RemoteFailure(200)
        }
    }

    /** Localiza `vault.aion` dentro de uma pasta. */
    suspend fun findFile(folderId: String, name: String): Result<String?> = withContext(Dispatchers.IO) {
        runCatching {
            val query = "name = '$name' and '$folderId' in parents and trashed = false"
            val url = FILES_URL.toHttpUrl().newBuilder()
                .addQueryParameter("q", query)
                .addQueryParameter("fields", "files(id,name)")
                .addQueryParameter("pageSize", "10")
                .build()
            val body = execute(authorizedBuilder(url).get().build())
            json.decodeFromString<DriveFileList>(body).files.firstOrNull()?.id
        }
    }

    /** Baixa o conteúdo bruto (já criptografado) do arquivo. */
    suspend fun download(fileId: String): Result<String> = withContext(Dispatchers.IO) {
        runCatching {
            val url = "$FILES_URL/$fileId".toHttpUrl().newBuilder()
                .addQueryParameter("alt", "media")
                .build()
            execute(authorizedBuilder(url).get().build())
        }
    }

    /** Lê metadados do arquivo, inclusive ETag, para checagem de conflito. */
    suspend fun metadata(fileId: String): Result<DriveFileMeta> = withContext(Dispatchers.IO) {
        runCatching {
            val url = "$FILES_URL/$fileId".toHttpUrl().newBuilder()
                .addQueryParameter("fields", FIELDS)
                .build()
            val request = authorizedBuilder(url).get().build()
            val response = client.newCall(request).execute()
            response.use {
                if (!it.isSuccessful) throw VaultError.RemoteFailure(it.code)
                val dto = json.decodeFromString<DriveFileDto>(it.body?.string().orEmpty())
                DriveFileMeta(
                    id = dto.id ?: fileId,
                    name = dto.name,
                    etag = it.header("ETag")?.trim('"'),
                    modifiedTime = dto.modifiedTime,
                    size = dto.size?.toLongOrNull()
                )
            }
        }
    }

    /** Cria um arquivo novo dentro da pasta do cofre. */
    suspend fun createFile(folderId: String, name: String, content: String): Result<DriveFileMeta> =
        withContext(Dispatchers.IO) {
            runCatching {
                val body = multipart(name, content, parentId = folderId)
                val url = UPLOAD_URL.toHttpUrl().newBuilder()
                    .addQueryParameter("uploadType", "multipart")
                    .addQueryParameter("fields", FIELDS)
                    .build()
                val response = client.newCall(authorizedBuilder(url).post(body).build()).execute()
                parseUpload(response)
            }
        }

    /**
     * Atualiza um arquivo existente.
     *
     * @param expectedEtag ETag lido antes da edição. Quando presente, é enviado em `If-Match`
     * para que o Drive rejeite a escrita se outra versão tiver sido gravada nesse meio tempo.
     */
    suspend fun updateFile(
        fileId: String,
        name: String,
        content: String,
        expectedEtag: String?
    ): Result<DriveFileMeta> = withContext(Dispatchers.IO) {
        runCatching {
            val body = multipart(name, content, parentId = null)
            val builder = authorizedBuilder(
                "$UPLOAD_URL/$fileId".toHttpUrl().newBuilder()
                    .addQueryParameter("uploadType", "multipart")
                    .addQueryParameter("fields", FIELDS)
                    .build()
            )
            if (!expectedEtag.isNullOrBlank()) builder.header("If-Match", expectedEtag)
            val response = client.newCall(builder.patch(body).build()).execute()
            parseUpload(response)
        }
    }

    /** Monta o corpo multipart com metadados e mídia. */
    private fun multipart(name: String, content: String, parentId: String?): MultipartBody {
        val parents = if (parentId == null) "" else ",\"parents\":[\"$parentId\"]"
        val metadata = """{"name":"$name"$parents}"""
        return MultipartBody.Builder()
            .setType(MultipartBody.FORM)
            .addFormDataPart(
                "metadata", "metadata",
                metadata.toRequestBody("application/json; charset=UTF-8".toMediaType())
            )
            .addFormDataPart(
                "media", name,
                content.toByteArray(Charsets.UTF_8).toRequestBody("application/octet-stream".toMediaType())
            )
            .build()
    }

    /** Constrói uma requisição com o bearer token vigente. */
    private suspend fun authorizedBuilder(url: okhttp3.HttpUrl): Request.Builder {
        val token = tokenProvider.accessToken().getOrNull()
            ?: throw VaultError.DriveAuthorizationFailure()
        return Request.Builder().url(url).header("Authorization", "Bearer $token")
    }

    /** Executa uma requisição e devolve o corpo como String. */
    private fun execute(request: Request): String {
        client.newCall(request).execute().use { response ->
            if (!response.isSuccessful) throw VaultError.RemoteFailure(response.code)
            return response.body?.string().orEmpty()
        }
    }

    /** Interpreta a resposta de upload. */
    private fun parseUpload(response: okhttp3.Response): DriveFileMeta = response.use {
        if (!it.isSuccessful) throw VaultError.RemoteFailure(it.code)
        val dto = json.decodeFromString<DriveFileDto>(it.body?.string().orEmpty())
        DriveFileMeta(
            id = dto.id ?: throw VaultError.RemoteFailure(200),
            name = dto.name,
            etag = it.header("ETag")?.trim('"'),
            modifiedTime = dto.modifiedTime,
            size = dto.size?.toLongOrNull()
        )
    }
}
