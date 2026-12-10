package com.example.ui.components

import android.app.Activity
import android.content.ComponentName
import android.content.Context
import android.content.ContextWrapper
import android.text.format.DateUtils
import android.view.ViewGroup
import android.widget.FrameLayout
import androidx.activity.compose.PredictiveBackHandler
import androidx.annotation.OptIn
import androidx.compose.animation.core.animateDpAsState
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.detectHorizontalDragGestures
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.gestures.detectTransformGestures
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.WindowInsetsSides
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.only
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.selection.SelectionContainer
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.InsertDriveFile
import androidx.compose.material.icons.automirrored.rounded.KeyboardArrowLeft
import androidx.compose.material.icons.automirrored.rounded.KeyboardArrowRight
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.ContentCopy
import androidx.compose.material.icons.rounded.Crop
import androidx.compose.material.icons.rounded.ErrorOutline
import androidx.compose.material.icons.rounded.Folder
import androidx.compose.material.icons.rounded.Home
import androidx.compose.material.icons.rounded.Lock
import androidx.compose.material.icons.rounded.MusicNote
import androidx.compose.material.icons.rounded.Pause
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material.icons.rounded.Share
import androidx.compose.material.icons.rounded.SkipNext
import androidx.compose.material.icons.rounded.SkipPrevious
import androidx.compose.material.icons.rounded.Wallpaper
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.FilledTonalIconButton
import androidx.compose.material3.FilterChip
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.IconButtonDefaults
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Slider
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import com.example.ui.theme.RoverExpressiveMotion
import com.example.ui.theme.RoverTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.RectangleShape
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalClipboardManager
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.res.vectorResource
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.font.FontFamily
import com.example.R
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.core.content.ContextCompat
import androidx.core.view.WindowCompat
import androidx.media3.common.Player
import androidx.media3.common.util.UnstableApi
import androidx.media3.exoplayer.ExoPlayer
import androidx.media3.session.MediaController
import androidx.media3.session.SessionToken
import androidx.media3.ui.AspectRatioFrameLayout
import androidx.media3.ui.PlayerView
import coil.compose.AsyncImage
import coil.request.ImageRequest
import com.example.files.FileBrowserRepository
import com.example.files.ThumbnailManager
import com.example.media.RoverPlaybackService
import com.example.model.BrowserEntry
import com.example.viewer.ArchivePreviewContent
import com.example.viewer.FileViewerRepository
import com.example.viewer.FileViewerState
import com.example.viewer.PdfDocumentSession
import com.example.viewer.ResolvedViewerSource
import com.example.viewer.TextPreviewContent
import com.example.viewer.ViewerContentKind
import com.example.viewer.ViewerFormatDetector
import com.example.viewer.WallpaperTarget
import kotlinx.coroutines.delay
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch

