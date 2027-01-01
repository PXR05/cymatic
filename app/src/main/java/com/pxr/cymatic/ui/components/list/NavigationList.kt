package com.pxr.cymatic.ui.components.list

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.role
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.toggleableState
import androidx.compose.ui.state.ToggleableState
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.pxr.cymatic.R
import com.pxr.cymatic.ui.components.PixelIcon
import com.pxr.cymatic.ui.components.common.rememberWheelSelection
import com.pxr.cymatic.ui.locals.LocalInterfaceSettings

sealed interface MenuItem {
    val label: String
    val subLabel: String?
    val icon: @Composable (() -> Unit)?
    val enabled: Boolean
    val key: Any?
    val subLabelMaxLines: Int
    val onLongClick: () -> Unit
    val onClick: () -> Unit

    data class Nav(
        override val label: String,
        override val subLabel: String? = null,
        override val icon: @Composable (() -> Unit)? = null,
        override val enabled: Boolean = true,
        override val key: Any? = null,
        override val subLabelMaxLines: Int = 2,
        override val onLongClick: () -> Unit = {},
        override val onClick: () -> Unit = {},
    ) : MenuItem

    data class Toggle(
        override val label: String,
        override val subLabel: String? = null,
        override val icon: @Composable (() -> Unit)? = null,
        val checked: Boolean,
        override val enabled: Boolean = true,
        override val key: Any? = null,
        override val subLabelMaxLines: Int = 2,
        override val onLongClick: () -> Unit = {},
        val onToggle: (Boolean) -> Unit,
    ) : MenuItem {
        override val onClick: () -> Unit = { onToggle(!checked) }
    }

    data class Choice(
        override val label: String,
        override val subLabel: String? = null,
        override val icon: @Composable (() -> Unit)? = null,
        override val enabled: Boolean = true,
        override val key: Any? = null,
        override val subLabelMaxLines: Int = 2,
        override val onLongClick: () -> Unit = {},
        override val onClick: () -> Unit,
    ) : MenuItem

    data class Value(
        override val label: String,
        override val subLabel: String? = null,
        override val icon: @Composable (() -> Unit)? = null,
        override val enabled: Boolean = true,
        override val key: Any? = null,
        override val subLabelMaxLines: Int = 2,
        override val onLongClick: () -> Unit = {},
        override val onClick: () -> Unit,
    ) : MenuItem

    data class Action(
        override val label: String,
        override val subLabel: String? = null,
        override val icon: @Composable (() -> Unit)? = null,
        override val enabled: Boolean = true,
        override val key: Any? = null,
        override val subLabelMaxLines: Int = 2,
        override val onLongClick: () -> Unit = {},
        override val onClick: () -> Unit = {},
    ) : MenuItem

    data class Destructive(
        override val label: String,
        override val subLabel: String? = null,
        override val icon: @Composable (() -> Unit)? = null,
        override val enabled: Boolean = true,
        override val key: Any? = null,
        override val subLabelMaxLines: Int = 2,
        override val onLongClick: () -> Unit = {},
        override val onClick: () -> Unit,
    ) : MenuItem

    data class Media(
        override val label: String,
        override val subLabel: String? = null,
        override val icon: @Composable (() -> Unit)? = null,
        val trailingMeta: String? = null,
        val isPlaying: Boolean = false,
        override val enabled: Boolean = true,
        override val key: Any? = null,
        override val subLabelMaxLines: Int = 1,
        override val onLongClick: () -> Unit = {},
        override val onClick: () -> Unit = {},
    ) : MenuItem
}

@Composable
fun MenuList(
    items: List<MenuItem>,
    modifier: Modifier = Modifier,
    separator: (@Composable () -> Unit)? = null,
) {
    val listState = rememberLazyListState()
    val selectedIndex =
        rememberWheelSelection(
            items.size,
            listState,
            onSelect = { if (items[it].enabled) items[it].onClick() },
            onContext = { if (items[it].enabled) items[it].onLongClick() },
        )
    val showIcons = LocalInterfaceSettings.current.showIcons
    LazyColumn(state = listState, modifier = modifier) {
        items(
            count = items.size,
            key = { i -> items[i].key ?: "${items[i]::class.simpleName}:${items[i].label}:$i" },
        ) { index ->
            val item = items[index]
            val isActive = index == selectedIndex
            ListItem(
                label = item.label,
                subLabel = item.subLabel,
                subLabelMaxLines = item.subLabelMaxLines,
                icon = item.icon,
                trailingContent = menuItemTrailingContent(item, isActive, showIcons),
                trailingStyle =
                    TextStyle(
                        color = MaterialTheme.colorScheme.onBackground,
                        fontSize = 14.sp,
                    ),
                onClick = { if (item.enabled) item.onClick() },
                onLongClick = { if (item.enabled) item.onLongClick() },
                isActive = isActive,
                enabled = item.enabled,
                modifier =
                    Modifier
                        .semantics {
                            if (item is MenuItem.Toggle) {
                                role = Role.Switch
                                toggleableState =
                                    if (item.checked) ToggleableState.On else ToggleableState.Off
                            }
                        }
                        .heightIn(min = if (item.subLabel != null) 64.dp else 52.dp),
            )
            if (separator != null && index < items.size - 1) {
                separator()
            }
        }
    }
}

