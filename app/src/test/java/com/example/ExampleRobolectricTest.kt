package com.example

import android.Manifest
import android.content.Context
import android.content.Intent
import android.content.pm.ProviderInfo
import android.provider.DocumentsContract
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.junit4.createEmptyComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.test.core.app.ActivityScenario
import androidx.test.core.app.ApplicationProvider
import com.example.model.RcloneProviderCatalog
import com.example.saf.RoverDocumentsProvider
import com.example.share.ShareToPickerActivity
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.Robolectric
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34], application = RoverApplication::class)
class ExampleRobolectricTest {

    @get:Rule
    val composeRule = createEmptyComposeRule()

    @Test
    fun appNameAndSemanticVersionAreConfigured() {
        val context = ApplicationProvider.getApplicationContext<Context>()
        assertEquals("Rover", context.getString(R.string.app_name))
        assertTrue(Regex("^\\d+\\.\\d+\\.\\d+$").matches(BuildConfig.VERSION_NAME))
        assertTrue(BuildConfig.VERSION_CODE >= 1)
    }

    @Test
    fun permissionsGateShownUntilGrantedThenShowsFilesPrimaryTabAndRemotesTab() {
        val app = ApplicationProvider.getApplicationContext<RoverApplication>()
        val shadowApp = shadowOf(app)
        shadowApp.denyPermissions(Manifest.permission.POST_NOTIFICATIONS)

        ActivityScenario.launch(MainActivity::class.java).use { scenario ->
            composeRule.waitForIdle()
            composeRule.onNodeWithTag("grant_permissions_button")
                .performScrollTo()
                .assertIsDisplayed()

            shadowApp.grantPermissions(Manifest.permission.POST_NOTIFICATIONS)
            scenario.recreate()
            composeRule.waitForIdle()

            // Primary page in pager is the "Files" tab
            composeRule.onNodeWithTag("files_tab_page").assertIsDisplayed()
            composeRule.onNodeWithTag("open_system_files_button").assertIsDisplayed()

            // Switching to "Remotes" tab reveals the storage providers grid
            composeRule.onNodeWithTag("tab_remotes").performClick()
            composeRule.waitForIdle()
            composeRule.onNodeWithTag("providers_grid").assertIsDisplayed()
        }
    }

