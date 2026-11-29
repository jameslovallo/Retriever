package com.example.files

import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.graphics.Bitmap
import android.graphics.Point
import android.net.Uri
import android.os.Build
import android.provider.DocumentsContract
import com.example.model.BrowserEntry
import com.example.model.GoogleDriveSafStatus
import com.example.model.StorageKind
import java.io.File
import java.io.FileOutputStream
import java.util.Locale

object SafDriveBridge {

    const val DRIVE_SAF_STORAGE_ID = "saf:google_drive"
    const val DRIVE_PACKAGE = "com.google.android.apps.docs"
    private const val DRIVE_AUTHORITY_PREFIX = "com.google.android.apps.docs.storage"

    fun detectGoogleDriveSaf(context: Context): GoogleDriveSafStatus {
        val pm = context.packageManager
        val intent = Intent(DocumentsContract.PROVIDER_INTERFACE)
        val providers = runCatching {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                pm.queryIntentContentProviders(intent, PackageManager.ResolveInfoFlags.of(0L))
            } else {
                @Suppress("DEPRECATION")
                pm.queryIntentContentProviders(intent, 0)
            }
        }.getOrDefault(emptyList())

        val driveProvider = providers.firstOrNull { info ->
            val pInfo = info.providerInfo ?: return@firstOrNull false
            pInfo.packageName == DRIVE_PACKAGE ||
                pInfo.authority.orEmpty().startsWith(DRIVE_AUTHORITY_PREFIX)
        }?.providerInfo

        val authority: String? = when {
            driveProvider != null && !driveProvider.authority.isNullOrBlank() -> driveProvider.authority
            isPackageInstalled(pm, DRIVE_PACKAGE) -> DRIVE_AUTHORITY_PREFIX
            else -> null
        }

        val persisted = runCatching {
            context.contentResolver.persistedUriPermissions
                .firstOrNull { perm ->
                    perm.isReadPermission &&
                        perm.uri.authority.orEmpty().startsWith(DRIVE_AUTHORITY_PREFIX)
                }?.uri
        }.getOrNull()

