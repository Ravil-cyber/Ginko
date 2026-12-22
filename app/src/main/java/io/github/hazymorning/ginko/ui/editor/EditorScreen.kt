package io.github.hazymorning.ginko.ui.editor

import android.Manifest
import android.appwidget.AppWidgetManager
import android.content.ClipData
import android.content.pm.PackageManager
import android.os.Build
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.ime
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.FloatingToolbarDefaults
import androidx.compose.material3.HorizontalFloatingToolbar
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.IconToggleButton
import androidx.compose.material3.LocalTextStyle
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SnackbarDuration
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.SnackbarResult
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.ClipEntry
import androidx.compose.ui.platform.LocalClipboard
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalResources
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.LifecycleResumeEffect
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import io.github.hazymorning.ginko.R
import io.github.hazymorning.ginko.template.TemplatePermissions
import io.github.hazymorning.ginko.ui.common.AppSnackbarHost
import io.github.hazymorning.ginko.ui.common.BackButton
import io.github.hazymorning.ginko.ui.common.ConfirmDialog
import io.github.hazymorning.ginko.ui.common.PinSizeDialog
import io.github.hazymorning.ginko.ui.common.PermissionsSheet
import io.github.hazymorning.ginko.ui.common.WallpaperScreen
import io.github.hazymorning.ginko.ui.common.permissionText
import io.github.hazymorning.ginko.ui.common.screenBarColors
import io.github.hazymorning.ginko.ui.common.withoutBottom
import io.github.hazymorning.ginko.ui.theme.AppColors
import kotlinx.coroutines.launch

