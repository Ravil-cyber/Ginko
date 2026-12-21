package io.github.hazymorning.ginko.ui.editor

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.Image
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.ButtonGroupDefaults
import androidx.compose.material3.CheckableDropdownMenuItem
import androidx.compose.material3.DropdownMenuGroup
import androidx.compose.material3.DropdownMenuPopup
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.MenuDefaults
import androidx.compose.material3.SelectableDropdownMenuItem
import androidx.compose.material3.ShapeDefaults
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.ToggleButton
import androidx.compose.material3.ToggleButtonColors
import androidx.compose.material3.ToggleButtonDefaults
import androidx.compose.material3.ToggleButtonShapes
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.role
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import io.github.hazymorning.ginko.R
import io.github.hazymorning.ginko.render.PageMessage
import io.github.hazymorning.ginko.render.PxRect
import io.github.hazymorning.ginko.ui.common.DelayedLoader
import io.github.hazymorning.ginko.ui.common.Group
import io.github.hazymorning.ginko.ui.common.GroupItem
import io.github.hazymorning.ginko.ui.common.WindowNotice
import io.github.hazymorning.ginko.ui.common.wallpaperWindow
import io.github.hazymorning.ginko.ui.theme.AppColors
import io.github.hazymorning.ginko.widget.Hotspot
import io.github.hazymorning.ginko.widget.ParsedAction
import io.github.hazymorning.ginko.widget.WidgetAction
import kotlin.math.roundToInt

@Composable
fun PreviewPane(
    state: PreviewState,
    rendering: Boolean,
    sizes: List<PreviewSize>,
    selected: PreviewSize?,
    onSelect: (PreviewSize) -> Unit,
    landscape: Boolean?,
    onLandscapeChange: (Boolean) -> Unit,
    dark: Boolean?,
    onDarkChange: (Boolean) -> Unit,
    onTap: (x: Int, y: Int) -> Unit,
    onEditHotspot: (Int) -> Unit,
    highlight: PxRect?,
    typing: Boolean,
    reachesBottom: Boolean,
    modifier: Modifier = Modifier,
) {
    BoxWithConstraints(modifier) {
        val density = LocalDensity.current
        var controlsHeight by remember { mutableStateOf(CONTROLS_HEIGHT) }
        val noteLine = with(density) { MaterialTheme.typography.bodyMedium.lineHeight.toDp() }
        // Keeps the controls and the first line of the first note in view, and while typing the whole window.
        val windowLimit =
            when {
                reachesBottom -> Dp.Infinity
                typing -> maxHeight
                else -> (maxHeight - (SPACING + controlsHeight + SPACING + noteLine)).coerceAtLeast(WINDOW_MIN_LIMIT)
            }
        Column(
            // Overscroll stretch would hide the wallpaper window.
            Modifier.fillMaxSize().verticalScroll(rememberScrollState(), overscrollEffect = null),
            verticalArrangement = Arrangement.spacedBy(SPACING),
        ) {
            PreviewWindow(state, rendering, highlight, onTap, windowLimit, Modifier.padding(horizontal = 16.dp))
            Controls(
                sizes,
                selected,
                onSelect,
                landscape,
                onLandscapeChange,
                dark,
                onDarkChange,
                Modifier.onSizeChanged { controlsHeight = with(density) { it.height.toDp() } },
            )
            when (state) {
                PreviewState.Waiting, PreviewState.NeedsHomeAssistant, PreviewState.NeedsPermission -> {}

                is PreviewState.Failed -> {
                    Notes {
                        Note(R.drawable.ic_error_circle, state.error, MaterialTheme.colorScheme.error)
                        Messages(state.messages)
                    }
                }

                is PreviewState.Rendered -> {
                    Notes {
                        state.warnings.forEach { Note(R.drawable.ic_warning, it, MaterialTheme.colorScheme.tertiary) }
                        Note(R.drawable.ic_touch_app, stringResource(R.string.preview_tap_hint))
                        Messages(state.messages)
                    }
                    Hotspots(state.hotspots, onEditHotspot)
                }
            }
            Spacer(if (reachesBottom) Modifier.navigationBarsPadding().height(TOOLBAR_SPACE) else Modifier.height(8.dp))
        }
    }
}

