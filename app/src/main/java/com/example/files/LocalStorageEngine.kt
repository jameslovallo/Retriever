package com.example.files

import android.content.Context
import android.os.Build
import android.os.Environment
import android.os.StatFs
import android.os.storage.StorageManager
import android.provider.DocumentsContract
import android.system.Os
import com.example.model.BrowserEntry
import com.example.model.ShortcutType
import com.example.model.StorageKind
import com.example.model.StorageVolumeInfo
import com.example.rclone.RcloneEngine
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import java.io.BufferedInputStream
import java.io.BufferedOutputStream
import java.io.File
import java.io.FileInputStream
import java.io.FileOutputStream
import java.nio.file.Files
import java.nio.file.LinkOption
import java.nio.file.attribute.BasicFileAttributes
import java.util.Locale
import java.util.zip.ZipEntry
import java.util.zip.ZipInputStream
import java.util.zip.ZipOutputStream

class LocalStorageEngine(
    private val context: Context,
    private val internalRootOverride: File? = null
) {

    fun getInternalRoot(): File {
        internalRootOverride?.let {
            it.mkdirs()
            return it
        }
        val ext = runCatching { Environment.getExternalStorageDirectory() }.getOrNull()
        return if (ext != null && ext.exists()) ext else context.filesDir
    }

    fun listLocalStorages(): List<StorageVolumeInfo> {
        val result = mutableListOf<StorageVolumeInfo>()
        val internalDir = getInternalRoot()
        val (internalFree, internalTotal) = statFsBytes(internalDir)
        val internalUsed = if (internalFree != null && internalTotal != null) {
            (internalTotal - internalFree).coerceAtLeast(0L)
        } else null
        result.add(
            StorageVolumeInfo(
                id = INTERNAL_STORAGE_ID,
                name = "Internal storage",
                kind = StorageKind.INTERNAL,
                rootPath = internalDir.absolutePath,
                usedBytes = internalUsed,
                freeBytes = internalFree,
                totalBytes = internalTotal
            )
        )

        if (internalRootOverride != null) return result

        val seenPaths = hashSetOf(internalDir.canonicalPath)

        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
            val sm = context.getSystemService(StorageManager::class.java)
            sm?.storageVolumes?.forEach { vol ->
                if (!vol.isPrimary && vol.state == Environment.MEDIA_MOUNTED) {
                    val dir = vol.directory
                    if (dir != null && dir.exists()) {
                        val canon = runCatching { dir.canonicalPath }.getOrDefault(dir.absolutePath)
                        if (seenPaths.add(canon)) {
                            val (free, total) = statFsBytes(dir)
                            val used = if (free != null && total != null) (total - free).coerceAtLeast(0L) else null
                            val label = vol.getDescription(context)?.takeIf { it.isNotBlank() }
                                ?: dir.name.ifBlank { "External storage" }
                            result.add(
                                StorageVolumeInfo(
                                    id = "ext_${canon.hashCode().toUInt()}",
                                    name = label,
                                    kind = StorageKind.EXTERNAL,
                                    rootPath = dir.absolutePath,
                                    usedBytes = used,
                                    freeBytes = free,
                                    totalBytes = total
                                )
                            )
                        }
                    }
                }
            }
        } else {
            context.getExternalFilesDirs(null).forEach { appDir ->
                if (appDir != null) {
                    val root = deriveVolumeRootFromAppDir(appDir)
                    if (root != null && root.exists()) {
                        val canon = runCatching { root.canonicalPath }.getOrDefault(root.absolutePath)
                        if (seenPaths.add(canon)) {
                            val (free, total) = statFsBytes(root)
                            val used = if (free != null && total != null) (total - free).coerceAtLeast(0L) else null
                            result.add(
                                StorageVolumeInfo(
                                    id = "ext_${canon.hashCode().toUInt()}",
                                    name = root.name.ifBlank { "SD Card" },
                                    kind = StorageKind.EXTERNAL,
                                    rootPath = root.absolutePath,
                                    usedBytes = used,
                                    freeBytes = free,
                                    totalBytes = total
                                )
                            )
                        }
                    }
                }
            }
        }

        return result
    }

    fun listDirectory(
        storage: StorageVolumeInfo,
        relativePath: String,
        showHidden: Boolean = false
    ): List<BrowserEntry> {
        val root = File(storage.rootPath)
        val cleanRel = relativePath.trim('/')
        val targetDir = if (cleanRel.isEmpty()) root else File(root, cleanRel)
        if (!targetDir.exists() || !targetDir.isDirectory) return emptyList()

        return targetDir.listFiles()
            ?.asSequence()
            ?.filter { file -> showHidden || !isHiddenOrSystemEntry(file.name, file.isHidden) }
            ?.map { file ->
                val rel = if (cleanRel.isEmpty()) file.name else "$cleanRel/${file.name}"
                fileToEntry(file = file, relPath = rel, storage = storage)
            }
            ?.toList()
            ?: emptyList()
    }

    fun searchLocalStorage(
        storage: StorageVolumeInfo,
        query: String,
        limit: Int = 120,
        showHidden: Boolean = false,
        relativePath: String = ""
    ): List<BrowserEntry> {
        val cleanQuery = query.trim()
        if (cleanQuery.isEmpty()) return emptyList()
        val root = File(storage.rootPath)
        val cleanRel = relativePath.trim('/')
        val startDir = if (cleanRel.isEmpty()) root else File(root, cleanRel)
        if (!startDir.exists() || !startDir.isDirectory) return emptyList()

        val matches = mutableListOf<BrowserEntry>()
        val visited = HashSet<String>()

        fun walk(dir: File, relPrefix: String, depth: Int) {
            if (depth > 12 || matches.size >= limit) return
            val canon = runCatching { dir.canonicalPath }.getOrDefault(dir.absolutePath)
            if (!visited.add(canon)) return
            val skipDir = runCatching {
                dir != startDir && (File(dir, ".nomedia").exists() || (!showHidden && isHiddenOrSystemEntry(dir.name, dir.isHidden)))
            }.getOrDefault(true)
            if (skipDir) return
            if (dir != startDir &&
                (relPrefix.equals("Android/data", ignoreCase = true) ||
                    relPrefix.equals("Android/obb", ignoreCase = true))
            ) {
                return
            }

            val children = runCatching { dir.listFiles() }.getOrNull() ?: return
            for (child in children) {
                if (matches.size >= limit) break
                val childName = runCatching { child.name }.getOrNull() ?: continue
                val childHidden = runCatching { child.isHidden }.getOrDefault(false)
                if (childName == ".nomedia" || (!showHidden && isHiddenOrSystemEntry(childName, childHidden))) {
                    continue
                }
                val childRel = if (relPrefix.isEmpty()) childName else "$relPrefix/$childName"
                if (childName.contains(cleanQuery, ignoreCase = true)) {
                    runCatching { fileToEntry(file = child, relPath = childRel, storage = storage) }
                        .getOrNull()
                        ?.let { matches.add(it) }
                }
                if (runCatching { child.isDirectory }.getOrDefault(false)) {
                    walk(child, childRel, depth + 1)
                }
            }
        }

        runCatching { walk(startDir, cleanRel, 0) }
        return matches
    }

    /**
     * Scans only internal storage by default and respects `.nomedia` files in directories
     * and their ancestors, sorting results by recent access descending.
     *
     * For [ShortcutType.TRASH], inspects trash directories from all common file managers
     * (including Files by Google) across all local storages and returns both folders and files
     * contained within them.
     */
    fun scanCategoryInternal(shortcut: ShortcutType, limit: Int = 500): List<BrowserEntry> {
        if (shortcut == ShortcutType.TRASH) {
            return scanTrashDirectories(limit = limit)
        }
        val internalStorage = listLocalStorages().first()
        val root = File(internalStorage.rootPath)
        if (!root.exists() || !root.isDirectory) return emptyList()

        val startDirs: List<File> = when (shortcut) {
            ShortcutType.DOWNLOADS -> {
                val dl = listOf(File(root, "Download"), File(root, "Downloads"))
                    .filter { it.exists() && it.isDirectory }
                if (dl.isNotEmpty()) dl else listOf(root)
            }
            else -> listOf(root)
        }

        val collected = mutableListOf<BrowserEntry>()
        val visited = HashSet<String>()

        fun walk(dir: File, relPrefix: String, depth: Int) {
            if (depth > 12 || collected.size >= limit * 2) return
            val canon = runCatching { dir.canonicalPath }.getOrDefault(dir.absolutePath)
            if (!visited.add(canon)) return

            // Skip hidden folders (like .thumbnails) and any folder containing .nomedia
            if (dir != root && (dir.name.startsWith(".") || File(dir, ".nomedia").exists())) {
                return
            }
            // Also skip /Android/data and /Android/obb private app caches when scanning root
            if (relPrefix.equals("Android/data", ignoreCase = true) ||
                relPrefix.equals("Android/obb", ignoreCase = true)
            ) {
                return
            }

            val children = dir.listFiles() ?: return
            for (child in children) {
                if (child.name == ".nomedia" || child.name.startsWith(".")) continue
                val childRel = if (relPrefix.isEmpty()) child.name else "$relPrefix/${child.name}"
                if (child.isDirectory) {
                    walk(child, childRel, depth + 1)
                } else if (child.isFile && matchesCategory(child, shortcut)) {
                    collected.add(fileToEntry(child, childRel, internalStorage))
                }
            }
        }

        for (start in startDirs) {
            val startRel = if (start == root) "" else start.relativeTo(root).path.replace(File.separatorChar, '/')
            if (!hasNoMediaAncestor(root, start)) {
                walk(start, startRel, 0)
            }
        }

        return collected
            .sortedByDescending { it.lastAccessedMs }
            .take(limit)
    }

    private fun scanTrashDirectories(limit: Int = 500): List<BrowserEntry> {
        val storages = listLocalStorages()
        val collected = mutableListOf<BrowserEntry>()
        val seenIds = HashSet<String>()

        for (storage in storages) {
            val root = File(storage.rootPath)
            if (!root.exists() || !root.isDirectory) continue
            val trashDirs = discoverTrashDirectories(root)

            for (trashDir in trashDirs) {
                if (collected.size >= limit * 2) break
                val contentDirs = resolveTrashContentDirectories(trashDir)
                for (contentDir in contentDirs) {
                    val children = runCatching { contentDir.listFiles() }.getOrNull() ?: continue
                    for (child in children) {
                        val name = child.name
                        if (name == ".nomedia" ||
                            com.example.model.isSystemUtilityFileName(name, child.isDirectory)
                        ) {
                            continue
                        }
                        val relPath = runCatching {
                            child.relativeTo(root).path.replace(File.separatorChar, '/')
                        }.getOrNull() ?: continue
                        val entry = fileToEntry(child, relPath, storage)
                        if (seenIds.add(entry.id)) {
                            collected.add(entry)
                        }
                    }
                }
            }
        }

        return collected
            .sortedByDescending { it.lastAccessedMs }
            .take(limit)
    }

    private fun discoverTrashDirectories(root: File): List<File> {
        val discovered = mutableListOf<File>()
        val seenCanon = HashSet<String>()

        fun addIfTrashDir(dir: File) {
            if (!dir.exists() || !dir.isDirectory) return
            val canon = runCatching { dir.canonicalPath }.getOrDefault(dir.absolutePath)
            if (seenCanon.add(canon)) {
                discovered.add(dir)
            }
        }

        // 1. Explicit well-known file manager trash paths (Google Files, Samsung My Files, Solid,
        // MiXplorer, ES File Explorer, MIUI/Xiaomi, OnePlus/ColorOS, Huawei, X-plore, FX, etc.)
        for (relPath in KNOWN_TRASH_RELATIVE_PATHS) {
            addIfTrashDir(File(root, relPath))
        }

        // 2. Top-level directories matching trash naming conventions (.FilesByGoogleTrash, .Trash,
        // .Trash-1000, .Trashes, .recycle_bin, $RECYCLE.BIN, Trash, etc.)
        root.listFiles()?.forEach { child ->
            if (child.isDirectory && isTrashDirectoryName(child.name, allowUnprefixed = true)) {
                addIfTrashDir(child)
            }
        }

        // 3. Common user/media parent directories & file-manager containers that hold hidden trash folders
        for (parentRel in COMMON_TRASH_PARENT_DIRS) {
            val parentDir = File(root, parentRel)
            if (!parentDir.exists() || !parentDir.isDirectory) continue
            val allowUnprefixed = parentRel in FILE_MANAGER_PARENT_DIRS
            parentDir.listFiles()?.forEach { child ->
                if (child.isDirectory && isTrashDirectoryName(child.name, allowUnprefixed = allowUnprefixed)) {
                    addIfTrashDir(child)
                }
            }
        }

        // 4. App-specific sandbox trash directories readable under Android/data/*/files and cache
        val androidDataDir = File(root, "Android/data")
        if (androidDataDir.exists() && androidDataDir.isDirectory) {
            androidDataDir.listFiles()?.forEach { pkgDir ->
                if (!pkgDir.isDirectory) return@forEach
                for (sub in listOf("files", "cache")) {
                    val container = File(pkgDir, sub)
                    if (!container.exists() || !container.isDirectory) continue
                    container.listFiles()?.forEach { candidate ->
                        if (candidate.isDirectory && isTrashDirectoryName(candidate.name, allowUnprefixed = true)) {
                            addIfTrashDir(candidate)
                        }
                    }
                }
            }
        }

        return discovered
    }

    private fun resolveTrashContentDirectories(trashDir: File): List<File> {
        val nameLower = trashDir.name.lowercase(Locale.US)
        // Freedesktop trash layout (.Trash / .Trash-1000): items reside in files/ alongside info/
        if (nameLower == ".trash" || nameLower.startsWith(".trash-")) {
            val filesSub = File(trashDir, "files")
            if (filesSub.exists() && filesSub.isDirectory) {
                val infoSub = File(trashDir, "info")
                if (infoSub.exists() && infoSub.isDirectory) {
                    return listOf(filesSub)
                }
                val otherDirect = trashDir.listFiles()?.filter {
                    it.name != "files" && it.name != "info"
                }.orEmpty()
                if (otherDirect.isEmpty()) {
                    return listOf(filesSub)
                }
            }
        }
        // macOS external volume .Trashes/<uid>/ layout
        if (nameLower == ".trashes") {
            val uidDirs = trashDir.listFiles()?.filter {
                it.isDirectory && it.name.all { ch -> ch.isDigit() }
            }.orEmpty()
            if (uidDirs.isNotEmpty()) {
                return uidDirs
            }
        }
        return listOf(trashDir)
    }

    private fun isTrashDirectoryName(name: String, allowUnprefixed: Boolean): Boolean {
        val lower = name.trim().lowercase(Locale.US)
        if (lower.isEmpty()) return false
        if (lower in PREFIXED_TRASH_DIR_NAMES) return true
        if (lower.startsWith(".trash-")) return true
        if (allowUnprefixed && (lower == "trash" || lower == "recycle" || lower == "recyclebin" || lower == "recycle_bin")) {
            return true
        }
        return false
    }

    private fun hasNoMediaAncestor(root: File, dir: File): Boolean {
        var cur: File? = dir
        val rootCanon = runCatching { root.canonicalPath }.getOrDefault(root.absolutePath)
        while (cur != null) {
            if (File(cur, ".nomedia").exists()) return true
            val curCanon = runCatching { cur.canonicalPath }.getOrDefault(cur.absolutePath)
            if (curCanon == rootCanon) break
            cur = cur.parentFile
        }
        return false
    }

    private fun matchesCategory(file: File, shortcut: ShortcutType): Boolean {
        val ext = file.extension.lowercase(Locale.US)
        return when (shortcut) {
            ShortcutType.DOWNLOADS -> true
            ShortcutType.RECENT -> true
            ShortcutType.TRASH -> true
            ShortcutType.IMAGES -> ext in IMAGE_EXTS
            ShortcutType.VIDEOS -> ext in VIDEO_EXTS
            ShortcutType.AUDIO -> ext in AUDIO_EXTS
            ShortcutType.ARCHIVES -> ext in ARCHIVE_EXTS
            ShortcutType.DOCUMENTS -> ext in DOC_EXTS
        }
    }

    fun fileToEntry(file: File, relPath: String, storage: StorageVolumeInfo): BrowserEntry {
        val isDir = file.isDirectory
        val ext = if (isDir) "" else file.extension.lowercase(Locale.US)
        val mime = if (isDir) {
            DocumentsContract.Document.MIME_TYPE_DIR
        } else {
            RcloneEngine.guessMimeType(file.name)
        }
        val (createdMs, modifiedMs, accessedMs) = readTimestamps(file)
        val childCount = if (isDir) file.list()?.size ?: 0 else null
        return BrowserEntry(
            id = "local:${storage.id}:$relPath",
            name = file.name,
            path = file.absolutePath,
            isDirectory = isDir,
            sizeBytes = if (isDir) 0L else file.length(),
            createdAtMs = createdMs,
            lastModifiedMs = modifiedMs,
            lastAccessedMs = accessedMs,
            mimeType = mime,
            extension = ext,
            storageId = storage.id,
            storageKind = storage.kind,
            remoteId = null,
            childCount = childCount
        )
    }

    private fun readTimestamps(file: File): Triple<Long, Long, Long> {
        val fallbackMod = file.lastModified().takeIf { it > 0L } ?: System.currentTimeMillis()
        var created = fallbackMod
        var accessed = fallbackMod

        runCatching {
            val st = Os.stat(file.absolutePath)
            val atimeMs = st.st_atime * 1000L
            if (atimeMs > 0L) accessed = maxOf(atimeMs, fallbackMod)
        }

        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            runCatching {
                val attrs = Files.readAttributes(
                    file.toPath(),
                    BasicFileAttributes::class.java,
                    LinkOption.NOFOLLOW_LINKS
                )
                val cTime = attrs.creationTime().toMillis()
                if (cTime > 0L) created = cTime
                val aTime = attrs.lastAccessTime().toMillis()
                if (aTime > 0L) accessed = aTime
            }
        }

        return Triple(created, fallbackMod, accessed)
    }

    fun createFolder(parentDir: File, name: String): Result<File> = runCatching {
        val clean = sanitizeName(name)
        val target = File(parentDir, clean)
        if (target.exists()) error("Folder \"$clean\" already exists")
        if (!target.mkdirs()) error("Could not create folder \"$clean\"")
        target
    }

    fun renameFile(file: File, newName: String): Result<File> = runCatching {
        val clean = sanitizeName(newName)
        val parent = file.parentFile ?: error("Missing parent folder")
        val target = File(parent, clean)
        if (target.absolutePath == file.absolutePath) return@runCatching file
        if (target.exists()) error("\"$clean\" already exists")
        if (!file.renameTo(target)) error("Could not rename \"${file.name}\"")
        target
    }

    fun deleteFile(file: File): Boolean {
        if (!file.exists()) return false
        return if (file.isDirectory) file.deleteRecursively() else file.delete()
    }

    fun copyFile(src: File, targetDir: File): Result<File> = runCatching {
        if (!src.exists()) error("Source not found")
        if (!targetDir.exists()) targetDir.mkdirs()
        val dest = uniqueTargetFile(targetDir, src.name)
        if (src.isDirectory) {
            src.copyRecursively(dest, overwrite = false)
        } else {
            src.copyTo(dest, overwrite = false)
        }
        dest
    }

    fun moveFile(src: File, targetDir: File): Result<File> = runCatching {
        if (!src.exists()) error("Source not found")
        if (!targetDir.exists()) targetDir.mkdirs()
        val dest = uniqueTargetFile(targetDir, src.name)
        if (src.renameTo(dest)) return@runCatching dest
        if (src.isDirectory) {
            src.copyRecursively(dest, overwrite = false)
            src.deleteRecursively()
        } else {
            src.copyTo(dest, overwrite = false)
            src.delete()
        }
        dest
    }

    fun createZipArchive(sources: List<File>, destZip: File): Result<Int> = runCatching {
        if (sources.isEmpty()) error("No files selected")
        destZip.parentFile?.mkdirs()
        var count = 0
        val usedEntries = hashSetOf<String>()

        ZipOutputStream(BufferedOutputStream(FileOutputStream(destZip))).use { zos ->
            val buf = ByteArray(16 * 1024)
            fun addEntry(file: File, entryPath: String) {
                val safePath = entryPath.trim('/')
                if (file.isDirectory) {
                    val dirEntry = if (safePath.endsWith("/")) safePath else "$safePath/"
                    if (usedEntries.add(dirEntry)) {
                        zos.putNextEntry(ZipEntry(dirEntry))
                        zos.closeEntry()
                    }
                    file.listFiles()?.forEach { child ->
                        addEntry(child, "$safePath/${child.name}")
                    }
                } else if (file.isFile) {
                    val uniquePath = uniqueZipEntryPath(safePath, usedEntries)
                    zos.putNextEntry(ZipEntry(uniquePath))
                    BufferedInputStream(FileInputStream(file)).use { input ->
                        while (true) {
                            val read = input.read(buf)
                            if (read == -1) break
                            zos.write(buf, 0, read)
                        }
                    }
                    zos.closeEntry()
                    count++
                }
            }

            for (src in sources) {
                addEntry(src, src.name)
            }
        }
        count
    }

    suspend fun createZipArchiveWithProgress(
        sources: List<File>,
        destZip: File,
        onProgress: suspend (completed: Int, total: Int) -> Unit = { _, _ -> }
    ): Result<Int> {
        return try {
            if (sources.isEmpty()) error("No files selected")
            destZip.parentFile?.mkdirs()
            val totalFiles = sources.sumOf { countRegularFiles(it) }.coerceAtLeast(1)
            var count = 0
            val usedEntries = hashSetOf<String>()
            onProgress(0, totalFiles)

            ZipOutputStream(BufferedOutputStream(FileOutputStream(destZip))).use { zos ->
                val buf = ByteArray(16 * 1024)
                suspend fun addEntry(file: File, entryPath: String) {
                    currentCoroutineContext().ensureActive()
                    val safePath = entryPath.trim('/')
                    if (file.isDirectory) {
                        val dirEntry = if (safePath.endsWith("/")) safePath else "$safePath/"
                        if (usedEntries.add(dirEntry)) {
                            zos.putNextEntry(ZipEntry(dirEntry))
                            zos.closeEntry()
                        }
                        file.listFiles()?.forEach { child ->
                            addEntry(child, "$safePath/${child.name}")
                        }
                    } else if (file.isFile) {
                        val uniquePath = uniqueZipEntryPath(safePath, usedEntries)
                        zos.putNextEntry(ZipEntry(uniquePath))
                        BufferedInputStream(FileInputStream(file)).use { input ->
                            while (true) {
                                currentCoroutineContext().ensureActive()
                                val read = input.read(buf)
                                if (read == -1) break
                                zos.write(buf, 0, read)
                            }
                        }
                        zos.closeEntry()
                        count++
                        onProgress(count, totalFiles)
                    }
                }

                for (src in sources) {
                    addEntry(src, src.name)
                }
            }
            Result.success(count)
        } catch (cancelled: CancellationException) {
            destZip.delete()
            throw cancelled
        } catch (error: Throwable) {
            destZip.delete()
            Result.failure(error)
        }
    }

    private fun countRegularFiles(file: File): Int {
        if (file.isFile) return 1
        if (!file.isDirectory) return 0
        var total = 0
        file.listFiles()?.forEach { child ->
            total += countRegularFiles(child)
        }
        return total
    }

    fun extractZipArchive(zipFile: File, targetDir: File): Result<Int> = runCatching {
        if (!zipFile.exists() || !zipFile.isFile) error("Archive not found")
        targetDir.mkdirs()
        val canonicalTarget = targetDir.canonicalPath
        var count = 0
        val buf = ByteArray(16 * 1024)

        ZipInputStream(BufferedInputStream(FileInputStream(zipFile))).use { zis ->
            var entry = zis.nextEntry
            while (entry != null) {
                val cleanRel = entry.name.replace('\\', '/').trim('/')
                if (cleanRel.isNotEmpty() && !cleanRel.split('/').contains("..")) {
                    val outFile = File(targetDir, cleanRel)
                    val outCanon = outFile.canonicalPath
                    if (outCanon == canonicalTarget || outCanon.startsWith("$canonicalTarget${File.separator}")) {
                        if (entry.isDirectory) {
                            outFile.mkdirs()
                        } else {
                            outFile.parentFile?.mkdirs()
                            BufferedOutputStream(FileOutputStream(outFile)).use { out ->
                                while (true) {
                                    val read = zis.read(buf)
                                    if (read == -1) break
                                    out.write(buf, 0, read)
                                }
                            }
                            count++
                        }
                    }
                }
                zis.closeEntry()
                entry = zis.nextEntry
            }
        }
        count
    }

    private fun uniqueTargetFile(dir: File, name: String): File {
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

    private fun uniqueZipEntryPath(path: String, used: MutableSet<String>): String {
        if (used.add(path)) return path
        val slash = path.lastIndexOf('/')
        val dir = if (slash >= 0) path.substring(0, slash + 1) else ""
        val fileName = if (slash >= 0) path.substring(slash + 1) else path
        val dot = fileName.lastIndexOf('.')
        val base = if (dot > 0) fileName.substring(0, dot) else fileName
        val ext = if (dot > 0) fileName.substring(dot) else ""
        var i = 2
        while (true) {
            val cand = "$dir$base ($i)$ext"
            if (used.add(cand)) return cand
            i++
        }
    }

    private fun statFsBytes(dir: File): Pair<Long?, Long?> {
        return runCatching {
            val sf = StatFs(dir.absolutePath)
            sf.availableBytes to sf.totalBytes
        }.getOrDefault(null to null)
    }

    private fun deriveVolumeRootFromAppDir(appDir: File): File? {
        val path = appDir.absolutePath
        val marker = "/Android/data/"
        val idx = path.indexOf(marker)
        return if (idx > 0) File(path.substring(0, idx)) else null
    }

    companion object {
        const val INTERNAL_STORAGE_ID = "internal"

        fun sanitizeName(name: String): String =
            name.trim().replace('/', '_').replace('\\', '_').ifBlank { "untitled" }

        fun isHiddenOrSystemEntry(name: String, fileIsHidden: Boolean = false): Boolean {
            val trimmed = name.trim()
            if (trimmed.isEmpty()) return false
            return fileIsHidden ||
                trimmed.startsWith(".") ||
                trimmed.equals(".thumbnails", ignoreCase = true)
        }

        private val IMAGE_EXTS = setOf("jpg", "jpeg", "png", "webp", "gif", "bmp", "heic", "heif", "avif")
        private val VIDEO_EXTS = setOf("mp4", "mkv", "mov", "webm", "avi", "3gp", "m4v")
        private val AUDIO_EXTS = setOf("mp3", "m4a", "aac", "flac", "wav", "ogg", "opus")
        private val ARCHIVE_EXTS = setOf("zip", "tar", "gz", "7z", "rar", "bz2", "xz")
        private val DOC_EXTS = setOf(
            "pdf", "doc", "docx", "xls", "xlsx", "ppt", "pptx",
            "txt", "md", "csv", "rtf", "odt", "ods", "odp", "epub", "json", "xml"
        )

        private val PREFIXED_TRASH_DIR_NAMES = setOf(
            ".filesbygoogletrash",
            ".trash",
            ".trashes",
            ".trashbin",
            ".trashcan",
            ".trash_bin",
            ".recycle",
            ".recyclebin",
            ".recycle_bin",
            ".recycle.bin",
            ".samsungtrash",
            ".deleted",
            ".trashbin_cache",
            "\$recycle.bin",
            "recycler"
        )

        private val FILE_MANAGER_PARENT_DIRS = setOf(
            ".FilesByGoogle",
            ".estrongs",
            ".solidexplorer",
            ".mixplorer",
            ".X-plore",
            ".FileManager",
            ".ColorOS",
            ".OnePlus",
            ".Huawei",
            "Huawei",
            "MIUI",
            "MIUI/FileExplorer"
        )

        private val COMMON_TRASH_PARENT_DIRS = listOf(
            "DCIM",
            "Pictures",
            "Movies",
            "Music",
            "Download",
            "Downloads",
            "Documents",
            ".FilesByGoogle",
            ".estrongs",
            ".solidexplorer",
            ".mixplorer",
            ".X-plore",
            ".FileManager",
            ".ColorOS",
            ".OnePlus",
            ".Huawei",
            "Huawei",
            "MIUI",
            "MIUI/FileExplorer"
        )

        private val KNOWN_TRASH_RELATIVE_PATHS = listOf(
            // Google Files (Files by Google)
            ".FilesByGoogleTrash",
            ".FilesByGoogle/Trash",
            ".FilesByGoogle/.Trash",
            "Android/data/com.google.android.apps.nbu.files/files/Trash",
            "Android/data/com.google.android.apps.nbu.files/files/.Trash",
            "Android/data/com.google.android.apps.nbu.files/files/.FilesByGoogleTrash",
            // Samsung My Files & Gallery
            "Android/data/com.sec.android.app.myfiles/files/trash",
            "Android/data/com.sec.android.app.myfiles/files/.trash",
            "Android/data/com.sec.android.app.myfiles/cache/trash",
            ".SamsungTrash",
            // Solid Explorer
            "Android/data/pl.solidexplorer2/files/trash",
            "Android/data/pl.solidexplorer2/files/.trash",
            "Android/data/pl.solidexplorer2/cache/trash",
            ".solidexplorer/trash",
            // MiXplorer
            "Android/data/com.mixplorer/files/.trash",
            "Android/data/com.mixplorer.silver/files/.trash",
            "Android/data/com.mixplorer.beta/files/.trash",
            ".mixplorer/.trash",
            // ES File Explorer
            ".estrongs/recycle",
            ".estrongs/.recycle",
            ".estrongs/.recycle_bin",
            ".estrongs/recycle_bin",
            // Xiaomi / MIUI File Explorer & Gallery
            "MIUI/.recycle",
            "MIUI/FileExplorer/.recycle",
            "MIUI/Gallery/cloud/.trashBin",
            "Android/data/com.mi.android.globalFileexplorer/files/.trash",
            "Android/data/com.android.fileexplorer/files/.trash",
            // OnePlus / OPPO / ColorOS / Realme
            ".FileManager/.trash",
            ".FileManager/.recycle",
            ".ColorOS/.recycle",
            ".OnePlus/.recycle",
            "Android/data/com.oneplus.filemanager/files/.trash",
            "Android/data/com.coloros.filemanager/files/.trash",
            // Huawei / Honor Files
            "Huawei/.trash",
            ".Huawei/.recycle",
            "Android/data/com.huawei.hidisk/files/.trash",
            "Android/data/com.hihonor.hidisk/files/.trash",
            // X-plore, FX, File Manager+, Amaze, Fossify, Simple File Manager, Total Commander, Astro
            ".X-plore/Trash",
            "Android/data/com.lonelycatgames.Xplore/files/Trash",
            "Android/data/nextapp.fx/files/Trash",
            "Android/data/nextapp.fx/files/.Trash",
            "Android/data/com.alphainventor.filemanager/files/.trash",
            "Android/data/com.alphainventor.filemanager/files/Trash",
            "Android/data/com.amaze.filemanager/files/.trash",
            "Android/data/org.fossify.filemanager/files/Trash",
            "Android/data/com.simplemobiletools.filemanager.pro/files/Trash",
            "Android/data/com.ghisler.android.TotalCommander/files/.trash",
            "Android/data/com.metago.astro/files/.trash"
        )
    }
}
