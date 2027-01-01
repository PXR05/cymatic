package com.pxr.cymatic.ui.components.common

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.compose.LocalLifecycleOwner
import com.pxr.cymatic.ui.components.list.DestructiveTrailing
import com.pxr.cymatic.ui.components.list.ListItem

data class ConfirmAction(
    val label: String,
    val subLabel: String? = null,
    val destructive: Boolean = false,
    val enabled: Boolean = true,
    val onClick: () -> Unit,
)

@Composable
fun WheelConfirmSheet(
    title: String,
    message: String,
    actions: List<ConfirmAction>,
    onDismiss: () -> Unit,
) {
    val wheel = LocalWheelNavigation.current ?: return
    val owner = LocalLifecycleOwner.current
    val currentTitle by rememberUpdatedState(title)
    val currentMessage by rememberUpdatedState(message)
    val currentActions by rememberUpdatedState(actions)
    val dismiss by rememberUpdatedState(onDismiss)

    val overlay =
        remember(wheel, owner) {
            WheelOverlay(
                content = {
                    BackHandler(enabled = wheel.overlay === LocalWheelOverlay.current) { dismiss() }
                    val colors = MaterialTheme.colorScheme
                    val rows =
                        listOf(
                            ConfirmAction(
                                label = "Cancel",
                                onClick = { dismiss() },
                            )
                        ) + currentActions
                    val listState = rememberLazyListState()
                    val selectableIndices = rows.indices.filter { rows[it].enabled }
                    val activeIndex =
                        rememberWheelSelection(
                            itemCount = rows.size,
                            listState = listState,
                            selectableIndices = selectableIndices,
                            initialIndex = 0,
                            onSelect = { index ->
                                val action = rows.getOrNull(index)
                                if (action != null && action.enabled) {
                                    action.onClick()
                                }
                            },
                        )
                    Box(
                        modifier =
                            Modifier
                                .fillMaxSize()
                                .background(colors.background.copy(alpha = 0.72f))
                                .clickable(
                                    indication = null,
                                    interactionSource = null,
                                    onClick = { dismiss() },
                                ),
                        contentAlignment = Alignment.BottomCenter,
                    ) {
                        Column(
                            modifier =
                                Modifier
                                    .fillMaxWidth()
                                    .background(colors.background)
                                    .clickable(
                                        indication = null,
                                        interactionSource = null,
                                        onClick = {},
                                    ),
                        ) {
                            HorizontalDivider(
                                thickness = 1.dp,
                                color = colors.outline,
                            )
                            Column(
                                modifier =
                                    Modifier
                                        .fillMaxWidth()
                                        .padding(horizontal = 20.dp, vertical = 12.dp),
                            ) {
                                Text(
                                    text = currentTitle,
                                    color = colors.onBackground,
                                    fontSize = 16.sp,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis,
                                )
                                if (currentMessage.isNotBlank()) {
                                    Text(
                                        text = currentMessage,
                                        color = colors.secondary,
                                        fontSize = 12.sp,
                                        lineHeight = 17.sp,
                                        maxLines = 2,
                                        overflow = TextOverflow.Ellipsis,
                                        modifier = Modifier.padding(top = 4.dp),
                                    )
                                }
                            }
                            HorizontalDivider(
                                thickness = 1.dp,
                                color = colors.outlineVariant,
                            )
                            LazyColumn(
                                state = listState,
                                modifier = Modifier.fillMaxWidth(),
                            ) {
                                items(
                                    count = rows.size,
                                    key = { i -> "confirm:$i:${rows[i].label}" },
                                ) { index ->
                                    val action = rows[index]
                                    val isActive = index == activeIndex
                                    ListItem(
                                        label = action.label,
                                        subLabel = action.subLabel,
                                        subLabelMaxLines = 2,
                                        isActive = isActive,
                                        enabled = action.enabled,
                                        trailingContent =
                                            if (action.destructive) {
                                                { DestructiveTrailing(isActive = isActive) }
                                            } else null,
                                        onClick = { if (action.enabled) action.onClick() },
                                        modifier =
                                            Modifier.heightIn(
                                                min = if (action.subLabel != null) 64.dp else 52.dp
                                            ),
                                    )
                                }
                            }
                        }
                    }
                },
                onDismiss = { dismiss() },
                owner = owner,
            )
        }
    DisposableEffect(wheel, overlay) {
        wheel.showOverlay(overlay)
        onDispose {
            wheel.removeOverlay(overlay)
            if (wheel.activeOwner != null && wheel.activeOwner !== owner) {
                dismiss()
            }
        }
    }
}
