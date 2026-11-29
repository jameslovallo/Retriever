package com.example.saf

import android.database.Cursor
import android.database.MatrixCursor
import android.os.CancellationSignal
import android.os.Handler
import android.os.HandlerThread
import android.os.ParcelFileDescriptor
import android.provider.DocumentsContract
import android.provider.DocumentsContract.Document
import android.provider.DocumentsContract.Root
import android.provider.DocumentsProvider
import com.example.R
import com.example.RoverApplication
import com.example.data.RemoteRepository
import com.example.model.RemoteFileItem
import java.io.FileNotFoundException

/**
 * Storage Access Framework DocumentsProvider exposing every mounted rclone remote volume
 * directly inside Android's native system file picker (Files / DocumentsUI).
 */
class RoverDocumentsProvider : DocumentsProvider() {

    private val repository: RemoteRepository by lazy {
        (context!!.applicationContext as RoverApplication).repository
    }

    private val ioHandler: Handler by lazy {
        val thread = HandlerThread("RoverSafIoThread").apply { start() }
        Handler(thread.looper)
    }

    override fun onCreate(): Boolean = true

    override fun queryRoots(projection: Array<out String>?): Cursor {
        val result = MatrixCursor(projection ?: DEFAULT_ROOT_PROJECTION)
        val mounted = repository.getMountedRemotesSync()
        for (remote in mounted) {
            result.newRow().apply {
                add(Root.COLUMN_ROOT_ID, remote.id)
                add(Root.COLUMN_TITLE, remote.volumeName)
                add(Root.COLUMN_SUMMARY, remote.providerDisplayName)
                add(Root.COLUMN_DOCUMENT_ID, "${remote.id}:")
                add(
                    Root.COLUMN_FLAGS,
                    Root.FLAG_SUPPORTS_CREATE or
                        Root.FLAG_SUPPORTS_SEARCH or
                        Root.FLAG_SUPPORTS_IS_CHILD
                )
                add(Root.COLUMN_ICON, R.mipmap.ic_launcher)
                add(Root.COLUMN_MIME_TYPES, "*/*")
                if (remote.totalBytes != null && remote.usedBytes != null) {
                    add(Root.COLUMN_AVAILABLE_BYTES, (remote.totalBytes - remote.usedBytes).coerceAtLeast(0L))
                    add(Root.COLUMN_CAPACITY_BYTES, remote.totalBytes)
                }
            }
        }
        return result
    }

    override fun queryDocument(documentId: String, projection: Array<out String>?): Cursor {
        val result = MatrixCursor(projection ?: DEFAULT_DOCUMENT_PROJECTION)
        val item = repository.getSafDocumentSync(documentId)
            ?: throw FileNotFoundException("Document not found: $documentId")
        includeFile(result, item)
        return result
    }

    override fun queryChildDocuments(
        parentDocumentId: String,
        projection: Array<out String>?,
        sortOrder: String?
    ): Cursor {
        val result = MatrixCursor(projection ?: DEFAULT_DOCUMENT_PROJECTION)
        val children = repository.listSafChildrenSync(parentDocumentId)
        for (item in children) {
            includeFile(result, item)
        }
        return result
    }

    override fun querySearchDocuments(
        rootId: String,
        query: String,
        projection: Array<out String>?
    ): Cursor {
        val result = MatrixCursor(projection ?: DEFAULT_DOCUMENT_PROJECTION)
        val matches = repository.searchSafDocumentsSync(rootId, query)
        for (item in matches) {
            includeFile(result, item)
        }
        return result
    }

    override fun openDocument(
        documentId: String,
        mode: String,
        signal: CancellationSignal?
    ): ParcelFileDescriptor {
        val isWrite = mode.contains("w")
        if (signal?.isCanceled == true) {
            throw FileNotFoundException("Operation cancelled")
        }

        return if (isWrite) {
            val file = repository.prepareLocalWriteFileSync(documentId)
                ?: throw FileNotFoundException("Unable to open $documentId for write")
            val accessMode = ParcelFileDescriptor.parseMode(mode)
            ParcelFileDescriptor.open(file, accessMode, ioHandler) {
                repository.commitLocalWriteSync(documentId, file)
            }
        } else {
            val file = repository.prepareLocalReadFileSync(documentId)
                ?: throw FileNotFoundException("Unable to fetch $documentId")
            ParcelFileDescriptor.open(file, ParcelFileDescriptor.MODE_READ_ONLY)
        }
    }

