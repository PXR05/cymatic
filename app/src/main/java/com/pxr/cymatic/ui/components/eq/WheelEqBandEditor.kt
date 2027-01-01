package com.pxr.cymatic.ui.components.eq

import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.LocalContentColor
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.role
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.toggleableState
import androidx.compose.ui.state.ToggleableState
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.pxr.cymatic.R
import com.pxr.cymatic.data.model.EqBand
import com.pxr.cymatic.data.model.EqPreset
import com.pxr.cymatic.ui.components.common.ChoiceOption
import com.pxr.cymatic.ui.components.common.ConfirmAction
import com.pxr.cymatic.ui.components.common.LocalWheelNavigation
import com.pxr.cymatic.ui.components.common.LocalWheelOverlay
import com.pxr.cymatic.ui.components.common.ScreenBackHandler
import com.pxr.cymatic.ui.components.common.WheelActions
import com.pxr.cymatic.ui.components.common.WheelChoicePicker
import com.pxr.cymatic.ui.components.common.WheelConfirmSheet
import com.pxr.cymatic.ui.components.common.rememberWheelSelection
import com.pxr.cymatic.ui.components.list.ChevronTrailing
import com.pxr.cymatic.ui.components.list.DestructiveTrailing
import com.pxr.cymatic.ui.components.list.ListItem
import com.pxr.cymatic.ui.components.list.ToggleTrailing
import com.pxr.cymatic.ui.components.pixelIcon
import com.pxr.cymatic.ui.components.screen.BaseScreen
import com.pxr.cymatic.ui.locals.LocalInterfaceSettings
import java.util.Locale
import kotlin.math.exp
import kotlin.math.ln
import kotlin.math.roundToInt

private enum class BandNumericField {
    FREQUENCY,
    GAIN,
    Q,
}

private sealed interface BandRow {
    val key: String
    val label: String
    val enabled: Boolean
    val icon: (@Composable () -> Unit)?

    data class Toggle(
        override val key: String,
        override val label: String,
        override val enabled: Boolean = true,
        override val icon: (@Composable () -> Unit)?,
        val checked: Boolean,
        val onToggle: (Boolean) -> Unit,
    ) : BandRow

    data class Choice(
        override val key: String,
        override val label: String,
        override val enabled: Boolean = true,
        override val icon: (@Composable () -> Unit)?,
        val currentValue: String,
        val onClick: () -> Unit,
    ) : BandRow

    data class Numeric(
        override val key: String,
        override val label: String,
        override val enabled: Boolean = true,
        override val icon: (@Composable () -> Unit)?,
        val field: BandNumericField,
        val formattedValue: String,
    ) : BandRow

    data class Destructive(
        override val key: String,
        override val label: String,
        override val enabled: Boolean,
        override val icon: (@Composable () -> Unit)?,
        val onClick: () -> Unit,
    ) : BandRow
}

