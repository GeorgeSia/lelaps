package eu.lelaps.feature.breach

import android.content.Intent
import android.net.Uri
import android.view.WindowManager
import androidx.activity.compose.LocalActivity
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Button
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.unit.dp
import androidx.hilt.lifecycle.viewmodel.compose.hiltViewModel
import androidx.lifecycle.ViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewModelScope
import dagger.hilt.android.lifecycle.HiltViewModel
import eu.lelaps.core.common.Outcome
import eu.lelaps.core.common.RiskLevel
import eu.lelaps.core.ui.components.AlertCard
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import okhttp3.OkHttpClient
import javax.inject.Inject

const val BREACH_ROUTE = "breach"

sealed interface PasswordResult {
    data object Idle : PasswordResult

    data object Running : PasswordResult

    data class Found(
        val count: Int,
    ) : PasswordResult

    data object NotFound : PasswordResult

    data object Error : PasswordResult
}

@HiltViewModel
class BreachViewModel
    @Inject
    constructor(
        client: OkHttpClient,
    ) : ViewModel() {
        private val api = PwnedPasswords(client)
        private val state = MutableStateFlow<PasswordResult>(PasswordResult.Idle)
        val result: StateFlow<PasswordResult> = state.asStateFlow()

        /** The password is never stored or logged. */
        fun check(password: String) {
            if (password.isEmpty()) return
            val chars = password.toCharArray()
            state.value = PasswordResult.Running
            viewModelScope.launch {
                state.value =
                    when (val r = api.count(chars)) {
                        is Outcome.Success ->
                            if (r.value >
                                0
                            ) {
                                PasswordResult.Found(r.value)
                            } else {
                                PasswordResult.NotFound
                            }
                        is Outcome.Failure -> PasswordResult.Error
                    }
                chars.fill(' ')
            }
        }

        fun reset() {
            state.value = PasswordResult.Idle
        }
    }

/** plan F18 + F19 (version 1). */
@Composable
fun BreachScreen(viewModel: BreachViewModel = hiltViewModel()) {
    val activity = LocalActivity.current
    // No screenshots or screen recording while a password is on screen.
    DisposableEffect(Unit) {
        activity?.window?.addFlags(WindowManager.LayoutParams.FLAG_SECURE)
        onDispose { activity?.window?.clearFlags(WindowManager.LayoutParams.FLAG_SECURE) }
    }
    val context = LocalContext.current
    var password by remember { mutableStateOf("") }
    val result by viewModel.result.collectAsStateWithLifecycle()
    Column(
        Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(16.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        Text(stringResource(R.string.breach_title), style = MaterialTheme.typography.headlineSmall)
        Text(stringResource(R.string.pw_title), style = MaterialTheme.typography.titleLarge)
        Text(stringResource(R.string.pw_body), style = MaterialTheme.typography.bodyMedium)
        OutlinedTextField(
            value = password,
            onValueChange = {
                password = it
                viewModel.reset()
            },
            label = { Text(stringResource(R.string.pw_hint)) },
            singleLine = true,
            visualTransformation = PasswordVisualTransformation(),
            keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Password, autoCorrectEnabled = false),
            modifier = Modifier.fillMaxWidth(),
        )
        Button(onClick = {
            viewModel.check(password)
        }, enabled = password.isNotEmpty(), modifier = Modifier.fillMaxWidth()) {
            Text(stringResource(R.string.pw_check))
        }
        when (val r = result) {
            PasswordResult.Idle -> Unit
            PasswordResult.Running -> CircularProgressIndicator()
            is PasswordResult.Found ->
                AlertCard(
                    RiskLevel.DANGER,
                    stringResource(R.string.pw_found_title),
                    stringResource(R.string.pw_found_text, r.count),
                )
            PasswordResult.NotFound ->
                AlertCard(RiskLevel.SAFE, stringResource(R.string.pw_ok_title), stringResource(R.string.pw_ok_text))
            PasswordResult.Error ->
                AlertCard(
                    RiskLevel.CAUTION,
                    stringResource(R.string.pw_error_title),
                    stringResource(R.string.pw_error_text),
                )
        }
        HorizontalDivider()
        Text(stringResource(R.string.email_title), style = MaterialTheme.typography.titleLarge)
        Text(stringResource(R.string.email_body), style = MaterialTheme.typography.bodyMedium)
        OutlinedButton(
            onClick = { context.startActivity(Intent(Intent.ACTION_VIEW, Uri.parse(HIBP_NOTIFY))) },
            modifier = Modifier.fillMaxWidth(),
        ) { Text(stringResource(R.string.email_hibp)) }
        OutlinedButton(
            onClick = { context.startActivity(Intent(Intent.ACTION_VIEW, Uri.parse(MOZILLA_MONITOR))) },
            modifier = Modifier.fillMaxWidth(),
        ) { Text(stringResource(R.string.email_mozilla)) }
    }
}

private const val HIBP_NOTIFY = "https://haveibeenpwned.com/NotifyMe"
private const val MOZILLA_MONITOR = "https://monitor.mozilla.org/"
