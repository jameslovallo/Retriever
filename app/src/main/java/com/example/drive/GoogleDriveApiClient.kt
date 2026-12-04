package com.example.drive

import android.content.Context
import android.provider.DocumentsContract
import com.example.model.RemoteFileItem
import com.example.rclone.RcloneEngine
import okhttp3.HttpUrl.Companion.toHttpUrlOrNull
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.MediaType.Companion.toMediaTypeOrNull
import okhttp3.MultipartBody
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody.Companion.asRequestBody
import okhttp3.RequestBody.Companion.toRequestBody
import okhttp3.Response
import org.json.JSONArray
import org.json.JSONObject
import java.io.File
import java.io.FileOutputStream
import java.net.URLEncoder
import java.text.SimpleDateFormat
import java.util.Locale
import java.util.TimeZone
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.TimeUnit

class GoogleDriveApiClient(
    private val context: Context,
    private val driveApiBaseUrl: String = DEFAULT_DRIVE_API_BASE,
    private val uploadApiBaseUrl: String = DEFAULT_UPLOAD_API_BASE,
    private val okHttp: OkHttpClient = defaultOkHttpClient(),
    private val tokenRefresher: (accountEmail: String?, staleToken: String?) -> String? = { email, stale ->
        GoogleDriveAuthHelper.getFreshTokenBlocking(context, email, stale)
    },
    private val onTokenUpdated: (remoteId: String, newToken: String) -> Unit = { _, _ -> }
) {
    private val tokenCache = ConcurrentHashMap<String, String>()
    private val pathToIdCache = ConcurrentHashMap<String, ConcurrentHashMap<String, String>>()
    private val shortcutOwnIdCache = ConcurrentHashMap<String, ConcurrentHashMap<String, String>>()
    private val mimeTypeCache = ConcurrentHashMap<String, ConcurrentHashMap<String, String>>()
    private val thumbnailLinkCache = ConcurrentHashMap<String, ConcurrentHashMap<String, String>>()

    fun clearCachesForRemote(remoteId: String) {
        tokenCache.remove(remoteId)
        pathToIdCache.remove(remoteId)
        shortcutOwnIdCache.remove(remoteId)
        mimeTypeCache.remove(remoteId)
        thumbnailLinkCache.remove(remoteId)
    }

    fun verifyAndAbout(
        remoteId: String,
        config: Map<String, String>
    ): Result<Pair<Long?, Long?>> {
        val url = "${driveApiBaseUrl.trimEnd('/')}/about?fields=${encode("storageQuota,user")}"
        return runCatching {
            executeAuthorized(remoteId, config) { token ->
                Request.Builder()
                    .url(url)
                    .header("Authorization", "Bearer $token")
                    .get()
                    .build()
            }?.use { resp ->
                if (!resp.isSuccessful) {
                    val err = resp.body?.string().orEmpty().take(240)
                    error("Drive API HTTP ${resp.code}: $err")
                }
                val json = JSONObject(resp.body?.string().orEmpty())
                val quota = json.optJSONObject("storageQuota")
                val used = quota?.optString("usage")?.toLongOrNull()
                    ?: quota?.optLong("usage", -1L)?.takeIf { it >= 0L }
                val total = quota?.optString("limit")?.toLongOrNull()
                    ?: quota?.optLong("limit", -1L)?.takeIf { it > 0L }
                used to total
            } ?: error("Missing Google Drive authorization token")
        }
    }

    fun listDirectorySync(
        remoteId: String,
        config: Map<String, String>,
        relativePath: String
    ): List<RemoteFileItem>? {
        val cleanRel = relativePath.trim('/')
        val parentId = resolvePathToId(remoteId, config, cleanRel) ?: return null

        val idMap = pathToIdCache.computeIfAbsent(remoteId) { ConcurrentHashMap() }
        val shortcutMap = shortcutOwnIdCache.computeIfAbsent(remoteId) { ConcurrentHashMap() }
        val mimeMap = mimeTypeCache.computeIfAbsent(remoteId) { ConcurrentHashMap() }
        val thumbMap = thumbnailLinkCache.computeIfAbsent(remoteId) { ConcurrentHashMap() }
        idMap[cleanRel] = parentId

        val allItems = mutableListOf<RemoteFileItem>()
        var pageToken: String? = null
        val query = "'$parentId' in parents and trashed = false"
        val fields = "nextPageToken,files(id,name,mimeType,size,modifiedTime,thumbnailLink,shortcutDetails(targetId,targetMimeType))"

        do {
            val baseUrl = "${driveApiBaseUrl.trimEnd('/')}/files" +
                "?q=${encode(query)}" +
                "&fields=${encode(fields)}" +
                "&pageSize=500" +
                "&orderBy=${encode("folder,name")}" +
                "&supportsAllDrives=true&includeItemsFromAllDrives=true"
            val url = if (!pageToken.isNullOrBlank()) {
                "$baseUrl&pageToken=${encode(pageToken)}"
            } else {
                baseUrl
            }

            val pageBody = executeAuthorized(remoteId, config) { token ->
                Request.Builder()
                    .url(url)
                    .header("Authorization", "Bearer $token")
                    .get()
                    .build()
            }?.use { resp ->
                if (!resp.isSuccessful) return null
                resp.body?.string().orEmpty()
            } ?: return null

            val rootObj = runCatching { JSONObject(pageBody) }.getOrNull() ?: return null
            val filesArray = rootObj.optJSONArray("files") ?: return null
            for (i in 0 until filesArray.length()) {
                val obj = filesArray.optJSONObject(i) ?: continue
                val fileId = obj.optString("id").trim()
                val name = obj.optString("name").trim()
                if (fileId.isEmpty() || name.isEmpty()) continue

                val rawMime = obj.optString("mimeType").trim()
                val shortcutObj = obj.optJSONObject("shortcutDetails")
                val isShortcut = rawMime == SHORTCUT_MIME_TYPE
                val targetId = shortcutObj?.optString("targetId")?.trim().orEmpty()
                val targetMime = shortcutObj?.optString("targetMimeType")?.trim().orEmpty()
                val effectiveId = if (isShortcut && targetId.isNotEmpty()) targetId else fileId
                val effectiveMime = if (isShortcut && targetMime.isNotEmpty()) targetMime else rawMime
                val isDir = effectiveMime == FOLDER_MIME_TYPE
                val childRel = if (cleanRel.isEmpty()) name else "$cleanRel/$name"

                idMap[childRel] = effectiveId
                if (isShortcut) {
                    shortcutMap[childRel] = fileId
                } else {
                    shortcutMap.remove(childRel)
                }
                if (effectiveMime.isNotBlank()) mimeMap[childRel] = effectiveMime
                val thumbLink = obj.optString("thumbnailLink").trim()
                if (thumbLink.isNotBlank()) thumbMap[childRel] = thumbLink

                val size = if (isDir) {
                    0L
                } else {
                    obj.optString("size").toLongOrNull() ?: obj.optLong("size", 0L).coerceAtLeast(0L)
                }
                val modMs = parseIso8601(obj.optString("modifiedTime"))
                val displayMime = if (isDir) {
                    DocumentsContract.Document.MIME_TYPE_DIR
                } else {
                    mapDisplayMime(effectiveMime, name)
                }

                allItems.add(
                    RemoteFileItem(
                        documentId = "$remoteId:$childRel",
                        remoteId = remoteId,
                        path = childRel,
                        name = name,
                        mimeType = displayMime,
                        sizeBytes = size,
                        lastModifiedMs = modMs,
                        isDirectory = isDir
                    )
                )
            }
            pageToken = rootObj.optString("nextPageToken").takeIf { it.isNotBlank() }
        } while (pageToken != null)

        return allItems
    }

    fun searchFilesSync(
        remoteId: String,
        config: Map<String, String>,
        queryText: String,
        limit: Int = 80
    ): List<RemoteFileItem> {
        val cleanQuery = queryText.trim()
        if (cleanQuery.isEmpty()) return emptyList()
        val escaped = cleanQuery.replace("\\", "\\\\").replace("'", "\\'")
        val q = "name contains '$escaped' and trashed = false"
        val fields = "files(id,name,mimeType,size,modifiedTime,thumbnailLink,parents,shortcutDetails(targetId,targetMimeType))"
        val url = "${driveApiBaseUrl.trimEnd('/')}/files" +
            "?q=${encode(q)}" +
            "&fields=${encode(fields)}" +
            "&pageSize=${limit.coerceIn(1, 100)}" +
            "&orderBy=${encode("folder,name")}" +
            "&supportsAllDrives=true&includeItemsFromAllDrives=true"

        val body = executeAuthorized(remoteId, config) { token ->
            Request.Builder()
                .url(url)
                .header("Authorization", "Bearer $token")
                .get()
                .build()
        }?.use { resp ->
            if (!resp.isSuccessful) return emptyList()
            resp.body?.string().orEmpty()
        } ?: return emptyList()

        val idMap = pathToIdCache.computeIfAbsent(remoteId) { ConcurrentHashMap() }
        val shortcutMap = shortcutOwnIdCache.computeIfAbsent(remoteId) { ConcurrentHashMap() }
        val mimeMap = mimeTypeCache.computeIfAbsent(remoteId) { ConcurrentHashMap() }
        val thumbMap = thumbnailLinkCache.computeIfAbsent(remoteId) { ConcurrentHashMap() }
        val idToPath = idMap.entries.associate { (k, v) -> v to k }

        val rootObj = runCatching { JSONObject(body) }.getOrNull() ?: return emptyList()
        val filesArray = rootObj.optJSONArray("files") ?: return emptyList()
        val results = mutableListOf<RemoteFileItem>()
        val usedPaths = HashSet<String>()
        for (i in 0 until filesArray.length()) {
            val obj = filesArray.optJSONObject(i) ?: continue
            val fileId = obj.optString("id").trim()
            val name = obj.optString("name").trim()
            if (fileId.isEmpty() || name.isEmpty()) continue
            val rawMime = obj.optString("mimeType").trim()
            val shortcutObj = obj.optJSONObject("shortcutDetails")
            val isShortcut = rawMime == SHORTCUT_MIME_TYPE
            val targetId = shortcutObj?.optString("targetId")?.trim().orEmpty()
            val targetMime = shortcutObj?.optString("targetMimeType")?.trim().orEmpty()
            val effectiveId = if (isShortcut && targetId.isNotEmpty()) targetId else fileId
            val effectiveMime = if (isShortcut && targetMime.isNotEmpty()) targetMime else rawMime
            val isDir = effectiveMime == FOLDER_MIME_TYPE

            val parentId = obj.optJSONArray("parents")?.optString(0)?.trim().orEmpty()
            val knownParentPath = idToPath[parentId]
            val candidateRelPath = when {
                !knownParentPath.isNullOrBlank() -> "$knownParentPath/$name"
                else -> idToPath[effectiveId] ?: idToPath[fileId] ?: name
            }
            val relPath = if (usedPaths.add(candidateRelPath)) {
                candidateRelPath
            } else {
                val disambiguated = "$candidateRelPath (${effectiveId.take(6)})"
                usedPaths.add(disambiguated)
                disambiguated
            }

            idMap[relPath] = effectiveId
            if (isShortcut) {
                shortcutMap[relPath] = fileId
            } else {
                shortcutMap.remove(relPath)
            }
            if (effectiveMime.isNotBlank()) mimeMap[relPath] = effectiveMime
            val thumbLink = obj.optString("thumbnailLink").trim()
            if (thumbLink.isNotBlank()) thumbMap[relPath] = thumbLink

            val size = if (isDir) 0L else obj.optString("size").toLongOrNull() ?: obj.optLong("size", 0L).coerceAtLeast(0L)
            val modMs = parseIso8601(obj.optString("modifiedTime"))
            val displayMime = if (isDir) DocumentsContract.Document.MIME_TYPE_DIR else mapDisplayMime(effectiveMime, name)

            results.add(
                RemoteFileItem(
                    documentId = "$remoteId:$relPath",
                    remoteId = remoteId,
                    path = relPath,
                    name = name,
                    mimeType = displayMime,
                    sizeBytes = size,
                    lastModifiedMs = modMs,
                    isDirectory = isDir
                )
            )
        }
        return results
    }

    fun downloadFileSync(
        remoteId: String,
        config: Map<String, String>,
        relativePath: String,
        destFile: File
    ): Boolean {
        val cleanRel = relativePath.trim('/')
        if (cleanRel.isEmpty()) return false
        val fileId = resolvePathToId(remoteId, config, cleanRel) ?: return false
        val rawMime = mimeTypeCache[remoteId]?.get(cleanRel).orEmpty()

        val exportMime = exportMimeForGoogleWorkspaceDoc(rawMime)
        val url = if (exportMime != null) {
            "${driveApiBaseUrl.trimEnd('/')}/files/$fileId/export?mimeType=${encode(exportMime)}"
        } else {
            "${driveApiBaseUrl.trimEnd('/')}/files/$fileId?alt=media&supportsAllDrives=true"
        }

        destFile.parentFile?.mkdirs()
        return executeAuthorized(remoteId, config) { token ->
            Request.Builder()
                .url(url)
                .header("Authorization", "Bearer $token")
                .get()
                .build()
        }?.use { resp ->
            if (!resp.isSuccessful) return@use false
            val stream = resp.body?.byteStream() ?: return@use false
            FileOutputStream(destFile).use { out -> stream.copyTo(out) }
            destFile.exists()
        } ?: false
    }

    fun downloadThumbnailSync(
        remoteId: String,
        config: Map<String, String>,
        relativePath: String,
        destFile: File
    ): Boolean {
        val cleanRel = relativePath.trim('/')
        if (cleanRel.isEmpty()) return false
        var thumbUrl = thumbnailLinkCache[remoteId]?.get(cleanRel)
        if (thumbUrl.isNullOrBlank()) {
            val fileId = resolvePathToId(remoteId, config, cleanRel) ?: return false
            val metaUrl = "${driveApiBaseUrl.trimEnd('/')}/files/$fileId?fields=thumbnailLink&supportsAllDrives=true"
            thumbUrl = executeAuthorized(remoteId, config) { token ->
                Request.Builder()
                    .url(metaUrl)
                    .header("Authorization", "Bearer $token")
                    .get()
                    .build()
            }?.use { resp ->
                if (!resp.isSuccessful) return@use null
                JSONObject(resp.body?.string().orEmpty()).optString("thumbnailLink").takeIf { it.isNotBlank() }
            }
            if (!thumbUrl.isNullOrBlank()) {
                thumbnailLinkCache.computeIfAbsent(remoteId) { ConcurrentHashMap() }[cleanRel] = thumbUrl
            }
        }
        if (thumbUrl.isNullOrBlank()) return false

        destFile.parentFile?.mkdirs()
        val host = thumbUrl.toHttpUrlOrNull()?.host.orEmpty().lowercase(Locale.US)
        val isGoogleHost = host.endsWith(".googleapis.com") ||
            host.endsWith(".googleusercontent.com") ||
            host.endsWith(".google.com") ||
            host == "127.0.0.1" ||
            host == "localhost"

        // First attempt direct fetch; if 401/403 on a Google host, attach Bearer token.
        runCatching {
            okHttp.newCall(Request.Builder().url(thumbUrl).get().build()).execute().use { resp ->
                if (resp.isSuccessful) {
                    val stream = resp.body?.byteStream() ?: return false
                    FileOutputStream(destFile).use { out -> stream.copyTo(out) }
                    return destFile.exists() && destFile.length() > 0L
                }
            }
        }
        if (!isGoogleHost) return false

        return executeAuthorized(remoteId, config) { token ->
            Request.Builder()
                .url(thumbUrl)
                .header("Authorization", "Bearer $token")
                .get()
                .build()
        }?.use { resp ->
            if (!resp.isSuccessful) return@use false
            val stream = resp.body?.byteStream() ?: return@use false
            FileOutputStream(destFile).use { out -> stream.copyTo(out) }
            destFile.exists() && destFile.length() > 0L
        } ?: false
    }

    fun uploadFileSync(
        remoteId: String,
        config: Map<String, String>,
        relativePath: String,
        sourceFile: File
    ): Boolean {
        val cleanRel = relativePath.trim('/')
        if (cleanRel.isEmpty() || !sourceFile.exists()) return false
        val fileName = cleanRel.substringAfterLast('/')
        val parentRel = cleanRel.substringBeforeLast('/', "")
        val contentMime = RcloneEngine.guessMimeType(fileName)

        val existingId = resolvePathToId(remoteId, config, cleanRel)
        if (existingId != null) {
            val url = "${uploadApiBaseUrl.trimEnd('/')}/files/$existingId?uploadType=media&supportsAllDrives=true"
            return executeAuthorized(remoteId, config) { token ->
                Request.Builder()
                    .url(url)
                    .header("Authorization", "Bearer $token")
                    .patch(sourceFile.asRequestBody(contentMime.toMediaTypeOrNull()))
                    .build()
            }?.use { resp -> resp.isSuccessful } ?: false
        }

        val parentId = ensureDirectoryId(remoteId, config, parentRel) ?: return false
        val metadataJson = JSONObject().apply {
            put("name", fileName)
            put("parents", JSONArray().put(parentId))
        }.toString()

        val multipart = MultipartBody.Builder()
            .setType("multipart/related".toMediaType())
            .addPart(metadataJson.toRequestBody("application/json; charset=utf-8".toMediaType()))
            .addPart(sourceFile.asRequestBody(contentMime.toMediaTypeOrNull()))
            .build()

        val createUrl = "${uploadApiBaseUrl.trimEnd('/')}/files?uploadType=multipart&fields=id,mimeType&supportsAllDrives=true"
        return executeAuthorized(remoteId, config) { token ->
            Request.Builder()
                .url(createUrl)
                .header("Authorization", "Bearer $token")
                .post(multipart)
                .build()
        }?.use { resp ->
            if (!resp.isSuccessful) return@use false
            val created = runCatching { JSONObject(resp.body?.string().orEmpty()) }.getOrNull()
            val newId = created?.optString("id")?.takeIf { it.isNotBlank() }
            if (newId != null) {
                pathToIdCache.computeIfAbsent(remoteId) { ConcurrentHashMap() }[cleanRel] = newId
                mimeTypeCache.computeIfAbsent(remoteId) { ConcurrentHashMap() }[cleanRel] = contentMime
            }
            true
        } ?: false
    }

    fun createDirectorySync(
        remoteId: String,
        config: Map<String, String>,
        relativePath: String
    ): Boolean {
        val cleanRel = relativePath.trim('/')
        if (cleanRel.isEmpty()) return true
        return ensureDirectoryId(remoteId, config, cleanRel) != null
    }

    fun renameOrMoveSync(
        remoteId: String,
        config: Map<String, String>,
        oldRelPath: String,
        newRelPath: String
    ): Boolean {
        val oldClean = oldRelPath.trim('/')
        val newClean = newRelPath.trim('/')
        if (oldClean.isEmpty() || newClean.isEmpty()) return false
        if (oldClean == newClean) return true

        val resolvedId = resolvePathToId(remoteId, config, oldClean) ?: return false
        val shortcutOwnId = shortcutOwnIdCache[remoteId]?.get(oldClean)
        val fileId = shortcutOwnId ?: resolvedId
        val oldParentRel = oldClean.substringBeforeLast('/', "")
        val newParentRel = newClean.substringBeforeLast('/', "")
        val newName = newClean.substringAfterLast('/')

        val urlBuilder = StringBuilder("${driveApiBaseUrl.trimEnd('/')}/files/$fileId?fields=id&supportsAllDrives=true")
        if (oldParentRel != newParentRel) {
            val oldParentId = resolvePathToId(remoteId, config, oldParentRel)
            val newParentId = ensureDirectoryId(remoteId, config, newParentRel) ?: return false
            urlBuilder.append("&addParents=").append(encode(newParentId))
            if (!oldParentId.isNullOrBlank()) {
                urlBuilder.append("&removeParents=").append(encode(oldParentId))
            }
        }

        val bodyJson = JSONObject().apply { put("name", newName) }.toString()
        val ok = executeAuthorized(remoteId, config) { token ->
            Request.Builder()
                .url(urlBuilder.toString())
                .header("Authorization", "Bearer $token")
                .patch(bodyJson.toRequestBody("application/json; charset=utf-8".toMediaType()))
                .build()
        }?.use { resp -> resp.isSuccessful } ?: false

        if (ok) {
            remapCachedSubtree(remoteId, oldClean, newClean, fileId)
        }
        return ok
    }

    fun copyItemSync(
        remoteId: String,
        config: Map<String, String>,
        sourceRelPath: String,
        targetParentRelPath: String,
        targetName: String
    ): Boolean {
        val srcClean = sourceRelPath.trim('/')
        val dstParentClean = targetParentRelPath.trim('/')
        val srcId = resolvePathToId(remoteId, config, srcClean) ?: return false
        val dstParentId = ensureDirectoryId(remoteId, config, dstParentClean) ?: return false

        val url = "${driveApiBaseUrl.trimEnd('/')}/files/$srcId/copy?fields=id,mimeType&supportsAllDrives=true"
        val bodyJson = JSONObject().apply {
            put("name", targetName)
            put("parents", JSONArray().put(dstParentId))
        }.toString()

        return executeAuthorized(remoteId, config) { token ->
            Request.Builder()
                .url(url)
                .header("Authorization", "Bearer $token")
                .post(bodyJson.toRequestBody("application/json; charset=utf-8".toMediaType()))
                .build()
        }?.use { resp ->
            if (!resp.isSuccessful) return@use false
            val obj = runCatching { JSONObject(resp.body?.string().orEmpty()) }.getOrNull()
            val newId = obj?.optString("id")?.takeIf { it.isNotBlank() }
            if (newId != null) {
                val targetRel = if (dstParentClean.isEmpty()) targetName else "$dstParentClean/$targetName"
                pathToIdCache.computeIfAbsent(remoteId) { ConcurrentHashMap() }[targetRel] = newId
            }
            true
        } ?: false
    }

    fun deleteItemSync(
        remoteId: String,
        config: Map<String, String>,
        relativePath: String
    ): Boolean {
        val cleanRel = relativePath.trim('/')
        if (cleanRel.isEmpty()) return false
        val resolvedId = resolvePathToId(remoteId, config, cleanRel) ?: return false
        val fileId = shortcutOwnIdCache[remoteId]?.get(cleanRel) ?: resolvedId

        val url = "${driveApiBaseUrl.trimEnd('/')}/files/$fileId?supportsAllDrives=true"
        val trashBody = JSONObject().apply { put("trashed", true) }.toString()
        val ok = executeAuthorized(remoteId, config) { token ->
            Request.Builder()
                .url(url)
                .header("Authorization", "Bearer $token")
                .patch(trashBody.toRequestBody("application/json; charset=utf-8".toMediaType()))
                .build()
        }?.use { resp -> resp.isSuccessful || resp.code == 404 } ?: false

        if (ok) {
            removeCachedSubtree(remoteId, cleanRel)
        }
        return ok
    }

    private fun resolvePathToId(
        remoteId: String,
        config: Map<String, String>,
        cleanRel: String
    ): String? {
        val rootId = config["root_folder_id"]?.trim()?.takeIf { it.isNotBlank() } ?: "root"
        if (cleanRel.isEmpty()) return rootId

        val idMap = pathToIdCache.computeIfAbsent(remoteId) { ConcurrentHashMap() }
        val mimeMap = mimeTypeCache.computeIfAbsent(remoteId) { ConcurrentHashMap() }
        idMap[""] = rootId
        idMap[cleanRel]?.let { return it }

        val segments = cleanRel.split('/').filter { it.isNotEmpty() }
        var currentId = rootId
        val builtPath = StringBuilder()

        for (seg in segments) {
            if (builtPath.isNotEmpty()) builtPath.append('/')
            builtPath.append(seg)
            val partial = builtPath.toString()
            val cached = idMap[partial]
            if (cached != null) {
                currentId = cached
                continue
            }
            val found = findChildByName(remoteId, config, currentId, seg) ?: return null
            currentId = found.first
            idMap[partial] = found.first
            if (found.second.isNotBlank()) mimeMap[partial] = found.second
        }
        return currentId
    }

    private fun ensureDirectoryId(
        remoteId: String,
        config: Map<String, String>,
        cleanRel: String
    ): String? {
        val rootId = config["root_folder_id"]?.trim()?.takeIf { it.isNotBlank() } ?: "root"
        if (cleanRel.isEmpty()) return rootId
        resolvePathToId(remoteId, config, cleanRel)?.let { return it }

        val segments = cleanRel.split('/').filter { it.isNotEmpty() }
        var currentId = rootId
        val builtPath = StringBuilder()
        val idMap = pathToIdCache.computeIfAbsent(remoteId) { ConcurrentHashMap() }
        val mimeMap = mimeTypeCache.computeIfAbsent(remoteId) { ConcurrentHashMap() }

        for (seg in segments) {
            if (builtPath.isNotEmpty()) builtPath.append('/')
            builtPath.append(seg)
            val partial = builtPath.toString()
            val existing = idMap[partial] ?: findChildByName(remoteId, config, currentId, seg)?.first
            if (existing != null) {
                idMap[partial] = existing
                currentId = existing
                continue
            }
            val createdId = createSingleFolder(remoteId, config, currentId, seg) ?: return null
            idMap[partial] = createdId
            mimeMap[partial] = FOLDER_MIME_TYPE
            currentId = createdId
        }
        return currentId
    }

    private fun findChildByName(
        remoteId: String,
        config: Map<String, String>,
        parentId: String,
        name: String
    ): Pair<String, String>? {
        val escaped = name.replace("\\", "\\\\").replace("'", "\\'")
        val query = "'$parentId' in parents and name = '$escaped' and trashed = false"
        val url = "${driveApiBaseUrl.trimEnd('/')}/files" +
            "?q=${encode(query)}" +
            "&fields=${encode("files(id,mimeType,shortcutDetails(targetId,targetMimeType))")}" +
            "&pageSize=5&supportsAllDrives=true&includeItemsFromAllDrives=true"

        return executeAuthorized(remoteId, config) { token ->
            Request.Builder()
                .url(url)
                .header("Authorization", "Bearer $token")
                .get()
                .build()
        }?.use { resp ->
            if (!resp.isSuccessful) return@use null
            val rootObj = runCatching { JSONObject(resp.body?.string().orEmpty()) }.getOrNull() ?: return@use null
            val first = rootObj.optJSONArray("files")?.optJSONObject(0) ?: return@use null
            val id = first.optString("id").trim()
            if (id.isEmpty()) return@use null
            val rawMime = first.optString("mimeType").trim()
            val shortcutObj = first.optJSONObject("shortcutDetails")
            val isShortcut = rawMime == SHORTCUT_MIME_TYPE
            val targetId = shortcutObj?.optString("targetId")?.trim().orEmpty()
            val targetMime = shortcutObj?.optString("targetMimeType")?.trim().orEmpty()
            val effectiveId = if (isShortcut && targetId.isNotEmpty()) targetId else id
            val effectiveMime = if (isShortcut && targetMime.isNotEmpty()) targetMime else rawMime
            effectiveId to effectiveMime
        }
    }

    private fun createSingleFolder(
        remoteId: String,
        config: Map<String, String>,
        parentId: String,
        folderName: String
    ): String? {
        val url = "${driveApiBaseUrl.trimEnd('/')}/files?fields=id&supportsAllDrives=true"
        val body = JSONObject().apply {
            put("name", folderName)
            put("mimeType", FOLDER_MIME_TYPE)
            put("parents", JSONArray().put(parentId))
        }.toString()

        return executeAuthorized(remoteId, config) { token ->
            Request.Builder()
                .url(url)
                .header("Authorization", "Bearer $token")
                .post(body.toRequestBody("application/json; charset=utf-8".toMediaType()))
                .build()
        }?.use { resp ->
            if (!resp.isSuccessful) return@use null
            val obj = runCatching { JSONObject(resp.body?.string().orEmpty()) }.getOrNull()
            obj?.optString("id")?.takeIf { it.isNotBlank() }
        }
    }

    private fun executeAuthorized(
        remoteId: String,
        config: Map<String, String>,
        buildRequest: (accessToken: String) -> Request
    ): Response? {
        val accountEmail = config["account_email"]?.takeIf { it.isNotBlank() }
        var token = tokenCache[remoteId]?.takeIf { it.isNotBlank() }
            ?: config["access_token"]?.takeIf { it.isNotBlank() }
            ?: tokenRefresher(accountEmail, null)?.also { fresh ->
                tokenCache[remoteId] = fresh
                onTokenUpdated(remoteId, fresh)
            }
            ?: return null

        val firstResp = runCatching {
            okHttp.newCall(buildRequest(token)).execute()
        }.getOrNull() ?: return null

        if (firstResp.code != 401) {
            return firstResp
        }
        firstResp.close()

        val refreshed = tokenRefresher(accountEmail, token)?.takeIf { it.isNotBlank() } ?: return null
        tokenCache[remoteId] = refreshed
        onTokenUpdated(remoteId, refreshed)
        token = refreshed

        return runCatching {
            okHttp.newCall(buildRequest(token)).execute()
        }.getOrNull()
    }

    private fun remapCachedSubtree(
        remoteId: String,
        oldPrefix: String,
        newPrefix: String,
        rootFileId: String
    ) {
        val idMap = pathToIdCache[remoteId] ?: return
        val shortcutMap = shortcutOwnIdCache[remoteId]
        val mimeMap = mimeTypeCache[remoteId]
        val thumbMap = thumbnailLinkCache[remoteId]

        val keysToMove = idMap.keys.filter { it == oldPrefix || it.startsWith("$oldPrefix/") }
        for (oldKey in keysToMove) {
            val newKey = if (oldKey == oldPrefix) {
                newPrefix
            } else {
                "$newPrefix/${oldKey.removePrefix("$oldPrefix/")}"
            }
            idMap.remove(oldKey)?.let { idMap[newKey] = it }
            shortcutMap?.remove(oldKey)?.let { shortcutMap[newKey] = it }
            mimeMap?.remove(oldKey)?.let { mimeMap[newKey] = it }
            thumbMap?.remove(oldKey)?.let { thumbMap[newKey] = it }
        }
        if (shortcutMap?.containsKey(newPrefix) != true) {
            idMap[newPrefix] = rootFileId
        }
    }

    private fun removeCachedSubtree(remoteId: String, prefix: String) {
        val idMap = pathToIdCache[remoteId]
        val shortcutMap = shortcutOwnIdCache[remoteId]
        val mimeMap = mimeTypeCache[remoteId]
        val thumbMap = thumbnailLinkCache[remoteId]
        listOfNotNull(idMap, shortcutMap, mimeMap, thumbMap).forEach { map ->
            map.keys.filter { it == prefix || it.startsWith("$prefix/") }.forEach { map.remove(it) }
        }
    }

    companion object {
        const val DEFAULT_DRIVE_API_BASE = "https://www.googleapis.com/drive/v3"
        const val DEFAULT_UPLOAD_API_BASE = "https://www.googleapis.com/upload/drive/v3"
        const val FOLDER_MIME_TYPE = "application/vnd.google-apps.folder"
        const val SHORTCUT_MIME_TYPE = "application/vnd.google-apps.shortcut"
        const val AUTH_MODE_GOOGLE_IDENTITY = "google_identity"

        fun isGoogleIdentityDrive(providerId: String, config: Map<String, String>): Boolean {
            return providerId.equals("drive", ignoreCase = true) &&
                config["auth_mode"] == AUTH_MODE_GOOGLE_IDENTITY
        }

        private fun defaultOkHttpClient(): OkHttpClient = OkHttpClient.Builder()
            .connectTimeout(15, TimeUnit.SECONDS)
            .readTimeout(60, TimeUnit.SECONDS)
            .writeTimeout(90, TimeUnit.SECONDS)
            .build()

        private fun encode(value: String): String = URLEncoder.encode(value, "UTF-8")

        private fun mapDisplayMime(rawMime: String, name: String): String {
            return when (rawMime) {
                "application/vnd.google-apps.document" -> "application/vnd.openxmlformats-officedocument.wordprocessingml.document"
                "application/vnd.google-apps.spreadsheet" -> "application/vnd.openxmlformats-officedocument.spreadsheetml.sheet"
                "application/vnd.google-apps.presentation" -> "application/vnd.openxmlformats-officedocument.presentationml.presentation"
                "application/vnd.google-apps.drawing" -> "image/png"
                else -> rawMime.ifBlank { RcloneEngine.guessMimeType(name) }
            }
        }

        private fun exportMimeForGoogleWorkspaceDoc(rawMime: String): String? {
            if (!rawMime.startsWith("application/vnd.google-apps.")) return null
            if (rawMime == FOLDER_MIME_TYPE || rawMime == "application/vnd.google-apps.shortcut") return null
            return when (rawMime) {
                "application/vnd.google-apps.document" ->
                    "application/vnd.openxmlformats-officedocument.wordprocessingml.document"
                "application/vnd.google-apps.spreadsheet" ->
                    "application/vnd.openxmlformats-officedocument.spreadsheetml.sheet"
                "application/vnd.google-apps.presentation" ->
                    "application/vnd.openxmlformats-officedocument.presentationml.presentation"
                "application/vnd.google-apps.drawing" -> "image/png"
                else -> "application/pdf"
            }
        }

        private fun parseIso8601(value: String): Long {
            if (value.isBlank()) return System.currentTimeMillis()
            val formats = listOf(
                "yyyy-MM-dd'T'HH:mm:ss.SSS'Z'",
                "yyyy-MM-dd'T'HH:mm:ss'Z'",
                "yyyy-MM-dd'T'HH:mm:ssXXX"
            )
            for (pattern in formats) {
                runCatching {
                    val sdf = SimpleDateFormat(pattern, Locale.US).apply {
                        timeZone = TimeZone.getTimeZone("UTC")
                    }
                    sdf.parse(value)?.time?.let { return it }
                }
            }
            return System.currentTimeMillis()
        }
    }
}