@Composable
internal fun WheelEqBandEditor(
    title: String,
    preset: EqPreset,
    bandIndex: Int,
    onChange: (EqBand) -> Unit,
    onRemove: () -> Unit,
    onDismiss: () -> Unit,
    canRemove: Boolean = true,
    limits: EqBandEditorLimits = EqBandEditorLimits(),
    responseDb: FloatArray? = null,
) {
    val band = preset.bands.getOrNull(bandIndex) ?: return
    val currentBand by rememberUpdatedState(band)
    val currentOnChange by rememberUpdatedState(onChange)
    val currentLimits by rememberUpdatedState(limits)

    var showTypes by remember { mutableStateOf(false) }
    var numberEdit by remember { mutableStateOf<EqNumberEdit?>(null) }
    var lockedField by remember { mutableStateOf<BandNumericField?>(null) }
    var confirmRemove by remember { mutableStateOf(false) }

    fun stepField(field: BandNumericField, steps: Int) {
        if (steps == 0) return
        val b = currentBand
        val l = currentLimits
        when (field) {
            BandNumericField.FREQUENCY -> {
                val minLn = ln(l.frequency.start)
                val maxLn = ln(l.frequency.endInclusive)
                val cur = b.frequency.coerceIn(l.frequency)
                val nextLn = (ln(cur) + steps * 0.025f).coerceIn(minLn, maxLn)
                var nextHz = exp(nextLn).roundToInt().toFloat().coerceIn(l.frequency)
                if (nextHz == cur) {
                    nextHz = (cur + if (steps > 0) 1f else -1f).coerceIn(l.frequency)
                }
                if (nextHz != b.frequency) currentOnChange(b.copy(frequency = nextHz))
            }

            BandNumericField.GAIN -> {
                val step = l.gainStep.coerceAtLeast(0.01f)
                val next =
                    (((b.gain + steps * step) / step).roundToInt() * step)
                        .coerceIn(l.gain)
                if (next != b.gain) currentOnChange(b.copy(gain = next))
            }

            BandNumericField.Q -> {
                val step = l.qStep.coerceAtLeast(0.01f)
                val next =
                    (((b.q + steps * step) / step).roundToInt() * step)
                        .coerceIn(l.q)
                if (next != b.q) currentOnChange(b.copy(q = next))
            }
        }
    }

    fun openNumberEditor(field: BandNumericField) {
        val b = currentBand
        val l = currentLimits
        numberEdit =
            when (field) {
                BandNumericField.FREQUENCY ->
                    EqNumberEdit(
                        "Frequency",
                        ln(b.frequency.coerceIn(l.frequency)),
                        ln(l.frequency.start)..ln(l.frequency.endInclusive),
                        0.025f,
                        { "${exp(it).roundToInt()} Hz" },
                        inputToValue = { ln(it) },
                        save = {
                            currentOnChange(
                                currentBand.copy(frequency = exp(it).roundToInt().toFloat())
                            )
                        },
                    )

                BandNumericField.GAIN ->
                    EqNumberEdit(
                        "Gain",
                        b.gain,
                        l.gain,
                        l.gainStep,
                        ::formatEqGain,
                    ) {
                        currentOnChange(currentBand.copy(gain = it))
                    }

                BandNumericField.Q ->
                    EqNumberEdit(
                        "Q",
                        b.q,
                        l.q,
                        l.qStep,
                        { String.format(Locale.US, "%.1f", it) },
                    ) {
                        currentOnChange(currentBand.copy(q = it))
                    }
            }
    }

    ScreenBackHandler(enabled = lockedField != null) { lockedField = null }

    val rows = buildList {
        add(
            BandRow.Toggle(
                key = "enabled",
                label = "Enabled",
                icon = pixelIcon(R.drawable.ic_pixel_power),
                checked = band.enabled,
                onToggle = { checked -> onChange(band.copy(enabled = checked)) },
            )
        )
        add(
            BandRow.Choice(
                key = "type",
                label = "Type",
                icon = pixelIcon(R.drawable.ic_pixel_sliders),
                currentValue = band.type.displayName,
                onClick = { showTypes = true },
            )
        )
        add(
            BandRow.Numeric(
                key = "frequency",
                label = "Frequency",
                icon = pixelIcon(R.drawable.ic_pixel_wave),
                field = BandNumericField.FREQUENCY,
                formattedValue = "${band.frequency.roundToInt()} Hz",
            )
        )
        if (limits.showGain) {
            add(
                BandRow.Numeric(
                    key = "gain",
                    label = "Gain",
                    icon = pixelIcon(R.drawable.ic_pixel_speaker),
                    field = BandNumericField.GAIN,
                    formattedValue = formatEqGain(band.gain),
                )
            )
        }
        add(
            BandRow.Numeric(
                key = "q",
                label = "Q",
                icon = pixelIcon(R.drawable.ic_pixel_graph),
                field = BandNumericField.Q,
                formattedValue = String.format(Locale.US, "%.1f", band.q),
            )
        )
        add(
            BandRow.Destructive(
                key = "remove",
                label = "Remove band",
                enabled = canRemove,
                icon = pixelIcon(R.drawable.ic_pixel_delete),
                onClick = { confirmRemove = true },
            )
        )
    }

    val listState = rememberLazyListState()
    val wheel = LocalWheelNavigation.current
    val overlay = LocalWheelOverlay.current
    val activeIndex =
        rememberWheelSelection(
            itemCount = rows.size,
            listState = listState,
            onSelect = { index ->
                when (val row = rows.getOrNull(index)) {
                    is BandRow.Toggle -> if (row.enabled) row.onToggle(!row.checked)
                    is BandRow.Choice -> if (row.enabled) row.onClick()
                    is BandRow.Numeric ->
                        if (row.enabled) {
                            lockedField = if (lockedField == row.field) null else row.field
                        }
                    is BandRow.Destructive -> if (row.enabled) row.onClick()
                    null -> Unit
                }
            },
            onContext = { index ->
                val row = rows.getOrNull(index)
                if (row is BandRow.Numeric && row.enabled) {
                    lockedField = null
                    openNumberEditor(row.field)
                }
            },
        )

    val currentLocked = lockedField
    DisposableEffect(wheel, overlay, currentLocked) {
        if (wheel != null && currentLocked != null) {
            val actions =
                WheelActions(
                    onRotate = { steps -> stepField(currentLocked, steps) },
                    onSelect = { lockedField = null },
                    onContext = {
                        lockedField = null
                        openNumberEditor(currentLocked)
                    },
                )
            wheel.register(actions, overlay)
            onDispose { wheel.unregister(actions) }
        } else {
            onDispose {}
        }
    }

    val colors = MaterialTheme.colorScheme
    val showIcons = LocalInterfaceSettings.current.showIcons

    BaseScreen(
        title = title,
        onBackClick = {
            if (lockedField != null) lockedField = null else onDismiss()
        },
    ) {
        Column(modifier = Modifier.fillMaxSize()) {
            Box(
                modifier =
                    Modifier
                        .fillMaxWidth()
                        .weight(0.42f),
            ) {
                EqBodePlot(
                    preset = preset,
                    responseDb = responseDb,
                    activeBandIndex = bandIndex,
                    activeBandLimits = limits,
                    onDragBand = { freq, gain ->
                        currentOnChange(
                            currentBand.copy(
                                frequency = freq,
                                gain = if (currentLimits.showGain) gain else currentBand.gain,
                            )
                        )
                    },
                    modifier = Modifier.fillMaxSize(),
                )
            }
            HorizontalDivider(thickness = 1.dp, color = colors.outlineVariant)
            LazyColumn(
                state = listState,
                modifier =
                    Modifier
                        .fillMaxWidth()
                        .weight(0.58f),
            ) {
                items(
                    count = rows.size,
                    key = { i -> rows[i].key },
                ) { index ->
                    val row = rows[index]
                    val isActive = index == activeIndex
                    when (row) {
                        is BandRow.Toggle -> {
                            ListItem(
                                label = row.label,
                                icon = row.icon,
                                isActive = isActive,
                                enabled = row.enabled,
                                trailingContent = {
                                    ToggleTrailing(checked = row.checked, isActive = isActive)
                                },
                                onClick = { if (row.enabled) row.onToggle(!row.checked) },
                                modifier =
                                    Modifier
                                        .semantics {
                                            role = Role.Switch
                                            toggleableState =
                                                if (row.checked) ToggleableState.On
                                                else ToggleableState.Off
                                        }
                                        .heightIn(min = 52.dp),
                            )
                        }

                        is BandRow.Choice -> {
                            ListItem(
                                label = row.label,
                                subLabel = row.currentValue,
                                icon = row.icon,
                                isActive = isActive,
                                enabled = row.enabled,
                                trailingContent = { color ->
                                    ChevronTrailing(showIcons = showIcons, color = color)
                                },
                                onClick = { if (row.enabled) row.onClick() },
                                modifier = Modifier.heightIn(min = 64.dp),
                            )
                        }

                        is BandRow.Numeric -> {
                            val isLocked = lockedField == row.field
                            if (isLocked) {
                                LockedNumericRow(
                                    label = row.label,
                                    icon = row.icon,
                                    formattedValue = row.formattedValue,
                                    showIcons = showIcons,
                                    onDecrement = { stepField(row.field, -1) },
                                    onIncrement = { stepField(row.field, 1) },
                                    onUnlock = { lockedField = null },
                                    onLongClick = {
                                        lockedField = null
                                        openNumberEditor(row.field)
                                    },
                                )
                            } else {
                                ListItem(
                                    label = row.label,
                                    icon = row.icon,
                                    isActive = isActive,
                                    enabled = row.enabled,
                                    trailingContent = { color ->
                                        Text(
                                            text = row.formattedValue,
                                            color = color,
                                            fontSize = 12.sp,
                                            maxLines = 1,
                                            overflow = TextOverflow.Ellipsis,
                                            textAlign = TextAlign.End,
                                            modifier = Modifier.widthIn(max = 104.dp),
                                        )
                                    },
                                    onClick = { if (row.enabled) lockedField = row.field },
                                    onLongClick = {
                                        if (row.enabled) {
                                            lockedField = null
                                            openNumberEditor(row.field)
                                        }
                                    },
                                    modifier = Modifier.heightIn(min = 52.dp),
                                )
                            }
                        }

                        is BandRow.Destructive -> {
                            ListItem(
                                label = row.label,
                                icon = row.icon,
                                isActive = isActive,
                                enabled = row.enabled,
                                trailingContent = { DestructiveTrailing(isActive = isActive) },
                                onClick = { if (row.enabled) row.onClick() },
                                modifier = Modifier.heightIn(min = 52.dp),
                            )
                        }
                    }
                }
            }
        }
    }

    if (showTypes) {
        WheelChoicePicker(
            title = "Filter type",
            options = limits.types.map { ChoiceOption(it, it.displayName) },
            selected = band.type,
            onSelect = { type -> onChange(band.copy(type = type)) },
            onDismiss = { showTypes = false },
        )
    }

    if (confirmRemove) {
        WheelConfirmSheet(
            title = "Remove $title?",
            message = "Removes this filter band from the preset.",
            actions =
                listOf(
                    ConfirmAction(
                        label = "Remove band",
                        destructive = true,
                    ) {
                        confirmRemove = false
                        onRemove()
                    }
                ),
            onDismiss = { confirmRemove = false },
        )
    }

    numberEdit?.let { EqNumberEditor(it) { numberEdit = null } }
}

