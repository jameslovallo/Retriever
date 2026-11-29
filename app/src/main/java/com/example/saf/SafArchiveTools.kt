package com.example.saf

import android.content.ContentResolver
import android.content.Context
import android.content.Intent
import android.net.Uri
import android.provider.DocumentsContract
import android.provider.OpenableColumns
import com.example.rclone.RcloneEngine
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.BufferedInputStream
import java.io.BufferedOutputStream
import java.util.zip.ZipEntry
import java.util.zip.ZipInputStream
import java.util.zip.ZipOutputStream

/**
 * Pure SAF archive utilities working seamlessly across local device storage and
 * mounted Rover cloud volumes using Android's native system file pickers.
 */
object SafArchiveTools {

    fun extractPickedUris(intent: Intent?): List<Uri> {
        if (intent == null) return emptyList()
        val uris = linkedSetOf<Uri>()
        intent.clipData?.let { clip ->
            for (i in 0 until clip.itemCount) {
                clip.getItemAt(i)?.uri?.let { uris.add(it) }
            }
        }
        intent.data?.let { uris.add(it) }
        return uris.toList()
    }

    suspend fun createZipFromUris(
        context: Context,
        sourceUris: List<Uri>,
        destinationZipUri: Uri
    ): Result<Int> = withContext(Dispatchers.IO) {
        if (sourceUris.isEmpty()) {
            return@withContext Result.failure(IllegalArgumentException("No files selected to compress"))
        }
        runCatching {
            val cr = context.contentResolver
            val usedNames = mutableSetOf<String>()
            var count = 0

            cr.openOutputStream(destinationZipUri, "w")?.use { rawOut ->
                ZipOutputStream(BufferedOutputStream(rawOut)).use { zos ->
                    val buffer = ByteArray(16 * 1024)
                    for ((idx, srcUri) in sourceUris.withIndex()) {
                        val rawName = resolveDisplayName(cr, srcUri) ?: "file_${idx + 1}"
                        val entryName = makeUniqueEntryName(sanitizeSegment(rawName), usedNames)
                        cr.openInputStream(srcUri)?.use { input ->
                            zos.putNextEntry(ZipEntry(entryName))
                            while (true) {
                                val read = input.read(buffer)
                                if (read == -1) break
                                zos.write(buffer, 0, read)
                            }
                            zos.closeEntry()
                            count++
                        }
                    }
                }
            } ?: error("Unable to open destination ZIP for writing")

            if (count == 0) error("No readable files were compressed")
            count
        }
    }

    suspend fun extractZipToTree(
        context: Context,
        sourceZipUri: Uri,
        targetTreeUri: Uri
    ): Result<Int> = withContext(Dispatchers.IO) {
        runCatching {
            val cr = context.contentResolver
            val rootDocId = DocumentsContract.getTreeDocumentId(targetTreeUri)
            val rootDocUri = DocumentsContract.buildDocumentUriUsingTree(targetTreeUri, rootDocId)
            val dirCache = hashMapOf("" to rootDocUri)
            var extractedCount = 0

            cr.openInputStream(sourceZipUri)?.use { rawIn ->
                ZipInputStream(BufferedInputStream(rawIn)).use { zis ->
                    val buffer = ByteArray(16 * 1024)
                    var entry = zis.nextEntry
                    while (entry != null) {
                        val segments = sanitizeEntrySegments(entry.name)
                        if (segments != null && segments.isNotEmpty()) {
                            if (entry.isDirectory) {
                                ensureFolderPath(cr, targetTreeUri, dirCache, segments)
                            } else {
                                val parentSegments = segments.dropLast(1)
                                val parentUri = ensureFolderPath(cr, targetTreeUri, dirCache, parentSegments)
                                val fileName = segments.last()
                                val mime = RcloneEngine.guessMimeType(fileName)
                                val createdUri = DocumentsContract.createDocument(
                                    cr,
                                    parentUri,
                                    mime,
                                    fileName
                                ) ?: error("Could not create \"$fileName\" in target folder")

                                cr.openOutputStream(createdUri, "w")?.use { out ->
                                    while (true) {
                                        val read = zis.read(buffer)
                                        if (read == -1) break
                                        out.write(buffer, 0, read)
                                    }
                                    out.flush()
                                } ?: error("Could not write \"$fileName\"")
                                extractedCount++
                            }
                        }
                        zis.closeEntry()
                        entry = zis.nextEntry
                    }
                }
            } ?: error("Unable to open ZIP archive")

            extractedCount
        }
    }