@Composable
private fun PreviewWindow(
    state: PreviewState,
    rendering: Boolean,
    highlight: PxRect?,
    onTap: (x: Int, y: Int) -> Unit,
    maxHeight: Dp,
    modifier: Modifier = Modifier,
) {
    val shape = RoundedCornerShape(28.dp)
    Box(
        modifier
            .fillMaxWidth()
            .heightIn(min = minOf(WINDOW_MIN_HEIGHT, maxHeight), max = maxHeight)
            .wallpaperWindow(shape)
            .padding(24.dp),
        contentAlignment = Alignment.Center,
    ) {
        when (state) {
            PreviewState.Waiting -> DelayedLoader()

            PreviewState.NeedsHomeAssistant -> WindowNotice(
                R.drawable.ic_info,
                stringResource(R.string.needs_home_assistant),
            )

            PreviewState.NeedsPermission -> WindowNotice(
                R.drawable.ic_info,
                stringResource(R.string.preview_needs_permission),
            )

            is PreviewState.Failed -> WindowNotice(
                R.drawable.ic_error_circle,
                stringResource(R.string.thumbnail_failed),
            )

            is PreviewState.Rendered -> Rendered(state, highlight, onTap)
        }
        if (rendering && state !is PreviewState.Waiting) {
            DelayedLoader(Modifier.align(Alignment.TopEnd), size = CORNER_LOADER_SIZE)
        }
    }
}

/** At the size it was rendered at, real size where it fits, else scaled down. */
@Composable
private fun Rendered(state: PreviewState.Rendered, highlight: PxRect?, onTap: (x: Int, y: Int) -> Unit) {
    val outline = MaterialTheme.colorScheme.primary
    Box(
        Modifier
            .widthIn(max = state.size.widthDp.dp)
            .aspectRatio(state.size.widthDp / state.size.heightDp)
            .pointerInput(state) {
                detectTapGestures { offset ->
                    val scale = this.size.width.toFloat() / state.bitmap.width
                    onTap((offset.x / scale).toInt(), (offset.y / scale).toInt())
                }
            },
    ) {
        Image(
            bitmap = state.bitmap.asImageBitmap(),
            contentDescription = stringResource(R.string.preview_description),
            modifier = Modifier.fillMaxSize(),
        )
        Canvas(Modifier.fillMaxSize()) {
            val scale = this.size.width / state.bitmap.width
            val radius = CornerRadius(AREA_RADIUS.toPx())

            fun PxRect.topLeft() = Offset(left * scale, top * scale)

            fun PxRect.size() = Size(width * scale, height * scale)
            for (hotspot in state.hotspots) {
                drawRoundRect(
                    outline,
                    hotspot.bounds.topLeft(),
                    hotspot.bounds.size(),
                    radius,
                    style = Stroke(2.dp.toPx()),
                )
            }
            highlight?.let { bounds ->
                drawRoundRect(outline.copy(alpha = HIGHLIGHT_ALPHA), bounds.topLeft(), bounds.size(), radius)
                drawRoundRect(outline, bounds.topLeft(), bounds.size(), radius, style = Stroke(3.dp.toPx()))
            }
        }
    }
}