@kotlin.OptIn(ExperimentalMaterial3Api::class)
@Composable
fun FileViewerDialog(
    state: FileViewerState,
    viewerRepository: FileViewerRepository,
    thumbnailManager: ThumbnailManager,
    onNavigateDelta: (Int) -> Unit,
    onShare: (BrowserEntry) -> Unit,
    onExtractArchive: (BrowserEntry) -> Unit,
    onShowMessage: (String) -> Unit,
    onDismiss: () -> Unit
) {
    val currentEntry = state.currentEntry ?: return
    val contentKind = remember(currentEntry.id, currentEntry.mimeType, currentEntry.extension, state.forceArchiveInspect) {
        if (state.forceArchiveInspect && ViewerFormatDetector.isApkEntry(currentEntry)) {
            ViewerContentKind.ARCHIVE
        } else {
            ViewerFormatDetector.classify(currentEntry)
        }
    }
    val isDarkTheater = contentKind == ViewerContentKind.IMAGE || contentKind == ViewerContentKind.VIDEO

    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val viewerSnackbarHostState = remember { SnackbarHostState() }
    var reloadNonce by remember { mutableIntStateOf(0) }
    var resolvedSource by remember(currentEntry.id) { mutableStateOf<ResolvedViewerSource?>(null) }
    var resolveError by remember(currentEntry.id) { mutableStateOf<String?>(null) }
    var isResolving by remember(currentEntry.id) {
        mutableStateOf(contentKind != ViewerContentKind.UNSUPPORTED)
    }
    var showWallpaperDialog by remember(currentEntry.id) { mutableStateOf(false) }
    var isApplyingWallpaper by remember { mutableStateOf(false) }

    LaunchedEffect(currentEntry.id, contentKind, reloadNonce) {
        if (contentKind == ViewerContentKind.UNSUPPORTED) {
            isResolving = false
            resolveError = null
            resolvedSource = null
            return@LaunchedEffect
        }
        isResolving = true
        resolveError = null
        val res = viewerRepository.resolveSource(currentEntry)
        res.fold(
            onSuccess = {
                resolvedSource = it
                isResolving = false
            },
            onFailure = { err ->
                resolveError = err.message ?: "Unable to open file"
                isResolving = false
            }
        )
    }

    val view = LocalView.current
    val systemInDarkTheme = isSystemInDarkTheme()
    DisposableEffect(view, isDarkTheater, systemInDarkTheme) {
        val window = context.findHostActivity()?.window
        val controller = window?.let { WindowCompat.getInsetsController(it, view) }
        if (controller != null && isDarkTheater) {
            val prevStatus = controller.isAppearanceLightStatusBars
            val prevNav = controller.isAppearanceLightNavigationBars
            controller.isAppearanceLightStatusBars = false
            controller.isAppearanceLightNavigationBars = false
            onDispose {
                controller.isAppearanceLightStatusBars = prevStatus
                controller.isAppearanceLightNavigationBars = prevNav
            }
        } else {
            onDispose { }
        }
    }

    val backProgress = remember { mutableFloatStateOf(0f) }
    PredictiveBackHandler {
        try {
            it.collect { backProgress.floatValue = it.progress }
            backProgress.floatValue = 0f
            onDismiss()
        } catch (_: CancellationException) {
            backProgress.floatValue = 0f
        }
    }

    val containerBg = if (isDarkTheater) Color(0xFF0E1014) else MaterialTheme.colorScheme.background
    val countText = if (state.items.size > 1) {
        "${state.currentIndex + 1} / ${state.items.size}"
    } else {
        ""
    }
    val sizeText = if (currentEntry.sizeBytes > 0L) {
        FileBrowserRepository.formatCompactBytes(currentEntry.sizeBytes)
    } else {
        ""
    }
    val metaText = listOf(countText, sizeText)
        .filter { it.isNotEmpty() }
        .joinToString(" • ")

    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(containerBg)
            .pointerInput(Unit) {
                awaitPointerEventScope {
                    while (true) {
                        val event = awaitPointerEvent()
                        event.changes.forEach { it.consume() }
                    }
                }
            }
    ) {
        Scaffold(
            modifier = Modifier
                .fillMaxSize()
                .graphicsLayer {
                    val progress = backProgress.floatValue
                    scaleX = 1f - 0.035f * progress
                    scaleY = 1f - 0.035f * progress
                    translationX = size.width * 0.06f * progress
                }
                .testTag("file_viewer_dialog"),
            containerColor = containerBg,
            contentWindowInsets = WindowInsets.safeDrawing,
            snackbarHost = {
                SnackbarHost(
                    hostState = viewerSnackbarHostState,
                    modifier = Modifier.padding(horizontal = 16.dp, vertical = 8.dp)
                )
            },
            bottomBar = {
                val barContent: @Composable () -> Unit = {
                    ViewerBottomBar(
                        title = currentEntry.name,
                        metaText = metaText,
                        hasSiblings = state.items.size > 1,
                        canNavigatePrev = state.currentIndex > 0,
                        canNavigateNext = state.currentIndex < state.items.lastIndex,
                        showWallpaperAction = contentKind == ViewerContentKind.IMAGE,
                        wallpaperEnabled = !isResolving && resolveError == null,
                        onClose = onDismiss,
                        onPrev = { onNavigateDelta(-1) },
                        onNext = { onNavigateDelta(1) },
                        onSetWallpaper = { showWallpaperDialog = true },
                        onShare = { onShare(currentEntry) }
                    )
                }
                if (isDarkTheater) {
                    RoverTheme(darkTheme = true) {
                        barContent()
                    }
                } else {
                    barContent()
                }
            }
        ) { innerPadding ->
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .background(containerBg)
                    .padding(innerPadding),
                contentAlignment = Alignment.Center
            ) {
                when {
                    contentKind == ViewerContentKind.UNSUPPORTED -> {
                        ViewerUnsupportedSurface(
                            entry = currentEntry,
                            onShare = { onShare(currentEntry) }
                        )
                    }
                    isResolving -> {
                        Box(modifier = Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                            CircularProgressIndicator(
                                color = if (isDarkTheater) Color.White else MaterialTheme.colorScheme.primary
                            )
                        }
                    }
                    resolveError != null -> {
                        ViewerErrorSurface(
                            message = resolveError ?: "Unable to preview file",
                            isDark = isDarkTheater,
                            onRetry = { reloadNonce++ }
                        )
                    }
                    resolvedSource != null -> {
                        val source = resolvedSource!!
                        when (contentKind) {
                            ViewerContentKind.IMAGE -> ViewerImageSurface(
                                source = source,
                                canSwipePrev = state.currentIndex > 0,
                                canSwipeNext = state.currentIndex < state.items.lastIndex,
                                onSwipeNavigate = onNavigateDelta
                            )
                            ViewerContentKind.VIDEO,
                            ViewerContentKind.AUDIO -> ViewerMediaSurface(
                                entry = currentEntry,
                                isVideo = contentKind == ViewerContentKind.VIDEO,
                                siblingEntries = state.items,
                                viewerRepository = viewerRepository,
                                thumbnailManager = thumbnailManager
                            )
                            ViewerContentKind.PDF -> ViewerPdfSurface(
                                source = source,
                                viewerRepository = viewerRepository
                            )
                            ViewerContentKind.TEXT -> ViewerTextSurface(
                                source = source,
                                viewerRepository = viewerRepository,
                                onCopySuccess = { onShowMessage("Copied text") }
                            )
                            ViewerContentKind.ARCHIVE -> ViewerArchiveSurface(
                                entry = currentEntry,
                                source = source,
                                viewerRepository = viewerRepository,
                                onExtractClick = {
                                    onDismiss()
                                    onExtractArchive(currentEntry)
                                }
                            )
                            ViewerContentKind.UNSUPPORTED -> Unit
                        }
                    }
                }
            }
        }
    }

    if (showWallpaperDialog && contentKind == ViewerContentKind.IMAGE) {
        val hasSystemCropper = remember(viewerRepository) {
            viewerRepository.hasSystemWallpaperCropper()
        }
        val wallpaperFailMsg = stringResource(R.string.wallpaper_update_failed)
        val wallpaperHomeMsg = stringResource(R.string.wallpaper_updated_home)
        val wallpaperLockMsg = stringResource(R.string.wallpaper_updated_lock)
        val wallpaperBothMsg = stringResource(R.string.wallpaper_updated_both)

        fun applyWallpaper(target: WallpaperTarget) {
            if (isApplyingWallpaper) return
            scope.launch {
                isApplyingWallpaper = true
                val res = viewerRepository.setAsWallpaper(
                    entry = currentEntry,
                    target = target,
                    source = resolvedSource
                )
                isApplyingWallpaper = false
                res.fold(
                    onSuccess = {
                        showWallpaperDialog = false
                        val successMsg = when (target) {
                            WallpaperTarget.HOME -> wallpaperHomeMsg
                            WallpaperTarget.LOCK -> wallpaperLockMsg
                            WallpaperTarget.BOTH -> wallpaperBothMsg
                        }
                        viewerSnackbarHostState.showSnackbar(successMsg)
                    },
                    onFailure = { err ->
                        showWallpaperDialog = false
                        viewerSnackbarHostState.showSnackbar(
                            err.message?.takeIf { it.isNotBlank() } ?: wallpaperFailMsg
                        )
                    }
                )
            }
        }

        AlertDialog(
            onDismissRequest = { if (!isApplyingWallpaper) showWallpaperDialog = false },
            modifier = Modifier.testTag("wallpaper_target_dialog"),
            title = {
                Text(
                    text = stringResource(R.string.set_as_wallpaper),
                    style = MaterialTheme.typography.titleLarge
                )
            },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    Text(
                        text = stringResource(R.string.wallpaper_dialog_subtitle),
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                    if (isApplyingWallpaper) {
                        LinearProgressIndicator(modifier = Modifier.fillMaxWidth())
                    }
                    FilledTonalButton(
                        onClick = { applyWallpaper(WallpaperTarget.HOME) },
                        enabled = !isApplyingWallpaper,
                        shape = RoundedCornerShape(14.dp),
                        contentPadding = PaddingValues(horizontal = 16.dp, vertical = 12.dp),
                        modifier = Modifier
                            .fillMaxWidth()
                            .testTag("viewer_wallpaper_home_button")
                    ) {
                        Icon(
                            imageVector = Icons.Rounded.Home,
                            contentDescription = null,
                            modifier = Modifier.size(18.dp)
                        )
                        Spacer(Modifier.width(10.dp))
                        Text(
                            text = stringResource(R.string.wallpaper_home_screen),
                            modifier = Modifier.weight(1f)
                        )
                    }
                    FilledTonalButton(
                        onClick = { applyWallpaper(WallpaperTarget.LOCK) },
                        enabled = !isApplyingWallpaper,
                        shape = RoundedCornerShape(14.dp),
                        contentPadding = PaddingValues(horizontal = 16.dp, vertical = 12.dp),
                        modifier = Modifier
                            .fillMaxWidth()
                            .testTag("viewer_wallpaper_lock_button")
                    ) {
                        Icon(
                            imageVector = Icons.Rounded.Lock,
                            contentDescription = null,
                            modifier = Modifier.size(18.dp)
                        )
                        Spacer(Modifier.width(10.dp))
                        Text(
                            text = stringResource(R.string.wallpaper_lock_screen),
                            modifier = Modifier.weight(1f)
                        )
                    }
                    Button(
                        onClick = { applyWallpaper(WallpaperTarget.BOTH) },
                        enabled = !isApplyingWallpaper,
                        shape = RoundedCornerShape(14.dp),
                        contentPadding = PaddingValues(horizontal = 16.dp, vertical = 12.dp),
                        modifier = Modifier
                            .fillMaxWidth()
                            .testTag("viewer_wallpaper_both_button")
                    ) {
                        Icon(
                            imageVector = Icons.Rounded.Wallpaper,
                            contentDescription = null,
                            modifier = Modifier.size(18.dp)
                        )
                        Spacer(Modifier.width(10.dp))
                        Text(
                            text = stringResource(R.string.wallpaper_both_screens),
                            modifier = Modifier.weight(1f)
                        )
                    }
                    if (hasSystemCropper) {
                        OutlinedButton(
                            onClick = {
                                if (isApplyingWallpaper) return@OutlinedButton
                                scope.launch {
                                    isApplyingWallpaper = true
                                    val intentRes = viewerRepository.createSystemWallpaperIntent(
                                        entry = currentEntry,
                                        source = resolvedSource
                                    )
                                    isApplyingWallpaper = false
                                    intentRes.fold(
                                        onSuccess = { intent ->
                                            showWallpaperDialog = false
                                            runCatching { context.startActivity(intent) }
                                                .onFailure {
                                                    viewerSnackbarHostState.showSnackbar(wallpaperFailMsg)
                                                }
                                        },
                                        onFailure = {
                                            showWallpaperDialog = false
                                            viewerSnackbarHostState.showSnackbar(wallpaperFailMsg)
                                        }
                                    )
                                }
                            },
                            enabled = !isApplyingWallpaper,
                            shape = RoundedCornerShape(14.dp),
                            contentPadding = PaddingValues(horizontal = 16.dp, vertical = 12.dp),
                            modifier = Modifier
                                .fillMaxWidth()
                                .testTag("viewer_wallpaper_system_button")
                        ) {
                            Icon(
                                imageVector = Icons.Rounded.Crop,
                                contentDescription = null,
                                modifier = Modifier.size(18.dp)
                            )
                            Spacer(Modifier.width(10.dp))
                            Text(
                                text = stringResource(R.string.wallpaper_system_crop),
                                modifier = Modifier.weight(1f)
                            )
                        }
                    }
                }
            },
            confirmButton = {},
            dismissButton = {
                TextButton(
                    onClick = { showWallpaperDialog = false },
                    enabled = !isApplyingWallpaper,
                    modifier = Modifier.testTag("viewer_wallpaper_cancel_button")
                ) {
                    Text("Cancel")
                }
            }
        )
    }
}