@OptIn(ExperimentalFoundationApi::class)
@Composable
private fun LockedNumericRow(
    label: String,
    icon: (@Composable () -> Unit)?,
    formattedValue: String,
    showIcons: Boolean,
    onDecrement: () -> Unit,
    onIncrement: () -> Unit,
    onUnlock: () -> Unit,
    onLongClick: () -> Unit,
) {
    val colors = MaterialTheme.colorScheme
    Row(
        modifier =
            Modifier
                .fillMaxWidth()
                .heightIn(min = 52.dp)
                .semantics { selected = true }
                .background(colors.surfaceVariant)
                .combinedClickable(
                    onClick = onUnlock,
                    onLongClick = onLongClick,
                    indication = null,
                    interactionSource = null,
                )
                .padding(horizontal = 24.dp, vertical = 10.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.SpaceBetween,
    ) {
        if (icon != null && showIcons) {
            Box(modifier = Modifier.padding(end = 16.dp)) {
                CompositionLocalProvider(LocalContentColor provides colors.onBackground) {
                    icon()
                }
            }
        }
        Text(
            text = label,
            color = colors.onBackground,
            fontSize = 16.sp,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
            modifier = Modifier.weight(1f),
        )
        Row(
            modifier =
                Modifier
                    .padding(start = 12.dp)
                    .background(colors.onBackground),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Text(
                text = "<",
                color = colors.background,
                fontSize = 12.sp,
                modifier =
                    Modifier
                        .clickable(
                            indication = null,
                            interactionSource = null,
                            onClick = onDecrement,
                        )
                        .padding(horizontal = 8.dp, vertical = 4.dp),
            )
            Text(
                text = formattedValue,
                color = colors.background,
                fontSize = 12.sp,
                maxLines = 1,
                textAlign = TextAlign.Center,
                modifier =
                    Modifier
                        .widthIn(min = 56.dp, max = 96.dp)
                        .clickable(
                            indication = null,
                            interactionSource = null,
                            onClick = onUnlock,
                        )
                        .padding(vertical = 4.dp),
            )
            Text(
                text = ">",
                color = colors.background,
                fontSize = 12.sp,
                modifier =
                    Modifier
                        .clickable(
                            indication = null,
                            interactionSource = null,
                            onClick = onIncrement,
                        )
                        .padding(horizontal = 8.dp, vertical = 4.dp),
            )
        }
    }
}
