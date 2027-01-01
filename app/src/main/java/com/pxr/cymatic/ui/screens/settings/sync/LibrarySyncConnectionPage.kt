package com.pxr.cymatic.ui.screens.settings.sync

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.graphics.RectangleShape
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.platform.LocalSoftwareKeyboardController
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.text.input.VisualTransformation
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.pxr.cymatic.R
import com.pxr.cymatic.sync.RemoteProvider
import com.pxr.cymatic.sync.isCleartextPublicUrl
import com.pxr.cymatic.sync.normalizeCandidateUrls
import com.pxr.cymatic.ui.components.common.EditorSubmitHint
import com.pxr.cymatic.ui.components.common.LoadingState
import com.pxr.cymatic.ui.components.common.ScreenBackHandler
import com.pxr.cymatic.ui.components.common.WheelEditorSubmit
import com.pxr.cymatic.ui.components.common.WheelTextEditor
import com.pxr.cymatic.ui.components.common.submitOnEnter
import com.pxr.cymatic.ui.components.list.MenuItem
import com.pxr.cymatic.ui.components.list.MenuList
import com.pxr.cymatic.ui.components.pixelIcon

private enum class AddConnectionStep {
    ADDRESS,
    USERNAME,
    PASSWORD,
    API_KEY,
}

@Composable
internal fun AddRemoteSourceConnectionPage(
    method: AddSourceMethod,
    saving: Boolean,
    running: Boolean,
    onDismiss: () -> Unit,
    onConnect: (url: String, username: String, password: String, apiKey: String, displayName: String) -> Unit,
    password: String,
    onPasswordChange: (String) -> Unit,
    apiKey: String,
    onApiKeyChange: (String) -> Unit,
) {
    val provider = method.provider
    var stepIndex by rememberSaveable(method) { mutableIntStateOf(0) }
    var url by rememberSaveable(method) { mutableStateOf("") }
    var username by rememberSaveable(method) { mutableStateOf("") }

    val steps =
        remember(method) {
            if (method.useApiKey) {
                listOf(
                    AddConnectionStep.ADDRESS,
                    AddConnectionStep.API_KEY,
                )
            } else {
                listOf(
                    AddConnectionStep.ADDRESS,
                    AddConnectionStep.USERNAME,
                    AddConnectionStep.PASSWORD,
                )
            }
        }
    val step = steps[stepIndex.coerceIn(0, steps.lastIndex)]
    val isLastStep = stepIndex == steps.lastIndex
    val keyboard = LocalSoftwareKeyboardController.current
    val focus = LocalFocusManager.current
    val requester = remember { FocusRequester() }

    val canAdvance =
        !saving &&
            !running &&
            when (step) {
                AddConnectionStep.ADDRESS -> runCatching { normalizeCandidateUrls(url) }.isSuccess
                AddConnectionStep.USERNAME -> username.isNotBlank()
                AddConnectionStep.PASSWORD -> password.isNotEmpty()
                AddConnectionStep.API_KEY -> apiKey.isNotBlank()
            }

    fun goBack() {
        if (saving) return
        keyboard?.hide()
        focus.clearFocus()
        if (stepIndex > 0) {
            stepIndex--
        } else {
            onDismiss()
        }
    }

    fun submitStep() {
        if (!canAdvance) return
        if (!isLastStep) {
            stepIndex++
        } else {
            keyboard?.hide()
            focus.clearFocus()
            val autoName =
                runCatching {
                    syncHostLabel(normalizeCandidateUrls(url).first())
                }.getOrDefault(provider.label)
            if (method.useApiKey) {
                onConnect(url, "", "", apiKey, autoName)
            } else {
                onConnect(url, username, password, "", autoName)
            }
        }
    }

    ScreenBackHandler(onBack = ::goBack)

    val stepCounter = "(${stepIndex + 1}/${steps.size})"
    val title =
        if (saving) "Connecting…"
        else
            when (step) {
                AddConnectionStep.ADDRESS -> "Server address $stepCounter"
                AddConnectionStep.USERNAME -> "Username $stepCounter"
                AddConnectionStep.PASSWORD -> "Password $stepCounter"
                AddConnectionStep.API_KEY -> "API key $stepCounter"
            }

    SyncSettingsPage(title, ::goBack) {
        if (saving) {
            LoadingState()
        } else {
            WheelEditorSubmit(::submitStep)
            LaunchedEffect(step) {
                requester.requestFocus()
                keyboard?.show()
            }
            val currentValue =
                when (step) {
                    AddConnectionStep.ADDRESS -> url
                    AddConnectionStep.USERNAME -> username
                    AddConnectionStep.PASSWORD -> password
                    AddConnectionStep.API_KEY -> apiKey
                }
            val instruction =
                when (step) {
                    AddConnectionStep.ADDRESS ->
                        "Enter your ${provider.label} server address. HTTPS is tried first if omitted."
                    AddConnectionStep.USERNAME ->
                        "Enter the username for your ${provider.label} account."
                    AddConnectionStep.PASSWORD ->
                        "Enter the password for your ${provider.label} account."
                    AddConnectionStep.API_KEY ->
                        "Enter your OpenSubsonic API key."
                }
            val label =
                when (step) {
                    AddConnectionStep.ADDRESS -> "Server address"
                    AddConnectionStep.USERNAME -> "Username"
                    AddConnectionStep.PASSWORD -> "Password"
                    AddConnectionStep.API_KEY -> "API key"
                }
            val hint =
                when (step) {
                    AddConnectionStep.ADDRESS -> "music.example.com"
                    AddConnectionStep.USERNAME -> "Username"
                    AddConnectionStep.PASSWORD -> "Password"
                    AddConnectionStep.API_KEY -> "API key"
                }
            val isSecret = step == AddConnectionStep.PASSWORD || step == AddConnectionStep.API_KEY
            val actionVerb = if (isLastStep) "connect" else "continue"

            Column(
                Modifier
                    .fillMaxSize()
                    .verticalScroll(rememberScrollState())
                    .padding(24.dp),
                verticalArrangement = Arrangement.spacedBy(12.dp),
            ) {
                Text(
                    text = instruction,
                    color = MaterialTheme.colorScheme.secondary,
                    fontSize = 13.sp,
                )
                if (step == AddConnectionStep.ADDRESS && isCleartextPublicUrl(url)) {
                    Text(
                        text =
                            if (method.useApiKey) {
                                "Your API key will be sent unencrypted over HTTP."
                            } else {
                                "Your password will be sent unencrypted over HTTP."
                            },
                        color = MaterialTheme.colorScheme.error,
                        fontSize = 12.sp,
                    )
                }
                OutlinedTextField(
                    value = currentValue,
                    label = { Text(label) },
                    placeholder = { Text(hint) },
                    onValueChange = { updated ->
                        when (step) {
                            AddConnectionStep.ADDRESS -> url = updated
                            AddConnectionStep.USERNAME -> username = updated
                            AddConnectionStep.PASSWORD -> onPasswordChange(updated)
                            AddConnectionStep.API_KEY -> onApiKeyChange(updated)
                        }
                    },
                    modifier =
                        Modifier
                            .fillMaxWidth()
                            .submitOnEnter(::submitStep)
                            .focusRequester(requester),
                    singleLine = true,
                    shape = RectangleShape,
                    supportingText = { EditorSubmitHint(actionVerb) },
                    visualTransformation =
                        if (isSecret) PasswordVisualTransformation() else VisualTransformation.None,
                    keyboardOptions =
                        KeyboardOptions(
                            keyboardType =
                                when (step) {
                                    AddConnectionStep.ADDRESS -> KeyboardType.Uri
                                    AddConnectionStep.PASSWORD,
                                    AddConnectionStep.API_KEY -> KeyboardType.Password
                                    else -> KeyboardType.Text
                                },
                            imeAction = if (isLastStep) ImeAction.Done else ImeAction.Next,
                        ),
                    keyboardActions =
                        KeyboardActions(
                            onNext = { submitStep() },
                            onDone = { submitStep() },
                        ),
                )
            }
        }
    }
}