@Composable
private fun ViewerBottomBar(
    title: String,
    metaText: String,
    hasSiblings: Boolean,
    canNavigatePrev: Boolean,
    canNavigateNext: Boolean,
    showWallpaperAction: Boolean,
    wallpaperEnabled: Boolean,
    onClose: () -> Unit,
    onPrev: () -> Unit,
    onNext: () -> Unit,
    onSetWallpaper: () -> Unit,
    onShare: () -> Unit
) {
    Surface(
        shape = RectangleShape,
        color = MaterialTheme.colorScheme.surfaceContainerHigh,
        tonalElevation = 3.dp,
        modifier = Modifier
            .fillMaxWidth()
            .testTag("viewer_bottom_bar")
    ) {
        Column(modifier = Modifier.fillMaxWidth()) {
            HorizontalDivider(
                thickness = 1.dp,
                color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.28f)
            )
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .windowInsetsPadding(
                        WindowInsets.safeDrawing.only(
                            WindowInsetsSides.Horizontal + WindowInsetsSides.Bottom
                        )
                    )
                    .padding(horizontal = 16.dp, vertical = 12.dp),
                verticalArrangement = Arrangement.spacedBy(10.dp)
            ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                Text(
                    text = title,
                    style = MaterialTheme.typography.titleSmall,
                    fontWeight = FontWeight.SemiBold,
                    color = MaterialTheme.colorScheme.onSurface,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier
                        .weight(1f)
                        .testTag("viewer_title_text")
                )
                if (metaText.isNotEmpty()) {
                    Text(
                        text = metaText,
                        style = MaterialTheme.typography.labelMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        maxLines = 1,
                        modifier = Modifier.testTag("viewer_meta_text")
                    )
                }
            }

            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                FilledTonalIconButton(
                    onClick = onClose,
                    shape = CircleShape,
                    colors = IconButtonDefaults.filledTonalIconButtonColors(
                        containerColor = MaterialTheme.colorScheme.surfaceContainerHighest,
                        contentColor = MaterialTheme.colorScheme.onSurface
                    ),
                    modifier = Modifier
                        .size(44.dp)
                        .testTag("viewer_close_button")
                ) {
                    Icon(
                        imageVector = Icons.Rounded.Close,
                        contentDescription = "Close viewer"
                    )
                }

                if (hasSiblings) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(4.dp)
                    ) {
                        FilledTonalIconButton(
                            onClick = onPrev,
                            enabled = canNavigatePrev,
                            shape = RoundedCornerShape(
                                topStart = 22.dp,
                                bottomStart = 22.dp,
                                topEnd = 8.dp,
                                bottomEnd = 8.dp
                            ),
                            colors = IconButtonDefaults.filledTonalIconButtonColors(
                                containerColor = MaterialTheme.colorScheme.surfaceContainerHighest,
                                contentColor = MaterialTheme.colorScheme.onSurface
                            ),
                            modifier = Modifier
                                .size(width = 44.dp, height = 44.dp)
                                .testTag("viewer_prev_button")
                        ) {
                            Icon(
                                imageVector = Icons.AutoMirrored.Rounded.KeyboardArrowLeft,
                                contentDescription = "Previous file"
                            )
                        }
                        FilledTonalIconButton(
                            onClick = onNext,
                            enabled = canNavigateNext,
                            shape = RoundedCornerShape(
                                topStart = 8.dp,
                                bottomStart = 8.dp,
                                topEnd = 22.dp,
                                bottomEnd = 22.dp
                            ),
                            colors = IconButtonDefaults.filledTonalIconButtonColors(
                                containerColor = MaterialTheme.colorScheme.surfaceContainerHighest,
                                contentColor = MaterialTheme.colorScheme.onSurface
                            ),
                            modifier = Modifier
                                .size(width = 44.dp, height = 44.dp)
                                .testTag("viewer_next_button")
                        ) {
                            Icon(
                                imageVector = Icons.AutoMirrored.Rounded.KeyboardArrowRight,
                                contentDescription = "Next file"
                            )
                        }
                    }
                }

                Spacer(modifier = Modifier.weight(1f))

                if (showWallpaperAction) {
                    FilledTonalIconButton(
                        onClick = onSetWallpaper,
                        enabled = wallpaperEnabled,
                        shape = CircleShape,
                        colors = IconButtonDefaults.filledTonalIconButtonColors(
                            containerColor = MaterialTheme.colorScheme.secondaryContainer,
                            contentColor = MaterialTheme.colorScheme.onSecondaryContainer
                        ),
                        modifier = Modifier
                            .size(44.dp)
                            .testTag("viewer_wallpaper_button")
                    ) {
                        Icon(
                            imageVector = Icons.Rounded.Wallpaper,
                            contentDescription = stringResource(R.string.set_as_wallpaper)
                        )
                    }
                }

                Button(
                    onClick = onShare,
                    shape = CircleShape,
                    contentPadding = PaddingValues(horizontal = 16.dp, vertical = 0.dp),
                    modifier = Modifier
                        .height(44.dp)
                        .testTag("viewer_share_button")
                ) {
                    Icon(
                        imageVector = Icons.Rounded.Share,
                        contentDescription = null,
                        modifier = Modifier.size(18.dp)
                    )
                    Spacer(modifier = Modifier.width(6.dp))
                    Text(
                        text = "Share",
                        style = MaterialTheme.typography.labelLarge
                    )
                }
            }
            }
        }
    }
}

