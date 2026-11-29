package com.example.saf

import android.app.Activity
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.provider.DocumentsContract

data class SystemFileManagerTarget(
    val packageName: String,
    val activityClassName: String,
    val strategyLabel: String,
    val intent: Intent
)

/**
 * Loads Android's hidden built-in AOSP/Google DocumentsUI file manager using the same
 * intent & component-resolution strategy popularized by com.marc.files ("Files" shortcut).
 */
object SystemFileManagerLauncher {

    private val FILES_COMPONENTS = listOf(
        ComponentName("com.google.android.documentsui", "com.android.documentsui.files.FilesActivity"),
        ComponentName("com.android.documentsui", "com.android.documentsui.files.FilesActivity"),
        ComponentName("com.google.android.documentsui", "com.android.documentsui.LauncherActivity"),
        ComponentName("com.android.documentsui", "com.android.documentsui.LauncherActivity")
    )

    private val DOCUMENTS_UI_PACKAGES = listOf(
        "com.google.android.documentsui",
        "com.android.documentsui"
    )

    fun resolveSystemFileManagerTarget(context: Context): SystemFileManagerTarget? {
        val pm = context.packageManager

        // 1. Explicit DocumentsUI FilesActivity / LauncherActivity components (primary com.marc.files strategy)
        for (component in FILES_COMPONENTS) {
            val candidate = Intent(Intent.ACTION_MAIN).apply {
                addCategory(Intent.CATEGORY_LAUNCHER)
                setComponent(component)
            }
            val resolved = pm.resolveActivity(candidate, PackageManager.MATCH_DEFAULT_ONLY)
            if (resolved != null) {
                return SystemFileManagerTarget(
                    packageName = component.packageName,
                    activityClassName = component.className,
                    strategyLabel = "DocumentsUI FilesActivity",
                    intent = Intent().setComponent(component)
                )
            }
            // Also check ACTION_VIEW without CATEGORY_LAUNCHER on FilesActivity
            val directView = Intent(Intent.ACTION_VIEW).setComponent(component)
            if (pm.resolveActivity(directView, PackageManager.MATCH_DEFAULT_ONLY) != null) {
                return SystemFileManagerTarget(
                    packageName = component.packageName,
                    activityClassName = component.className,
                    strategyLabel = "DocumentsUI Direct",
                    intent = Intent().setComponent(component)
                )
            }
        }

        // 2. Package launch intent for Google/AOSP DocumentsUI
        for (pkg in DOCUMENTS_UI_PACKAGES) {
            val launchIntent = pm.getLaunchIntentForPackage(pkg)
            if (launchIntent != null) {
                val className = launchIntent.component?.className ?: pkg
                return SystemFileManagerTarget(
                    packageName = pkg,
                    activityClassName = className,
                    strategyLabel = "DocumentsUI Launcher",
                    intent = launchIntent
                )
            }
        }

        // 3. Standard Android APP_FILES category
        val appFilesIntent = Intent(Intent.ACTION_MAIN).addCategory("android.intent.category.APP_FILES")
        pm.resolveActivity(appFilesIntent, PackageManager.MATCH_DEFAULT_ONLY)?.activityInfo?.let { info ->
            return SystemFileManagerTarget(
                packageName = info.packageName,
                activityClassName = info.name,
                strategyLabel = "System Files Category",
                intent = appFilesIntent.setComponent(ComponentName(info.packageName, info.name))
            )
        }

        // 4. Documents root VIEW intent
        val rootsUri = DocumentsContract.buildRootsUri("com.android.externalstorage.documents")
        val viewRootsIntent = Intent(Intent.ACTION_VIEW).apply {
            setDataAndType(rootsUri, "vnd.android.document/root")
        }
        pm.resolveActivity(viewRootsIntent, PackageManager.MATCH_DEFAULT_ONLY)?.activityInfo?.let { info ->
            return SystemFileManagerTarget(
                packageName = info.packageName,
                activityClassName = info.name,
                strategyLabel = "SAF Roots View",
                intent = viewRootsIntent.setComponent(ComponentName(info.packageName, info.name))
            )
        }

        return null
    }

    fun createOpenPickerIntent(allowMultiple: Boolean = true): Intent {
        return Intent(Intent.ACTION_OPEN_DOCUMENT).apply {
            addCategory(Intent.CATEGORY_OPENABLE)
            putExtra(Intent.EXTRA_ALLOW_MULTIPLE, allowMultiple)
            type = "*/*"
        }
    }

    fun createSaveZipIntent(defaultName: String = "archive.zip"): Intent {
        return Intent(Intent.ACTION_CREATE_DOCUMENT).apply {
            addCategory(Intent.CATEGORY_OPENABLE)
            type = "application/zip"
            putExtra(Intent.EXTRA_TITLE, defaultName)
        }
    }

    fun createPickArchiveIntent(): Intent {
        return Intent(Intent.ACTION_OPEN_DOCUMENT).apply {
            addCategory(Intent.CATEGORY_OPENABLE)
            type = "*/*"
            putExtra(
                Intent.EXTRA_MIME_TYPES,
                arrayOf("application/zip", "application/x-zip-compressed", "application/octet-stream")
            )
        }
    }

    fun createPickExtractFolderIntent(): Intent {
        return Intent(Intent.ACTION_OPEN_DOCUMENT_TREE)
    }

    fun launchSystemFileManager(
        context: Context,
        rootId: String? = null,
        allowPickerFallback: Boolean = true
    ): Boolean {
        val target = resolveSystemFileManagerTarget(context)

        // If user tapped a specific mounted volume, try opening DocumentsUI directly at that SAF root first.
        if (rootId != null) {
            val rootUri = DocumentsContract.buildRootUri("${context.packageName}.documents", rootId)
            val pkg = target?.packageName ?: DOCUMENTS_UI_PACKAGES.first()
            val rootIntent = Intent(Intent.ACTION_VIEW, rootUri).apply {
                setPackage(pkg)
                addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
                if (context !is Activity) addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            }
            if (runCatching { context.startActivity(rootIntent) }.isSuccess) {
                return true
            }
        }

        if (target != null) {
            val launchIntent = Intent(target.intent).apply {
                if (context !is Activity) {
                    addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                }
            }
            if (runCatching { context.startActivity(launchIntent) }.isSuccess) {
                return true
            }
        }

        // Last resort explicit attempt without ResolveActivity pre-check (in case OEM hides metadata)
        for (component in FILES_COMPONENTS) {
            val rawIntent = Intent().apply {
                setComponent(component)
                if (context !is Activity) addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            }
            if (runCatching { context.startActivity(rawIntent) }.isSuccess) {
                return true
            }
        }

        if (allowPickerFallback) {
            val picker = createOpenPickerIntent().apply {
                if (context !is Activity) addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            }
            return runCatching { context.startActivity(picker) }.isSuccess
        }
        return false
    }
}
