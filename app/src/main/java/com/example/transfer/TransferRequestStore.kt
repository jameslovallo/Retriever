package com.example.transfer

import android.content.Context
import com.example.model.BrowserEntry
import com.example.model.BrowserLocation
import com.example.model.StorageKind
import com.example.model.StorageVolumeInfo
import org.json.JSONArray
import org.json.JSONObject
import java.io.File
import java.io.IOException
import java.util.UUID

internal data class PendingTransfer(
    val entries: List<BrowserEntry>,
    val destination: BrowserLocation.Directory,
    val isMove: Boolean,
    val archiveName: String? = null
)

internal object TransferRequestStore {
    fun save(
        context: Context,
        entries: List<BrowserEntry>,
        destination: BrowserLocation.Directory,
        isMove: Boolean,
        archiveName: String? = null
    ): String {
        val id = UUID.randomUUID().toString()
        val payload = JSONObject()
            .put("entries", JSONArray().apply { entries.forEach { put(it.toJson()) } })
            .put("destination", JSONObject()
                .put("storage", destination.storage.toJson())
                .put("relativePath", destination.relativePath)
                .put("safTrail", JSONArray().apply {
                    destination.safTrail.forEach { (documentId, label) ->
                        put(JSONArray().put(documentId).put(label))
                    }
                }))
            .put("isMove", isMove)
            .putNullable("archiveName", archiveName)
        requestFile(context, id).writeText(payload.toString())
        return id
    }

    fun path(context: Context, id: String): String = requestFile(context, id).absolutePath

    fun read(context: Context, id: String, path: String? = null): PendingTransfer {
        val payload = JSONObject(requestFile(context, id, path).readText())
        val destinationJson = payload.getJSONObject("destination")
        val safTrailJson = destinationJson.getJSONArray("safTrail")
        val safTrail = List(safTrailJson.length()) { index ->
            val item = safTrailJson.getJSONArray(index)
            item.getString(0) to item.getString(1)
        }
        val entriesJson = payload.getJSONArray("entries")
        return PendingTransfer(
            entries = List(entriesJson.length()) { entriesJson.getJSONObject(it).toBrowserEntry() },
            destination = BrowserLocation.Directory(
                storage = destinationJson.getJSONObject("storage").toStorageVolumeInfo(),
                relativePath = destinationJson.getString("relativePath"),
                safTrail = safTrail
            ),
            isMove = payload.getBoolean("isMove"),
            archiveName = payload.nullableString("archiveName")
        )
    }

    fun delete(context: Context, id: String, path: String? = null) {
        val file = requestFile(context, id, path)
        if (file.exists() && !file.delete()) {
            throw IOException("Unable to remove transfer request")
        }
    }

    private fun requestFile(context: Context, id: String, path: String? = null): File {
        val canonicalId = UUID.fromString(id).toString()
        if (path != null) {
            val file = File(path).canonicalFile
            require(file.name == "$canonicalId.json" && file.parentFile?.name == "transfer-requests") {
                "Invalid transfer request path"
            }
            return file
        }
        val directory = File(context.filesDir, "transfer-requests")
        if (!directory.exists() && !directory.mkdirs()) {
            throw IOException("Unable to create transfer request directory")
        }
        return File(directory, "$canonicalId.json")
    }

    private fun BrowserEntry.toJson(): JSONObject = JSONObject()
        .put("id", id)
        .put("name", name)
        .put("path", path)
        .put("isDirectory", isDirectory)
        .put("sizeBytes", sizeBytes)
        .put("createdAtMs", createdAtMs)
        .put("lastModifiedMs", lastModifiedMs)
        .put("lastAccessedMs", lastAccessedMs)
        .put("mimeType", mimeType)
        .put("extension", extension)
        .put("storageId", storageId)
        .put("storageKind", storageKind.name)
        .putNullable("remoteId", remoteId)
        .putNullable("treeUri", treeUri)
        .putNullable("childCount", childCount)

    private fun JSONObject.toBrowserEntry(): BrowserEntry = BrowserEntry(
        id = getString("id"),
        name = getString("name"),
        path = getString("path"),
        isDirectory = getBoolean("isDirectory"),
        sizeBytes = getLong("sizeBytes"),
        createdAtMs = getLong("createdAtMs"),
        lastModifiedMs = getLong("lastModifiedMs"),
        lastAccessedMs = getLong("lastAccessedMs"),
        mimeType = getString("mimeType"),
        extension = getString("extension"),
        storageId = getString("storageId"),
        storageKind = StorageKind.valueOf(getString("storageKind")),
        remoteId = nullableString("remoteId"),
        treeUri = nullableString("treeUri"),
        childCount = nullableLong("childCount")?.toInt()
    )

    private fun StorageVolumeInfo.toJson(): JSONObject = JSONObject()
        .put("id", id)
        .put("name", name)
        .put("kind", kind.name)
        .put("rootPath", rootPath)
        .putNullable("remoteId", remoteId)
        .putNullable("providerId", providerId)
        .putNullable("treeUri", treeUri)
        .put("isLinkedSaf", isLinkedSaf)
        .putNullable("usedBytes", usedBytes)
        .putNullable("freeBytes", freeBytes)
        .putNullable("totalBytes", totalBytes)

    private fun JSONObject.toStorageVolumeInfo(): StorageVolumeInfo = StorageVolumeInfo(
        id = getString("id"),
        name = getString("name"),
        kind = StorageKind.valueOf(getString("kind")),
        rootPath = getString("rootPath"),
        remoteId = nullableString("remoteId"),
        providerId = nullableString("providerId"),
        treeUri = nullableString("treeUri"),
        isLinkedSaf = getBoolean("isLinkedSaf"),
        usedBytes = nullableLong("usedBytes"),
        freeBytes = nullableLong("freeBytes"),
        totalBytes = nullableLong("totalBytes")
    )

    private fun JSONObject.putNullable(name: String, value: Any?): JSONObject =
        put(name, value ?: JSONObject.NULL)

    private fun JSONObject.nullableString(name: String): String? =
        if (isNull(name)) null else getString(name)

    private fun JSONObject.nullableLong(name: String): Long? =
        if (isNull(name)) null else getLong(name)
}