private tailrec fun Context.findHostActivity(): Activity? = when (this) {
    is Activity -> this
    is ContextWrapper -> baseContext.findHostActivity()
    else -> null
}

@Composable
private fun ViewerImageSurface(
    source: ResolvedViewerSource,
    canSwipePrev: Boolean,
    canSwipeNext: Boolean,
    onSwipeNavigate: (Int) -> Unit
) {
    val context = LocalContext.current
    var scale by remember(source.entry.id) { mutableFloatStateOf(1f) }
    var offsetX by remember(source.entry.id) { mutableFloatStateOf(0f) }
    var offsetY by remember(source.entry.id) { mutableFloatStateOf(0f) }

    BoxWithConstraints(
        modifier = Modifier
            .fillMaxSize()
            .background(Color(0xFF0E1014))
            .testTag("viewer_image_surface"),
        contentAlignment = Alignment.Center
    ) {
        val maxW = constraints.maxWidth.toFloat().coerceAtLeast(1f)
        val maxH = constraints.maxHeight.toFloat().coerceAtLeast(1f)

        val imageModel = remember(source.uri) {
            ImageRequest.Builder(context)
                .data(source.uri)
                .crossfade(true)
                .build()
        }

        AsyncImage(
            model = imageModel,
            contentDescription = source.entry.name,
            contentScale = ContentScale.Fit,
            modifier = Modifier
                .fillMaxSize()
                .pointerInput(source.entry.id) {
                    detectTapGestures(
                        onDoubleTap = {
                            if (scale > 1.05f) {
                                scale = 1f
                                offsetX = 0f
                                offsetY = 0f
                            } else {
                                scale = 2.5f
                            }
                        }
                    )
                }
                .pointerInput(source.entry.id, canSwipePrev, canSwipeNext) {
                    detectTransformGestures { _, pan, zoom, _ ->
                        val nextScale = (scale * zoom).coerceIn(1f, 5f)
                        scale = nextScale
                        if (nextScale <= 1.02f) {
                            offsetX = 0f
                            offsetY = 0f
                        } else {
                            val maxOffsetX = (maxW * (nextScale - 1f)) / 2f
                            val maxOffsetY = (maxH * (nextScale - 1f)) / 2f
                            offsetX = (offsetX + pan.x).coerceIn(-maxOffsetX, maxOffsetX)
                            offsetY = (offsetY + pan.y).coerceIn(-maxOffsetY, maxOffsetY)
                        }
                    }
                }
                .then(
                    if (scale <= 1.02f && (canSwipePrev || canSwipeNext)) {
                        var totalDrag = 0f
                        Modifier.pointerInput(source.entry.id, canSwipePrev, canSwipeNext) {
                            detectHorizontalDragGestures(
                                onDragStart = { totalDrag = 0f },
                                onDragEnd = {
                                    if (totalDrag < -140f && canSwipeNext) {
                                        onSwipeNavigate(1)
                                    } else if (totalDrag > 140f && canSwipePrev) {
                                        onSwipeNavigate(-1)
                                    }
                                }
                            ) { _, dragAmount ->
                                totalDrag += dragAmount
                            }
                        }
                    } else {
                        Modifier
                    }
                )
                .graphicsLayer {
                    scaleX = scale
                    scaleY = scale
                    translationX = offsetX
                    translationY = offsetY
                }
        )
    }
}