    @Test
    fun multiAccountMountingEnforcesUniqueNamesAndExposesSafRoots(): Unit = runBlocking {
        val app = ApplicationProvider.getApplicationContext<RoverApplication>()
        val repo = app.repository
        val driveProvider = RcloneProviderCatalog.findById("drive")!!

        val first = repo.mountNewRemote(
            provider = driveProvider,
            volumeName = "Personal Drive",
            accountLabel = "personal@example.com",
            configFields = mapOf("token" to "{\"access_token\":\"abc\"}")
        )
        assertTrue(first.isSuccess)

        val duplicate = repo.mountNewRemote(
            provider = driveProvider,
            volumeName = "personal drive",
            accountLabel = "other@example.com",
            configFields = mapOf("token" to "{\"access_token\":\"def\"}")
        )
        assertTrue(duplicate.isFailure)

        val second = repo.mountNewRemote(
            provider = driveProvider,
            volumeName = "Work Drive",
            accountLabel = "work@example.com",
            configFields = mapOf("token" to "{\"access_token\":\"ghi\"}")
        )
        assertTrue(second.isSuccess)

        // Verify SAF DocumentsProvider exposes both accounts as distinct roots
        val providerInfo = ProviderInfo().apply {
            authority = "${app.packageName}.documents"
            readPermission = Manifest.permission.MANAGE_DOCUMENTS
            writePermission = Manifest.permission.MANAGE_DOCUMENTS
            exported = true
            grantUriPermissions = true
        }
        val controller = Robolectric.buildContentProvider(RoverDocumentsProvider::class.java)
            .create(providerInfo)
        val safProvider = controller.get()

        safProvider.queryRoots(null).use { cursor ->
            assertEquals(2, cursor.count)
            val titles = mutableListOf<String>()
            val titleIdx = cursor.getColumnIndexOrThrow(DocumentsContract.Root.COLUMN_TITLE)
            while (cursor.moveToNext()) {
                titles.add(cursor.getString(titleIdx))
            }
            assertTrue(titles.contains("Personal Drive"))
            assertTrue(titles.contains("Work Drive"))
        }

        // Verify creating and querying a document in Personal Drive
        val rootDocId = "${first.getOrThrow().id}:"
        val createdDocId = safProvider.createDocument(rootDocId, "text/plain", "notes.txt")
        assertNotNull(createdDocId)
        assertFalse(createdDocId.isBlank())

        safProvider.queryChildDocuments(rootDocId, null, null as String?).use { children ->
            assertEquals(1, children.count)
            children.moveToFirst()
            val nameIdx = children.getColumnIndexOrThrow(DocumentsContract.Document.COLUMN_DISPLAY_NAME)
            val flagsIdx = children.getColumnIndexOrThrow(DocumentsContract.Document.COLUMN_FLAGS)
            assertEquals("notes.txt", children.getString(nameIdx))
            val flags = children.getInt(flagsIdx)
            assertTrue(flags and DocumentsContract.Document.FLAG_SUPPORTS_COPY != 0)
            assertTrue(flags and DocumentsContract.Document.FLAG_SUPPORTS_MOVE != 0)
        }

        // Verify copying notes.txt to the second mounted account ("Work Drive")
        val workRootDocId = "${second.getOrThrow().id}:"
        val copiedDocId = safProvider.copyDocument(createdDocId, workRootDocId)
        assertNotNull(copiedDocId)
        safProvider.queryChildDocuments(workRootDocId, null, null as String?).use { workChildren ->
            assertEquals(1, workChildren.count)
        }
    }

    @Test
    fun shareIntentLaunchesStandardSystemCreateDocumentPicker() {
        val sendIntent = Intent(Intent.ACTION_SEND).apply {
            type = "text/plain"
            putExtra(Intent.EXTRA_TEXT, "Hello from another app")
            putExtra(Intent.EXTRA_SUBJECT, "ClipNote")
        }
        val activity = Robolectric.buildActivity(ShareToPickerActivity::class.java, sendIntent)
            .create()
            .get()

        val startedIntent = shadowOf(activity).nextStartedActivity
        assertNotNull(startedIntent)
        assertEquals(Intent.ACTION_CREATE_DOCUMENT, startedIntent.action)
        assertEquals("text/plain", startedIntent.type)
        assertEquals("ClipNote.txt", startedIntent.getStringExtra(Intent.EXTRA_TITLE))
    }

    @Test
    fun rcloneAuthUrlExtractorSkipsRedirectNoticeAndCapturesAuthEndpoint() {
        val redirectNotice =
            "2026/11/28 16:03:40 NOTICE: Make sure your Redirect URL is set to \"http://127.0.0.1:53682/\" in your custom config."
        val authLinkLine =
            "2026/11/28 16:03:40 NOTICE: If your browser doesn't open automatically go to the following link: http://127.0.0.1:53682/auth?state=abc_123-XYZ"

        org.junit.Assert.assertNull(
            com.example.rclone.RcloneEngine.extractAuthorizeLaunchUrl(redirectNotice)
        )
        assertEquals(
            "http://127.0.0.1:53682/auth?state=abc_123-XYZ",
            com.example.rclone.RcloneEngine.extractAuthorizeLaunchUrl(authLinkLine)
        )
    }

