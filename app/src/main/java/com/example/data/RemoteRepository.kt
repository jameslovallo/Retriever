package com.example.data

import android.content.Context
import android.provider.DocumentsContract
import com.example.drive.GoogleDriveApiClient
import com.example.model.MountedRemote
import com.example.model.RcloneProvider
import com.example.model.RcloneProviderCatalog
import com.example.model.RemoteFileItem
import com.example.model.VolumeSyncStatus
import com.example.rclone.RcloneEngine
import com.example.rclone.RcloneRuntimeInfo
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.withContext
import org.json.JSONObject
import java.io.File
import java.util.UUID

data class RcloneConfigImportResult(
    val importedCount: Int,
    val failures: List<String>
)

private data class RcloneConfigSection(
    val name: String,
    val options: Map<String, String>
)

class RemoteRepository(
    private val context: Context,
    private val db: RoverDatabase = RoverDatabase.getInstance(context),
    private val crypto: CryptoManager = CryptoManager(),
    val rcloneEngine: RcloneEngine = RcloneEngine(context)
) {
    private val remoteDao = db.mountedRemoteDao()
    private val docDao = db.cachedDocumentDao()

    val driveApiClient: GoogleDriveApiClient = GoogleDriveApiClient(
        context = context,
        onTokenUpdated = { remoteId, newToken ->
            persistRefreshedAccessToken(remoteId, newToken)
        }
    )

    init {
        rcloneEngine.setTokenUpdateListener { sectionName, token ->
            val entity = remoteDao.getBySectionNameSync(sectionName) ?: return@setTokenUpdateListener
            val existing = decryptConfig(entity).toMutableMap()
            if (existing["token"] == token) return@setTokenUpdateListener
            existing["token"] = token
            val json = JSONObject().apply {
                existing.forEach { (key, value) -> if (value.isNotBlank()) put(key, value) }
            }.toString()
            remoteDao.updateEncryptedConfigSync(entity.id, crypto.encrypt(json))
        }
    }

    val safAuthority: String
        get() = "${context.packageName}.documents"

    fun observeMountedRemotes(): Flow<List<MountedRemote>> =
        remoteDao.observeAll().map { list -> list.map { it.toDomain() } }

    fun getRuntimeInfo(): RcloneRuntimeInfo = rcloneEngine.getRuntimeInfo()

    suspend fun discoverDynamicProviders(): List<Pair<String, String>> =
        rcloneEngine.discoverProviders()

    suspend fun isVolumeNameUnique(name: String, excludeId: String = ""): Boolean {
        val trimmed = name.trim()
        if (trimmed.isEmpty()) return false
        return remoteDao.countByNameIgnoreCase(trimmed, excludeId) == 0
    }

    suspend fun mountNewRemote(
        provider: RcloneProvider,
        volumeName: String,
        accountLabel: String,
        configFields: Map<String, String>
    ): Result<MountedRemote> = withContext(Dispatchers.IO) {
        val cleanName = volumeName.trim()
        if (cleanName.isEmpty()) {
            return@withContext Result.failure(IllegalArgumentException("Volume name cannot be empty"))
        }
        if (!isVolumeNameUnique(cleanName)) {
            return@withContext Result.failure(
                IllegalArgumentException("A mounted volume named \"$cleanName\" already exists. Choose a unique name.")
            )
        }

        val id = UUID.randomUUID().toString()
        val sectionName = RcloneEngine.sanitizeSectionName(cleanName, id)
        val now = System.currentTimeMillis()
        val jsonPayload = JSONObject().apply {
            configFields.forEach { (k, v) -> if (v.isNotBlank()) put(k, v) }
        }.toString()

        val entity = MountedRemoteEntity(
            id = id,
            volumeName = cleanName,
            rcloneSectionName = sectionName,
            providerId = provider.id,
            providerDisplayName = provider.displayName,
            accountLabel = accountLabel.ifBlank { provider.displayName },
            encryptedConfigJson = crypto.encrypt(jsonPayload),
            isMounted = true,
            syncStatus = VolumeSyncStatus.MOUNTED.name,
            lastSyncedAt = now,
            createdAt = now
        )

        remoteDao.upsert(entity)
        syncRcloneConfFile()

        // Ensure local mount folder exists and test connection
        rcloneEngine.getLocalMountDir(id)
        val verify = if (isDirectDrive(entity, configFields)) {
            driveApiClient.verifyAndAbout(id, configFields)
        } else {
            rcloneEngine.verifyConnection(entity, configFields)
        }
        if (verify.isSuccess) {
            val (used, total) = verify.getOrDefault(null to null)
            remoteDao.updateSyncStats(id, System.currentTimeMillis(), VolumeSyncStatus.MOUNTED.name, used, total)
        } else {
            remoteDao.updateSyncStats(id, System.currentTimeMillis(), VolumeSyncStatus.MOUNTED.name, null, null)
        }

        notifySafRootsChanged()
        Result.success(entity.toDomain())
    }

    suspend fun toggleMountState(remoteId: String, mount: Boolean) = withContext(Dispatchers.IO) {
        val status = if (mount) VolumeSyncStatus.MOUNTED.name else VolumeSyncStatus.PAUSED.name
        remoteDao.updateMountState(remoteId, mount, status)
        syncRcloneConfFile()
        notifySafRootsChanged()
    }

    suspend fun renameVolume(remoteId: String, newName: String): Result<Unit> = withContext(Dispatchers.IO) {
        val trimmed = newName.trim()
        if (trimmed.isEmpty()) {
            return@withContext Result.failure(IllegalArgumentException("Volume name cannot be empty"))
        }
        if (!isVolumeNameUnique(trimmed, excludeId = remoteId)) {
            return@withContext Result.failure(
                IllegalArgumentException("Another volume is already named \"$trimmed\".")
            )
        }
        val newSection = RcloneEngine.sanitizeSectionName(trimmed, remoteId)
        remoteDao.renameVolume(remoteId, trimmed, newSection)
        syncRcloneConfFile()
        notifySafRootsChanged()
        Result.success(Unit)
    }

    suspend fun syncRemoteNow(remoteId: String): Result<Unit> = withContext(Dispatchers.IO) {
        val entity = remoteDao.getByIdSync(remoteId)
            ?: return@withContext Result.failure(IllegalStateException("Volume not found"))
        remoteDao.updateMountState(remoteId, entity.isMounted, VolumeSyncStatus.SYNCING.name)
        val config = decryptConfig(entity)
        val directDrive = isDirectDrive(entity, config)
        val items = if (directDrive) {
            driveApiClient.listDirectorySync(remoteId, config, "")
        } else {
            rcloneEngine.listDirectorySync(entity, config, "")
        } ?: run {
            remoteDao.updateMountState(remoteId, entity.isMounted, VolumeSyncStatus.ERROR.name)
            return@withContext Result.failure(IllegalStateException("Could not list the remote root directory"))
        }
        val rootDocId = "$remoteId:"
        docDao.deleteByParentSync(rootDocId)
        docDao.upsertAllSync(items.map { it.toEntity(rootDocId) })
        val verify = if (directDrive) {
            driveApiClient.verifyAndAbout(remoteId, config)
        } else {
            rcloneEngine.verifyConnection(entity, config)
        }
        val (used, total) = verify.getOrDefault(entity.usedBytes to entity.totalBytes)
        val finalStatus = if (entity.isMounted) VolumeSyncStatus.MOUNTED.name else VolumeSyncStatus.PAUSED.name
        remoteDao.updateSyncStats(remoteId, System.currentTimeMillis(), finalStatus, used, total)
        notifySafDocumentChanged(rootDocId)
        Result.success(Unit)
    }

    suspend fun unmountAndDeleteRemote(remoteId: String) = withContext(Dispatchers.IO) {
        driveApiClient.clearCachesForRemote(remoteId)
        docDao.deleteAllForRemoteSync(remoteId)
        remoteDao.deleteById(remoteId)
        rcloneEngine.getLocalMountDir(remoteId).deleteRecursively()
        syncRcloneConfFile()
        notifySafRootsChanged()
    }

    // --- Synchronous SAF Helpers (called on ContentProvider binder threads) ---

    fun getMountedRemotesSync(): List<MountedRemote> =
        remoteDao.getMountedSync().map { it.toDomain() }

    fun getRemoteEntitySync(remoteId: String): MountedRemoteEntity? =
        remoteDao.getByIdSync(remoteId)

    fun decryptConfig(entity: MountedRemoteEntity): Map<String, String> {
        val raw = crypto.decrypt(entity.encryptedConfigJson)
        return runCatching {
            val obj = JSONObject(raw)
            buildMap {
                obj.keys().forEach { key -> put(key, obj.optString(key)) }
            }
        }.getOrDefault(emptyMap())
    }

    fun listSafChildrenSync(parentDocumentId: String): List<RemoteFileItem> {
        val (remoteId, relPath) = parseDocumentId(parentDocumentId)
        val entity = remoteDao.getByIdSync(remoteId) ?: return emptyList()
        val config = decryptConfig(entity)
        val liveItems = if (isDirectDrive(entity, config)) {
            driveApiClient.listDirectorySync(remoteId, config, relPath)
        } else {
            rcloneEngine.listDirectorySync(entity, config, relPath)
        } ?: return docDao.getChildrenSync(parentDocumentId).map { it.toDomain() }
        docDao.deleteByParentSync(parentDocumentId)
        if (liveItems.isNotEmpty()) {
            docDao.upsertAllSync(liveItems.map { it.toEntity(parentDocumentId) })
        }
        return liveItems
    }

    fun getSafDocumentSync(documentId: String): RemoteFileItem? {
        val (remoteId, relPath) = parseDocumentId(documentId)
        val entity = remoteDao.getByIdSync(remoteId) ?: return null
        if (relPath.isEmpty()) {
            return RemoteFileItem(
                documentId = "$remoteId:",
                remoteId = remoteId,
                path = "",
                name = entity.volumeName,
                mimeType = DocumentsContract.Document.MIME_TYPE_DIR,
                sizeBytes = 0L,
                lastModifiedMs = entity.lastSyncedAt,
                isDirectory = true
            )
        }
        docDao.getByIdSync(documentId)?.let { return it.toDomain() }

        // Refresh parent directory to locate item
        val parentRel = relPath.substringBeforeLast('/', "")
        val parentDocId = "$remoteId:$parentRel"
        val siblings = listSafChildrenSync(parentDocId)
        return siblings.firstOrNull { it.documentId == documentId }
    }

    fun searchSafDocumentsSync(rootId: String, query: String): List<RemoteFileItem> {
        val cleanQuery = query.trim()
        if (cleanQuery.isEmpty()) return emptyList()
        val entity = remoteDao.getByIdSync(rootId)
        if (entity != null) {
            val config = decryptConfig(entity)
            if (isDirectDrive(entity, config)) {
                val live = driveApiClient.searchFilesSync(rootId, config, cleanQuery)
                if (live.isNotEmpty()) return live
            }
        }
        return docDao.searchSync(rootId, cleanQuery).map { it.toDomain() }
    }

    fun prepareLocalReadFileSync(documentId: String): File? {
        val (remoteId, relPath) = parseDocumentId(documentId)
        val entity = remoteDao.getByIdSync(remoteId) ?: return null
        val config = decryptConfig(entity)
        val stagingFile = File(rcloneEngine.getLocalMountDir(remoteId), relPath)
        val ok = if (isDirectDrive(entity, config)) {
            driveApiClient.downloadFileSync(remoteId, config, relPath, stagingFile)
        } else {
            rcloneEngine.downloadFileSync(entity, config, relPath, stagingFile)
        }
        return if (ok && stagingFile.exists()) stagingFile else null
    }

    fun prepareRemoteThumbnailSync(documentId: String, destFile: File): Boolean? {
        val (remoteId, relPath) = parseDocumentId(documentId)
        val entity = remoteDao.getByIdSync(remoteId) ?: return null
        val config = decryptConfig(entity)
        if (!isDirectDrive(entity, config)) return null
        return driveApiClient.downloadThumbnailSync(remoteId, config, relPath, destFile)
    }

    fun prepareLocalWriteFileSync(documentId: String): File? {
        val (remoteId, relPath) = parseDocumentId(documentId)
        val stagingFile = File(rcloneEngine.getLocalMountDir(remoteId), relPath)
        stagingFile.parentFile?.mkdirs()
        if (!stagingFile.exists()) stagingFile.createNewFile()
        return stagingFile
    }

    fun commitLocalWriteSync(documentId: String, stagingFile: File) {
        val (remoteId, relPath) = parseDocumentId(documentId)
        val entity = remoteDao.getByIdSync(remoteId) ?: return
        val config = decryptConfig(entity)
        if (isDirectDrive(entity, config)) {
            driveApiClient.uploadFileSync(remoteId, config, relPath, stagingFile)
        } else {
            rcloneEngine.uploadFileSync(entity, config, relPath, stagingFile)
        }
        val parentRel = relPath.substringBeforeLast('/', "")
        val parentDocId = "$remoteId:$parentRel"
        val fileName = relPath.substringAfterLast('/')
        docDao.upsertSync(
            CachedDocumentEntity(
                documentId = documentId,
                remoteId = remoteId,
                parentDocumentId = parentDocId,
                relativePath = relPath,
                displayName = fileName,
                mimeType = RcloneEngine.guessMimeType(fileName),
                sizeBytes = stagingFile.length(),
                lastModifiedMs = System.currentTimeMillis(),
                isDirectory = false
            )
        )
        notifySafDocumentChanged(parentDocId)
    }

    fun createSafDocumentSync(parentDocumentId: String, mimeType: String, displayName: String): String? {
        val (remoteId, parentRel) = parseDocumentId(parentDocumentId)
        val entity = remoteDao.getByIdSync(remoteId) ?: return null
        val config = decryptConfig(entity)
        val safeName = displayName.replace("/", "_")
        val childRel = if (parentRel.isEmpty()) safeName else "$parentRel/$safeName"
        val childDocId = "$remoteId:$childRel"
        val isDir = mimeType == DocumentsContract.Document.MIME_TYPE_DIR

        val ok = if (isDirectDrive(entity, config)) {
            if (isDir) {
                driveApiClient.createDirectorySync(remoteId, config, childRel)
            } else {
                val file = prepareLocalWriteFileSync(childDocId) ?: return null
                driveApiClient.uploadFileSync(remoteId, config, childRel, file)
            }
        } else if (isDir) {
            rcloneEngine.createDirectorySync(entity, config, childRel)
        } else {
            val file = prepareLocalWriteFileSync(childDocId) ?: return null
            rcloneEngine.uploadFileSync(entity, config, childRel, file)
        }
        if (!ok) return null

        docDao.upsertSync(
            CachedDocumentEntity(
                documentId = childDocId,
                remoteId = remoteId,
                parentDocumentId = parentDocumentId,
                relativePath = childRel,
                displayName = safeName,
                mimeType = mimeType,
                sizeBytes = 0L,
                lastModifiedMs = System.currentTimeMillis(),
                isDirectory = isDir
            )
        )
        notifySafDocumentChanged(parentDocumentId)
        return childDocId
    }

    fun deleteSafDocumentSync(documentId: String): Boolean {
        val (remoteId, relPath) = parseDocumentId(documentId)
        if (relPath.isEmpty()) return false
        val entity = remoteDao.getByIdSync(remoteId) ?: return false
        val config = decryptConfig(entity)
        val existing = getSafDocumentSync(documentId)
        val isDir = existing?.isDirectory ?: File(rcloneEngine.getLocalMountDir(remoteId), relPath).isDirectory
        val ok = if (isDirectDrive(entity, config)) {
            driveApiClient.deleteItemSync(remoteId, config, relPath)
        } else {
            rcloneEngine.deleteItemSync(entity, config, relPath, isDir)
        }
        if (ok) {
            docDao.deleteSubtreeSync(documentId)
            val parentRel = relPath.substringBeforeLast('/', "")
            notifySafDocumentChanged("$remoteId:$parentRel")
        }
        return ok
    }

    fun renameSafDocumentSync(documentId: String, newDisplayName: String): String? {
        val (remoteId, oldRel) = parseDocumentId(documentId)
        if (oldRel.isEmpty()) return null
        val entity = remoteDao.getByIdSync(remoteId) ?: return null
        val config = decryptConfig(entity)
        val parentRel = oldRel.substringBeforeLast('/', "")
        val safeNewName = newDisplayName.replace("/", "_")
        val newRel = if (parentRel.isEmpty()) safeNewName else "$parentRel/$safeNewName"
        val newDocId = "$remoteId:$newRel"
        val ok = if (isDirectDrive(entity, config)) {
            driveApiClient.renameOrMoveSync(remoteId, config, oldRel, newRel)
        } else {
            rcloneEngine.renameItemSync(entity, config, oldRel, newRel)
        }
        if (!ok) return null

        val oldEntity = docDao.getByIdSync(documentId)
        docDao.deleteSubtreeSync(documentId)
        if (oldEntity != null) {
            docDao.upsertSync(
                oldEntity.copy(
                    documentId = newDocId,
                    relativePath = newRel,
                    displayName = safeNewName,
                    lastModifiedMs = System.currentTimeMillis()
                )
            )
        }
        notifySafDocumentChanged("$remoteId:$parentRel")
        return newDocId
    }

    fun copySafDocumentSync(sourceDocumentId: String, targetParentDocumentId: String): String? {
        val (srcRemoteId, srcRel) = parseDocumentId(sourceDocumentId)
        val (dstRemoteId, dstParentRel) = parseDocumentId(targetParentDocumentId)
        if (srcRel.isEmpty()) return null
        val srcEntity = remoteDao.getByIdSync(srcRemoteId) ?: return null
        val dstEntity = remoteDao.getByIdSync(dstRemoteId) ?: return null
        val srcConfig = decryptConfig(srcEntity)
        val dstConfig = decryptConfig(dstEntity)

        val existing = getSafDocumentSync(sourceDocumentId) ?: return null
        val targetRel = if (dstParentRel.isEmpty()) existing.name else "$dstParentRel/${existing.name}"
        val targetDocId = "$dstRemoteId:$targetRel"

        if (existing.isDirectory) {
            val dirCreated = if (isDirectDrive(dstEntity, dstConfig)) {
                driveApiClient.createDirectorySync(dstRemoteId, dstConfig, targetRel)
            } else {
                rcloneEngine.createDirectorySync(dstEntity, dstConfig, targetRel)
            }
            if (!dirCreated) return null
            docDao.upsertSync(
                CachedDocumentEntity(
                    documentId = targetDocId,
                    remoteId = dstRemoteId,
                    parentDocumentId = targetParentDocumentId,
                    relativePath = targetRel,
                    displayName = existing.name,
                    mimeType = DocumentsContract.Document.MIME_TYPE_DIR,
                    sizeBytes = 0L,
                    lastModifiedMs = System.currentTimeMillis(),
                    isDirectory = true
                )
            )
            val children = listSafChildrenSync(sourceDocumentId)
            for (child in children) {
                copySafDocumentSync(child.documentId, targetDocId)
            }
        } else if (srcRemoteId == dstRemoteId && isDirectDrive(srcEntity, srcConfig)) {
            if (!driveApiClient.copyItemSync(srcRemoteId, srcConfig, srcRel, dstParentRel, existing.name)) {
                return null
            }
            docDao.upsertSync(
                CachedDocumentEntity(
                    documentId = targetDocId,
                    remoteId = dstRemoteId,
                    parentDocumentId = targetParentDocumentId,
                    relativePath = targetRel,
                    displayName = existing.name,
                    mimeType = existing.mimeType,
                    sizeBytes = existing.sizeBytes,
                    lastModifiedMs = System.currentTimeMillis(),
                    isDirectory = false
                )
            )
        } else {
            val localSrc = prepareLocalReadFileSync(sourceDocumentId) ?: return null
            val stagingDst = prepareLocalWriteFileSync(targetDocId) ?: return null
            if (localSrc.absolutePath != stagingDst.absolutePath) {
                localSrc.copyTo(stagingDst, overwrite = true)
            }
            val uploaded = if (isDirectDrive(dstEntity, dstConfig)) {
                driveApiClient.uploadFileSync(dstRemoteId, dstConfig, targetRel, stagingDst)
            } else {
                rcloneEngine.uploadFileSync(dstEntity, dstConfig, targetRel, stagingDst)
            }
            if (!uploaded) return null
            docDao.upsertSync(
                CachedDocumentEntity(
                    documentId = targetDocId,
                    remoteId = dstRemoteId,
                    parentDocumentId = targetParentDocumentId,
                    relativePath = targetRel,
                    displayName = existing.name,
                    mimeType = existing.mimeType,
                    sizeBytes = stagingDst.length(),
                    lastModifiedMs = System.currentTimeMillis(),
                    isDirectory = false
                )
            )
        }
        notifySafDocumentChanged(targetParentDocumentId)
        return targetDocId
    }

    fun moveSafDocumentSync(
        sourceDocumentId: String,
        sourceParentDocumentId: String,
        targetParentDocumentId: String
    ): String? {
        val (srcRemoteId, srcRel) = parseDocumentId(sourceDocumentId)
        val (dstRemoteId, dstParentRel) = parseDocumentId(targetParentDocumentId)
        if (srcRel.isEmpty()) return null

        if (srcRemoteId == dstRemoteId) {
            val entity = remoteDao.getByIdSync(srcRemoteId) ?: return null
            val config = decryptConfig(entity)
            val name = srcRel.substringAfterLast('/')
            val newRel = if (dstParentRel.isEmpty()) name else "$dstParentRel/$name"
            val newDocId = "$srcRemoteId:$newRel"
            val moved = if (isDirectDrive(entity, config)) {
                driveApiClient.renameOrMoveSync(srcRemoteId, config, srcRel, newRel)
            } else {
                rcloneEngine.renameItemSync(entity, config, srcRel, newRel)
            }
            if (!moved) return null

            val oldEntity = docDao.getByIdSync(sourceDocumentId)
            docDao.deleteSubtreeSync(sourceDocumentId)
            if (oldEntity != null) {
                docDao.upsertSync(
                    oldEntity.copy(
                        documentId = newDocId,
                        parentDocumentId = targetParentDocumentId,
                        relativePath = newRel,
                        lastModifiedMs = System.currentTimeMillis()
                    )
                )
            }
            notifySafDocumentChanged(sourceParentDocumentId)
            notifySafDocumentChanged(targetParentDocumentId)
            return newDocId
        }

        val copiedId = copySafDocumentSync(sourceDocumentId, targetParentDocumentId) ?: return null
        deleteSafDocumentSync(sourceDocumentId)
        notifySafDocumentChanged(sourceParentDocumentId)
        return copiedId
    }

    fun notifySafRootsChanged() {
        runCatching {
            context.contentResolver.notifyChange(DocumentsContract.buildRootsUri(safAuthority), null)
        }
    }

    private fun notifySafDocumentChanged(parentDocumentId: String) {
        runCatching {
            context.contentResolver.notifyChange(
                DocumentsContract.buildChildDocumentsUri(safAuthority, parentDocumentId),
                null
            )
        }
    }

    private fun persistRefreshedAccessToken(remoteId: String, newToken: String) {
        runCatching {
            val entity = remoteDao.getByIdSync(remoteId) ?: return
            val existing = decryptConfig(entity).toMutableMap()
            existing["access_token"] = newToken
            val json = JSONObject().apply {
                existing.forEach { (k, v) -> if (v.isNotBlank()) put(k, v) }
            }.toString()
            remoteDao.updateEncryptedConfigSync(remoteId, crypto.encrypt(json))
        }
    }

    private fun isDirectDrive(entity: MountedRemoteEntity, config: Map<String, String>): Boolean =
        GoogleDriveApiClient.isGoogleIdentityDrive(entity.providerId, config)

    suspend fun importRcloneConfigText(configText: String): RcloneConfigImportResult =
        withContext(Dispatchers.IO) {
            val sections = parseRcloneConfigSections(configText)
            require(sections.isNotEmpty()) { "No remotes were found in this rclone config" }

            var importedCount = 0
            val failures = mutableListOf<String>()
            sections.forEach { section ->
                val type = section.options["type"].orEmpty()
                if (type.isBlank()) {
                    failures += "${section.name}: missing type"
                    return@forEach
                }

                val provider = RcloneProviderCatalog.findById(type)
                    ?: RcloneProviderCatalog
                        .mergeDynamicProviders(listOf(type to "Imported from rclone config"))
                        .first { it.id.equals(type, ignoreCase = true) }
                val configFields = section.options.filterKeys { it != "type" }
                mountNewRemote(
                    provider = provider,
                    volumeName = section.name,
                    accountLabel = provider.displayName,
                    configFields = configFields
                ).fold(
                    onSuccess = { importedCount++ },
                    onFailure = { error ->
                        failures += "${section.name}: ${error.message ?: "import failed"}"
                    }
                )
            }

            RcloneConfigImportResult(importedCount, failures)
        }

    suspend fun exportRcloneConfigText(): String = withContext(Dispatchers.IO) {
        val all = remoteDao.getAll()
        if (all.isEmpty()) return@withContext ""
        val sb = StringBuilder()
        for (entity in all) {
            val rawCfg = decryptConfig(entity)
            sb.append("[").append(entity.rcloneSectionName).append("]\n")
            sb.append("type = ").append(entity.providerId).append("\n")
            if (isDirectDrive(entity, rawCfg)) {
                sb.append("scope = drive\n")
                val existingToken = rawCfg["token"]
                if (!existingToken.isNullOrBlank()) {
                    sb.append("token = ").append(existingToken).append("\n")
                } else {
                    val accessToken = rawCfg["access_token"].orEmpty()
                    if (accessToken.isNotBlank()) {
                        val tokenJson = JSONObject().apply {
                            put("access_token", accessToken)
                            put("token_type", "Bearer")
                        }.toString()
                        sb.append("token = ").append(tokenJson).append("\n")
                    }
                }
            } else {
                for ((k, v) in rawCfg) {
                    if (v.isNotBlank()) {
                        sb.append(k).append(" = ").append(v).append("\n")
                    }
                }
            }
            sb.append("\n")
        }
        sb.toString().trimEnd() + "\n"
    }

    private suspend fun syncRcloneConfFile() {
        val all = remoteDao.getAll()
        val pairs = all.map { it to decryptConfig(it) }
            .filterNot { (entity, cfg) -> isDirectDrive(entity, cfg) }
        rcloneEngine.writeRcloneConfig(pairs)
    }

    companion object {
        private fun parseRcloneConfigSections(configText: String): List<RcloneConfigSection> {
            val sections = mutableListOf<Pair<String, MutableMap<String, String>>>()
            var currentOptions: MutableMap<String, String>? = null

            configText.lineSequence().forEachIndexed { index, line ->
                val trimmed = line.trim()
                if (trimmed.isEmpty() || trimmed.startsWith("#") || trimmed.startsWith(";")) {
                    return@forEachIndexed
                }

                if (trimmed.startsWith("[")) {
                    require(trimmed.endsWith("]") && trimmed.length > 2) {
                        "Invalid section header on line ${index + 1}"
                    }
                    val sectionName = trimmed.substring(1, trimmed.length - 1).trim()
                    require(sectionName.isNotEmpty()) {
                        "Empty section name on line ${index + 1}"
                    }
                    val options = linkedMapOf<String, String>()
                    currentOptions = options
                    sections += sectionName to options
                    return@forEachIndexed
                }

                val options = currentOptions
                    ?: throw IllegalArgumentException("Expected a section header on line ${index + 1}")
                val separator = trimmed.indexOf('=')
                require(separator > 0) { "Invalid option on line ${index + 1}" }
                val key = trimmed.substring(0, separator).trim().lowercase()
                require(key.isNotEmpty()) { "Empty option name on line ${index + 1}" }
                options[key] = trimmed.substring(separator + 1).trim()
            }

            return sections.map { (name, options) -> RcloneConfigSection(name, options) }
        }

        fun parseDocumentId(documentId: String): Pair<String, String> {
            val idx = documentId.indexOf(':')
            return if (idx == -1) {
                documentId to ""
            } else {
                documentId.substring(0, idx) to documentId.substring(idx + 1).trim('/')
            }
        }
    }
}