@OptIn(UnstableApi::class)
@Composable
private fun ViewerMediaSurface(
    entry: BrowserEntry,
    isVideo: Boolean,
    siblingEntries: List<BrowserEntry>,
    viewerRepository: FileViewerRepository,
    thumbnailManager: ThumbnailManager
) {
    val context = LocalContext.current
    var activePlayer by remember { mutableStateOf<Player?>(null) }
    var ownedFallbackPlayer by remember { mutableStateOf<ExoPlayer?>(null) }
    var playerError by remember(entry.id) { mutableStateOf<String?>(null) }
    var isPlaying by remember { mutableStateOf(false) }
    var durationMs by remember { mutableLongStateOf(0L) }
    var positionMs by remember { mutableLongStateOf(0L) }
    var mediaTitle by remember(entry.id) { mutableStateOf(entry.name) }

    DisposableEffect(context) {
        var released = false
        val sessionToken = SessionToken(
            context,
            ComponentName(context, RoverPlaybackService::class.java)
        )
        val controllerFuture = MediaController.Builder(context, sessionToken).buildAsync()
        controllerFuture.addListener(
            {
                if (released) return@addListener
                val resolved = runCatching { controllerFuture.get() }.getOrNull()
                if (resolved != null) {
                    activePlayer = resolved
                } else {
                    val localPlayer = ExoPlayer.Builder(context).build()
                    ownedFallbackPlayer = localPlayer
                    activePlayer = localPlayer
                }
            },
            ContextCompat.getMainExecutor(context)
        )

        onDispose {
            released = true
            runCatching { MediaController.releaseFuture(controllerFuture) }
            if (isVideo) {
                activePlayer?.pause()
            }
            ownedFallbackPlayer?.release()
            ownedFallbackPlayer = null
            activePlayer = null
        }
    }

    LaunchedEffect(activePlayer, entry.id) {
        val player = activePlayer ?: return@LaunchedEffect
        playerError = null
        val (playlist, startIndex) = viewerRepository.buildMediaPlaylist(siblingEntries, entry)
        if (playlist.isEmpty()) {
            playerError = "Unable to load media file"
            return@LaunchedEffect
        }
        val existingIdx = (0 until player.mediaItemCount).firstOrNull { idx ->
            player.getMediaItemAt(idx).mediaId == entry.id
        }
        if (existingIdx != null && player.mediaItemCount == playlist.size) {
            if (player.currentMediaItemIndex != existingIdx) {
                player.seekTo(existingIdx, 0L)
            }
        } else {
            player.setMediaItems(playlist, startIndex, 0L)
            player.prepare()
        }
        player.playWhenReady = true
    }

    DisposableEffect(activePlayer) {
        val player = activePlayer
        if (player == null) {
            onDispose { }
        } else {
            val listener = object : Player.Listener {
                override fun onIsPlayingChanged(playing: Boolean) {
                    isPlaying = playing
                }

                override fun onPlaybackStateChanged(playbackState: Int) {
                    durationMs = player.duration.coerceAtLeast(0L)
                    positionMs = player.currentPosition.coerceAtLeast(0L)
                }

                override fun onMediaItemTransition(mediaItem: androidx.media3.common.MediaItem?, reason: Int) {
                    val title = mediaItem?.mediaMetadata?.title?.toString()
                    if (!title.isNullOrBlank()) {
                        mediaTitle = title
                    }
                    durationMs = player.duration.coerceAtLeast(0L)
                }

                override fun onPlayerError(error: androidx.media3.common.PlaybackException) {
                    playerError = error.localizedMessage ?: "Playback unsupported on this device"
                }
            }
            player.addListener(listener)
            isPlaying = player.isPlaying
            durationMs = player.duration.coerceAtLeast(0L)
            positionMs = player.currentPosition.coerceAtLeast(0L)
            onDispose {
                player.removeListener(listener)
            }
        }
    }

    LaunchedEffect(activePlayer, isPlaying) {
        val player = activePlayer ?: return@LaunchedEffect
        while (isActive) {
            positionMs = player.currentPosition.coerceAtLeast(0L)
            durationMs = player.duration.coerceAtLeast(0L)
            isPlaying = player.isPlaying
            delay(if (isPlaying) 250L else 600L)
        }
    }

    if (playerError != null) {
        ViewerErrorSurface(
            message = playerError ?: "Playback error",
            isDark = isVideo,
            onRetry = {
                playerError = null
                activePlayer?.prepare()
                activePlayer?.play()
            }
        )
        return
    }

    if (isVideo) {
        Box(
            modifier = Modifier
                .fillMaxSize()
                .background(Color(0xFF0E1014))
                .testTag("viewer_video_surface"),
            contentAlignment = Alignment.Center
        ) {
            val player = activePlayer
            if (player == null) {
                CircularProgressIndicator(color = Color.White)
            } else {
                AndroidView(
                    factory = { ctx ->
                        PlayerView(ctx).apply {
                            useController = true
                            resizeMode = AspectRatioFrameLayout.RESIZE_MODE_FIT
                            layoutParams = FrameLayout.LayoutParams(
                                ViewGroup.LayoutParams.MATCH_PARENT,
                                ViewGroup.LayoutParams.MATCH_PARENT
                            )
                        }
                    },
                    update = { pv ->
                        if (pv.player !== player) {
                            pv.player = player
                        }
                    },
                    onRelease = { pv ->
                        pv.player = null
                    },
                    modifier = Modifier.fillMaxSize()
                )
            }
        }
    } else {
        ViewerAudioSurface(
            entry = entry,
            title = mediaTitle,
            player = activePlayer,
            isPlaying = isPlaying,
            positionMs = positionMs,
            durationMs = durationMs,
            thumbnailManager = thumbnailManager
        )
    }
}

