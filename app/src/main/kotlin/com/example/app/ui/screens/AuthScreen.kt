package com.example.app.ui.screens

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.Close
import androidx.compose.material.icons.outlined.CheckCircle
import androidx.compose.material.icons.outlined.Lock
import androidx.compose.material.icons.outlined.Person
import androidx.compose.material.icons.outlined.Info
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.text.input.VisualTransformation
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import com.example.app.data.model.normalizeRecoveryWords
import com.example.app.data.model.passwordError
import com.example.app.data.model.recoveryWordsError
import com.example.app.data.model.usernameError
import com.example.app.data.remote.ApiClient
import com.example.app.data.repository.AuthRepository
import com.example.app.ui.components.PillButton
import com.example.app.ui.components.TabutLogo
import com.example.app.ui.theme.TabutColors
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import com.example.app.ui.components.tabutInputColors

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun AuthScreen(
    auth: AuthRepository,
    api: ApiClient,
    onSignedIn: () -> Unit,
    onRecovery: () -> Unit,
) {
    var username by remember { mutableStateOf("") }
    var password by remember { mutableStateOf("") }
    var recoveryWords by remember { mutableStateOf("") }
    var confirmWords by remember { mutableStateOf("") }
    var step by remember { mutableStateOf(0) }
    var busy by remember { mutableStateOf(false) }
    var obscure by remember { mutableStateOf(true) }
    var userExists by remember { mutableStateOf<Boolean?>(null) }
    var checking by remember { mutableStateOf(false) }
    var error by remember { mutableStateOf<String?>(null) }
    val scope = rememberCoroutineScope()
    val pendingRecovery by auth.pendingRecovery.collectAsState()
    // After a server move the old session is cleared but the
    // username is kept: prefill it so re-registering with
    // the same name is one password away.
    val lastUsername by auth.lastUsername.collectAsState(initial = null)
    LaunchedEffect(lastUsername) {
        if (username.isBlank() && !lastUsername.isNullOrBlank()) {
            username = lastUsername!!.lowercase()
        }
    }

    // Account created / logged in without recovery words:
    // jump straight to the mandatory set-words step. This
    // also covers relaunching into a saved session that
    // never set words.
    LaunchedEffect(pendingRecovery) {
        if (pendingRecovery) step = 1
    }

    LaunchedEffect(username) {
        val name = username.trim()
        if (usernameError(name) != null) {
            userExists = null
            checking = false
            return@LaunchedEffect
        }
        checking = true
        delay(600)
        userExists = runCatching { api.userExists(name) }.getOrNull()
        checking = false
    }

    fun submit() {
        val validation = usernameError(username) ?: passwordError(password)
        if (validation != null) {
            error = validation
            return
        }
        scope.launch {
            busy = true
            error = null
            runCatching { auth.authenticate(username, password) }
                .onSuccess { result ->
                    // New account, or existing account with no
                    // recovery words yet: set them first.
                    if (result.created || auth.pendingRecovery.value) {
                        step = 1
                    } else {
                        onSignedIn()
                    }
                }
                .onFailure { error = it.message ?: "Could not reach the server. Try again." }
            busy = false
        }
    }

    fun saveWords() {
        val words = normalizeRecoveryWords(recoveryWords)
        // Password confirms the change server-side. It is
        // prefilled when just typed at login; after a
        // relaunch into a saved session the user re-enters it.
        val validation = passwordError(password) ?: recoveryWordsError(words)
        if (validation == null && words != normalizeRecoveryWords(confirmWords)) {
            error = "Recovery words do not match."
        } else if (validation != null) {
            error = validation
        } else {
            scope.launch {
                busy = true
                error = null
                runCatching { auth.setRecoveryWords(words, password) }
                    .onSuccess { onSignedIn() }
                    .onFailure { error = it.message ?: "Could not save recovery words." }
                busy = false
            }
        }
    }

    Scaffold(
        topBar = {
            TopAppBar(
                title = { TabutLogo(size = 38.dp) },
                colors = TopAppBarDefaults.topAppBarColors(containerColor = MaterialTheme.colorScheme.surface),
            )
        },
    ) { padding ->
        Box(
            modifier = Modifier.fillMaxSize().padding(padding).padding(horizontal = 24.dp),
            contentAlignment = Alignment.TopCenter,
        ) {
            Column(
                modifier = Modifier.widthIn(max = 560.dp).fillMaxWidth().verticalScroll(rememberScrollState()),
                horizontalAlignment = Alignment.CenterHorizontally,
            ) {
                if (step == 0) {
                    TabutLogo(Modifier.padding(top = 8.dp), 72.dp)
                    Spacer(Modifier.height(20.dp))
                    Text("Welcome", style = MaterialTheme.typography.headlineSmall)
                    Text(
                        "Log in or create your account",
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.padding(top = 4.dp, bottom = 28.dp),
                    )
                    val exists = userExists
                    OutlinedTextField(
                        value = username,
                        onValueChange = { username = it.lowercase().replace(" ", "") },
                        modifier = Modifier.fillMaxWidth(),
                        label = { Text("Username") },
                        leadingIcon = { Icon(Icons.Outlined.Person, null) },
                        trailingIcon = {
                            when {
                                checking -> CircularProgressIndicator(Modifier.size(20.dp), strokeWidth = 2.dp)
                                exists != null -> Icon(
                                    if (exists) Icons.Outlined.Close else Icons.Outlined.CheckCircle,
                                    null,
                                    tint = if (exists == true) MaterialTheme.colorScheme.error else TabutColors.Success,
                                )
                            }
                        },
                        supportingText = if (exists != null) {
                            { Text(if (exists) "Already registered" else "Not registered", color = if (exists) MaterialTheme.colorScheme.error else TabutColors.Success) }
                        } else null,
                        shape = MaterialTheme.shapes.medium,
                        singleLine = true,
                        keyboardOptions = KeyboardOptions(imeAction = ImeAction.Next),
                    colors = tabutInputColors(),
)
                    Spacer(Modifier.height(12.dp))
                    OutlinedTextField(
                        value = password,
                        onValueChange = { password = it.filter(Char::isDigit) },
                        modifier = Modifier.fillMaxWidth(),
                        label = { Text("Password") },
                        leadingIcon = { Icon(Icons.Outlined.Lock, null) },
                        trailingIcon = {
                            IconButton(onClick = { obscure = !obscure }) {
                                Icon(if (obscure) Icons.Outlined.Info else Icons.Outlined.Info, null)
                            }
                        },
                        visualTransformation = if (obscure) PasswordVisualTransformation() else VisualTransformation.None,
                        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.NumberPassword, imeAction = ImeAction.Done),
                        keyboardActions = KeyboardActions(onDone = { submit() }),
                        shape = MaterialTheme.shapes.medium,
                        singleLine = true,
                    colors = tabutInputColors(),
)
                    error?.let {
                        Text(
                            it,
                            color = MaterialTheme.colorScheme.error,
                            textAlign = TextAlign.Center,
                            modifier = Modifier.padding(top = 12.dp),
                        )
                    }
                    Spacer(Modifier.height(20.dp))
                    PillButton("Continue", ::submit, Modifier.fillMaxWidth(), loading = busy)
                    TextButton(onClick = onRecovery) { Text("Forgot password?") }
                    Spacer(Modifier.height(24.dp))
                } else {
                    Text("Set recovery words", style = MaterialTheme.typography.titleLarge, modifier = Modifier.padding(top = 24.dp, bottom = 8.dp))
                    Text(
                        "These 1-3 words are the only way to recover your account. Keep them somewhere safe.",
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        textAlign = TextAlign.Center,
                        modifier = Modifier.padding(bottom = 24.dp),
                    )
                    OutlinedTextField(
                        value = recoveryWords,
                        onValueChange = { recoveryWords = it },
                        label = { Text("Recovery words") },
                        modifier = Modifier.fillMaxWidth(),
                        shape = MaterialTheme.shapes.medium,
                        singleLine = true,
                    colors = tabutInputColors(),
)
                    Spacer(Modifier.height(12.dp))
                    OutlinedTextField(
                        value = confirmWords,
                        onValueChange = { confirmWords = it },
                        label = { Text("Confirm recovery words") },
                        modifier = Modifier.fillMaxWidth(),
                        shape = MaterialTheme.shapes.medium,
                        singleLine = true,
                    colors = tabutInputColors(),
)
                    Spacer(Modifier.height(12.dp))
                    OutlinedTextField(
                        value = password,
                        onValueChange = { password = it.filter(Char::isDigit) },
                        label = { Text("Your password") },
                        leadingIcon = { Icon(Icons.Outlined.Lock, null) },
                        visualTransformation = PasswordVisualTransformation(),
                        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.NumberPassword, imeAction = ImeAction.Done),
                        keyboardActions = KeyboardActions(onDone = { saveWords() }),
                        modifier = Modifier.fillMaxWidth(),
                        shape = MaterialTheme.shapes.medium,
                        singleLine = true,
                    colors = tabutInputColors(),
)
                    error?.let {
                        Text(it, color = MaterialTheme.colorScheme.error, modifier = Modifier.padding(top = 12.dp))
                    }
                    Spacer(Modifier.height(20.dp))
                    PillButton("Save and continue", ::saveWords, Modifier.fillMaxWidth(), loading = busy)
                }
            }
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun RecoveryScreen(api: ApiClient, onBack: () -> Unit) {
    var username by remember { mutableStateOf("") }
    var words by remember { mutableStateOf("") }
    var newPassword by remember { mutableStateOf("") }
    var busy by remember { mutableStateOf(false) }
    var message by remember { mutableStateOf<String?>(null) }
    var success by remember { mutableStateOf(false) }
    val scope = rememberCoroutineScope()

    Scaffold(topBar = {
        TopAppBar(title = { Text("Recover account") }, colors = TopAppBarDefaults.topAppBarColors())
    }) { padding ->
        Column(
            Modifier.fillMaxSize().padding(padding).padding(24.dp).verticalScroll(rememberScrollState()),
            verticalArrangement = Arrangement.spacedBy(14.dp),
        ) {
            Text(
                "Enter your username, recovery words and a new password. Password recovery takes effect after 24 hours.",
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
            OutlinedTextField(username, { username = it.lowercase() }, label = { Text("Username") }, singleLine = true, modifier = Modifier.fillMaxWidth(), colors = tabutInputColors())
            OutlinedTextField(words, { words = it }, label = { Text("Recovery words") }, singleLine = true, modifier = Modifier.fillMaxWidth(), colors = tabutInputColors())
            OutlinedTextField(
                newPassword, { newPassword = it.filter(Char::isDigit) },
                label = { Text("New password") }, singleLine = true,
                visualTransformation = PasswordVisualTransformation(),
                keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.NumberPassword),
                modifier = Modifier.fillMaxWidth(),
            colors = tabutInputColors(),
)
            message?.let {
                Text(it, color = if (success) TabutColors.Success else MaterialTheme.colorScheme.error)
            }
            PillButton(
                "Recover",
                onClick = {
                    val validation = usernameError(username) ?: recoveryWordsError(words) ?: passwordError(newPassword)
                    if (validation != null) {
                        message = validation
                        return@PillButton
                    }
                    scope.launch {
                        busy = true
                        runCatching { api.recoverWithWords(username.trim(), normalizeRecoveryWords(words), newPassword) }
                            .onSuccess {
                                success = true
                                message = it.optString("message").ifBlank { "Recovery requested. Check again after 24 hours." }
                            }
                            .onFailure { success = false; message = it.message }
                        busy = false
                    }
                },
                modifier = Modifier.fillMaxWidth(),
                loading = busy,
            )
            TextButton(onClick = onBack, modifier = Modifier.align(Alignment.CenterHorizontally)) { Text("Back") }
        }
    }
}
