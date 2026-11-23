package com.example.data.cloud

import okhttp3.MediaType.Companion.toMediaType
import okhttp3.MultipartBody
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody
import org.json.JSONArray
import org.json.JSONObject
import java.io.InputStream
import java.io.OutputStream
import java.net.URLEncoder

/**
 * Real Google Drive REST API v3 client supporting both native Google Play Services
 * Gmail authorization tokens and OAuth 2.0 Authorization Code + PKCE tokens.
 */
class GoogleDriveCloudClient(
    private val httpClient: OkHttpClient = CloudHttpHelper.defaultClient
) : CloudProviderClient {

    override val provider: CloudProvider = CloudProvider.GOOGLE_DRIVE

    override suspend fun exchangeAuthorizationCode(
        code: String,
        pendingSession: CloudOAuthPendingSession
    ): CloudOperationResult<CloudTokenBundle> =
        CloudHttpHelper.performPkceCodeExchange(httpClient, provider, code, pendingSession)

    override suspend fun refreshToken(tokens: CloudTokenBundle): CloudOperationResult<CloudTokenBundle> =
        CloudHttpHelper.performTokenRefresh(httpClient, provider, tokens)

    override suspend fun revokeToken(tokens: CloudTokenBundle): Boolean {
        val target = tokens.refreshToken.ifBlank { tokens.accessToken }
        return CloudHttpHelper.performRevokePost(httpClient, provider.revokeEndpoint, target)
    }

    override suspend fun fetchAccountProfile(
        account: CloudAccount,
        tokens: CloudTokenBundle
    ): CloudOperationResult<CloudAccountProfile> {
        val req = Request.Builder()
            .url("https://www.googleapis.com/drive/v3/about?fields=user(displayName,emailAddress),storageQuota(limit,usage)")
            .get()
            .header("Authorization", "Bearer ${tokens.accessToken}")
            .build()

        return try {
            httpClient.newCall(req).execute().use { resp ->
                val raw = resp.body?.string().orEmpty()
                if (!resp.isSuccessful) return CloudHttpHelper.mapHttpError(resp.code, raw)
                val obj = JSONObject(raw)
                val user = obj.optJSONObject("user")
                val quota = obj.optJSONObject("storageQuota")
                val displayName = user?.optString("displayName").orEmpty().ifBlank { "Google Drive" }
                val email = user?.optString("emailAddress").orEmpty().ifBlank { tokens.loginUser }
                val limit = quota?.optString("limit")?.toLongOrNull() ?: 0L
                val usage = quota?.optString("usage")?.toLongOrNull() ?: 0L
                CloudOperationResult.Success(
                    CloudAccountProfile(
                        displayName = displayName,
                        emailOrUsername = email,
                        storageName = "My Drive",
                        quotaTotalBytes = limit,
                        quotaUsedBytes = usage
                    )
                )
            }
        } catch (e: Exception) {
            CloudHttpHelper.mapNetworkException(e)
        }
    }

    override suspend fun listFolder(
        account: CloudAccount,
        tokens: CloudTokenBundle,
        folderIdOrPath: String
    ): CloudOperationResult<List<CloudFileItem>> {
        val targetId = folderIdOrPath.ifBlank { "root" }
        val escapedParent = targetId.replace("'", "\\'")
        val query = "'$escapedParent' in parents and trashed = false"
        val encodedQ = URLEncoder.encode(query, "UTF-8")
        val url = "https://www.googleapis.com/drive/v3/files?q=$encodedQ&fields=files(id,name,mimeType,size,modifiedTime,webViewLink)&orderBy=folder,name&pageSize=100"
        val req = Request.Builder()
            .url(url)
            .get()
            .header("Authorization", "Bearer ${tokens.accessToken}")
            .build()

        return try {
            httpClient.newCall(req).execute().use { resp ->
                val raw = resp.body?.string().orEmpty()
                if (!resp.isSuccessful) return CloudHttpHelper.mapHttpError(resp.code, raw)
                val arr = JSONObject(raw).optJSONArray("files") ?: JSONArray()
                val items = buildList {
                    for (i in 0 until arr.length()) {
                        val f = arr.optJSONObject(i) ?: continue
                        val mime = f.optString("mimeType", "application/octet-stream")
                        val isDir = mime == FOLDER_MIME
                        val id = f.optString("id")
                        val name = f.optString("name")
                        add(
                            CloudFileItem(
                                id = id,
                                accountId = account.id,
                                provider = CloudProvider.GOOGLE_DRIVE,
                                name = name,
                                remotePath = id,
                                parentId = targetId,
                                isDirectory = isDir,
                                sizeBytes = if (isDir) 0L else f.optString("size", "0").toLongOrNull() ?: 0L,
                                modifiedTimeMs = CloudHttpHelper.parseIsoOrHttpDate(f.optString("modifiedTime")),
                                mimeType = mime,
                                webUrl = f.optString("webViewLink").ifBlank { null }
                            )
                        )
                    }
                }.sortedWith(compareBy<CloudFileItem> { !it.isDirectory }.thenBy { it.name.lowercase() })
                CloudOperationResult.Success(items)
            }
        } catch (e: Exception) {
            CloudHttpHelper.mapNetworkException(e)
        }
    }

    override suspend fun createFolder(
        account: CloudAccount,
        tokens: CloudTokenBundle,
        parentFolderIdOrPath: String,
        folderName: String
    ): CloudOperationResult<CloudFileItem> {
        val parent = parentFolderIdOrPath.ifBlank { "root" }
        val payload = JSONObject().apply {
            put("name", folderName)
            put("mimeType", FOLDER_MIME)
            put("parents", JSONArray(listOf(parent)))
        }.toString()
        val req = Request.Builder()
            .url("https://www.googleapis.com/drive/v3/files?fields=id,name,mimeType,modifiedTime")
            .post(payload.toRequestBody(CloudHttpHelper.JSON_MEDIA))
            .header("Authorization", "Bearer ${tokens.accessToken}")
            .build()

        return try {
            httpClient.newCall(req).execute().use { resp ->
                val raw = resp.body?.string().orEmpty()
                if (!resp.isSuccessful) return CloudHttpHelper.mapHttpError(resp.code, raw)
                val obj = JSONObject(raw)
                val id = obj.optString("id")
                CloudOperationResult.Success(
                    CloudFileItem(
                        id = id,
                        accountId = account.id,
                        provider = CloudProvider.GOOGLE_DRIVE,
                        name = obj.optString("name", folderName),
                        remotePath = id,
                        parentId = parent,
                        isDirectory = true,
                        sizeBytes = 0L,
                        modifiedTimeMs = CloudHttpHelper.parseIsoOrHttpDate(obj.optString("modifiedTime")),
                        mimeType = FOLDER_MIME
                    )
                )
            }
        } catch (e: Exception) {
            CloudHttpHelper.mapNetworkException(e)
        }
    }

    override suspend fun renameItem(
        account: CloudAccount,
        tokens: CloudTokenBundle,
        item: CloudFileItem,
        newName: String
    ): CloudOperationResult<Unit> {
        val payload = JSONObject().apply { put("name", newName) }.toString()
        val req = Request.Builder()
            .url("https://www.googleapis.com/drive/v3/files/${item.id}")
            .patch(payload.toRequestBody(CloudHttpHelper.JSON_MEDIA))
            .header("Authorization", "Bearer ${tokens.accessToken}")
            .build()

        return executeSimpleUnitCall(req)
    }

    override suspend fun moveItem(
        account: CloudAccount,
        tokens: CloudTokenBundle,
        item: CloudFileItem,
        targetFolderIdOrPath: String
    ): CloudOperationResult<Unit> {
        val target = URLEncoder.encode(targetFolderIdOrPath.ifBlank { "root" }, "UTF-8")
        val remove = URLEncoder.encode(item.parentId.ifBlank { "root" }, "UTF-8")
        val req = Request.Builder()
            .url("https://www.googleapis.com/drive/v3/files/${item.id}?addParents=$target&removeParents=$remove")
            .patch("{}".toRequestBody(CloudHttpHelper.JSON_MEDIA))
            .header("Authorization", "Bearer ${tokens.accessToken}")
            .build()
        return executeSimpleUnitCall(req)
    }

    override suspend fun copyItem(
        account: CloudAccount,
        tokens: CloudTokenBundle,
        item: CloudFileItem,
        targetFolderIdOrPath: String
    ): CloudOperationResult<Unit> {
        val target = targetFolderIdOrPath.ifBlank { "root" }
        val payload = JSONObject().apply {
            put("name", item.name)
            put("parents", JSONArray(listOf(target)))
        }.toString()
        val req = Request.Builder()
            .url("https://www.googleapis.com/drive/v3/files/${item.id}/copy")
            .post(payload.toRequestBody(CloudHttpHelper.JSON_MEDIA))
            .header("Authorization", "Bearer ${tokens.accessToken}")
            .build()
        return executeSimpleUnitCall(req)
    }

    override suspend fun deleteItem(
        account: CloudAccount,
        tokens: CloudTokenBundle,
        item: CloudFileItem
    ): CloudOperationResult<Unit> {
        val payload = JSONObject().apply { put("trashed", true) }.toString()
        val req = Request.Builder()
            .url("https://www.googleapis.com/drive/v3/files/${item.id}")
            .patch(payload.toRequestBody(CloudHttpHelper.JSON_MEDIA))
            .header("Authorization", "Bearer ${tokens.accessToken}")
            .build()
        return executeSimpleUnitCall(req)
    }

    override suspend fun downloadFile(
        account: CloudAccount,
        tokens: CloudTokenBundle,
        item: CloudFileItem,
        outputStream: OutputStream,
        isCancelled: () -> Boolean,
        onProgress: (Long, Long) -> Unit
    ): CloudOperationResult<Long> {
        val url = if (item.mimeType.startsWith("application/vnd.google-apps.")) {
            "https://www.googleapis.com/drive/v3/files/${item.id}/export?mimeType=application/pdf"
        } else {
            "https://www.googleapis.com/drive/v3/files/${item.id}?alt=media"
        }
        val req = Request.Builder()
            .url(url)
            .get()
            .header("Authorization", "Bearer ${tokens.accessToken}")
            .build()
        return CloudHttpHelper.streamDownloadResponse(
            client = httpClient,
            request = req,
            outputStream = outputStream,
            fallbackTotalBytes = item.sizeBytes,
            isCancelled = isCancelled,
            onProgress = onProgress
        )
    }

    override suspend fun uploadFile(
        account: CloudAccount,
        tokens: CloudTokenBundle,
        targetFolderIdOrPath: String,
        fileName: String,
        mimeType: String,
        contentLength: Long,
        openInputStream: () -> InputStream?,
        isCancelled: () -> Boolean,
        onProgress: (Long, Long) -> Unit
    ): CloudOperationResult<CloudFileItem> {
        val parent = targetFolderIdOrPath.ifBlank { "root" }
        val metaJson = JSONObject().apply {
            put("name", fileName)
            put("parents", JSONArray(listOf(parent)))
        }.toString()

        val multipart = MultipartBody.Builder()
            .setType("multipart/related".toMediaType())
            .addPart(metaJson.toRequestBody(CloudHttpHelper.JSON_MEDIA))
            .addPart(
                CloudHttpHelper.streamingUploadBody(
                    mimeType = mimeType,
                    contentLength = contentLength,
                    openInputStream = openInputStream,
                    isCancelled = isCancelled,
                    onProgress = onProgress
                )
            )
            .build()

        val req = Request.Builder()
            .url("https://www.googleapis.com/upload/drive/v3/files?uploadType=multipart&fields=id,name,mimeType,size,modifiedTime")
            .post(multipart)
            .header("Authorization", "Bearer ${tokens.accessToken}")
            .build()

        return try {
            httpClient.newCall(req).execute().use { resp ->
                val raw = resp.body?.string().orEmpty()
                if (!resp.isSuccessful) return CloudHttpHelper.mapHttpError(resp.code, raw)
                val obj = JSONObject(raw)
                val id = obj.optString("id")
                CloudOperationResult.Success(
                    CloudFileItem(
                        id = id,
                        accountId = account.id,
                        provider = CloudProvider.GOOGLE_DRIVE,
                        name = obj.optString("name", fileName),
                        remotePath = id,
                        parentId = parent,
                        isDirectory = false,
                        sizeBytes = obj.optString("size", contentLength.toString()).toLongOrNull() ?: contentLength,
                        modifiedTimeMs = CloudHttpHelper.parseIsoOrHttpDate(obj.optString("modifiedTime")),
                        mimeType = obj.optString("mimeType", mimeType)
                    )
                )
            }
        } catch (e: Exception) {
            CloudHttpHelper.mapNetworkException(e)
        }
    }

    private fun executeSimpleUnitCall(req: Request): CloudOperationResult<Unit> {
        return try {
            httpClient.newCall(req).execute().use { resp ->
                val raw = resp.body?.string().orEmpty()
                if (!resp.isSuccessful) CloudHttpHelper.mapHttpError(resp.code, raw)
                else CloudOperationResult.Success(Unit)
            }
        } catch (e: Exception) {
            CloudHttpHelper.mapNetworkException(e)
        }
    }

    companion object {
        private const val FOLDER_MIME = "application/vnd.google-apps.folder"
    }
}