@Composable
private fun ViewerAudioSurface(
    entry: BrowserEntry,
    title: String,
    player: Player?,
    isPlaying: Boolean,
    positionMs: Long,
    durationMs: Long,
    thumbnailManager: ThumbnailManager
) {
    val artwork by produceState<ImageBitmap?>(
        initialValue = thumbnailManager.getMemoryCached(entry),
        key1 = entry.id
    ) {
        if (value == null) {
            value = thumbnailManager.loadThumbnail(entry, targetPx = 480)
        }
    }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .verticalScroll(rememberScrollState())
            .padding(horizontal = 24.dp, vertical = 20.dp)
            .testTag("viewer_audio_surface"),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.Center
    ) {
        Surface(
            color = MaterialTheme.colorScheme.surfaceContainerHigh,
            shape = RoundedCornerShape(36.dp),
            border = BorderStroke(
                1.dp,
                MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.45f)
            ),
            tonalElevation = 2.dp,
            modifier = Modifier
                .size(232.dp)
                .aspectRatio(1f)
        ) {
            Box(contentAlignment = Alignment.Center) {
                val bmp = artwork
                if (bmp != null) {
                    Image(
                        bitmap = bmp,
                        contentDescription = title,
                        contentScale = ContentScale.Crop,
                        modifier = Modifier.fillMaxSize()
                    )
                } else {
                    Icon(
                        imageVector = Icons.Rounded.MusicNote,
                        contentDescription = title,
                        tint = MaterialTheme.colorScheme.primary,
                        modifier = Modifier.size(84.dp)
                    )
                }
            }
        }

        Spacer(Modifier.height(28.dp))

        Text(
            text = title,
            style = MaterialTheme.typography.headlineSmall,
            fontWeight = FontWeight.SemiBold,
            textAlign = TextAlign.Center,
            maxLines = 2,
            overflow = TextOverflow.Ellipsis
        )

        Spacer(Modifier.height(20.dp))

        val safeDuration = durationMs.coerceAtLeast(1L)
        Slider(
            value = (positionMs.toFloat() / safeDuration.toFloat()).coerceIn(0f, 1f),
            onValueChange = { fraction ->
                player?.seekTo((fraction * safeDuration).toLong())
            },
            enabled = player != null && durationMs > 0L,
            modifier = Modifier.fillMaxWidth()
        )

        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween
        ) {
            Text(
                text = DateUtils.formatElapsedTime(positionMs / 1000L),
                style = MaterialTheme.typography.labelMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
            Text(
                text = DateUtils.formatElapsedTime(durationMs / 1000L),
                style = MaterialTheme.typography.labelMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
        }

        Spacer(Modifier.height(20.dp))

        val playCorner by animateDpAsState(
            targetValue = if (isPlaying) 20.dp else 34.dp,
            animationSpec = RoverExpressiveMotion.cornerMorphSpring,
            label = "audio_play_corner"
        )

        Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(16.dp)
        ) {
            FilledTonalIconButton(
                onClick = { player?.seekToPreviousMediaItem() },
                enabled = player?.hasPreviousMediaItem() == true,
                shape = CircleShape,
                colors = IconButtonDefaults.filledTonalIconButtonColors(
                    containerColor = MaterialTheme.colorScheme.surfaceContainerHighest,
                    contentColor = MaterialTheme.colorScheme.onSurface
                ),
                modifier = Modifier.size(52.dp)
            ) {
                Icon(
                    imageVector = Icons.Rounded.SkipPrevious,
                    contentDescription = "Previous track",
                    modifier = Modifier.size(28.dp)
                )
            }

            Surface(
                onClick = {
                    val p = player ?: return@Surface
                    if (p.isPlaying) p.pause() else p.play()
                },
                enabled = player != null,
                shape = RoundedCornerShape(playCorner),
                color = MaterialTheme.colorScheme.primary,
                contentColor = MaterialTheme.colorScheme.onPrimary,
                shadowElevation = 2.dp,
                modifier = Modifier
                    .size(68.dp)
                    .testTag("viewer_audio_play_pause")
            ) {
                Box(contentAlignment = Alignment.Center) {
                    Icon(
                        imageVector = if (isPlaying) Icons.Rounded.Pause else Icons.Rounded.PlayArrow,
                        contentDescription = if (isPlaying) "Pause" else "Play",
                        modifier = Modifier.size(32.dp)
                    )
                }
            }

            FilledTonalIconButton(
                onClick = { player?.seekToNextMediaItem() },
                enabled = player?.hasNextMediaItem() == true,
                shape = CircleShape,
                colors = IconButtonDefaults.filledTonalIconButtonColors(
                    containerColor = MaterialTheme.colorScheme.surfaceContainerHighest,
                    contentColor = MaterialTheme.colorScheme.onSurface
                ),
                modifier = Modifier.size(52.dp)
            ) {
                Icon(
                    imageVector = Icons.Rounded.SkipNext,
                    contentDescription = "Next track",
                    modifier = Modifier.size(28.dp)
                )
            }
        }
    }
}