    override fun createDocument(
        parentDocumentId: String,
        mimeType: String,
        displayName: String
    ): String {
        return repository.createSafDocumentSync(parentDocumentId, mimeType, displayName)
            ?: throw FileNotFoundException("Could not create $displayName in $parentDocumentId")
    }

    override fun deleteDocument(documentId: String) {
        if (!repository.deleteSafDocumentSync(documentId)) {
            throw FileNotFoundException("Could not delete $documentId")
        }
    }

    override fun renameDocument(documentId: String, displayName: String): String {
        return repository.renameSafDocumentSync(documentId, displayName)
            ?: throw FileNotFoundException("Could not rename $documentId")
    }

    override fun copyDocument(sourceDocumentId: String, targetParentDocumentId: String): String {
        return repository.copySafDocumentSync(sourceDocumentId, targetParentDocumentId)
            ?: throw FileNotFoundException("Could not copy $sourceDocumentId to $targetParentDocumentId")
    }

    override fun moveDocument(
        sourceDocumentId: String,
        sourceParentDocumentId: String,
        targetParentDocumentId: String
    ): String {
        return repository.moveSafDocumentSync(sourceDocumentId, sourceParentDocumentId, targetParentDocumentId)
            ?: throw FileNotFoundException("Could not move $sourceDocumentId to $targetParentDocumentId")
    }

    override fun removeDocument(documentId: String, parentDocumentId: String) {
        if (!repository.deleteSafDocumentSync(documentId)) {
            throw FileNotFoundException("Could not remove $documentId")
        }
    }

    override fun isChildDocument(parentDocumentId: String, documentId: String): Boolean {
        val (parentRemote, parentPath) = RemoteRepository.parseDocumentId(parentDocumentId)
        val (childRemote, childPath) = RemoteRepository.parseDocumentId(documentId)
        if (parentRemote != childRemote) return false
        if (parentPath.isEmpty()) return true
        return childPath.startsWith("$parentPath/")
    }

    private fun includeFile(cursor: MatrixCursor, item: RemoteFileItem) {
        var flags = 0
        if (item.isDirectory) {
            flags = flags or Document.FLAG_DIR_SUPPORTS_CREATE
        } else {
            flags = flags or Document.FLAG_SUPPORTS_WRITE
        }
        if (item.path.isNotEmpty()) {
            flags = flags or
                Document.FLAG_SUPPORTS_DELETE or
                Document.FLAG_SUPPORTS_RENAME or
                Document.FLAG_SUPPORTS_COPY or
                Document.FLAG_SUPPORTS_MOVE or
                Document.FLAG_SUPPORTS_REMOVE
        }
        cursor.newRow().apply {
            add(Document.COLUMN_DOCUMENT_ID, item.documentId)
            add(Document.COLUMN_DISPLAY_NAME, item.name)
            add(Document.COLUMN_MIME_TYPE, item.mimeType)
            add(Document.COLUMN_SIZE, item.sizeBytes)
            add(Document.COLUMN_LAST_MODIFIED, item.lastModifiedMs)
            add(Document.COLUMN_FLAGS, flags)
        }
    }

    companion object {
        private val DEFAULT_ROOT_PROJECTION = arrayOf(
            Root.COLUMN_ROOT_ID,
            Root.COLUMN_MIME_TYPES,
            Root.COLUMN_FLAGS,
            Root.COLUMN_ICON,
            Root.COLUMN_TITLE,
            Root.COLUMN_SUMMARY,
            Root.COLUMN_DOCUMENT_ID,
            Root.COLUMN_AVAILABLE_BYTES
        )

        private val DEFAULT_DOCUMENT_PROJECTION = arrayOf(
            Document.COLUMN_DOCUMENT_ID,
            Document.COLUMN_MIME_TYPE,
            Document.COLUMN_DISPLAY_NAME,
            Document.COLUMN_LAST_MODIFIED,
            Document.COLUMN_FLAGS,
            Document.COLUMN_SIZE
        )
    }
}