        return GoogleDriveSafStatus(
            isAvailable = authority != null || persisted != null,
            authority = authority ?: persisted?.authority,
            linkedTreeUri = persisted?.toString(),
            label = "Google Drive (SAF)"
        )
    }

    private fun isPackageInstalled(pm: PackageManager, pkg: String): Boolean {
        return runCatching {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                pm.getPackageInfo(pkg, PackageManager.PackageInfoFlags.of(0L))
            } else {
                @Suppress("DEPRECATION")
                pm.getPackageInfo(pkg, 0)
            }
            true
        }.getOrDefault(false)
    }

    fun initialPickerUri(authority: String?): Uri? {
        if (authority.isNullOrBlank()) return null
        return runCatching {
            DocumentsContract.buildRootsUri(authority)
        }.getOrNull()
    }

    fun takePersistableTreePermission(context: Context, treeUri: Uri): Boolean {
        return runCatching {
            val flags = Intent.FLAG_GRANT_READ_URI_PERMISSION or Intent.FLAG_GRANT_WRITE_URI_PERMISSION
            context.contentResolver.takePersistableUriPermission(treeUri, flags)
            true
        }.getOrElse {
            runCatching {
                context.contentResolver.takePersistableUriPermission(
                    treeUri,
                    Intent.FLAG_GRANT_READ_URI_PERMISSION
                )
                true
            }.getOrDefault(false)
        }
    }

    fun releaseTreePermission(context: Context, treeUri: Uri) {
        runCatching {
            context.contentResolver.releasePersistableUriPermission(
                treeUri,
                Intent.FLAG_GRANT_READ_URI_PERMISSION or Intent.FLAG_GRANT_WRITE_URI_PERMISSION
            )
        }
    }

    fun listTreeChildren(
        context: Context,
        treeUriString: String,
        parentDocumentId: String?,
        storageId: String
    ): List<BrowserEntry> {
        val treeUri = runCatching { Uri.parse(treeUriString) }.getOrNull() ?: return emptyList()
        val rootDocId = runCatching { DocumentsContract.getTreeDocumentId(treeUri) }.getOrNull()
            ?: return emptyList()
        val targetParentId = parentDocumentId?.takeIf { it.isNotBlank() } ?: rootDocId
        val childrenUri = DocumentsContract.buildChildDocumentsUriUsingTree(treeUri, targetParentId)

        val projection = arrayOf(
            DocumentsContract.Document.COLUMN_DOCUMENT_ID,
            DocumentsContract.Document.COLUMN_DISPLAY_NAME,
            DocumentsContract.Document.COLUMN_MIME_TYPE,
            DocumentsContract.Document.COLUMN_SIZE,
            DocumentsContract.Document.COLUMN_LAST_MODIFIED
        )

        val results = mutableListOf<BrowserEntry>()
        runCatching {
            context.contentResolver.query(childrenUri, projection, null, null, null)?.use { cursor ->
                val idIdx = cursor.getColumnIndex(DocumentsContract.Document.COLUMN_DOCUMENT_ID)
                val nameIdx = cursor.getColumnIndex(DocumentsContract.Document.COLUMN_DISPLAY_NAME)
                val mimeIdx = cursor.getColumnIndex(DocumentsContract.Document.COLUMN_MIME_TYPE)
                val sizeIdx = cursor.getColumnIndex(DocumentsContract.Document.COLUMN_SIZE)
                val modIdx = cursor.getColumnIndex(DocumentsContract.Document.COLUMN_LAST_MODIFIED)

                while (cursor.moveToNext()) {
                    val docId = if (idIdx >= 0) cursor.getString(idIdx) else continue
                    val name = if (nameIdx >= 0) cursor.getString(nameIdx) ?: "Untitled" else "Untitled"
                    val mime = if (mimeIdx >= 0) cursor.getString(mimeIdx) ?: "application/octet-stream" else "application/octet-stream"
                    val size = if (sizeIdx >= 0 && !cursor.isNull(sizeIdx)) cursor.getLong(sizeIdx) else 0L
                    val modified = if (modIdx >= 0 && !cursor.isNull(modIdx)) cursor.getLong(modIdx) else System.currentTimeMillis()
                    val isDir = mime == DocumentsContract.Document.MIME_TYPE_DIR
                    val ext = if (isDir) "" else name.substringAfterLast('.', "").lowercase(Locale.US)

                    results.add(
                        BrowserEntry(
                            id = "saf::$docId",
                            name = name,
                            path = docId,
                            isDirectory = isDir,
                            sizeBytes = if (isDir) 0L else size,
                            createdAtMs = modified,
                            lastModifiedMs = modified,
                            lastAccessedMs = modified,
                            mimeType = mime,
                            extension = ext,
                            storageId = storageId,
                            storageKind = StorageKind.SAF_TREE,
                            remoteId = null,
                            treeUri = treeUriString,
                            childCount = null
                        )
                    )
                }
            }
        }
        return results
    }

    fun createFolder(
        context: Context,
        treeUriString: String,
        parentDocumentId: String?,
        folderName: String
    ): Result<String> = runCatching {
        val treeUri = Uri.parse(treeUriString)
        val rootDocId = DocumentsContract.getTreeDocumentId(treeUri)
        val parentId = parentDocumentId?.takeIf { it.isNotBlank() } ?: rootDocId
        val parentDocUri = DocumentsContract.buildDocumentUriUsingTree(treeUri, parentId)
        val created = DocumentsContract.createDocument(
            context.contentResolver,
            parentDocUri,
            DocumentsContract.Document.MIME_TYPE_DIR,
            folderName
        ) ?: error("Could not create folder")
        DocumentsContract.getDocumentId(created)
    }

    fun renameDocument(
        context: Context,
        treeUriString: String,
        docId: String,
        newName: String
    ): Result<Unit> = runCatching {
        val treeUri = Uri.parse(treeUriString)
        val docUri = DocumentsContract.buildDocumentUriUsingTree(treeUri, docId)
        DocumentsContract.renameDocument(context.contentResolver, docUri, newName)
            ?: error("Could not rename item")
        return@runCatching
    }

    fun deleteDocument(
        context: Context,
        treeUriString: String,
        docId: String
    ): Boolean = runCatching {
        val treeUri = Uri.parse(treeUriString)
        val docUri = DocumentsContract.buildDocumentUriUsingTree(treeUri, docId)
        DocumentsContract.deleteDocument(context.contentResolver, docUri)
    }.getOrDefault(false)

    fun copyDocumentToLocalFile(
        context: Context,
        treeUriString: String,
        docId: String,
        destFile: File
    ): File? {
        return runCatching {
            val treeUri = Uri.parse(treeUriString)
            val docUri = DocumentsContract.buildDocumentUriUsingTree(treeUri, docId)
            destFile.parentFile?.mkdirs()
            context.contentResolver.openInputStream(docUri)?.use { input ->
                FileOutputStream(destFile).use { output ->
                    input.copyTo(output)
                }
            } ?: return null
            destFile
        }.getOrNull()
    }

    fun uploadLocalFileToTree(
        context: Context,
        treeUriString: String,
        parentDocId: String?,
        fileName: String,
        mimeType: String,
        srcFile: File
    ): Result<Unit> = runCatching {
        val treeUri = Uri.parse(treeUriString)
        val rootDocId = DocumentsContract.getTreeDocumentId(treeUri)
        val parentId = parentDocId?.takeIf { it.isNotBlank() } ?: rootDocId
        val parentDocUri = DocumentsContract.buildDocumentUriUsingTree(treeUri, parentId)
        val created = DocumentsContract.createDocument(
            context.contentResolver,
            parentDocUri,
            mimeType.ifBlank { "application/octet-stream" },
            fileName
        ) ?: error("Could not create destination file")
        context.contentResolver.openOutputStream(created)?.use { output ->
            srcFile.inputStream().use { input ->
                input.copyTo(output)
            }
        } ?: error("Could not write destination file")
        return@runCatching
    }

    fun loadTreeThumbnail(
        context: Context,
        treeUriString: String,
        docId: String,
        targetPx: Int
    ): Bitmap? {
        return runCatching {
            val treeUri = Uri.parse(treeUriString)
            val docUri = DocumentsContract.buildDocumentUriUsingTree(treeUri, docId)
            DocumentsContract.getDocumentThumbnail(
                context.contentResolver,
                docUri,
                Point(targetPx, targetPx),
                null
            )
        }.getOrNull()
    }
}