@Composable
private fun Controls(
    sizes: List<PreviewSize>,
    selected: PreviewSize?,
    onSelect: (PreviewSize) -> Unit,
    landscape: Boolean?,
    onLandscapeChange: (Boolean) -> Unit,
    dark: Boolean?,
    onDarkChange: (Boolean) -> Unit,
    modifier: Modifier = Modifier,
) {
    // The theme buttons stay at the end, below the size where both don't fit, as with large text.
    FlowRow(
        modifier.fillMaxWidth().padding(horizontal = 16.dp),
        horizontalArrangement = Arrangement.spacedBy(16.dp),
        verticalArrangement = Arrangement.spacedBy(8.dp),
        itemVerticalAlignment = Alignment.CenterVertically,
    ) {
        if (selected != null) SizeMenu(sizes, selected, onSelect, landscape, onLandscapeChange)
        if (dark != null) {
            val themes = listOf(false to R.drawable.ic_light_mode, true to R.drawable.ic_dark_mode)
            Row(
                Modifier.weight(1f),
                horizontalArrangement =
                    Arrangement.spacedBy(ButtonGroupDefaults.ConnectedSpaceBetween, Alignment.End),
            ) {
                themes.forEachIndexed { index, (value, icon) ->
                    val label = stringResource(if (value) R.string.preview_dark else R.string.preview_light)
                    ToggleButton(
                        checked = dark == value,
                        onCheckedChange = { if (dark != value) onDarkChange(value) },
                        shapes = connectedShapes(index, themes.size),
                        colors = connectedColors(),
                        modifier =
                            Modifier.semantics {
                                role = Role.RadioButton
                                contentDescription = label
                            },
                    ) {
                        Icon(
                            painterResource(icon),
                            contentDescription = null,
                            Modifier.size(ToggleButtonDefaults.IconSize),
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun SizeMenu(
    sizes: List<PreviewSize>,
    selected: PreviewSize,
    onSelect: (PreviewSize) -> Unit,
    landscape: Boolean?,
    onLandscapeChange: (Boolean) -> Unit,
) {
    var expanded by rememberSaveable { mutableStateOf(false) }
    Box {
        Button(
            onClick = { expanded = true },
            colors =
                ButtonDefaults.buttonColors(
                    containerColor = AppColors.raised,
                    contentColor = MaterialTheme.colorScheme.onSurface,
                ),
            contentPadding = ButtonDefaults.contentPaddingFor(ButtonDefaults.MinHeight, hasEndIcon = true),
            modifier = Modifier.semantics { role = Role.DropdownList },
        ) {
            val cells = if (landscape == true) R.string.preview_cells_landscape else R.string.preview_cells
            Text(
                listOfNotNull(stringResource(cells, selected.columns, selected.rows), caption(selected))
                    .joinToString(" · "),
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier.weight(1f, fill = false),
            )
            Icon(
                painterResource(R.drawable.ic_expand_more),
                contentDescription = null,
                modifier = Modifier.padding(start = ButtonDefaults.IconSpacing).size(ButtonDefaults.IconSize),
            )
        }
        DropdownMenuPopup(expanded = expanded, onDismissRequest = { expanded = false }) {
            // Only the chosen size stands out, in the color of the chosen theme button.
            val itemColors =
                MenuDefaults.selectableItemColors(
                    containerColor = Color.Transparent,
                    selectedContainerColor = MaterialTheme.colorScheme.secondaryContainer,
                    selectedTextColor = MaterialTheme.colorScheme.onSecondaryContainer,
                    selectedLeadingIconColor = MaterialTheme.colorScheme.onSecondaryContainer,
                )
            val check: @Composable () -> Unit = {
                Icon(painterResource(R.drawable.ic_check), contentDescription = null)
            }
            val groups = if (landscape == null) 1 else 2
            // Scrolls where the sizes don't fit the screen, as in landscape or with large text.
            Column(
                Modifier.verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(MenuDefaults.GroupSpacing),
            ) {
                DropdownMenuGroup(shapes = MenuDefaults.groupShape(0, groups), containerColor = AppColors.raised) {
                    sizes.forEachIndexed { index, size ->
                        SelectableDropdownMenuItem(
                            selected = size == selected,
                            onClick = {
                                expanded = false
                                onSelect(size)
                            },
                            text = { Text(stringResource(R.string.preview_cells, size.columns, size.rows)) },
                            shapes = MenuDefaults.itemShape(index, sizes.size),
                            colors = itemColors,
                            selectedLeadingIcon = check,
                            supportingText = {
                                val dp =
                                    stringResource(
                                        R.string.preview_size_dp,
                                        size.size.widthDp.roundToInt(),
                                        size.size.heightDp.roundToInt(),
                                    )
                                Text(listOfNotNull(caption(size), dp).joinToString(" · "))
                            },
                        )
                    }
                }
                if (landscape != null) {
                    DropdownMenuGroup(shapes = MenuDefaults.groupShape(1, groups), containerColor = AppColors.raised) {
                        CheckableDropdownMenuItem(
                            checked = landscape,
                            onCheckedChange = {
                                expanded = false
                                onLandscapeChange(it)
                            },
                            text = { Text(stringResource(R.string.preview_landscape)) },
                            shapes = MenuDefaults.itemShape(0, 1),
                            colors = itemColors,
                            checkedLeadingIcon = check,
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun caption(size: PreviewSize): String? = when (size.kind) {
    PreviewSize.Kind.THIS_WIDGET -> stringResource(R.string.preview_size_this)
    PreviewSize.Kind.YOUR_WIDGET -> stringResource(R.string.preview_size_yours)
    PreviewSize.Kind.NEW_WIDGET -> stringResource(R.string.preview_size_new)
    PreviewSize.Kind.OTHER -> null
}

@Composable
private fun connectedShapes(index: Int, count: Int): ToggleButtonShapes {
    val shape =
        when (index) {
            0 -> ButtonGroupDefaults.connectedLeadingButtonShape
            count - 1 -> ButtonGroupDefaults.connectedTrailingButtonShape
            else -> ShapeDefaults.Small
        }
    return ToggleButtonShapes(shape, pressedShape = shape, checkedShape = shape)
}

@Composable
private fun connectedColors(): ToggleButtonColors = ToggleButtonDefaults.colors(
    containerColor = AppColors.raised,
    contentColor = MaterialTheme.colorScheme.onSurfaceVariant,
    checkedContainerColor = MaterialTheme.colorScheme.secondaryContainer,
    checkedContentColor = MaterialTheme.colorScheme.onSecondaryContainer,
)

@Composable
private fun Notes(content: @Composable () -> Unit) {
    Column(
        Modifier.padding(horizontal = 24.dp),
        verticalArrangement = Arrangement.spacedBy(10.dp),
    ) { content() }
}

@Composable
private fun Hotspots(hotspots: List<Hotspot>, onEdit: (Int) -> Unit) {
    Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
        Text(
            stringResource(R.string.preview_hotspots, hotspots.size, Hotspot.MAX_PER_WIDGET),
            style = MaterialTheme.typography.titleSmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            modifier = Modifier.padding(start = 24.dp, end = 24.dp, top = 4.dp),
        )
        if (hotspots.isEmpty()) return@Column
        Group {
            hotspots.forEachIndexed { index, hotspot ->
                GroupItem(
                    index = index,
                    count = hotspots.size,
                    headline = actionText(hotspot.action),
                    onClick = { onEdit(index) },
                    leading = { AreaNumber(index + 1) },
                    trailing = {
                        Icon(
                            painterResource(R.drawable.ic_edit),
                            contentDescription = stringResource(R.string.tap_edit),
                        )
                    },
                )
            }
        }
    }
}

@Composable
private fun AreaNumber(number: Int) {
    Surface(Modifier.size(32.dp), shape = CircleShape, color = MaterialTheme.colorScheme.secondaryContainer) {
        Box(contentAlignment = Alignment.Center) {
            Text(number.toString(), style = MaterialTheme.typography.labelLarge)
        }
    }
}

private val WINDOW_MIN_HEIGHT = 168.dp
private val WINDOW_MIN_LIMIT = 120.dp
private val SPACING = 16.dp

/** Height of the controls until measured: one row of buttons. */
private val CONTROLS_HEIGHT = 40.dp

private val CORNER_LOADER_SIZE = 20.dp
private val AREA_RADIUS = 6.dp
private const val HIGHLIGHT_ALPHA = 0.3f

@Composable
internal fun actionText(action: ParsedAction): String = when (action) {
    is ParsedAction.Invalid -> stringResource(R.string.hotspot_invalid, action.raw)

    is ParsedAction.Valid -> {
        when (val valid = action.action) {
            is WidgetAction.OpenApp -> stringResource(R.string.hotspot_app, valid.packageName)

            is WidgetAction.OpenDefaultApp -> stringResource(
                R.string.hotspot_default_app,
                stringResource(valid.role.label),
            )

            is WidgetAction.OpenUri -> stringResource(R.string.hotspot_link, valid.uri)

            is WidgetAction.SendIntent -> stringResource(R.string.hotspot_intent, valid.action)

            WidgetAction.Refresh -> stringResource(R.string.hotspot_refresh)

            is WidgetAction.CallHomeAssistant -> {
                val service = "${valid.domain}.${valid.service}"
                valid.entityId?.let { stringResource(R.string.hotspot_home_assistant_entity, service, it) }
                    ?: stringResource(R.string.hotspot_home_assistant, service)
            }
        }
    }
}

@Composable
private fun Messages(messages: List<PageMessage>) {
    for (message in messages) {
        val (icon, color) =
            when (message.level) {
                PageMessage.Level.ERROR -> R.drawable.ic_error_circle to MaterialTheme.colorScheme.error
                PageMessage.Level.WARNING -> R.drawable.ic_warning to MaterialTheme.colorScheme.tertiary
                PageMessage.Level.LOG -> R.drawable.ic_info to MaterialTheme.colorScheme.onSurfaceVariant
            }
        val text =
            if (message.line > 0) {
                stringResource(R.string.preview_message_line, message.text, message.line)
            } else {
                message.text
            }
        Note(icon, text, color)
    }
}

@Composable
private fun Note(icon: Int, text: String, color: Color = MaterialTheme.colorScheme.onSurfaceVariant) {
    Row(horizontalArrangement = Arrangement.spacedBy(12.dp), verticalAlignment = Alignment.Top) {
        Icon(painterResource(icon), contentDescription = null, tint = color, modifier = Modifier.size(20.dp))
        Text(text, style = MaterialTheme.typography.bodyMedium, color = color)
    }
}
