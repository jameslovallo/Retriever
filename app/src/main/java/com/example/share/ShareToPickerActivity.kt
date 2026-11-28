package com.example.share

import android.content.Intent
import android.net.Uri
import android.os.Build
import android.os.Bundle
import android.provider.DocumentsContract
import android.provider.OpenableColumns
import android.widget.Toast
import androidx.activity.ComponentActivity
import androidx.activity.result.contract.ActivityResultContracts
import androidx.lifecycle.lifecycleScope
import com.example.R
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.File

/**
 * Headless share/intent trampoline that integrates directly with Android's standard
 * system file picker dialogs (ACTION_CREATE_DOCUMENT / ACTION_OPEN_DOCUMENT_TREE)
 * with no custom save interface.
 */
class ShareToPickerActivity : ComponentActivity() {

    private var pendingSingleUri: Uri? = null
    private var pendingSingleText: String? = null
    private var pendingMultipleUris: List<Uri> = emptyList()

    private val createDocumentLauncher = registerForActivityResult(
        ActivityResultContracts.StartActivityForResult()
    ) { result ->
        val destUri = result.data?.data
        if (result.resultCode == RESULT_OK && destUri != null) {
            saveSingleToDestination(destUri)
        } else {
            finish()
        }
    }

    private val openTreeLauncher = registerForActivityResult(
        ActivityResultContracts.OpenDocumentTree()
    ) { treeUri ->
        if (treeUri != null && pendingMultipleUris.isNotEmpty()) {
            saveMultipleToTree(treeUri)
        } else {
            finish()
        }
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        if (savedInstanceState != null) {
            finish()
            return
        }
        handleIncomingIntent(intent)
    }

    private fun handleIncomingIntent(incoming: Intent?) {
        if (incoming == null) {
            finish()
            return
        }

        when (incoming.action) {
            Intent.ACTION_SEND -> {
                val streamUri = extractSingleStreamUri(incoming)
                val sharedText = incoming.getStringExtra(Intent.EXTRA_TEXT)
                if (streamUri != null) {
                    pendingSingleUri = streamUri
                    val mime = incoming.type?.takeIf { it != "*/*" }
                        ?: contentResolver.getType(streamUri)
                        ?: "application/octet-stream"
                    val name = queryDisplayName(streamUri) ?: "shared_file"
                    launchSystemCreateDocument(name, mime)
                } else if (!sharedText.isNullOrBlank()) {
                    pendingSingleText = sharedText
                    val subject = incoming.getStringExtra(Intent.EXTRA_SUBJECT)
                        ?.replace(Regex("[^a-zA-Z0-9._-]"), "_")
                        ?.take(40)
                        ?: "shared_note"
                    launchSystemCreateDocument("$subject.txt", "text/plain")
                } else {
                    Toast.makeText(this, R.string.share_nothing_to_save, Toast.LENGTH_SHORT).show()
                    finish()
                }
            }

            Intent.ACTION_SEND_MULTIPLE -> {
                val uris = extractMultipleStreamUris(incoming)
                if (uris.isNotEmpty()) {
                    pendingMultipleUris = uris
                    openTreeLauncher.launch(null)
                } else {
                    Toast.makeText(this, R.string.share_nothing_to_save, Toast.LENGTH_SHORT).show()
                    finish()
                }
            }

            else -> finish()
        }
    }

    private fun launchSystemCreateDocument(suggestedName: String, mimeType: String) {
        val createIntent = Intent(Intent.ACTION_CREATE_DOCUMENT).apply {
            addCategory(Intent.CATEGORY_OPENABLE)
            type = mimeType
            putExtra(Intent.EXTRA_TITLE, suggestedName)
        }
        createDocumentLauncher.launch(createIntent)
    }

    private fun saveSingleToDestination(destUri: Uri) {
        lifecycleScope.launch {
            val success = withContext(Dispatchers.IO) {
                runCatching {
                    val srcUri = pendingSingleUri
                    val text = pendingSingleText
                    contentResolver.openOutputStream(destUri)?.use { out ->
                        if (srcUri != null) {
                            contentResolver.openInputStream(srcUri)?.use { input ->
                                input.copyTo(out)
                            } ?: error("Cannot open source stream")
                        } else if (text != null) {
                            out.write(text.toByteArray(Charsets.UTF_8))
                        }
                    } ?: error("Cannot open destination stream")
                }.isSuccess
            }
            val msgRes = if (success) R.string.share_saving_complete else R.string.share_saving_failed
            Toast.makeText(this@ShareToPickerActivity, msgRes, Toast.LENGTH_SHORT).show()
            finish()
        }
    }

    private fun saveMultipleToTree(treeUri: Uri) {
        lifecycleScope.launch {
            val savedCount = withContext(Dispatchers.IO) {
                val parentDocId = DocumentsContract.getTreeDocumentId(treeUri)
                val parentDocUri = DocumentsContract.buildDocumentUriUsingTree(treeUri, parentDocId)
                var count = 0
                for (srcUri in pendingMultipleUris) {
                    runCatching {
                        val mime = contentResolver.getType(srcUri) ?: "application/octet-stream"
                        val name = queryDisplayName(srcUri) ?: "shared_file_${System.currentTimeMillis()}"
                        val createdUri = DocumentsContract.createDocument(
                            contentResolver,
                            parentDocUri,
                            mime,
                            name
                        ) ?: return@runCatching
                        contentResolver.openOutputStream(createdUri)?.use { out ->
                            contentResolver.openInputStream(srcUri)?.use { input ->
                                input.copyTo(out)
                            }
                        }
                        count++
                    }
                }
                count
            }
            val msg = if (savedCount > 0) {
                getString(R.string.share_saving_complete)
            } else {
                getString(R.string.share_saving_failed)
            }
            Toast.makeText(this@ShareToPickerActivity, msg, Toast.LENGTH_SHORT).show()
            finish()
        }
    }

    private fun extractSingleStreamUri(intent: Intent): Uri? {
        val extraStream = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            intent.getParcelableExtra(Intent.EXTRA_STREAM, Uri::class.java)
        } else {
            @Suppress("DEPRECATION")
            intent.getParcelableExtra(Intent.EXTRA_STREAM)
        }
        if (extraStream != null) return extraStream
        val clip = intent.clipData
        if (clip != null && clip.itemCount > 0) {
            return clip.getItemAt(0).uri
        }
        return null
    }

    private fun extractMultipleStreamUris(intent: Intent): List<Uri> {
        val list = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            intent.getParcelableArrayListExtra(Intent.EXTRA_STREAM, Uri::class.java)
        } else {
            @Suppress("DEPRECATION")
            intent.getParcelableArrayListExtra(Intent.EXTRA_STREAM)
        }
        if (!list.isNullOrEmpty()) return list
        val clip = intent.clipData ?: return emptyList()
        return buildList {
            for (i in 0 until clip.itemCount) {
                clip.getItemAt(i).uri?.let { add(it) }
            }
        }
    }

    private fun queryDisplayName(uri: Uri): String? {
        if (uri.scheme == "file") return uri.path?.let { File(it).name }
        return runCatching {
            contentResolver.query(uri, arrayOf(OpenableColumns.DISPLAY_NAME), null, null, null)?.use { cursor ->
                val idx = cursor.getColumnIndex(OpenableColumns.DISPLAY_NAME)
                if (idx != -1 && cursor.moveToFirst()) cursor.getString(idx) else null
            }
        }.getOrNull() ?: uri.lastPathSegment
    }
}