@Composable
fun EditorScreen(
    templateId: String,
    widgetError: String?,
    widgetId: Int,
    laterWidgetError: String?,
    onLaterWidgetShown: () -> Unit,
    onBack: () -> Unit,
    laterWidgetId: Int = AppWidgetManager.INVALID_APPWIDGET_ID,
    canAddToHomeScreen: Boolean = false,
    viewModel: EditorViewModel =
        viewModel(key = templateId, factory = EditorViewModel.factory(templateId, widgetError, widgetId)),
) {
    // Opened again from a widget while this editor is open.
    LaunchedEffect(laterWidgetError, laterWidgetId) {
        if (laterWidgetId != AppWidgetManager.INVALID_APPWIDGET_ID) viewModel.openFor(laterWidgetId)
        if (laterWidgetError != null) viewModel.showWidgetError(laterWidgetError)
        if (laterWidgetError != null || laterWidgetId != AppWidgetManager.INVALID_APPWIDGET_ID) onLaterWidgetShown()
    }
    LaunchedEffect(viewModel.closeRequested) {
        if (viewModel.closeRequested) onBack()
    }
    LifecycleResumeEffect(viewModel) {
        viewModel.refresh()
        onPauseOrDispose {}
    }
    val snackbar = remember { SnackbarHostState() }
    val scope = rememberCoroutineScope()
    val resources = LocalResources.current
    LaunchedEffect(viewModel) {
        viewModel.eventFlow.collect { event ->
            launch {
                when (event) {
                    is EditorEvent.Saved -> {
                        snackbar.showSnackbar(
                            if (event.widgetCount == 0) {
                                resources.getString(R.string.editor_saved)
                            } else {
                                resources.getQuantityString(
                                    R.plurals.editor_saved_widgets,
                                    event.widgetCount,
                                    event.widgetCount,
                                )
                            },
                        )
                    }

                    EditorEvent.PinUnsupported -> snackbar.showSnackbar(resources.getString(R.string.pin_unsupported))

                    EditorEvent.PreviewOutdated -> snackbar.showSnackbar(resources.getString(R.string.tap_outdated))

                    EditorEvent.ActionAssigned -> {
                        val result =
                            snackbar.showSnackbar(
                                resources.getString(R.string.tap_assigned),
                                actionLabel = resources.getString(R.string.action_save),
                                duration = SnackbarDuration.Long,
                            )
                        if (result == SnackbarResult.ActionPerformed) viewModel.save()
                    }

                    is EditorEvent.EntityAssigned -> {
                        val result =
                            snackbar.showSnackbar(
                                resources.getString(R.string.tap_assigned_entity, event.name),
                                actionLabel = resources.getString(R.string.action_save),
                                duration = SnackbarDuration.Long,
                            )
                        if (result == SnackbarResult.ActionPerformed) viewModel.save()
                    }
                }
            }
        }
    }
    var target by remember { mutableStateOf<PreviewTarget?>(null) }
    val showTarget = { found: PreviewTarget? ->
        val problem =
            when {
                found == null -> R.string.tap_nothing
                viewModel.statusOf(found) == TargetStatus.OUTDATED -> R.string.tap_outdated
                else -> null
            }
        if (problem == null) {
            target = found
        } else {
            scope.launch { snackbar.showSnackbar(resources.getString(problem)) }
        }
    }
    val homeAssistantReady by viewModel.homeAssistantReady.collectAsStateWithLifecycle()
    val context = LocalContext.current
    val askCalendar =
        rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { viewModel.allowRequested() }
    var pinSizeOpen by rememberSaveable { mutableStateOf(false) }
    var confirmLeave by rememberSaveable { mutableStateOf(false) }
    var permissionsOpen by rememberSaveable { mutableStateOf(false) }
    var largePreview by rememberSaveable { mutableStateOf(false) }
    BackHandler(enabled = viewModel.hasChanges) { confirmLeave = true }
    val leave = { if (viewModel.hasChanges) confirmLeave = true else onBack() }

    val background = MaterialTheme.colorScheme.background
    WallpaperScreen(Modifier.fillMaxSize(), color = background) {
        Scaffold(
            containerColor = Color.Transparent,
            topBar = {
                TopAppBar(
                    title = { Text(viewModel.name, maxLines = 1, overflow = TextOverflow.Ellipsis) },
                    subtitle = {
                        val changed = viewModel.hasChanges
                        Text(
                            stringResource(if (changed) R.string.editor_unsaved_short else R.string.editor_saved_short),
                        )
                    },
                    navigationIcon = { BackButton(leave) },
                    actions = {
                        if (!viewModel.missing) {
                            ClipboardActions(viewModel, snackbar)
                            IconButton(onClick = { permissionsOpen = true }) {
                                Icon(painterResource(R.drawable.ic_shield), stringResource(R.string.permissions_title))
                            }
                        }
                        if (canAddToHomeScreen && !viewModel.missing) {
                            IconButton(onClick = { pinSizeOpen = true }) {
                                Icon(
                                    painterResource(R.drawable.ic_add_to_home_screen),
                                    stringResource(R.string.template_add_to_home),
                                )
                            }
                        }
                    },
                    colors = screenBarColors(background),
                )
            },
        ) { padding ->
            if (viewModel.missing) {
                Box(Modifier.fillMaxSize().padding(padding), contentAlignment = Alignment.Center) {
                    Text(
                        stringResource(R.string.template_missing),
                        style = MaterialTheme.typography.bodyLarge,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
                return@Scaffold
            }
            Box(Modifier.fillMaxSize().padding(padding.withoutBottom()).imePadding()) {
                val ime = WindowInsets.ime
                val density = LocalDensity.current
                val typing by remember(ime, density) { derivedStateOf { ime.getBottom(density) > 0 } }
                val previewWeight = if (typing) TYPING_PREVIEW_WEIGHT else PREVIEW_WEIGHT
                Column(Modifier.fillMaxSize()) {
                    Banners(viewModel, onAllow = {
                        // The template is allowed even if READ_CALENDAR is denied.
                        val calendar = Manifest.permission.READ_CALENDAR
                        if (TemplatePermissions.CALENDAR in viewModel.missingPermissions &&
                            context.checkSelfPermission(calendar) != PackageManager.PERMISSION_GRANTED
                        ) {
                            askCalendar.launch(calendar)
                        } else {
                            viewModel.allowRequested()
                        }
                    })
                    PreviewPane(
                        state = viewModel.preview,
                        rendering = viewModel.rendering,
                        sizes = viewModel.sizes,
                        selected = viewModel.size,
                        onSelect = viewModel::selectSize,
                        landscape = viewModel.landscape,
                        onLandscapeChange = viewModel::selectLandscape,
                        dark = viewModel.previewDark.takeIf { viewModel.themed },
                        onDarkChange = { viewModel.togglePreviewDark() },
                        onTap = { x, y -> showTarget(viewModel.targetAt(x, y)) },
                        onEditHotspot = { index -> showTarget(viewModel.targetOfHotspot(index)) },
                        highlight = target?.bounds,
                        typing = typing,
                        reachesBottom = largePreview,
                        modifier =
                            Modifier
                                .weight(if (largePreview) 1f else previewWeight)
                                .fillMaxWidth()
                                .padding(top = 8.dp),
                    )
                    if (!largePreview) {
                        CodeSheet(viewModel, homeAssistantReady, Modifier.weight(1f - previewWeight).fillMaxWidth())
                    }
                }
                EditorToolbar(
                    viewModel = viewModel,
                    largePreview = largePreview,
                    onLargePreviewChange = { largePreview = it },
                    modifier = Modifier.align(Alignment.BottomCenter).navigationBarsPadding().padding(bottom = 16.dp),
                )
                AppSnackbarHost(
                    snackbar,
                    Modifier.align(Alignment.BottomCenter).navigationBarsPadding().padding(bottom = TOOLBAR_SPACE),
                )
            }
        }
    }

    if (pinSizeOpen) {
        PinSizeDialog(
            initial = viewModel.size?.let { it.columns to it.rows } ?: (2 to 2),
            onConfirm = { columns, rows ->
                pinSizeOpen = false
                viewModel.addToHomeScreen(columns, rows)
            },
            onDismiss = { pinSizeOpen = false },
        )
    }

    target?.let { current ->
        TapActionDialog(
            target = current,
            editable = viewModel.statusOf(current) == TargetStatus.EDITABLE,
            shownEntity = viewModel.shownEntityOf(current),
            homeAssistantEntities = if (homeAssistantReady) viewModel::entities else null,
            onChoose = { choice ->
                target = null
                viewModel.assignAction(current, choice)
            },
            onLarger = { target = it },
            onDismiss = { target = null },
        )
    }

    if (permissionsOpen) {
        PermissionsSheet(
            templateName = viewModel.name,
            granted = viewModel.granted,
            onRevoke = viewModel::revoke,
            onDismiss = { permissionsOpen = false },
        )
    }

    if (confirmLeave) {
        AlertDialog(
            onDismissRequest = { confirmLeave = false },
            text = { Text(stringResource(R.string.editor_unsaved)) },
            confirmButton = {
                TextButton(onClick = {
                    confirmLeave = false
                    viewModel.save(close = true)
                }) { Text(stringResource(R.string.action_save)) }
            },
            dismissButton = {
                TextButton(onClick = {
                    confirmLeave = false
                    onBack()
                }) { Text(stringResource(R.string.action_discard)) }
            },
        )
    }

    if (viewModel.conflict != null) {
        ConfirmDialog(
            text = stringResource(R.string.editor_conflict),
            confirm = stringResource(R.string.action_overwrite),
            onConfirm = viewModel::overwrite,
            onDismiss = viewModel::keepEditing,
        )
    }
}

@Composable
private fun Banners(viewModel: EditorViewModel, onAllow: () -> Unit) {
    val missing = viewModel.missingPermissions
    if (missing.isNotEmpty()) {
        Banner(
            icon = R.drawable.ic_shield,
            title = stringResource(R.string.permission_title),
            color = MaterialTheme.colorScheme.secondaryContainer,
            body = {
                for (permission in missing) {
                    Text(stringResource(R.string.permission_item, permissionText(permission)))
                }
                Text(
                    stringResource(R.string.permission_hint),
                    style = MaterialTheme.typography.bodySmall,
                    modifier = Modifier.padding(top = 4.dp),
                )
            },
            action = {
                Button(onClick = onAllow) { Text(stringResource(R.string.permission_allow)) }
            },
        )
    }
    viewModel.widgetError?.let { error ->
        Banner(
            icon = R.drawable.ic_error_circle,
            title = stringResource(R.string.editor_widget_error_title),
            color = MaterialTheme.colorScheme.errorContainer,
            body = { Text(error) },
            action = {
                TextButton(onClick = viewModel::dismissWidgetError) { Text(stringResource(R.string.action_dismiss)) }
            },
        )
    }
}

@Composable
private fun Banner(
    icon: Int,
    title: String,
    color: Color,
    body: @Composable () -> Unit,
    action: @Composable () -> Unit,
) {
    Surface(
        Modifier.fillMaxWidth().padding(start = 16.dp, end = 16.dp, top = 8.dp),
        shape = RoundedCornerShape(24.dp),
        color = color,
    ) {
        Column(Modifier.padding(start = 20.dp, end = 12.dp, top = 16.dp, bottom = 8.dp)) {
            Row(horizontalArrangement = Arrangement.spacedBy(12.dp), verticalAlignment = Alignment.CenterVertically) {
                Icon(painterResource(icon), contentDescription = null, modifier = Modifier.size(20.dp))
                Text(title, style = MaterialTheme.typography.titleSmall)
            }
            Column(
                Modifier.padding(start = 32.dp, end = 8.dp, top = 8.dp),
                verticalArrangement = Arrangement.spacedBy(2.dp),
            ) {
                CompositionLocalProvider(LocalTextStyle provides MaterialTheme.typography.bodyMedium) { body() }
            }
            Row(Modifier.fillMaxWidth().padding(top = 4.dp), horizontalArrangement = Arrangement.End) { action() }
        }
    }
}

@Composable
private fun CodeSheet(viewModel: EditorViewModel, homeAssistantReady: Boolean, modifier: Modifier = Modifier) {
    Surface(
        modifier,
        shape = RoundedCornerShape(topStart = SHEET_CORNER, topEnd = SHEET_CORNER),
        color = AppColors.raised,
    ) {
        Column {
            InsertBar(
                onInsert = viewModel::insert,
                homeAssistantEntities = if (homeAssistantReady) viewModel::entities else null,
                modifier = Modifier.padding(top = 16.dp, bottom = 4.dp),
            )
            SymbolKeys(onInsert = viewModel::insert)
            CodeEditor(viewModel.text, Modifier.weight(1f).fillMaxWidth())
            Spacer(Modifier.navigationBarsPadding().height(TOOLBAR_SPACE))
        }
    }
}

@Composable
private fun ClipboardActions(viewModel: EditorViewModel, snackbar: SnackbarHostState) {
    val clipboard = LocalClipboard.current
    val context = LocalContext.current
    val resources = LocalResources.current
    val scope = rememberCoroutineScope()
    IconButton(onClick = {
        scope.launch {
            clipboard.setClipEntry(ClipEntry(ClipData.newPlainText(viewModel.name, viewModel.text.text)))
            // From Android 13 on, the system confirms a copy itself.
            if (Build.VERSION.SDK_INT < Build.VERSION_CODES.TIRAMISU) {
                snackbar.showSnackbar(resources.getString(R.string.editor_copied))
            }
        }
    }) {
        Icon(painterResource(R.drawable.ic_content_copy), stringResource(R.string.editor_copy))
    }
    IconButton(onClick = {
        scope.launch {
            val clip = clipboard.getClipEntry()?.clipData
            val code = clip?.takeIf { it.itemCount > 0 }?.getItemAt(0)?.coerceToText(context)?.toString()
            if (code.isNullOrBlank()) {
                snackbar.showSnackbar(resources.getString(R.string.editor_paste_empty))
                return@launch
            }
            viewModel.replaceAll(code)
            val result =
                snackbar.showSnackbar(
                    resources.getString(R.string.editor_pasted),
                    actionLabel = resources.getString(R.string.action_undo),
                    duration = SnackbarDuration.Long,
                )
            if (result == SnackbarResult.ActionPerformed) viewModel.text.undoState.undo()
        }
    }) {
        Icon(painterResource(R.drawable.ic_content_paste), stringResource(R.string.editor_paste))
    }
}

@Composable
private fun SymbolKeys(onInsert: (String) -> Unit) {
    Row(
        Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()).padding(horizontal = 12.dp),
        horizontalArrangement = Arrangement.spacedBy(2.dp),
    ) {
        IconButton(onClick = { onInsert("  ") }, modifier = Modifier.size(KEY_WIDTH, KEY_HEIGHT)) {
            Icon(painterResource(R.drawable.ic_keyboard_tab), stringResource(R.string.editor_indent))
        }
        for (symbol in SYMBOLS) {
            TextButton(
                onClick = { onInsert(symbol) },
                modifier = Modifier.size(KEY_WIDTH, KEY_HEIGHT),
                contentPadding = PaddingValues(0.dp),
            ) {
                Text(symbol, fontFamily = FontFamily.Monospace, style = MaterialTheme.typography.titleMedium)
            }
        }
    }
}

private val SYMBOLS =
    listOf("<", ">", "/", "\"", "'", "=", "{", "}", "(", ")", "[", "]", ";", ":", "#", ".", "-", "$", "`")
private val KEY_WIDTH = 40.dp
private val KEY_HEIGHT = 40.dp

@Composable
private fun EditorToolbar(
    viewModel: EditorViewModel,
    largePreview: Boolean,
    onLargePreviewChange: (Boolean) -> Unit,
    modifier: Modifier = Modifier,
) {
    val undo = viewModel.text.undoState
    HorizontalFloatingToolbar(
        expanded = true,
        modifier = modifier,
        colors =
            FloatingToolbarDefaults.standardFloatingToolbarColors(
                toolbarContainerColor = MaterialTheme.colorScheme.surfaceContainerHighest,
            ),
        expandedShadowElevation = 3.dp,
    ) {
        IconButton(onClick = undo::undo, enabled = undo.canUndo) {
            Icon(painterResource(R.drawable.ic_undo), stringResource(R.string.action_undo))
        }
        IconButton(onClick = undo::redo, enabled = undo.canRedo) {
            Icon(painterResource(R.drawable.ic_redo), stringResource(R.string.action_redo))
        }
        IconToggleButton(checked = largePreview, onCheckedChange = onLargePreviewChange) {
            Icon(
                painterResource(if (largePreview) R.drawable.ic_close_fullscreen else R.drawable.ic_open_in_full),
                stringResource(R.string.preview_large),
            )
        }
        Spacer(Modifier.width(8.dp))
        Button(
            onClick = { viewModel.save() },
            enabled = viewModel.hasChanges,
            contentPadding = ButtonDefaults.ButtonWithIconContentPadding,
        ) {
            Icon(
                painterResource(R.drawable.ic_save),
                contentDescription = null,
                modifier = Modifier.size(ButtonDefaults.IconSize),
            )
            Spacer(Modifier.width(ButtonDefaults.IconSpacing))
            Text(stringResource(R.string.action_save))
        }
    }
}

private const val PREVIEW_WEIGHT = 0.5f
private const val TYPING_PREVIEW_WEIGHT = 0.35f
private val SHEET_CORNER = 28.dp

internal val TOOLBAR_SPACE = 88.dp