    @Test
    fun localTunnelProxyRelaysConnectTraffic() {
        val echoServer = java.net.ServerSocket(0, 5, java.net.InetAddress.getByName("127.0.0.1"))
        val echoThread = Thread {
            echoServer.accept().use { sock ->
                val buf = ByteArray(64)
                val n = sock.getInputStream().read(buf)
                if (n > 0) {
                    sock.getOutputStream().write(buf, 0, n)
                    sock.getOutputStream().flush()
                }
            }
        }.apply { isDaemon = true; start() }

        val proxy = com.example.rclone.LocalTunnelProxy()
        try {
            val proxyPort = proxy.ensureStarted()
            java.net.Socket("127.0.0.1", proxyPort).use { client ->
                client.soTimeout = 5_000
                val out = client.getOutputStream()
                val input = client.getInputStream()
                val req = "CONNECT 127.0.0.1:${echoServer.localPort} HTTP/1.1\r\nHost: 127.0.0.1:${echoServer.localPort}\r\n\r\n"
                out.write(req.toByteArray(Charsets.US_ASCII))
                out.flush()

                val statusBuf = ByteArray(128)
                val statusLen = input.read(statusBuf)
                val statusStr = String(statusBuf, 0, statusLen, Charsets.US_ASCII)
                assertTrue(statusStr.startsWith("HTTP/1.1 200"))

                val payload = "box-oauth-payload".toByteArray(Charsets.UTF_8)
                out.write(payload)
                out.flush()

                val replyBuf = ByteArray(64)
                val replyLen = input.read(replyBuf)
                assertEquals("box-oauth-payload", String(replyBuf, 0, replyLen, Charsets.UTF_8))
            }
        } finally {
            proxy.stop()
            runCatching { echoServer.close() }
            echoThread.join(1000)
        }
    }

    @Test
    fun systemFileManagerLauncherResolvesDocumentsUiFilesActivity() {
        val app = ApplicationProvider.getApplicationContext<RoverApplication>()
        val shadowPm = shadowOf(app.packageManager)
        val component = android.content.ComponentName(
            "com.google.android.documentsui",
            "com.android.documentsui.files.FilesActivity"
        )
        shadowPm.addActivityIfNotPresent(component)
        val launcherFilter = android.content.IntentFilter(Intent.ACTION_MAIN).apply {
            addCategory(Intent.CATEGORY_LAUNCHER)
        }
        shadowPm.addIntentFilterForActivity(component, launcherFilter)

        val resolved = com.example.saf.SystemFileManagerLauncher.resolveSystemFileManagerTarget(app)
        assertNotNull(resolved)
        assertEquals("com.google.android.documentsui", resolved!!.packageName)
        assertEquals("com.android.documentsui.files.FilesActivity", resolved.activityClassName)
    }

    @Test
    fun safArchiveToolsCompressesMultiplePickedFilesToZip(): Unit = runBlocking {
        val app = ApplicationProvider.getApplicationContext<RoverApplication>()
        val srcDir = java.io.File(app.cacheDir, "zip_test_src").apply { mkdirs() }
        val fileA = java.io.File(srcDir, "alpha.txt").apply { writeText("hello alpha") }
        val fileB = java.io.File(srcDir, "beta.txt").apply { writeText("hello beta") }
        val outZip = java.io.File(srcDir, "bundle.zip")

        val result = com.example.saf.SafArchiveTools.createZipFromUris(
            context = app,
            sourceUris = listOf(android.net.Uri.fromFile(fileA), android.net.Uri.fromFile(fileB)),
            destinationZipUri = android.net.Uri.fromFile(outZip)
        )
        assertTrue(result.isSuccess)
        assertEquals(2, result.getOrNull())
        assertTrue(outZip.exists() && outZip.length() > 0L)

        val entryNames = mutableListOf<String>()
        java.util.zip.ZipInputStream(outZip.inputStream()).use { zis ->
            var e = zis.nextEntry
            while (e != null) {
                entryNames.add(e.name)
                e = zis.nextEntry
            }
        }
        assertEquals(listOf("alpha.txt", "beta.txt"), entryNames)
    }
}
