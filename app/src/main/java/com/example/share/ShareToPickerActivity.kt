package com.example.share

import android.content.ContentResolver
import android.content.Intent
import android.net.Uri
import android.os.Bundle
import android.provider.OpenableColumns
import android.webkit.MimeTypeMap
import android.widget.Toast
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.core.content.IntentCompat
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.example.MainActivity
import com.example.R
import com.example.RoverApplication
import com.example.data.RoverPreferences
import com.example.files.FileBrowserRepository.IncomingShareItem
import com.example.files.LocalStorageEngine
import com.example.files.SafDriveBridge
import com.example.model.BrowserLocation
import com.example.model.FileSortField
import com.example.model.SortConfig
import com.example.model.StorageKind
import com.example.ui.components.FolderDestinationSheet
import com.example.ui.theme.RoverTheme
import kotlinx.coroutines.launch
import java.io.File

class ShareToPickerActivity : ComponentActivity() {

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()

        val incomingItems = extractIncomingItems(intent, contentResolver)
        if (incomingItems.isEmpty()) {
            Toast.makeText(this, getString(R.string.share_nothing_to_save), Toast.LENGTH_SHORT).show()
            finish()
            return
        }

        val app = application as RoverApplication
        val preferences = RoverPreferences(applicationContext)
        val openAfterSave = intent?.action == Intent.ACTION_VIEW
        val subtitle = buildSubtitle(incomingItems)