private fun MountedRemoteEntity.toDomain(): MountedRemote {
    val status = runCatching { VolumeSyncStatus.valueOf(syncStatus) }
        .getOrDefault(if (isMounted) VolumeSyncStatus.MOUNTED else VolumeSyncStatus.PAUSED)
    return MountedRemote(
        id = id,
        volumeName = volumeName,
        rcloneSectionName = rcloneSectionName,
        providerId = providerId,
        providerDisplayName = providerDisplayName,
        accountLabel = accountLabel,
        isMounted = isMounted,
        syncStatus = status,
        lastSyncedAt = lastSyncedAt,
        createdAt = createdAt,
        usedBytes = usedBytes,
        totalBytes = totalBytes
    )
}

private fun RemoteFileItem.toEntity(parentDocumentId: String): CachedDocumentEntity =
    CachedDocumentEntity(
        documentId = documentId,
        remoteId = remoteId,
        parentDocumentId = parentDocumentId,
        relativePath = path,
        displayName = name,
        mimeType = mimeType,
        sizeBytes = sizeBytes,
        lastModifiedMs = lastModifiedMs,
        isDirectory = isDirectory
    )

private fun CachedDocumentEntity.toDomain(): RemoteFileItem =
    RemoteFileItem(
        documentId = documentId,
        remoteId = remoteId,
        path = relativePath,
        name = displayName,
        mimeType = mimeType,
        sizeBytes = sizeBytes,
        lastModifiedMs = lastModifiedMs,
        isDirectory = isDirectory
    )