@Composable
private fun menuItemTrailingContent(
    item: MenuItem,
    isActive: Boolean,
    showIcons: Boolean,
): (@Composable (Color) -> Unit)? =
    when (item) {
        is MenuItem.Nav,
        is MenuItem.Choice,
        is MenuItem.Value -> {
            if (!item.enabled) null
            else {
                { color ->
                    ChevronTrailing(showIcons = showIcons, color = color)
                }
            }
        }

        is MenuItem.Toggle -> {
            { ToggleTrailing(checked = item.checked, isActive = isActive) }
        }

        is MenuItem.Action -> null

        is MenuItem.Destructive -> {
            { DestructiveTrailing(isActive = isActive) }
        }

        is MenuItem.Media -> {
            if (!item.isPlaying && item.trailingMeta.isNullOrBlank()) null
            else {
                { color ->
                    Row(
                        horizontalArrangement = Arrangement.spacedBy(6.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        if (item.isPlaying) {
                            if (showIcons) {
                                PixelIcon(
                                    resId = R.drawable.ic_pixel_play,
                                    size = 12.dp,
                                    tint = color,
                                )
                            } else {
                                Text(
                                    text = "▶",
                                    color = color,
                                    fontSize = 12.sp,
                                    maxLines = 1,
                                )
                            }
                        }
                        if (!item.trailingMeta.isNullOrBlank()) {
                            Text(
                                text = item.trailingMeta,
                                color = color,
                                fontSize = 12.sp,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                            )
                        }
                    }
                }
            }
        }
    }

@Composable
internal fun ToggleTrailing(
    checked: Boolean,
    isActive: Boolean,
) {
    val colors = MaterialTheme.colorScheme
    Box(
        modifier = Modifier.width(36.dp),
        contentAlignment = Alignment.Center,
    ) {
        if (checked) {
            val chipBg = if (isActive) colors.background else colors.onBackground
            val chipFg = if (isActive) colors.onBackground else colors.background
            Box(
                modifier =
                    Modifier
                        .background(chipBg)
                        .padding(horizontal = 6.dp, vertical = 2.dp),
                contentAlignment = Alignment.Center,
            ) {
                Text(
                    text = "ON",
                    color = chipFg,
                    fontSize = 12.sp,
                    maxLines = 1,
                )
            }
        } else {
            val offColor =
                if (isActive) colors.background.copy(alpha = 0.65f) else colors.secondary
            Text(
                text = "OFF",
                color = offColor,
                fontSize = 12.sp,
                maxLines = 1,
            )
        }
    }
}

@Composable
internal fun DestructiveTrailing(isActive: Boolean) {
    val colors = MaterialTheme.colorScheme
    val delColor =
        if (isActive) colors.background.copy(alpha = 0.7f) else colors.secondary
    Box(
        modifier = Modifier.width(36.dp),
        contentAlignment = Alignment.Center,
    ) {
        Text(
            text = "DEL",
            color = delColor,
            fontSize = 12.sp,
            maxLines = 1,
        )
    }
}

@Composable
internal fun ChevronTrailing(
    showIcons: Boolean,
    color: Color,
) {
    Box(
        modifier = Modifier.width(14.dp),
        contentAlignment = Alignment.CenterEnd,
    ) {
        if (showIcons) {
            PixelIcon(
                resId = R.drawable.ic_pixel_chevron_right,
                size = 14.dp,
                tint = color,
            )
        } else {
            Text(
                text = ">",
                color = color,
                fontSize = 14.sp,
                maxLines = 1,
            )
        }
    }
}

data class NavigationItem(
    val label: String,
    val subLabel: String? = null,
    val icon: @Composable (() -> Unit)? = null,
    val enabled: Boolean = true,
    val key: Any? = null,
    val checked: Boolean? = null,
    val showIndicator: Boolean = true,
    val subLabelMaxLines: Int = 2,
    val trailingContent: @Composable ((Color) -> Unit)? = null,
    val onLongClick: () -> Unit = {},
    val onClick: () -> Unit = {},
)

@Composable
fun NavigationList(
    items: List<NavigationItem>,
    modifier: Modifier = Modifier,
    separator: (@Composable () -> Unit)? = null,
) {
    val listState = rememberLazyListState()
    val selectedIndex =
        rememberWheelSelection(
            items.size,
            listState,
            onSelect = { if (items[it].enabled) items[it].onClick() },
            onContext = { if (items[it].enabled) items[it].onLongClick() },
        )
    LazyColumn(state = listState, modifier = modifier) {
        items(
            count = items.size,
            key = { i -> items[i].key ?: items[i].label },
        ) { index ->
            val item = items[index]
            val showIcons = LocalInterfaceSettings.current.showIcons
            ListItem(
                label = item.label,
                subLabel = item.subLabel,
                subLabelMaxLines = item.subLabelMaxLines,
                icon = item.icon,
                trailing =
                    if (!showIcons && item.enabled && item.showIndicator && item.checked == null) ">"
                    else null,
                trailingContent =
                    item.trailingContent
                        ?: if (showIcons && item.enabled && item.showIndicator && item.checked == null) {
                            { color ->
                                PixelIcon(
                                    resId = R.drawable.ic_pixel_chevron_right,
                                    size = 14.dp,
                                    tint = color,
                                )
                            }
                        } else if (item.enabled && item.showIndicator && item.checked != null) {
                            { color ->
                                Canvas(Modifier.size(20.dp)) {
                                    val pixels =
                                        if (item.checked) {
                                            listOf(
                                                "00111100",
                                                "01111110",
                                                "11111111",
                                                "11111111",
                                                "11111111",
                                                "11111111",
                                                "01111110",
                                                "00111100",
                                            )
                                        } else {
                                            listOf(
                                                "00111100",
                                                "01000010",
                                                "10000001",
                                                "10000001",
                                                "10000001",
                                                "10000001",
                                                "01000010",
                                                "00111100",
                                            )
                                        }

                                    val pixel = 1.5.dp.toPx().toInt().coerceAtLeast(1).toFloat()
                                    val left = (size.width - 8 * pixel) / 2
                                    val top = (size.height - 8 * pixel) / 2

                                    pixels.forEachIndexed { y, row ->
                                        row.forEachIndexed { x, value ->
                                            if (value == '1') {
                                                drawRect(
                                                    color = color,
                                                    topLeft =
                                                        Offset(
                                                            left + x * pixel,
                                                            top + y * pixel,
                                                        ),
                                                    size = Size(pixel, pixel),
                                                )
                                            }
                                        }
                                    }
                                }
                            }
                        } else null,
                trailingStyle =
                    TextStyle(
                        color = MaterialTheme.colorScheme.onBackground,
                        fontSize = 20.sp,
                    ),
                onClick = { if (item.enabled) item.onClick() },
                onLongClick = { if (item.enabled) item.onLongClick() },
                isActive = index == selectedIndex,
                enabled = item.enabled,
                modifier =
                    Modifier
                        .semantics {
                            if (item.checked != null) {
                                role = Role.Checkbox
                                toggleableState =
                                    if (item.checked) ToggleableState.On else ToggleableState.Off
                            }
                        }
                        .heightIn(min = if (item.subLabel != null) 64.dp else 52.dp),
            )
            if (separator != null && index < items.size - 1) {
                separator()
            }
        }
    }
}

@Preview(showBackground = true)
@Composable
fun NavigationListPreview() {
    val items =
        listOf(
            MenuItem.Nav("Libraries", subLabel = "2 servers · Home · NAS"),
            MenuItem.Toggle("Enabled", checked = true) {},
            MenuItem.Toggle("Haptics", checked = false) {},
            MenuItem.Choice("Offline mode", subLabel = "Selected playlists") {},
            MenuItem.Value("Wheel size", subLabel = "100%") {},
            MenuItem.Action("Refresh library") {},
            MenuItem.Destructive("Remove library") {},
            MenuItem.Media("Track Title", subLabel = "Artist", trailingMeta = "3:30", isPlaying = true),
        )
    MenuList(
        items = items,
        separator = {
            Box(
                modifier =
                    Modifier
                        .fillMaxWidth()
                        .height(1.dp)
                        .background(MaterialTheme.colorScheme.onSurface)
            )
        },
    )
}