@Composable
private fun ViewerPdfSurface(
    source: ResolvedViewerSource,
    viewerRepository: FileViewerRepository
) {
    var session by remember(source.uri) { mutableStateOf<PdfDocumentSession?>(null) }
    var loadError by remember(source.uri) { mutableStateOf<String?>(null) }
    var scale by remember(source.uri) { mutableFloatStateOf(1f) }
    var offsetX by remember(source.uri) { mutableFloatStateOf(0f) }

    LaunchedEffect(source.uri) {
        loadError = null
        val res = viewerRepository.openPdfSession(source)
        res.fold(
            onSuccess = { session = it },
            onFailure = { loadError = it.message ?: "Unable to render PDF" }
        )
    }

    DisposableEffect(session) {
        val current = session
        onDispose {
            current?.close()
        }
    }

    when {
        loadError != null -> {
            ViewerErrorSurface(
                message = loadError ?: "Unable to open PDF",
                isDark = false,
                onRetry = null
            )
        }
        session == null -> {
            Box(modifier = Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                CircularProgressIndicator()
            }
        }
        else -> {
            val activeSession = session!!
            val listState = rememberLazyListState()
            val currentPage by remember {
                derivedStateOf { (listState.firstVisibleItemIndex + 1).coerceIn(1, activeSession.pageCount.coerceAtLeast(1)) }
            }

            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .background(MaterialTheme.colorScheme.surfaceContainerLowest)
                    .testTag("viewer_pdf_surface")
            ) {
                LazyColumn(
                    state = listState,
                    modifier = Modifier
                        .fillMaxSize()
                        .pointerInput(source.uri) {
                            detectTransformGestures { _, pan, zoom, _ ->
                                val next = (scale * zoom).coerceIn(1f, 3f)
                                scale = next
                                if (next <= 1.02f) {
                                    offsetX = 0f
                                } else {
                                    offsetX = (offsetX + pan.x).coerceIn(-600f, 600f)
                                }
                            }
                        }
                        .graphicsLayer {
                            scaleX = scale
                            scaleY = scale
                            translationX = offsetX
                        },
                    contentPadding = PaddingValues(
                        start = 12.dp,
                        end = 12.dp,
                        top = 12.dp,
                        bottom = 72.dp
                    ),
                    verticalArrangement = Arrangement.spacedBy(12.dp)
                ) {
                    items(activeSession.pageCount, key = { it }) { pageIndex ->
                        PdfPageCard(session = activeSession, pageIndex = pageIndex)
                    }
                }

                if (activeSession.pageCount > 0) {
                    Surface(
                        color = MaterialTheme.colorScheme.inverseSurface.copy(alpha = 0.88f),
                        shape = CircleShape,
                        modifier = Modifier
                            .align(Alignment.BottomCenter)
                            .padding(bottom = 16.dp)
                    ) {
                        Text(
                            text = "Page $currentPage / ${activeSession.pageCount}",
                            style = MaterialTheme.typography.labelMedium,
                            color = MaterialTheme.colorScheme.inverseOnSurface,
                            modifier = Modifier.padding(horizontal = 14.dp, vertical = 6.dp)
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun PdfPageCard(
    session: PdfDocumentSession,
    pageIndex: Int
) {
    val pageBitmap by produceState<ImageBitmap?>(
        initialValue = null,
        key1 = session,
        key2 = pageIndex
    ) {
        value = session.renderPage(pageIndex)
    }

    Surface(
        color = Color.White,
        shape = RoundedCornerShape(10.dp),
        tonalElevation = 1.dp,
        shadowElevation = 2.dp,
        modifier = Modifier.fillMaxWidth()
    ) {
        val bmp = pageBitmap
        if (bmp != null) {
            Image(
                bitmap = bmp,
                contentDescription = "Page ${pageIndex + 1}",
                contentScale = ContentScale.FillWidth,
                modifier = Modifier
                    .fillMaxWidth()
                    .aspectRatio(bmp.width.toFloat() / bmp.height.coerceAtLeast(1).toFloat())
            )
        } else {
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .height(360.dp),
                contentAlignment = Alignment.Center
            ) {
                CircularProgressIndicator(modifier = Modifier.size(28.dp))
            }
        }
    }
}

@Composable
private fun ViewerTextSurface(
    source: ResolvedViewerSource,
    viewerRepository: FileViewerRepository,
    onCopySuccess: () -> Unit
) {
    val clipboard = LocalClipboardManager.current
    var preview by remember(source.uri) { mutableStateOf<TextPreviewContent?>(null) }
    var loadError by remember(source.uri) { mutableStateOf<String?>(null) }
    var showLineNumbers by remember { mutableStateOf(true) }
    var wordWrap by remember { mutableStateOf(true) }

    LaunchedEffect(source.uri) {
        loadError = null
        val res = viewerRepository.loadTextPreview(source)
        res.fold(
            onSuccess = { preview = it },
            onFailure = { loadError = it.message ?: "Unable to read text file" }
        )
    }

    when {
        loadError != null -> {
            ViewerErrorSurface(
                message = loadError ?: "Unable to read file",
                isDark = false,
                onRetry = null
            )
        }
        preview == null -> {
            Box(modifier = Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                CircularProgressIndicator()
            }
        }
        else -> {
            val content = preview!!
            Column(
                modifier = Modifier
                    .fillMaxSize()
                    .testTag("viewer_text_surface")
            ) {
                Surface(
                    color = MaterialTheme.colorScheme.surfaceContainerLow,
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 14.dp, vertical = 6.dp),
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        FilterChip(
                            selected = showLineNumbers,
                            onClick = { showLineNumbers = !showLineNumbers },
                            label = { Text("Lines") }
                        )
                        FilterChip(
                            selected = wordWrap,
                            onClick = { wordWrap = !wordWrap },
                            label = { Text("Wrap") }
                        )
                        Spacer(Modifier.weight(1f))
                        IconButton(
                            onClick = {
                                clipboard.setText(AnnotatedString(content.lines.joinToString("\n")))
                                onCopySuccess()
                            },
                            modifier = Modifier.testTag("viewer_copy_text_button")
                        ) {
                            Icon(Icons.Rounded.ContentCopy, contentDescription = "Copy text")
                        }
                    }
                }

                val scrollModifier = if (wordWrap) {
                    Modifier.fillMaxWidth()
                } else {
                    Modifier
                        .fillMaxWidth()
                        .horizontalScroll(rememberScrollState())
                }

                SelectionContainer(modifier = Modifier.weight(1f).fillMaxWidth()) {
                    LazyColumn(
                        modifier = scrollModifier.fillMaxSize(),
                        contentPadding = PaddingValues(
                            start = 12.dp,
                            end = 12.dp,
                            top = 10.dp,
                            bottom = 32.dp
                        )
                    ) {
                        itemsIndexed(content.lines) { idx, line ->
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(vertical = 1.dp),
                                verticalAlignment = Alignment.Top
                            ) {
                                if (showLineNumbers) {
                                    Text(
                                        text = "${idx + 1}".padStart(4, ' '),
                                        style = MaterialTheme.typography.bodySmall.copy(
                                            fontFamily = FontFamily.Monospace
                                        ),
                                        color = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.65f),
                                        modifier = Modifier.padding(end = 12.dp)
                                    )
                                }
                                Text(
                                    text = line.ifEmpty { " " },
                                    style = MaterialTheme.typography.bodySmall.copy(
                                        fontFamily = FontFamily.Monospace
                                    ),
                                    softWrap = wordWrap
                                )
                            }
                        }

                        if (content.isTruncated) {
                            item {
                                Surface(
                                    color = MaterialTheme.colorScheme.surfaceContainerHigh,
                                    shape = RoundedCornerShape(14.dp),
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .padding(top = 14.dp)
                                ) {
                                    Box(modifier = Modifier.padding(14.dp)) {
                                        Text(
                                            text = "Preview truncated for large file",
                                            style = MaterialTheme.typography.bodySmall,
                                            color = MaterialTheme.colorScheme.onSurfaceVariant
                                        )
                                    }
                                }
                            }
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun ViewerArchiveSurface(
    entry: BrowserEntry,
    source: ResolvedViewerSource,
    viewerRepository: FileViewerRepository,
    onExtractClick: () -> Unit
) {
    var archive by remember(source.uri) { mutableStateOf<ArchivePreviewContent?>(null) }
    var loadError by remember(source.uri) { mutableStateOf<String?>(null) }

    LaunchedEffect(source.uri) {
        loadError = null
        val res = viewerRepository.loadArchivePreview(source)
        res.fold(
            onSuccess = { archive = it },
            onFailure = { loadError = it.message ?: "Unable to read archive" }
        )
    }

    when {
        loadError != null -> {
            ViewerErrorSurface(
                message = loadError ?: "Unable to open archive",
                isDark = false,
                onRetry = null
            )
        }
        archive == null -> {
            Box(modifier = Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                CircularProgressIndicator()
            }
        }
        else -> {
            val data = archive!!
            Column(
                modifier = Modifier
                    .fillMaxSize()
                    .testTag("viewer_archive_surface")
            ) {
                Surface(
                    color = MaterialTheme.colorScheme.surfaceContainerLow,
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 16.dp, vertical = 10.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.SpaceBetween
                    ) {
                        Column(modifier = Modifier.weight(1f)) {
                            Text(
                                text = "${data.formatLabel} • ${data.entries.size} entries",
                                style = MaterialTheme.typography.titleSmall
                            )
                            Text(
                                text = "Uncompressed ${FileBrowserRepository.formatCompactBytes(data.totalUncompressedBytes)}",
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                        if (entry.isZipArchive) {
                            FilledTonalButton(
                                onClick = onExtractClick,
                                shape = RoundedCornerShape(14.dp),
                                modifier = Modifier.testTag("viewer_archive_extract_button")
                            ) {
                                Icon(
                                    imageVector = ImageVector.vectorResource(R.drawable.folder_zip_24),
                                    contentDescription = null,
                                    modifier = Modifier.size(18.dp)
                                )
                                Spacer(Modifier.width(6.dp))
                                Text("Extract")
                            }
                        }
                    }
                }

                LazyColumn(
                    modifier = Modifier
                        .weight(1f)
                        .fillMaxWidth(),
                    contentPadding = PaddingValues(
                        start = 12.dp,
                        end = 12.dp,
                        top = 8.dp,
                        bottom = 28.dp
                    ),
                    verticalArrangement = Arrangement.spacedBy(2.dp)
                ) {
                    itemsIndexed(data.entries, key = { idx, item -> "$idx:${item.name}" }) { _, item ->
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(horizontal = 8.dp, vertical = 9.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(12.dp)
                        ) {
                            Icon(
                                imageVector = if (item.isDirectory) {
                                    Icons.Rounded.Folder
                                } else {
                                    Icons.AutoMirrored.Rounded.InsertDriveFile
                                },
                                contentDescription = null,
                                tint = if (item.isDirectory) {
                                    MaterialTheme.colorScheme.primary
                                } else {
                                    MaterialTheme.colorScheme.onSurfaceVariant
                                },
                                modifier = Modifier.size(22.dp)
                            )
                            Text(
                                text = item.name,
                                style = MaterialTheme.typography.bodyMedium,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                                modifier = Modifier.weight(1f)
                            )
                            if (!item.isDirectory) {
                                Text(
                                    text = FileBrowserRepository.formatCompactBytes(item.sizeBytes),
                                    style = MaterialTheme.typography.labelMedium,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant
                                )
                            }
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun ViewerUnsupportedSurface(
    entry: BrowserEntry,
    onShare: () -> Unit
) {
    Column(
        modifier = Modifier
            .fillMaxSize()
            .verticalScroll(rememberScrollState())
            .padding(24.dp)
            .testTag("viewer_unsupported_surface"),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.Center
    ) {
        Surface(
            color = MaterialTheme.colorScheme.surfaceContainerHigh,
            shape = RoundedCornerShape(24.dp),
            modifier = Modifier.size(88.dp)
        ) {
            Box(contentAlignment = Alignment.Center) {
                Icon(
                    imageVector = Icons.AutoMirrored.Rounded.InsertDriveFile,
                    contentDescription = null,
                    tint = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.size(44.dp)
                )
            }
        }
        Spacer(Modifier.height(16.dp))
        Text(
            text = entry.name,
            style = MaterialTheme.typography.titleMedium,
            textAlign = TextAlign.Center,
            maxLines = 2,
            overflow = TextOverflow.Ellipsis
        )
        Spacer(Modifier.height(6.dp))
        val infoLine = listOfNotNull(
            entry.mimeType.takeIf { it.isNotBlank() && it != "*/*" },
            entry.sizeBytes.takeIf { it > 0L }?.let { FileBrowserRepository.formatCompactBytes(it) }
        ).joinToString(" • ")
        if (infoLine.isNotEmpty()) {
            Text(
                text = infoLine,
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
            Spacer(Modifier.height(6.dp))
        }
        Text(
            text = "No built-in preview for this file format",
            style = MaterialTheme.typography.bodyMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            textAlign = TextAlign.Center
        )
        Spacer(Modifier.height(22.dp))
        Button(
            onClick = onShare,
            shape = RoundedCornerShape(16.dp),
            modifier = Modifier.testTag("viewer_fallback_share")
        ) {
            Icon(
                imageVector = Icons.Rounded.Share,
                contentDescription = null,
                modifier = Modifier.size(18.dp)
            )
            Spacer(Modifier.width(8.dp))
            Text("Share")
        }
    }
}

@Composable
private fun ViewerErrorSurface(
    message: String,
    isDark: Boolean,
    onRetry: (() -> Unit)?
) {
    val contentColor = if (isDark) Color.White else MaterialTheme.colorScheme.onSurface
    Column(
        modifier = Modifier
            .fillMaxSize()
            .verticalScroll(rememberScrollState())
            .padding(24.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.Center
    ) {
        Icon(
            imageVector = Icons.Rounded.ErrorOutline,
            contentDescription = null,
            tint = MaterialTheme.colorScheme.error,
            modifier = Modifier.size(44.dp)
        )
        Spacer(Modifier.height(12.dp))
        Text(
            text = message,
            style = MaterialTheme.typography.bodyMedium,
            color = contentColor,
            textAlign = TextAlign.Center
        )
        if (onRetry != null) {
            Spacer(Modifier.height(18.dp))
            OutlinedButton(onClick = onRetry) {
                Text("Retry", color = contentColor)
            }
        }
    }
}
