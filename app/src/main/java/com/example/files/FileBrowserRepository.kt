package com.example.files

import android.content.Context
import android.net.Uri
import android.provider.DocumentsContract
import androidx.core.content.FileProvider
import com.example.data.RemoteRepository
import com.example.model.BrowserEntry
import com.example.model.BrowserLocation
import com.example.model.FileSortField
import com.example.model.MountedRemote
import com.example.model.RenameToken
import com.example.model.ShortcutType
import com.example.model.SortConfig
import com.example.model.StorageKind
import com.example.model.StorageVolumeInfo
import kotlinx.coroutines.Dispatchers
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

    fun listStorages(mountedRemotes: List<MountedRemote>): List<StorageVolumeInfo> {
        val local = localEngine.listLocalStorages()
        val remotes = mountedRemotes
            .filter { it.isMounted }
            .map { remote ->
                StorageVolumeInfo(
                    id = "remote:${remote.id}",
                    name = remote.volumeName,
                    kind = StorageKind.REMOTE,
                    rootPath = "${remote.id}:",
                    remoteId = remote.id,
                    providerId = remote.providerId,
                    freeBytes = if (remote.totalBytes != null && remote.usedBytes != null) {
                        (remote.totalBytes - remote.usedBytes).coerceAtLeast(0L)
                    } else null,
                    totalBytes = remote.totalBytes
                )
            }
        return local + remotes
    }

    suspend fun loadEntries(
        location: BrowserLocation,
        sortConfig: SortConfig
    ): List<BrowserEntry> = withContext(Dispatchers.IO) {
        when (location) {
            is BrowserLocation.Home -> emptyList()
            is BrowserLocation.Category -> {
                val raw = localEngine.scanCategoryInternal(location.shortcut)
                sortEntries(raw, sortConfig, foldersFirst = false)
            }
            is BrowserLocation.Directory -> {
                val raw = when (location.storage.kind) {
                    StorageKind.INTERNAL, StorageKind.EXTERNAL -> {
                        localEngine.listDirectory(location.storage, location.relativePath)
                    }
                    StorageKind.REMOTE -> {
                        val remoteId = location.storage.remoteId ?: return@withContext emptyList()
                        val docId = "$remoteId:${location.relativePath.trim('/')}"
                        remoteRepository.listSafChildrenSync(docId).map { item ->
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
            if (location.storage.kind == StorageKind.REMOTE) {
                val remoteId = location.storage.remoteId ?: error("Missing remote ID")
                val parentDocId = "$remoteId:${location.relativePath.trim('/')}"
                remoteRepository.createSafDocumentSync(
                    parentDocumentId = parentDocId,
                    mimeType = DocumentsContract.Document.MIME_TYPE_DIR,
                    displayName = clean
                ) ?: error("Could not create folder \"$clean\"")
            } else {
                val dir = resolveLocalDirectory(location.storage, location.relativePath)
                localEngine.createFolder(dir, clean).getOrThrow()
            }
            Unit
        }
    }

    suspend fun renameEntry(entry: BrowserEntry, newName: String): Result<Unit> = withContext(Dispatchers.IO) {
        runCatching {
            val clean = LocalStorageEngine.sanitizeName(newName)
            if (entry.storageKind == StorageKind.REMOTE) {
                remoteRepository.renameSafDocumentSync(entry.id, clean)
                    ?: error("Could not rename \"${entry.name}\"")
            } else {
                localEngine.renameFile(File(entry.path), clean).getOrThrow()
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
                val ok = if (entry.storageKind == StorageKind.REMOTE) {
                    remoteRepository.deleteSafDocumentSync(entry.id)
                } else {
                    localEngine.deleteFile(File(entry.path))
                }
                if (ok) deleted++
            }
            deleted
        }
    }

    suspend fun compressEntries(
        entries: List<BrowserEntry>,
        archiveName: String,
        targetDirectory: BrowserLocation.Directory?
    ): Result<Int> = withContext(Dispatchers.IO) {
        runCatching {
            if (entries.isEmpty()) error("No files selected")
            val cleanZipName = LocalStorageEngine.sanitizeName(archiveName).let {
                if (it.endsWith(".zip", ignoreCase = true)) it else "$it.zip"
            }

            val stageDir = File(context.cacheDir, "zip_stage_${System.currentTimeMillis()}").apply { mkdirs() }
            try {
                val sourceFiles = mutableListOf<File>()
                for (entry in entries) {
                    if (entry.storageKind == StorageKind.REMOTE) {
                        if (!entry.isDirectory) {
                            remoteRepository.prepareLocalReadFileSync(entry.id)?.let { staged ->
                                val copyTarget = File(stageDir, entry.name)
                                staged.copyTo(copyTarget, overwrite = true)
                                sourceFiles.add(copyTarget)
                            }
                        }
                    } else {
                        val f = File(entry.path)
                        if (f.exists()) sourceFiles.add(f)
                    }
                }
                if (sourceFiles.isEmpty()) error("No readable files to compress")

                val destStorage = targetDirectory?.storage
                val destKind = destStorage?.kind ?: entries.first().storageKind
                if (destKind == StorageKind.REMOTE) {
                    val tempZip = File(stageDir, cleanZipName)
                    val count = localEngine.createZipArchive(sourceFiles, tempZip).getOrThrow()
                    val remoteId = destStorage?.remoteId ?: entries.first().remoteId ?: error("Remote not found")
                    val relDir = targetDirectory?.relativePath?.trim('/').orEmpty()
                    val targetRel = if (relDir.isEmpty()) cleanZipName else "$relDir/$cleanZipName"
                    val docId = "$remoteId:$targetRel"
                    val stagingWrite = remoteRepository.prepareLocalWriteFileSync(docId) ?: error("Cannot stage ZIP")
                    tempZip.copyTo(stagingWrite, overwrite = true)
                    remoteRepository.commitLocalWriteSync(docId, stagingWrite)
                    count
                } else {
                    val outDir = if (targetDirectory != null) {
                        resolveLocalDirectory(targetDirectory.storage, targetDirectory.relativePath)
                    } else {
                        File(entries.first().path).parentFile ?: localEngine.getInternalRoot()
                    }
                    val outZip = uniqueLocalFile(outDir, cleanZipName)
                    localEngine.createZipArchive(sourceFiles, outZip).getOrThrow()
                }
            } finally {
                stageDir.deleteRecursively()
            }
        }
    }

    suspend fun extractArchive(
        archiveEntry: BrowserEntry,
        currentDirectory: BrowserLocation.Directory?
    ): Result<Int> = withContext(Dispatchers.IO) {
        runCatching {
            val zipFile = if (archiveEntry.storageKind == StorageKind.REMOTE) {
                remoteRepository.prepareLocalReadFileSync(archiveEntry.id)
                    ?: error("Could not download archive")
            } else {
                File(archiveEntry.path)
            }
            val folderBase = archiveEntry.name.substringBeforeLast('.').ifBlank { "Extracted" }

            if (archiveEntry.storageKind == StorageKind.REMOTE && currentDirectory != null && currentDirectory.storage.kind == StorageKind.REMOTE) {
                val remoteId = currentDirectory.storage.remoteId ?: error("Remote not found")
                val stageOut = File(context.cacheDir, "unzip_${System.currentTimeMillis()}").apply { mkdirs() }
                try {
                    val count = localEngine.extractZipArchive(zipFile, stageOut).getOrThrow()
                    val baseRel = currentDirectory.relativePath.trim('/')
                    val destRootRel = if (baseRel.isEmpty()) folderBase else "$baseRel/$folderBase"
                    uploadLocalDirectoryToRemote(stageOut, remoteId, destRootRel)
                    count
                } finally {
                    stageOut.deleteRecursively()
                }
            } else {
                val parentDir = if (currentDirectory != null && currentDirectory.storage.kind != StorageKind.REMOTE) {
                    resolveLocalDirectory(currentDirectory.storage, currentDirectory.relativePath)
                } else {
                    File(archiveEntry.path).parentFile ?: localEngine.getInternalRoot()
                }
                val targetDir = uniqueLocalFile(parentDir, folderBase)
                localEngine.extractZipArchive(zipFile, targetDir).getOrThrow()
            }
        }
    }

    suspend fun transferEntries(
        entries: List<BrowserEntry>,
        destination: BrowserLocation.Directory,
        isMove: Boolean
    ): Result<Int> = withContext(Dispatchers.IO) {
        runCatching {
            var count = 0
            val dstIsRemote = destination.storage.kind == StorageKind.REMOTE
            for (entry in entries) {
                val srcIsRemote = entry.storageKind == StorageKind.REMOTE
                val ok = when {
                    !srcIsRemote && !dstIsRemote -> {
                        val destDir = resolveLocalDirectory(destination.storage, destination.relativePath)
                        val res = if (isMove) {
                            localEngine.moveFile(File(entry.path), destDir)
                        } else {
                            localEngine.copyFile(File(entry.path), destDir)
                        }
                        res.isSuccess
                    }
                    srcIsRemote && dstIsRemote -> {
                        val targetRemoteId = destination.storage.remoteId ?: continue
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
                    !srcIsRemote && dstIsRemote -> {
                        val targetRemoteId = destination.storage.remoteId ?: continue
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
                    else -> {
                        // remote -> local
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
                }
                if (ok) count++
            }
            count
        }
    }

    suspend fun prepareShareUris(entries: List<BrowserEntry>): Result<List<Uri>> = withContext(Dispatchers.IO) {
        runCatching {
            val authority = "${context.packageName}.fileprovider"
            val uris = mutableListOf<Uri>()
            for (entry in entries) {
                if (entry.isDirectory) continue
                val file = if (entry.storageKind == StorageKind.REMOTE) {
                    remoteRepository.prepareLocalReadFileSync(entry.id)
                } else {
                    File(entry.path)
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

    private fun uploadLocalDirectoryToRemote(localDir: File, remoteId: String, remoteRel: String) {
        val parentRel = remoteRel.substringBeforeLast('/', "")
        val dirName = remoteRel.substringAfterLast('/')
        remoteRepository.createSafDocumentSync(
            parentDocumentId = "$remoteId:$parentRel",
            mimeType = DocumentsContract.Document.MIME_TYPE_DIR,
            displayName = dirName
        )
        localDir.listFiles()?.forEach { child ->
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

    private fun downloadRemoteDirectoryToLocal(remoteDirDocId: String, localDestDir: File) {
        val children = remoteRepository.listSafChildrenSync(remoteDirDocId)
        for (child in children) {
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
                val dateStr = dateFmt.format(Date(entry.createdAtMs.takeIf { it > 0L } ?: entry.lastModifiedMs))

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