        setContent {
            RoverTheme {
                val scope = rememberCoroutineScope()
                val remotes by app.repository.observeMountedRemotes()
                    .collectAsStateWithLifecycle(initialValue = emptyList())
                val showHidden by preferences.showHidden
                    .collectAsStateWithLifecycle(initialValue = false)
                val safStatus = remember { SafDriveBridge.detectGoogleDriveSaf(this@ShareToPickerActivity) }
                val storages = remember(remotes, safStatus) {
                    app.fileBrowserRepository.listStorages(remotes, safStatus)
                }

                var isBusy by remember { mutableStateOf(false) }

                LaunchedEffect(storages) {
                    // Keeps state synchronized with mounted remotes and SAF availability.
                }

                FolderDestinationSheet(
                    title = getString(R.string.share_activity_label),
                    confirmLabel = getString(R.string.share_save_here),
                    subtitle = subtitle,
                    isBusy = isBusy,
                    storages = storages,
                    loadChildren = { dir ->
                        app.fileBrowserRepository.loadEntries(
                            location = dir,
                            sortConfig = SortConfig(FileSortField.NAME, ascending = true),
                            showHidden = showHidden
                        ).filter { it.isDirectory }
                    },
                    onConfirmDestination = { dest ->
                        if (isBusy) return@FolderDestinationSheet
                        isBusy = true
                        scope.launch {
                            val result = app.fileBrowserRepository.importSharedItems(incomingItems, dest)
                            isBusy = false
                            result.fold(
                                onSuccess = { count ->
                                    val destLabel = destinationLabel(dest)
                                    val savedMessage = getString(
                                        R.string.share_saved_to_destination,
                                        count,
                                        destLabel
                                    )
                                    if (openAfterSave) {
                                        val openIntent = Intent(
                                            this@ShareToPickerActivity,
                                            MainActivity::class.java
                                        ).apply {
                                            addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP)
                                            putExtra(EXTRA_OPEN_STORAGE_ID, dest.storage.id)
                                            putExtra(EXTRA_OPEN_RELATIVE_PATH, dest.relativePath)
                                            putExtra(EXTRA_STATUS_MESSAGE, savedMessage)
                                            if (dest.storage.kind == StorageKind.SAF_TREE) {
                                                val lastSaf = dest.safTrail.lastOrNull()
                                                putExtra(EXTRA_OPEN_SAF_DOC_ID, lastSaf?.first ?: dest.relativePath)
                                                putExtra(EXTRA_OPEN_SAF_LABEL, lastSaf?.second ?: destLabel)
                                            }
                                        }
                                        startActivity(openIntent)
                                    } else {
                                        Toast.makeText(
                                            this@ShareToPickerActivity,
                                            savedMessage,
                                            Toast.LENGTH_SHORT
                                        ).show()
                                    }
                                    finish()
                                },
                                onFailure = { err ->
                                    Toast.makeText(
                                        this@ShareToPickerActivity,
                                        err.message ?: "Unable to save shared files",
                                        Toast.LENGTH_LONG
                                    ).show()
                                }
                            )
                        }
                    },
                    onDismiss = { finish() }
                )
            }
        }
    }

    private fun destinationLabel(dest: BrowserLocation.Directory): String {
        return when {
            dest.safTrail.isNotEmpty() -> dest.safTrail.last().second
            dest.relativePath.isBlank() -> dest.storage.name
            else -> dest.relativePath.trimEnd('/').substringAfterLast('/')
        }
    }

    private fun buildSubtitle(items: List<IncomingShareItem>): String {
        return if (items.size == 1) {
            "1 file \u2022 ${items.first().displayName}"
        } else {
            "${items.size} items"
        }
    }

    companion object {
        const val EXTRA_OPEN_STORAGE_ID = "extra_open_storage_id"
        const val EXTRA_OPEN_RELATIVE_PATH = "extra_open_relative_path"
        const val EXTRA_OPEN_SAF_DOC_ID = "extra_open_saf_doc_id"
        const val EXTRA_OPEN_SAF_LABEL = "extra_open_saf_label"
        const val EXTRA_STATUS_MESSAGE = "extra_status_message"

        fun extractIncomingItems(
            intent: Intent?,
            contentResolver: ContentResolver
        ): List<IncomingShareItem> {
            if (intent == null) return emptyList()
            val action = intent.action
            val uris = linkedSetOf<Uri>()

            when (action) {
                Intent.ACTION_SEND -> {
                    IntentCompat.getParcelableExtra(intent, Intent.EXTRA_STREAM, Uri::class.java)?.let {
                        uris.add(it)
                    }
                    collectClipDataUris(intent, uris)
                    if (uris.isEmpty()) {
                        intent.data?.let { uris.add(it) }
                    }
                }
                Intent.ACTION_SEND_MULTIPLE -> {
                    IntentCompat.getParcelableArrayListExtra(intent, Intent.EXTRA_STREAM, Uri::class.java)
                        ?.forEach { uris.add(it) }
                    collectClipDataUris(intent, uris)
                    if (uris.isEmpty()) {
                        intent.data?.let { uris.add(it) }
                    }
                }
                Intent.ACTION_VIEW -> {
                    intent.data?.let { uris.add(it) }
                    collectClipDataUris(intent, uris)
                }
                else -> {
                    intent.data?.let { uris.add(it) }
                    collectClipDataUris(intent, uris)
                }
            }

            if (uris.isNotEmpty()) {
                return uris.mapIndexed { idx, uri ->
                    val mime = resolveMimeType(uri, intent.type, contentResolver)
                    val name = resolveDisplayName(uri, mime, idx + 1, contentResolver)
                    IncomingShareItem(
                        uri = uri,
                        textPayload = null,
                        displayName = name,
                        mimeType = mime
                    )
                }
            }

            val sharedText = intent.getStringExtra(Intent.EXTRA_TEXT)?.takeIf { it.isNotBlank() }
            if (sharedText != null && (action == Intent.ACTION_SEND || action == Intent.ACTION_SEND_MULTIPLE)) {
                return listOf(
                    IncomingShareItem(
                        uri = null,
                        textPayload = sharedText,
                        displayName = "Shared text.txt",
                        mimeType = "text/plain"
                    )
                )
            }

            return emptyList()
        }

        private fun collectClipDataUris(intent: Intent, out: MutableSet<Uri>) {
            val clip = intent.clipData ?: return
            for (i in 0 until clip.itemCount) {
                clip.getItemAt(i)?.uri?.let { out.add(it) }
            }
        }

        private fun resolveMimeType(
            uri: Uri,
            intentType: String?,
            contentResolver: ContentResolver
        ): String {
            val fromResolver = runCatching { contentResolver.getType(uri) }.getOrNull()
                ?.takeIf { it.isNotBlank() }
            if (fromResolver != null) return fromResolver
            val cleanIntentType = intentType?.takeIf { it.isNotBlank() && it != "*/*" }
            if (cleanIntentType != null) return cleanIntentType
            val ext = MimeTypeMap.getFileExtensionFromUrl(uri.toString())
            if (!ext.isNullOrBlank()) {
                MimeTypeMap.getSingleton().getMimeTypeFromExtension(ext.lowercase())?.let { return it }
            }
            return "application/octet-stream"
        }

        private fun resolveDisplayName(
            uri: Uri,
            mimeType: String,
            index: Int,
            contentResolver: ContentResolver
        ): String {
            var resolvedName: String? = null
            if (uri.scheme == ContentResolver.SCHEME_FILE) {
                resolvedName = uri.path?.let { File(it).name }?.takeIf { it.isNotBlank() }
            }
            if (resolvedName == null && uri.scheme == ContentResolver.SCHEME_CONTENT) {
                runCatching {
                    contentResolver.query(uri, arrayOf(OpenableColumns.DISPLAY_NAME), null, null, null)
                        ?.use { cursor ->
                            val colIdx = cursor.getColumnIndex(OpenableColumns.DISPLAY_NAME)
                            if (colIdx >= 0 && cursor.moveToFirst()) {
                                resolvedName = cursor.getString(colIdx)?.takeIf { it.isNotBlank() }
                            }
                        }
                }
            }
            if (resolvedName == null) {
                resolvedName = uri.lastPathSegment
                    ?.substringAfterLast('/')
                    ?.takeIf { it.isNotBlank() }
                    ?: "shared_file_$index"
            }

            val clean = LocalStorageEngine.sanitizeName(resolvedName)
            if (clean.contains('.')) return clean
            val guessedExt = MimeTypeMap.getSingleton()
                .getExtensionFromMimeType(mimeType.substringBefore(';').trim())
                ?.takeIf { it.isNotBlank() }
            return if (guessedExt != null) "$clean.$guessedExt" else clean
        }
    }
}