    private fun ensureFolderPath(
        cr: ContentResolver,
        treeUri: Uri,
        dirCache: MutableMap<String, Uri>,
        segments: List<String>
    ): Uri {
        var currentPath = ""
        var currentUri = dirCache.getValue("")
        for (segment in segments) {
            currentPath = if (currentPath.isEmpty()) segment else "$currentPath/$segment"
            val cached = dirCache[currentPath]
            if (cached != null) {
                currentUri = cached
                continue
            }
            val existing = findChildDirUri(cr, treeUri, currentUri, segment)
            val nextUri = existing ?: DocumentsContract.createDocument(
                cr,
                currentUri,
                DocumentsContract.Document.MIME_TYPE_DIR,
                segment
            ) ?: error("Unable to create folder \"$segment\"")
            dirCache[currentPath] = nextUri
            currentUri = nextUri
        }
        return currentUri
    }

    private fun findChildDirUri(
        cr: ContentResolver,
        treeUri: Uri,
        parentDocUri: Uri,
        name: String
    ): Uri? {
        val parentId = DocumentsContract.getDocumentId(parentDocUri)
        val childrenUri = DocumentsContract.buildChildDocumentsUriUsingTree(treeUri, parentId)
        val projection = arrayOf(
            DocumentsContract.Document.COLUMN_DOCUMENT_ID,
            DocumentsContract.Document.COLUMN_DISPLAY_NAME,
            DocumentsContract.Document.COLUMN_MIME_TYPE
        )
        runCatching {
            cr.query(childrenUri, projection, null, null, null)?.use { cursor ->
                val idIdx = cursor.getColumnIndex(DocumentsContract.Document.COLUMN_DOCUMENT_ID)
                val nameIdx = cursor.getColumnIndex(DocumentsContract.Document.COLUMN_DISPLAY_NAME)
                val mimeIdx = cursor.getColumnIndex(DocumentsContract.Document.COLUMN_MIME_TYPE)
                while (cursor.moveToNext()) {
                    val childName = if (nameIdx >= 0) cursor.getString(nameIdx) else null
                    val childMime = if (mimeIdx >= 0) cursor.getString(mimeIdx) else null
                    if (childName == name && childMime == DocumentsContract.Document.MIME_TYPE_DIR) {
                        val childId = cursor.getString(idIdx)
                        return DocumentsContract.buildDocumentUriUsingTree(treeUri, childId)
                    }
                }
            }
        }
        return null
    }

    private fun resolveDisplayName(cr: ContentResolver, uri: Uri): String? {
        runCatching {
            cr.query(uri, arrayOf(OpenableColumns.DISPLAY_NAME), null, null, null)?.use { c ->
                if (c.moveToFirst()) {
                    val idx = c.getColumnIndex(OpenableColumns.DISPLAY_NAME)
                    if (idx >= 0) return c.getString(idx)
                }
            }
        }
        return uri.lastPathSegment?.substringAfterLast('/')
    }

    private fun sanitizeSegment(name: String): String =
        name.replace('/', '_').replace('\\', '_').ifBlank { "file" }

    private fun sanitizeEntrySegments(entryName: String): List<String>? {
        val normalized = entryName.replace('\\', '/').trim('/')
        if (normalized.isEmpty()) return null
        val parts = normalized.split('/').filter { it.isNotEmpty() && it != "." }
        if (parts.any { it == ".." }) return null
        return parts
    }

    private fun makeUniqueEntryName(name: String, used: MutableSet<String>): String {
        if (used.add(name)) return name
        val dot = name.lastIndexOf('.')
        val base = if (dot > 0) name.substring(0, dot) else name
        val ext = if (dot > 0) name.substring(dot) else ""
        var counter = 1
        while (true) {
            val candidate = "$base ($counter)$ext"
            if (used.add(candidate)) return candidate
            counter++
        }
    }
}
