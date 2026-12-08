package com.example.app.ui.screens

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.fadeIn
import androidx.compose.animation.slideInVertically
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Lock
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import com.example.app.data.local.AppLockStore
import com.example.app.ui.components.PinSetupContent
import com.example.app.ui.components.PinUnlockContent
import kotlinx.coroutines.delay

@Composable
fun AppLockUnlockScreen(store: AppLockStore, onUnlock: () -> Unit) {
    val state by store.state.collectAsState()
    var error by remember { mutableStateOf<String?>(null) }
    var now by remember { mutableLongStateOf(System.currentTimeMillis()) }
    val lockoutSeconds = if (state.lockedUntilMs > now) ((state.lockedUntilMs - now + 999) / 1000).toInt() else 0

    LaunchedEffect(state.lockedUntilMs) {
        while (System.currentTimeMillis() < state.lockedUntilMs) {
            now = System.currentTimeMillis()
            delay(250)
        }
        now = System.currentTimeMillis()
    }

    PinUnlockContent(
        title = "Tabut is locked",
        subtitle = "Enter your app-lock password to open Tabut.",
        icon = Icons.Rounded.Lock,
        error = error,
        lockoutSeconds = lockoutSeconds,
        length = state.pinLength,
        onSubmit = { pin ->
            if (store.verify(pin)) onUnlock()
            else {
                error = if (store.state.value.lockedUntilMs > System.currentTimeMillis()) "Too many attempts."
                else "Wrong password. ${AppLockStore.MAX_FAILS - store.state.value.fails} attempts left."
            }
        },
    )
}

@Composable
fun AppLockSetupDialog(onDismiss: () -> Unit, onSetPin: (String) -> Boolean) {
    Dialog(
        onDismissRequest = onDismiss,
        properties = DialogProperties(usePlatformDefaultWidth = false),
    ) {
        Surface(Modifier.fillMaxSize(), color = MaterialTheme.colorScheme.background) {
            AnimatedVisibility(visible = true, enter = slideInVertically { it / 4 } + fadeIn()) {
            PinSetupContent(
                title = "Set app-lock password",
                subtitle = "Numbers only — exactly 4 digits. This password only unlocks Tabut. It is separate from Black Hole.",
                icon = Icons.Rounded.Lock,
                onComplete = { pin -> if (onSetPin(pin)) onDismiss() },
                onCancel = onDismiss,
            )
            }
        }
    }
}

@Composable
fun AppLockVerifyDialog(store: AppLockStore, onDismiss: () -> Unit, onVerified: () -> Unit) {
    val state by store.state.collectAsState()
    var error by remember { mutableStateOf<String?>(null) }
    var now by remember { mutableLongStateOf(System.currentTimeMillis()) }
    val lockoutSeconds = if (state.lockedUntilMs > now) ((state.lockedUntilMs - now + 999) / 1000).toInt() else 0

    LaunchedEffect(state.lockedUntilMs) {
        while (System.currentTimeMillis() < state.lockedUntilMs) {
            now = System.currentTimeMillis()
            delay(250)
        }
        now = System.currentTimeMillis()
    }

    Dialog(
        onDismissRequest = onDismiss,
        properties = DialogProperties(usePlatformDefaultWidth = false),
    ) {
        Surface(Modifier.fillMaxSize(), color = MaterialTheme.colorScheme.background) {
            AnimatedVisibility(visible = true, enter = slideInVertically { it / 4 } + fadeIn()) {
            PinUnlockContent(
                title = "Enter app-lock password",
                subtitle = "Confirm it is you to change this setting.",
                icon = Icons.Rounded.Lock,
                error = error,
                lockoutSeconds = lockoutSeconds,
                length = state.pinLength,
                onSubmit = { pin ->
                    if (store.verify(pin)) onVerified()
                    else error = "Wrong password."
                },
                footer = {
                    TextButton(onClick = onDismiss) { Text("Cancel") }
                },
            )
            }
        }
    }
}
