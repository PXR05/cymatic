package com.pxr.cymatic.ui.components.common

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.role
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import com.pxr.cymatic.ui.components.list.ListItem

data class ChoiceOption<T>(
    val value: T,
    val label: String,
    val helper: String? = null,
)

@Composable
fun <T> WheelChoicePicker(
    title: String,
    options: List<ChoiceOption<T>>,
    selected: T,
    onSelect: (T) -> Unit,
    onDismiss: () -> Unit,
) {
    val initialIndex = options.indexOfFirst { it.value == selected }.coerceAtLeast(0)
    WheelSettingsOverlay(title = title, onDismiss = onDismiss) {
        val listState = rememberLazyListState()
        val activeIndex =
            rememberWheelSelection(
                itemCount = options.size,
                listState = listState,
                onSelect = { index ->
                    options.getOrNull(index)?.let {
                        onSelect(it.value)
                        onDismiss()
                    }
                },
                initialIndex = initialIndex,
            )
        LazyColumn(state = listState, modifier = Modifier.fillMaxSize()) {
            items(
                count = options.size,
                key = { i -> "${options[i].label}:$i" },
            ) { index ->
                val option = options[index]
                val isSelected = option.value == selected
                val isActive = index == activeIndex
                val colors = MaterialTheme.colorScheme
                ListItem(
                    label = option.label,
                    subLabel = option.helper,
                    subLabelMaxLines = 1,
                    isActive = isActive,
                    trailingContent =
                        if (isSelected) {
                            {
                                val dotColor = if (isActive) colors.background else colors.onBackground
                                Box(
                                    modifier =
                                        Modifier
                                            .size(8.dp)
                                            .background(dotColor),
                                )
                            }
                        } else null,
                    onClick = {
                        onSelect(option.value)
                        onDismiss()
                    },
                    modifier =
                        Modifier
                            .semantics {
                                role = Role.RadioButton
                                this.selected = isSelected
                            }
                            .heightIn(min = if (option.helper != null) 64.dp else 52.dp),
                )
            }
        }
    }
}
