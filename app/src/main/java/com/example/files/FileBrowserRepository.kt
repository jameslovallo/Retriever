package com.example.files

import android.content.Context
import android.net.Uri
import android.provider.DocumentsContract
import androidx.core.content.FileProvider
import com.example.data.RemoteRepository
import com.example.model.BrowserEntry
import com.example.model.BrowserLocation
import com.example.model.FileSortField
import com.example.model.GoogleDriveSafStatus
import com.example.model.MountedRemote
import com.example.model.RenameToken
import com.example.model.SearchStorageGroup
import com.example.model.ShortcutType
import com.example.model.SortConfig
import com.example.model.StorageKind
import com.example.model.StorageVolumeInfo
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.withContext
import java.io.File
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

class FileBrowserRepository(
    private val context: Context,
    private val remoteRepository: RemoteRepository,
    val localEngine: LocalStorageEngine = LocalStorageEngine(context)
) {

    fun listStorages(
        mountedRemotes: List<MountedRemote>,
        driveSafStatus: GoogleDriveSafStatus = GoogleDriveSafStatus()
    ): List<StorageVolumeInfo> {
        val localAll = localEngine.listLocalStorages()
        val internal = localAll.filter { it.kind == StorageKind.INTERNAL }
        val external = localAll
            .filter { it.kind == StorageKind.EXTERNAL }
            .sortedBy { it.name.lowercase(Locale.US) }

        val remoteVolumes = buildList {
            if (driveSafStatus.isAvailable && !driveSafStatus.linkedTreeUri.isNullOrBlank()) {
                add(
                    StorageVolumeInfo(
                        id = SafDriveBridge.DRIVE_SAF_STORAGE_ID,
                        name = driveSafStatus.label,
                        kind = StorageKind.SAF_TREE,
                        rootPath = "",
                        providerId = "drive",
                        treeUri = driveSafStatus.linkedTreeUri,
                        isLinkedSaf = true
                    )
                )
            }
            mountedRemotes
                .forEach { remote ->
                    add(
                        StorageVolumeInfo(
                            id = "remote:${remote.id}",
                            name = remote.volumeName,
                            kind = StorageKind.REMOTE,
                            rootPath = "${remote.id}:",
                            remoteId = remote.id,
                            providerId = remote.providerId,
                            usedBytes = remote.usedBytes,
                            freeBytes = if (remote.totalBytes != null && remote.usedBytes != null) {
                                (remote.totalBytes - remote.usedBytes).coerceAtLeast(0L)
                            } else null,
                            totalBytes = remote.totalBytes
                        )
                    )
                }
        }.sortedBy { it.name.lowercase(Locale.US) }

        return internal + external + remoteVolumes
    }

    suspend fun searchInLocation(
        query: String,
        location: BrowserLocation,
        storages: List<StorageVolumeInfo>,
        sortConfig: SortConfig,
        showHidden: Boolean = false
    ): List<SearchStorageGroup> = withContext(Dispatchers.IO) {
        val cleanQuery = query.trim()
        if (cleanQuery.isEmpty()) return@withContext emptyList()
        when (location) {
            is BrowserLocation.Home -> {
                globalSearch(cleanQuery, storages, sortConfig, showHidden)
            }
            is BrowserLocation.Category -> {
                val internalStorage = storages.firstOrNull { it.kind == StorageKind.INTERNAL }
                    ?: localEngine.listLocalStorages().firstOrNull()
                    ?: return@withContext emptyList()
                val raw = try {
                    localEngine.scanCategoryInternal(location.shortcut)
                        .filter { entry ->
                            entry.name.contains(cleanQuery, ignoreCase = true) &&
                                (location.shortcut == ShortcutType.TRASH ||
                                    showHidden ||
                                    !LocalStorageEngine.isHiddenOrSystemEntry(entry.name))
                        }
                } catch (cancelled: CancellationException) {
                    throw cancelled
                } catch (_: Throwable) {
                    emptyList()
                }
                val visibleRaw = raw
                    .filterNot { it.isSystemUtilityFile }
                    .distinctBy { it.id }
                if (visibleRaw.isEmpty()) {
                    emptyList()
                } else {
                    listOf(
                        SearchStorageGroup(
                            storage = internalStorage,
                            entries = sortEntries(
                                visibleRaw,
                                sortConfig,
                                foldersFirst = location.shortcut == com.example.model.ShortcutType.TRASH
                            )
                        )
                    )
                }
            }
            is BrowserLocation.Directory -> {
                val storage = location.storage
                val raw: List<BrowserEntry> = try {
                    when (storage.kind) {
                        StorageKind.INTERNAL, StorageKind.EXTERNAL -> {
                            localEngine.searchLocalStorage(
                                storage = storage,
                                query = cleanQuery,
                                showHidden = showHidden,
                                relativePath = location.relativePath
                            )
                        }
                        StorageKind.REMOTE -> {
                            val remoteId = storage.remoteId ?: return@withContext emptyList()
                            val cleanRel = location.relativePath.trim('/')
                            if (cleanRel.isEmpty()) {
                                searchRemoteFromRoot(storage, remoteId, cleanQuery, showHidden)
                            } else {
                                searchRemoteDirectoryTree(storage, remoteId, cleanRel, cleanQuery, showHidden)
                            }
                        }
                        StorageKind.SAF_TREE -> {
                            val treeUri = storage.treeUri ?: return@withContext emptyList()
                            val startDocId = location.safTrail.lastOrNull()?.first
                                ?: location.relativePath.takeIf { it.isNotBlank() }
                            searchSafTreeRecursive(treeUri, startDocId, storage.id, cleanQuery, showHidden)
                        }
                    }
                } catch (cancelled: CancellationException) {
                    throw cancelled
                } catch (_: Throwable) {
                    emptyList()
                }
                val visibleRaw = raw
                    .filterNot { it.isSystemUtilityFile }
                    .distinctBy { it.id }
                if (visibleRaw.isEmpty()) {
                    emptyList()
                } else {
                    listOf(
                        SearchStorageGroup(
                            storage = storage,
                            entries = sortEntries(visibleRaw, sortConfig, foldersFirst = true)
                        )
                    )
                }
            }
        }
    }

    suspend fun globalSearch(
        query: String,
        storages: List<StorageVolumeInfo>,
        sortConfig: SortConfig,
        showHidden: Boolean = false
    ): List<SearchStorageGroup> = withContext(Dispatchers.IO) {
        val cleanQuery = query.trim()
        if (cleanQuery.isEmpty()) return@withContext emptyList()

        storages.mapNotNull { storage ->
            currentCoroutineContext().ensureActive()
            val raw: List<BrowserEntry> = try {
                when (storage.kind) {
                    StorageKind.INTERNAL, StorageKind.EXTERNAL -> {
                        localEngine.searchLocalStorage(storage, cleanQuery, showHidden = showHidden)
                    }
                    StorageKind.REMOTE -> {
                        val remoteId = storage.remoteId ?: return@mapNotNull null
                        searchRemoteFromRoot(storage, remoteId, cleanQuery, showHidden)
                    }
                    StorageKind.SAF_TREE -> {
                        val treeUri = storage.treeUri ?: return@mapNotNull null
                        searchSafTreeRecursive(treeUri, null, storage.id, cleanQuery, showHidden)
                    }
                }
            } catch (cancelled: CancellationException) {
                throw cancelled
            } catch (_: Throwable) {
                emptyList()
            }
            val visibleRaw = raw
                .filterNot { it.isSystemUtilityFile }
                .distinctBy { it.id }
            if (visibleRaw.isEmpty()) null
            else SearchStorageGroup(
                storage = storage,
                entries = sortEntries(visibleRaw, sortConfig, foldersFirst = true)
            )
        }
    }

    private fun searchRemoteFromRoot(
        storage: StorageVolumeInfo,
        remoteId: String,
        cleanQuery: String,
        showHidden: Boolean
    ): List<BrowserEntry> {
        val cachedOrDrive = remoteRepository.searchSafDocumentsSync(remoteId, cleanQuery)
        val remoteEntries = if (cachedOrDrive.isNotEmpty()) {
            cachedOrDrive
        } else {
            remoteRepository.listSafChildrenSync("$remoteId:").filter {
                it.name.contains(cleanQuery, ignoreCase = true)
            }
        }
        return remoteEntries.mapNotNull { item ->
            if (!showHidden && isHiddenPathOrName(item.name, item.path)) {
                return@mapNotNull null
            }
            remoteItemToBrowserEntry(item, storage, remoteId)
        }
    }

    private suspend fun searchRemoteDirectoryTree(
        storage: StorageVolumeInfo,
        remoteId: String,
        startRelPath: String,
        cleanQuery: String,
        showHidden: Boolean
    ): List<BrowserEntry> {
        val cleanStart = startRelPath.trim('/')
        val queue = ArrayDeque<Pair<String, Int>>()
        val visited = HashSet<String>()
        val results = mutableListOf<BrowserEntry>()
        val seenIds = HashSet<String>()
        queue.add(cleanStart to 0)

        while (queue.isNotEmpty() && visited.size < 35 && results.size < 150) {
            currentCoroutineContext().ensureActive()
            val (dirRel, depth) = queue.removeFirst()
            if (!visited.add(dirRel)) continue
            val children = remoteRepository.listSafChildrenSync("$remoteId:$dirRel")
            for (item in children) {
                if (!showHidden && LocalStorageEngine.isHiddenOrSystemEntry(item.name)) {
                    continue
                }
                if (item.name.contains(cleanQuery, ignoreCase = true) && seenIds.add(item.documentId)) {
                    results.add(remoteItemToBrowserEntry(item, storage, remoteId))
                }
                if (item.isDirectory && depth < 4 && visited.size < 35) {
                    val childRel = item.path.trim('/')
                    if (childRel.isNotEmpty() && childRel !in visited) {
                        queue.add(childRel to (depth + 1))
                    }
                }
            }
        }

        val prefix = "$cleanStart/"
        val indexedMatches = remoteRepository.searchSafDocumentsSync(remoteId, cleanQuery)
        for (item in indexedMatches) {
            val itemPath = item.path.replace('\\', '/').trim('/')
            val relSuffix = itemPath.removePrefix(prefix)
            val underSubdir = itemPath.startsWith(prefix, ignoreCase = false) && relSuffix.isNotEmpty()
            if (!underSubdir) continue
            if (!showHidden && isHiddenPathOrName(item.name, relSuffix)) continue
            if (seenIds.add(item.documentId)) {
                results.add(remoteItemToBrowserEntry(item, storage, remoteId))
            }
        }
        return results
    }

    private fun remoteItemToBrowserEntry(
        item: com.example.model.RemoteFileItem,
        storage: StorageVolumeInfo,
        remoteId: String
    ): BrowserEntry {
        val ext = if (item.isDirectory) "" else item.name.substringAfterLast('.', "").lowercase(Locale.US)
        return BrowserEntry(
            id = item.documentId,
            name = item.name,
            path = item.path,
            isDirectory = item.isDirectory,
            sizeBytes = item.sizeBytes,
            createdAtMs = item.lastModifiedMs,
            lastModifiedMs = item.lastModifiedMs,
            lastAccessedMs = item.lastModifiedMs,
            mimeType = if (item.isDirectory) DocumentsContract.Document.MIME_TYPE_DIR else item.mimeType,
            extension = ext,
            storageId = storage.id,
            storageKind = StorageKind.REMOTE,
            remoteId = remoteId,
            childCount = null
        )
    }

    private suspend fun searchSafTreeRecursive(
        treeUri: String,
        startDocId: String?,
        storageId: String,
        cleanQuery: String,
        showHidden: Boolean
    ): List<BrowserEntry> {
        val queue = ArrayDeque<Pair<String?, Int>>()
        val visited = HashSet<String>()
        val results = mutableListOf<BrowserEntry>()
        queue.add(startDocId to 0)

        while (queue.isNotEmpty() && visited.size < 60 && results.size < 150) {
            currentCoroutineContext().ensureActive()
            val (docId, depth) = queue.removeFirst()
            val visitKey = docId ?: "__root__"
            if (!visited.add(visitKey)) continue
            val children = SafDriveBridge.listTreeChildren(context, treeUri, docId, storageId)
            for (child in children) {
                if (!showHidden && LocalStorageEngine.isHiddenOrSystemEntry(child.name)) continue
                if (child.name.contains(cleanQuery, ignoreCase = true)) {
                    results.add(child)
                }
                if (child.isDirectory && depth < 6 && visited.size < 60) {
                    queue.add(child.path to (depth + 1))
                }
            }
        }
        return results
    }

    suspend fun loadEntries(
        location: BrowserLocation,
        sortConfig: SortConfig,
        showHidden: Boolean = false
    ): List<BrowserEntry> = withContext(Dispatchers.IO) {
        when (location) {
            is BrowserLocation.Home -> emptyList()
            is BrowserLocation.Category -> {
                val raw = localEngine.scanCategoryInternal(location.shortcut)
                sortEntries(
                    raw,
                    sortConfig,
                    foldersFirst = location.shortcut == com.example.model.ShortcutType.TRASH
                )
            }
            is BrowserLocation.Directory -> {
                val raw = when (location.storage.kind) {
                    StorageKind.INTERNAL, StorageKind.EXTERNAL -> {
                        localEngine.listDirectory(location.storage, location.relativePath, showHidden)
                    }
                    StorageKind.SAF_TREE -> {
                        val treeUri = location.storage.treeUri ?: return@withContext emptyList()
                        val parentDocId = location.safTrail.lastOrNull()?.first
                            ?: location.relativePath.takeIf { it.isNotBlank() }
                        SafDriveBridge.listTreeChildren(
                            context = context,
                            treeUriString = treeUri,
                            parentDocumentId = parentDocId,
                            storageId = location.storage.id
                        ).let { list ->
                            if (showHidden) list
                            else list.filterNot { LocalStorageEngine.isHiddenOrSystemEntry(it.name) }
                        }
                    }
                    StorageKind.REMOTE -> {
                        val remoteId = location.storage.remoteId ?: return@withContext emptyList()
                        val docId = "$remoteId:${location.relativePath.trim('/')}"
                        remoteRepository.listSafChildrenSync(docId).mapNotNull { item ->
                            if (!showHidden && LocalStorageEngine.isHiddenOrSystemEntry(item.name)) {
                                return@mapNotNull null
                            }
                            val ext = if (item.isDirectory) "" else item.name.substringAfterLast('.', "").lowercase(Locale.US)
                            BrowserEntry(
                                id = item.documentId,
                                name = item.name,
                                path = item.path,
                                isDirectory = item.isDirectory,
                                sizeBytes = item.sizeBytes,
                                createdAtMs = item.lastModifiedMs,
                                lastModifiedMs = item.lastModifiedMs,
                                lastAccessedMs = item.lastModifiedMs,
                                mimeType = if (item.isDirectory) DocumentsContract.Document.MIME_TYPE_DIR else item.mimeType,
                                extension = ext,
                                storageId = location.storage.id,
                                storageKind = StorageKind.REMOTE,
                                remoteId = remoteId,
                                childCount = null
                            )
                        }
                    }
                }
                sortEntries(raw, sortConfig, foldersFirst = true)
            }
        }.filterNot { it.isSystemUtilityFile }
    }

    private fun isHiddenPathOrName(name: String, path: String): Boolean {
        if (LocalStorageEngine.isHiddenOrSystemEntry(name)) return true
        return path.split('/').any { seg ->
            seg.isNotBlank() && LocalStorageEngine.isHiddenOrSystemEntry(seg)
        }
    }

    fun sortEntries(
        entries: List<BrowserEntry>,
        sortConfig: SortConfig,
        foldersFirst: Boolean
    ): List<BrowserEntry> {
        val baseComparator = when (sortConfig.field) {
            FileSortField.NAME -> compareBy<BrowserEntry> { it.name.lowercase(Locale.US) }
            FileSortField.SIZE -> compareBy<BrowserEntry> { it.sizeBytes }.thenBy { it.name.lowercase(Locale.US) }
            FileSortField.CREATED -> compareBy<BrowserEntry> { it.createdAtMs }.thenBy { it.name.lowercase(Locale.US) }
        }
        val orderedComparator = if (sortConfig.ascending) baseComparator else baseComparator.reversed()
        return if (foldersFirst) {
            entries.sortedWith(compareByDescending<BrowserEntry> { it.isDirectory }.then(orderedComparator))
        } else {
            entries.sortedWith(orderedComparator)
        }
    }

    suspend fun createFolder(
        location: BrowserLocation.Directory,
        folderName: String
    ): Result<Unit> = withContext(Dispatchers.IO) {
        runCatching {
            val clean = LocalStorageEngine.sanitizeName(folderName)
            when (location.storage.kind) {
                StorageKind.REMOTE -> {
                    val remoteId = location.storage.remoteId ?: error("Missing remote ID")
                    val parentDocId = "$remoteId:${location.relativePath.trim('/')}"
                    remoteRepository.createSafDocumentSync(
                        parentDocumentId = parentDocId,
                        mimeType = DocumentsContract.Document.MIME_TYPE_DIR,
                        displayName = clean
                    ) ?: error("Could not create folder \"$clean\"")
                }
                StorageKind.SAF_TREE -> {
                    val treeUri = location.storage.treeUri ?: error("Drive folder not linked")
                    val parentDocId = location.safTrail.lastOrNull()?.first
                        ?: location.relativePath.takeIf { it.isNotBlank() }
                    SafDriveBridge.createFolder(context, treeUri, parentDocId, clean).getOrThrow()
                }
                StorageKind.INTERNAL, StorageKind.EXTERNAL -> {
                    val dir = resolveLocalDirectory(location.storage, location.relativePath)
                    localEngine.createFolder(dir, clean).getOrThrow()
                }
            }
            Unit
        }
    }

    suspend fun renameEntry(entry: BrowserEntry, newName: String): Result<Unit> = withContext(Dispatchers.IO) {
        runCatching {
            val clean = LocalStorageEngine.sanitizeName(newName)
            when (entry.storageKind) {
                StorageKind.REMOTE -> {
                    remoteRepository.renameSafDocumentSync(entry.id, clean)
                        ?: error("Could not rename \"${entry.name}\"")
                }
                StorageKind.SAF_TREE -> {
                    val treeUri = entry.treeUri ?: error("Drive folder not linked")
                    SafDriveBridge.renameDocument(context, treeUri, entry.path, clean).getOrThrow()
                }
                StorageKind.INTERNAL, StorageKind.EXTERNAL -> {
                    localEngine.renameFile(File(entry.path), clean).getOrThrow()
                }
            }
            Unit
        }
    }

    suspend fun batchRename(
        entries: List<BrowserEntry>,
        tokens: List<RenameToken>
    ): Result<Int> = withContext(Dispatchers.IO) {
        runCatching {
            val names = buildBatchRenamePreview(entries, tokens)
            var count = 0
            entries.forEachIndexed { idx, entry ->
                val targetName = names[idx]
                if (targetName != entry.name) {
                    val res = renameEntry(entry, targetName)
                    if (res.isSuccess) count++
                }
            }
            count
        }
    }

    suspend fun deleteEntries(entries: List<BrowserEntry>): Result<Int> = withContext(Dispatchers.IO) {
        runCatching {
            var deleted = 0
            for (entry in entries) {
                val ok = when (entry.storageKind) {
                    StorageKind.REMOTE -> remoteRepository.deleteSafDocumentSync(entry.id)
                    StorageKind.SAF_TREE -> {
                        val treeUri = entry.treeUri
                        if (treeUri.isNullOrBlank()) false
                        else SafDriveBridge.deleteDocument(context, treeUri, entry.path)
                    }
                    StorageKind.INTERNAL, StorageKind.EXTERNAL -> localEngine.deleteFile(File(entry.path))
                }
                if (ok) deleted++
            }
            deleted
        }
    }

    suspend fun compressEntries(
        entries: List<BrowserEntry>,
        archiveName: String,
        targetDirectory: BrowserLocation.Directory?,
        onProgress: suspend (completed: Int, total: Int) -> Unit = { _, _ -> }
    ): Result<Int> = withContext(Dispatchers.IO) {
        try {
            if (entries.isEmpty()) error("No files selected")
            val cleanZipName = LocalStorageEngine.sanitizeName(archiveName).let {
                if (it.endsWith(".zip", ignoreCase = true)) it else "$it.zip"
            }

            val stageDir = File(context.cacheDir, "zip_stage_${System.currentTimeMillis()}").apply { mkdirs() }
            val count = try {
                val sourceFiles = mutableListOf<File>()
                for (entry in entries) {
                    currentCoroutineContext().ensureActive()
                    when (entry.storageKind) {
                        StorageKind.REMOTE -> if (!entry.isDirectory) {
                            remoteRepository.prepareLocalReadFileSync(entry.id)?.let { staged ->
                                val copyTarget = File(stageDir, entry.name)
                                staged.copyTo(copyTarget, overwrite = true)
                                sourceFiles.add(copyTarget)
                            }
                        }
                        StorageKind.SAF_TREE -> if (!entry.isDirectory && !entry.treeUri.isNullOrBlank()) {
                            SafDriveBridge.copyDocumentToLocalFile(
                                context,
                                entry.treeUri,
                                entry.path,
                                File(stageDir, entry.name)
                            )?.let { sourceFiles.add(it) }
                        }
                        StorageKind.INTERNAL, StorageKind.EXTERNAL -> {
                            val f = File(entry.path)
                            if (f.exists()) sourceFiles.add(f)
                        }
                    }
                }
                if (sourceFiles.isEmpty()) error("No readable files to compress")

                val destStorage = targetDirectory?.storage
                val destKind = destStorage?.kind ?: entries.first().storageKind
                when (destKind) {
                    StorageKind.REMOTE -> {
                        val tempZip = File(stageDir, cleanZipName)
                        val archivedCount = localEngine.createZipArchiveWithProgress(
                            sourceFiles,
                            tempZip,
                            onProgress
                        ).getOrThrow()
                        currentCoroutineContext().ensureActive()
                        val remoteId = destStorage?.remoteId ?: entries.first().remoteId ?: error("Remote not found")
                        val relDir = targetDirectory?.relativePath?.trim('/').orEmpty()
                        val targetRel = if (relDir.isEmpty()) cleanZipName else "$relDir/$cleanZipName"
                        val docId = "$remoteId:$targetRel"
                        val stagingWrite = remoteRepository.prepareLocalWriteFileSync(docId) ?: error("Cannot stage ZIP")
                        tempZip.copyTo(stagingWrite, overwrite = true)
                        remoteRepository.commitLocalWriteSync(docId, stagingWrite)
                        archivedCount
                    }
                    StorageKind.SAF_TREE -> {
                        val tempZip = File(stageDir, cleanZipName)
                        val archivedCount = localEngine.createZipArchiveWithProgress(
                            sourceFiles,
                            tempZip,
                            onProgress
                        ).getOrThrow()
                        currentCoroutineContext().ensureActive()
                        val treeUri = destStorage?.treeUri ?: entries.first().treeUri ?: error("Drive folder not linked")
                        val parentDocId = targetDirectory?.safTrail?.lastOrNull()?.first
                            ?: targetDirectory?.relativePath?.takeIf { it.isNotBlank() }
                        SafDriveBridge.uploadLocalFileToTree(
                            context,
                            treeUri,
                            parentDocId,
                            cleanZipName,
                            "application/zip",
                            tempZip
                        ).getOrThrow()
                        archivedCount
                    }
                    StorageKind.INTERNAL, StorageKind.EXTERNAL -> {
                        val outDir = if (targetDirectory != null) {
                            resolveLocalDirectory(targetDirectory.storage, targetDirectory.relativePath)
                        } else {
                            File(entries.first().path).parentFile ?: localEngine.getInternalRoot()
                        }
                        val outZip = uniqueLocalFile(outDir, cleanZipName)
                        localEngine.createZipArchiveWithProgress(
                            sourceFiles,
                            outZip,
                            onProgress
                        ).getOrThrow()
                    }
                }
            } finally {
                stageDir.deleteRecursively()
            }
            Result.success(count)
        } catch (cancelled: CancellationException) {
            throw cancelled
        } catch (error: Throwable) {
            Result.failure(error)
        }
    }

    suspend fun extractArchive(
        archiveEntry: BrowserEntry,
        currentDirectory: BrowserLocation.Directory?
    ): Result<Int> = withContext(Dispatchers.IO) {
        runCatching {
            val tempZip = when (archiveEntry.storageKind) {
                StorageKind.REMOTE -> remoteRepository.prepareLocalReadFileSync(archiveEntry.id)
                    ?: error("Could not download archive")
                StorageKind.SAF_TREE -> {
                    val treeUri = archiveEntry.treeUri ?: error("Drive folder not linked")
                    SafDriveBridge.copyDocumentToLocalFile(
                        context,
                        treeUri,
                        archiveEntry.path,
                        File(context.cacheDir, "saf_unzip_${archiveEntry.name}")
                    ) ?: error("Could not read archive")
                }
                StorageKind.INTERNAL, StorageKind.EXTERNAL -> File(archiveEntry.path)
            }
            val folderBase = archiveEntry.name.substringBeforeLast('.').ifBlank { "Extracted" }

            when {
                archiveEntry.storageKind == StorageKind.REMOTE &&
                    currentDirectory != null &&
                    currentDirectory.storage.kind == StorageKind.REMOTE -> {
                    val remoteId = currentDirectory.storage.remoteId ?: error("Remote not found")
                    val stageOut = File(context.cacheDir, "unzip_${System.currentTimeMillis()}").apply { mkdirs() }
                    try {
                        val count = localEngine.extractZipArchive(tempZip, stageOut).getOrThrow()
                        val baseRel = currentDirectory.relativePath.trim('/')
                        val destRootRel = if (baseRel.isEmpty()) folderBase else "$baseRel/$folderBase"
                        uploadLocalDirectoryToRemote(stageOut, remoteId, destRootRel)
                        count
                    } finally {
                        stageOut.deleteRecursively()
                    }
                }
                archiveEntry.storageKind == StorageKind.SAF_TREE -> {
                    val parentDir = localEngine.getInternalRoot()
                    val targetDir = uniqueLocalFile(parentDir, folderBase)
                    localEngine.extractZipArchive(tempZip, targetDir).getOrThrow()
                }
                else -> {
                    val parentDir = if (currentDirectory != null &&
                        (currentDirectory.storage.kind == StorageKind.INTERNAL || currentDirectory.storage.kind == StorageKind.EXTERNAL)
                    ) {
                        resolveLocalDirectory(currentDirectory.storage, currentDirectory.relativePath)
                    } else {
                        File(archiveEntry.path).parentFile ?: localEngine.getInternalRoot()
                    }
                    val targetDir = uniqueLocalFile(parentDir, folderBase)
                    localEngine.extractZipArchive(tempZip, targetDir).getOrThrow()
                }
            }
        }
    }

    suspend fun transferEntries(
        entries: List<BrowserEntry>,
        destination: BrowserLocation.Directory,
        isMove: Boolean,
        onProgress: suspend (completed: Int, total: Int) -> Unit = { _, _ -> }
    ): Result<Int> = withContext(Dispatchers.IO) {
        try {
            var count = 0
            val dstKind = destination.storage.kind
            for (index in entries.indices) {
                currentCoroutineContext().ensureActive()
                val entry = entries[index]
                val srcKind = entry.storageKind
                val ok = when {
                    srcKind.isLocal() && dstKind.isLocal() -> {
                        val destDir = resolveLocalDirectory(destination.storage, destination.relativePath)
                        val res = if (isMove) {
                            localEngine.moveFile(File(entry.path), destDir)
                        } else {
                            localEngine.copyFile(File(entry.path), destDir)
                        }
                        res.isSuccess
                    }
                    srcKind == StorageKind.REMOTE && dstKind == StorageKind.REMOTE -> {
                        val targetRemoteId = destination.storage.remoteId
                        if (targetRemoteId == null) {
                            onProgress(index + 1, entries.size)
                            continue
                        }
                        val targetParentDocId = "$targetRemoteId:${destination.relativePath.trim('/')}"
                        if (isMove) {
                            val srcRel = entry.path.trim('/')
                            val srcParentRel = srcRel.substringBeforeLast('/', "")
                            val srcParentDocId = "${entry.remoteId}:$srcParentRel"
                            remoteRepository.moveSafDocumentSync(entry.id, srcParentDocId, targetParentDocId) != null
                        } else {
                            remoteRepository.copySafDocumentSync(entry.id, targetParentDocId) != null
                        }
                    }
                    srcKind.isLocal() && dstKind == StorageKind.REMOTE -> {
                        val targetRemoteId = destination.storage.remoteId
                        if (targetRemoteId == null) {
                            onProgress(index + 1, entries.size)
                            continue
                        }
                        val baseRel = destination.relativePath.trim('/')
                        val destRel = if (baseRel.isEmpty()) entry.name else "$baseRel/${entry.name}"
                        val localFile = File(entry.path)
                        if (localFile.isDirectory) {
                            uploadLocalDirectoryToRemote(localFile, targetRemoteId, destRel)
                        } else {
                            val docId = "$targetRemoteId:$destRel"
                            val staged = remoteRepository.prepareLocalWriteFileSync(docId)
                            if (staged != null && localFile.exists()) {
                                localFile.copyTo(staged, overwrite = true)
                                remoteRepository.commitLocalWriteSync(docId, staged)
                            }
                        }
                        if (isMove) localEngine.deleteFile(localFile)
                        true
                    }
                    srcKind == StorageKind.REMOTE && dstKind.isLocal() -> {
                        val destDir = resolveLocalDirectory(destination.storage, destination.relativePath)
                        if (entry.isDirectory) {
                            val localSubDir = uniqueLocalFile(destDir, entry.name).apply { mkdirs() }
                            downloadRemoteDirectoryToLocal(entry.id, localSubDir)
                            if (isMove) remoteRepository.deleteSafDocumentSync(entry.id)
                            true
                        } else {
                            val downloaded = remoteRepository.prepareLocalReadFileSync(entry.id)
                            if (downloaded != null && downloaded.exists()) {
                                val target = uniqueLocalFile(destDir, entry.name)
                                downloaded.copyTo(target, overwrite = true)
                                if (isMove) remoteRepository.deleteSafDocumentSync(entry.id)
                                true
                            } else false
                        }
                    }
                    dstKind == StorageKind.SAF_TREE -> {
                        val treeUri = destination.storage.treeUri
                        if (treeUri == null) {
                            onProgress(index + 1, entries.size)
                            continue
                        }
                        val parentDocId = destination.safTrail.lastOrNull()?.first
                            ?: destination.relativePath.takeIf { it.isNotBlank() }
                        if (entry.isDirectory) {
                            false
                        } else {
                            val localSrc = materializeEntryToTempFile(entry)
                            if (localSrc == null) {
                                onProgress(index + 1, entries.size)
                                continue
                            }
                            SafDriveBridge.uploadLocalFileToTree(
                                context,
                                treeUri,
                                parentDocId,
                                entry.name,
                                entry.mimeType,
                                localSrc
                            ).isSuccess.also { success ->
                                if (success && isMove) {
                                    deleteEntries(listOf(entry))
                                }
                            }
                        }
                    }
                    srcKind == StorageKind.SAF_TREE && dstKind.isLocal() -> {
                        if (entry.isDirectory) {
                            false
                        } else {
                            val destDir = resolveLocalDirectory(destination.storage, destination.relativePath)
                            val target = uniqueLocalFile(destDir, entry.name)
                            val treeUri = entry.treeUri
                            if (treeUri == null) {
                                onProgress(index + 1, entries.size)
                                continue
                            }
                            val downloaded = SafDriveBridge.copyDocumentToLocalFile(context, treeUri, entry.path, target)
                            if (downloaded != null) {
                                if (isMove) SafDriveBridge.deleteDocument(context, treeUri, entry.path)
                                true
                            } else false
                        }
                    }
                    else -> false
                }
                if (ok) count++
                onProgress(index + 1, entries.size)
            }
            Result.success(count)
        } catch (cancelled: CancellationException) {
            throw cancelled
        } catch (error: Exception) {
            Result.failure(error)
        }
    }

    private fun StorageKind.isLocal(): Boolean =
        this == StorageKind.INTERNAL || this == StorageKind.EXTERNAL

    private fun materializeEntryToTempFile(entry: BrowserEntry): File? {
        return when (entry.storageKind) {
            StorageKind.INTERNAL, StorageKind.EXTERNAL -> File(entry.path).takeIf { it.exists() && it.isFile }
            StorageKind.REMOTE -> remoteRepository.prepareLocalReadFileSync(entry.id)
            StorageKind.SAF_TREE -> {
                val treeUri = entry.treeUri ?: return null
                SafDriveBridge.copyDocumentToLocalFile(
                    context,
                    treeUri,
                    entry.path,
                    File(context.cacheDir, "saf_xfer_${entry.name}")
                )
            }
        }
    }

    suspend fun prepareShareUris(entries: List<BrowserEntry>): Result<List<Uri>> = withContext(Dispatchers.IO) {
        runCatching {
            val authority = "${context.packageName}.fileprovider"
            val uris = mutableListOf<Uri>()
            for (entry in entries) {
                if (entry.isDirectory) continue
                val file = when (entry.storageKind) {
                    StorageKind.REMOTE -> remoteRepository.prepareLocalReadFileSync(entry.id)
                    StorageKind.SAF_TREE -> {
                        val treeUri = entry.treeUri ?: continue
                        SafDriveBridge.copyDocumentToLocalFile(
                            context,
                            treeUri,
                            entry.path,
                            File(context.cacheDir, "share_stage/${LocalStorageEngine.sanitizeName(entry.name)}")
                        )
                    }
                    StorageKind.INTERNAL, StorageKind.EXTERNAL -> File(entry.path)
                }
                if (file != null && file.exists() && file.isFile) {
                    val shareFile = ensureShareableFile(file, entry.name)
                    uris.add(FileProvider.getUriForFile(context, authority, shareFile))
                }
            }
            if (uris.isEmpty()) error("No shareable files selected")
            uris
        }
    }

    suspend fun prepareZipShareUri(
        entries: List<BrowserEntry>,
        onProgress: suspend (completed: Int, total: Int) -> Unit = { _, _ -> }
    ): Result<Uri> = withContext(Dispatchers.IO) {
        if (entries.isEmpty()) return@withContext Result.failure(IllegalArgumentException("No items selected"))
        val stageRoot = File(context.cacheDir, "zip_share_stage_${System.currentTimeMillis()}").apply { mkdirs() }
        val shareDir = File(context.cacheDir, "share_stage").apply { mkdirs() }
        val rawZipName = if (entries.size == 1) {
            "${LocalStorageEngine.sanitizeName(entries.first().name)}.zip"
        } else {
            "Share_${entries.size}_items.zip"
        }
        val destZip = uniqueLocalFile(shareDir, rawZipName)

        try {
            onProgress(0, entries.size.coerceAtLeast(1))
            val sourceFiles = mutableListOf<File>()
            for (entry in entries) {
                currentCoroutineContext().ensureActive()
                when (entry.storageKind) {
                    StorageKind.INTERNAL, StorageKind.EXTERNAL -> {
                        val file = File(entry.path)
                        if (file.exists()) {
                            sourceFiles.add(file)
                        }
                    }
                    StorageKind.REMOTE -> {
                        if (entry.isDirectory) {
                            val subDir = uniqueLocalFile(stageRoot, LocalStorageEngine.sanitizeName(entry.name)).apply {
                                mkdirs()
                            }
                            downloadRemoteDirectoryToLocal(entry.id, subDir)
                            sourceFiles.add(subDir)
                        } else {
                            remoteRepository.prepareLocalReadFileSync(entry.id)?.let { downloaded ->
                                val target = uniqueLocalFile(stageRoot, LocalStorageEngine.sanitizeName(entry.name))
                                downloaded.copyTo(target, overwrite = true)
                                sourceFiles.add(target)
                            }
                        }
                    }
                    StorageKind.SAF_TREE -> {
                        val treeUri = entry.treeUri ?: continue
                        if (!entry.isDirectory) {
                            val target = uniqueLocalFile(stageRoot, LocalStorageEngine.sanitizeName(entry.name))
                            SafDriveBridge.copyDocumentToLocalFile(context, treeUri, entry.path, target)?.let {
                                sourceFiles.add(it)
                            }
                        }
                    }
                }
            }
            if (sourceFiles.isEmpty()) error("No readable files or folders found to share")
            localEngine.createZipArchiveWithProgress(
                sources = sourceFiles,
                destZip = destZip,
                onProgress = onProgress
            ).getOrThrow()
            currentCoroutineContext().ensureActive()
            val authority = "${context.packageName}.fileprovider"
            Result.success(FileProvider.getUriForFile(context, authority, destZip))
        } catch (cancelled: CancellationException) {
            destZip.delete()
            throw cancelled
        } catch (error: Throwable) {
            destZip.delete()
            Result.failure(error)
        } finally {
            stageRoot.deleteRecursively()
        }
    }

    private fun ensureShareableFile(file: File, name: String): File {
        val extRoot = runCatching { localEngine.getInternalRoot().canonicalPath }.getOrNull()
        val filesRoot = context.filesDir.canonicalPath
        val cacheRoot = context.cacheDir.canonicalPath
        val fileCanon = runCatching { file.canonicalPath }.getOrDefault(file.absolutePath)
        if (fileCanon.startsWith(filesRoot) ||
            fileCanon.startsWith(cacheRoot) ||
            (extRoot != null && fileCanon.startsWith(extRoot)) ||
            fileCanon.startsWith("/storage/")
        ) {
            return file
        }
        val shareDir = File(context.cacheDir, "share_stage").apply { mkdirs() }
        val staged = File(shareDir, LocalStorageEngine.sanitizeName(name))
        file.copyTo(staged, overwrite = true)
        return staged
    }

    data class IncomingShareItem(
        val uri: Uri? = null,
        val textPayload: String? = null,
        val displayName: String,
        val mimeType: String
    )

    suspend fun importSharedItems(
        items: List<IncomingShareItem>,
        destination: BrowserLocation.Directory
    ): Result<Int> = withContext(Dispatchers.IO) {
        runCatching {
            if (items.isEmpty()) error("No files found to save")
            var saved = 0
            val stageDir = File(context.cacheDir, "incoming_share_${System.currentTimeMillis()}").apply { mkdirs() }
            try {
                for (item in items) {
                    val safeName = LocalStorageEngine.sanitizeName(item.displayName)
                    val staged = File(stageDir, safeName)
                    val copiedBytes = when {
                        item.uri != null -> {
                            val input = if (item.uri.scheme == android.content.ContentResolver.SCHEME_FILE && !item.uri.path.isNullOrBlank()) {
                                File(item.uri.path!!).takeIf { it.exists() && it.isFile }?.inputStream()
                            } else {
                                null
                            } ?: context.contentResolver.openInputStream(item.uri)
                                ?: error("Cannot read ${item.displayName}")
                            input.use { src ->
                                staged.outputStream().use { out ->
                                    src.copyTo(out)
                                }
                            }
                            true
                        }
                        item.textPayload != null -> {
                            staged.writeText(item.textPayload)
                            true
                        }
                        else -> false
                    }
                    if (!copiedBytes || !staged.exists()) continue

                    when (destination.storage.kind) {
                        StorageKind.INTERNAL, StorageKind.EXTERNAL -> {
                            val destDir = resolveLocalDirectory(destination.storage, destination.relativePath)
                            destDir.mkdirs()
                            val target = uniqueLocalFile(destDir, safeName)
                            staged.copyTo(target, overwrite = true)
                            saved++
                        }
                        StorageKind.REMOTE -> {
                            val remoteId = destination.storage.remoteId ?: error("Remote not found")
                            val relDir = destination.relativePath.trim('/')
                            val targetRel = if (relDir.isEmpty()) safeName else "$relDir/$safeName"
                            val docId = "$remoteId:$targetRel"
                            val writeFile = remoteRepository.prepareLocalWriteFileSync(docId)
                                ?: error("Cannot prepare write to ${destination.storage.name}")
                            staged.copyTo(writeFile, overwrite = true)
                            remoteRepository.commitLocalWriteSync(docId, writeFile)
                            saved++
                        }
                        StorageKind.SAF_TREE -> {
                            val treeUri = destination.storage.treeUri ?: error("Drive folder not linked")
                            val parentDocId = destination.safTrail.lastOrNull()?.first
                                ?: destination.relativePath.takeIf { it.isNotBlank() }
                            SafDriveBridge.uploadLocalFileToTree(
                                context = context,
                                treeUriString = treeUri,
                                parentDocId = parentDocId,
                                fileName = safeName,
                                mimeType = item.mimeType.ifBlank { "*/*" },
                                srcFile = staged
                            ).getOrThrow()
                            saved++
                        }
                    }
                }
            } finally {
                stageDir.deleteRecursively()
            }
            if (saved == 0) error("No files were saved")
            saved
        }
    }

    private suspend fun uploadLocalDirectoryToRemote(localDir: File, remoteId: String, remoteRel: String) {
        currentCoroutineContext().ensureActive()
        val parentRel = remoteRel.substringBeforeLast('/', "")
        val dirName = remoteRel.substringAfterLast('/')
        remoteRepository.createSafDocumentSync(
            parentDocumentId = "$remoteId:$parentRel",
            mimeType = DocumentsContract.Document.MIME_TYPE_DIR,
            displayName = dirName
        )
        localDir.listFiles()?.forEach { child ->
            currentCoroutineContext().ensureActive()
            val childRel = "$remoteRel/${child.name}"
            if (child.isDirectory) {
                uploadLocalDirectoryToRemote(child, remoteId, childRel)
            } else if (child.isFile) {
                val docId = "$remoteId:$childRel"
                val staged = remoteRepository.prepareLocalWriteFileSync(docId)
                if (staged != null) {
                    child.copyTo(staged, overwrite = true)
                    remoteRepository.commitLocalWriteSync(docId, staged)
                }
            }
        }
    }

    private suspend fun downloadRemoteDirectoryToLocal(remoteDirDocId: String, localDestDir: File) {
        currentCoroutineContext().ensureActive()
        val children = remoteRepository.listSafChildrenSync(remoteDirDocId)
        for (child in children) {
            currentCoroutineContext().ensureActive()
            if (child.isDirectory) {
                val sub = File(localDestDir, child.name).apply { mkdirs() }
                downloadRemoteDirectoryToLocal(child.documentId, sub)
            } else {
                remoteRepository.prepareLocalReadFileSync(child.documentId)?.let { staged ->
                    staged.copyTo(File(localDestDir, child.name), overwrite = true)
                }
            }
        }
    }

    private fun resolveLocalDirectory(storage: StorageVolumeInfo, relativePath: String): File {
        val root = File(storage.rootPath)
        val clean = relativePath.trim('/')
        return if (clean.isEmpty()) root else File(root, clean)
    }

    private fun uniqueLocalFile(dir: File, name: String): File {
        var candidate = File(dir, name)
        if (!candidate.exists()) return candidate
        val dot = name.lastIndexOf('.')
        val base = if (dot > 0) name.substring(0, dot) else name
        val ext = if (dot > 0) name.substring(dot) else ""
        var i = 2
        while (candidate.exists()) {
            candidate = File(dir, "$base ($i)$ext")
            i++
        }
        return candidate
    }

    companion object {
        fun buildBatchRenamePreview(
            entries: List<BrowserEntry>,
            tokens: List<RenameToken>
        ): List<String> {
            val effectiveTokens = tokens.ifEmpty { listOf(RenameToken.OriginalName) }
            val dateFmt = SimpleDateFormat("yyyy-MM-dd", Locale.US)
            val used = HashSet<String>()

            return entries.mapIndexed { idx, entry ->
                val baseOrig = if (entry.isDirectory || entry.extension.isBlank()) {
                    entry.name
                } else {
                    entry.name.substringBeforeLast('.')
                }
                val parentFolder = entry.path.trimEnd('/')
                    .substringBeforeLast('/', "")
                    .substringAfterLast('/', "Files")
                    .ifBlank { "Files" }
                val dateStr = dateFmt.format(
                    Date(
                        entry.createdAtMs.takeIf { it > 0L }
                            ?: entry.lastModifiedMs.takeIf { it > 0L }
                            ?: System.currentTimeMillis()
                    )
                )

                val built = buildString {
                    for (token in effectiveTokens) {
                        when (token) {
                            is RenameToken.OriginalName -> append(baseOrig)
                            is RenameToken.Counter -> {
                                val num = token.startAt + idx
                                append(num.toString().padStart(token.padding.coerceIn(1, 5), '0'))
                            }
                            is RenameToken.CreatedDate -> append(dateStr)
                            is RenameToken.FolderName -> append(parentFolder)
                            is RenameToken.FileSize -> append(formatCompactBytes(entry.sizeBytes))
                            is RenameToken.CustomText -> append(token.text)
                        }
                    }
                }.trim()
                    .replace('/', '_')
                    .replace('\\', '_')
                    .ifBlank { baseOrig }

                val withExt = if (!entry.isDirectory && entry.extension.isNotBlank()) {
                    "$built.${entry.extension}"
                } else {
                    built
                }
                if (used.add(withExt.lowercase(Locale.US))) {
                    withExt
                } else {
                    var n = 2
                    val dot = withExt.lastIndexOf('.')
                    val b = if (dot > 0 && !entry.isDirectory) withExt.substring(0, dot) else withExt
                    val e = if (dot > 0 && !entry.isDirectory) withExt.substring(dot) else ""
                    var candidate = "$b ($n)$e"
                    while (!used.add(candidate.lowercase(Locale.US))) {
                        n++
                        candidate = "$b ($n)$e"
                    }
                    candidate
                }
            }
        }

        fun formatCompactBytes(bytes: Long): String {
            if (bytes < 1024L) return "${bytes}B"
            val kb = bytes / 1024.0
            if (kb < 1024.0) return "${kb.toInt()}KB"
            val mb = kb / 1024.0
            if (mb < 1024.0) return String.format(Locale.US, "%.1fMB", mb)
            val gb = mb / 1024.0
            return String.format(Locale.US, "%.1fGB", gb)
        }
    }
}