@Composable
internal fun SyncConnectionPage(
    provider: RemoteProvider,
    initialUrl: String,
    initialUsername: String,
    initialDisplayName: String,
    hasSavedCredentials: Boolean,
    saving: Boolean,
    running: Boolean,
    connected: Boolean,
    onDismiss: () -> Unit,
    onSave: (url: String, username: String, password: String, apiKey: String, displayName: String) -> Unit,
    onDisplayNameSave: (String) -> Unit,
    onCheck: (() -> Unit)?,
    password: String,
    onPasswordChange: (String) -> Unit,
    apiKey: String = "",
    onApiKeyChange: (String) -> Unit = {},
) {
    var url by rememberSaveable(initialUrl) { mutableStateOf(initialUrl) }
    var username by rememberSaveable(initialUsername) { mutableStateOf(initialUsername) }
    var displayName by rememberSaveable(initialDisplayName) { mutableStateOf(initialDisplayName) }
    var field by remember { mutableStateOf<String?>(null) }
    val supportsApiKey = provider == RemoteProvider.SUBSONIC

    fun isValid(
        candidateUrl: String,
        candidateUser: String,
        candidatePass: String,
        candidateKey: String,
    ): Boolean {
        val okUrl = runCatching { normalizeCandidateUrls(candidateUrl) }.isSuccess
        val canKeep = hasSavedCredentials && candidateUser.trim() == initialUsername.trim()
        val hasSecret = candidatePass.isNotEmpty() || candidateKey.isNotBlank() || canKeep
        val hasUser =
            candidateUser.isNotBlank() || (supportsApiKey && (candidateKey.isNotBlank() || canKeep))
        return okUrl && hasUser && hasSecret
    }

    val keepSecret = hasSavedCredentials && username.trim() == initialUsername.trim()
    val enabled = !saving && !running
    val cleartextWarning = isCleartextPublicUrl(url)

    SyncSettingsPage(provider.label, onDismiss) {
        Column(Modifier.fillMaxSize()) {
            if (cleartextWarning) {
                SyncHint("Your password is sent unencrypted over HTTP.")
            }
            MenuList(
                buildList {
                    add(
                        MenuItem.Nav(
                            label = "Name",
                            subLabel = displayName.ifBlank { initialDisplayName.ifBlank { provider.label } },
                            enabled = enabled,
                            icon = pixelIcon(R.drawable.ic_pixel_tag),
                            onClick = { field = "Name" },
                        )
                    )
                    add(
                        MenuItem.Nav(
                            label = "Server address",
                            subLabel = url.ifBlank { "Required" },
                            enabled = enabled,
                            icon = pixelIcon(R.drawable.ic_pixel_link),
                            onClick = { field = "Server address" },
                        )
                    )
                    add(
                        MenuItem.Nav(
                            label = "Username",
                            subLabel = username.ifBlank { if (supportsApiKey) "Optional with API key" else "Required" },
                            enabled = enabled,
                            icon = pixelIcon(R.drawable.ic_pixel_artist),
                            onClick = { field = "Username" },
                        )
                    )
                    add(
                        MenuItem.Nav(
                            label = "Password",
                            subLabel =
                                when {
                                    password.isNotEmpty() -> "New password entered"
                                    keepSecret -> "Saved · leave blank to keep"
                                    supportsApiKey -> "Optional with API key"
                                    else -> "Required"
                                },
                            enabled = enabled,
                            icon = pixelIcon(R.drawable.ic_pixel_lock),
                            onClick = { field = "Password" },
                        )
                    )
                    if (supportsApiKey) {
                        add(
                            MenuItem.Nav(
                                label = "API key",
                                subLabel =
                                    when {
                                        apiKey.isNotBlank() -> "New API key entered"
                                        else -> "Optional (OpenSubsonic servers)"
                                    },
                                enabled = enabled,
                                icon = pixelIcon(R.drawable.ic_pixel_key),
                                onClick = { field = "API key" },
                            )
                        )
                    }
                    if (saving) {
                        add(MenuItem.Action("Saving…", enabled = false))
                    } else if (connected && onCheck != null) {
                        add(
                            MenuItem.Action(
                                label = "Check saved connection",
                                enabled = enabled,
                                icon = pixelIcon(R.drawable.ic_pixel_refresh),
                                onClick = onCheck,
                            )
                        )
                    }
                },
                Modifier.weight(1f),
            )
        }
    }
    field?.let { title ->
        WheelTextEditor(
            title = title,
            value =
                when (title) {
                    "Name" -> displayName
                    "Server address" -> url
                    "Username" -> username
                    "API key" -> apiKey
                    else -> password
                },
            password = title == "Password" || title == "API key",
            hint =
                when (title) {
                    "Name" -> "Display name"
                    "Server address" -> "music.example.com"
                    "Username" -> "Enter username"
                    "API key" -> "OpenSubsonic API key"
                    else -> if (keepSecret) "Leave blank to keep saved" else "Enter password"
                },
            instruction =
                when (title) {
                    "Name" -> "Name shown for this library in Cymatic."
                    "Server address" -> "Enter the server address."
                    "Username" -> "Enter the username for your ${provider.label} account."
                    "API key" -> "Enter an API key (OpenSubsonic servers)."
                    else ->
                        if (keepSecret) "Enter a new password, or leave blank to keep the saved one."
                        else "Enter the password for your ${provider.label} account."
                },
            onSave = { newValue ->
                val preservedName = displayName.ifBlank { initialDisplayName }
                when (title) {
                    "Name" -> {
                        displayName = newValue
                        if (newValue.trim() != initialDisplayName.trim()) {
                            onDisplayNameSave(newValue)
                        }
                    }

                    "Server address" -> {
                        url = newValue
                        if (newValue.trim() != initialUrl.trim() &&
                            isValid(newValue, username, password, apiKey)
                        ) {
                            onSave(newValue, username, password, apiKey, preservedName)
                        }
                    }

                    "Username" -> {
                        username = newValue
                        if (newValue.trim() != initialUsername.trim() &&
                            isValid(url, newValue, password, apiKey)
                        ) {
                            onSave(url, newValue, password, apiKey, preservedName)
                        }
                    }

                    "API key" -> {
                        onApiKeyChange(newValue)
                        if (newValue.isNotBlank() && isValid(url, username, password, newValue)) {
                            onSave(url, username, password, newValue, preservedName)
                        }
                    }

                    else -> {
                        onPasswordChange(newValue)
                        if (newValue.isNotEmpty() && isValid(url, username, newValue, apiKey)) {
                            onSave(url, username, newValue, apiKey, preservedName)
                        }
                    }
                }
            },
            onDismiss = { field = null },
        )
    }
}
