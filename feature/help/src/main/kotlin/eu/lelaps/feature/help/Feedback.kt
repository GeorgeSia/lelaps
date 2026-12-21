package eu.lelaps.feature.help

import android.content.ActivityNotFoundException
import android.content.Context
import android.content.Intent
import android.net.Uri
import android.os.Build
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.Checkbox
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.hilt.lifecycle.viewmodel.compose.hiltViewModel
import androidx.lifecycle.ViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewModelScope
import dagger.hilt.android.lifecycle.HiltViewModel
import dagger.hilt.android.qualifiers.ApplicationContext
import eu.lelaps.core.common.DispatcherProvider
import eu.lelaps.core.common.Log
import eu.lelaps.core.common.RiskLevel
import eu.lelaps.core.data.diagnostics.DiagnosticReport
import eu.lelaps.core.ui.theme.LelapsTheme
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody
import java.io.IOException
import javax.inject.Inject

/**
 * Phase 25.4: feedback goes with https to a small WordPress plugin on lelaps.gr, which emails it to
 * info@lelaps.gr and stores nothing (development-steps §2). Only what the user typed, plus the device line if ticked,
 * plus the diagnostic report (Phase 31) only if the user adds it, exactly as shown to them.
 */
object FeedbackRule {
    const val MIN_CHARS = 3
    const val MAX_CHARS = 2000
    const val ADDRESS = "info@lelaps.gr"
    const val ENDPOINT = "https://lelaps.gr/wp-json/lelaps/v1/feedback"

    enum class Problem { TOO_SHORT, TOO_LONG, BAD_EMAIL }

    private val email = Regex("^[^@\\s]+@[^@\\s]+\\.[^@\\s]{2,}$")

    fun problem(
        text: String,
        mail: String,
    ): Problem? {
        val t = text.trim()
        val m = mail.trim()
        return when {
            t.length < MIN_CHARS -> Problem.TOO_SHORT
            t.length > MAX_CHARS -> Problem.TOO_LONG
            m.isNotEmpty() && !email.matches(m) -> Problem.BAD_EMAIL
            else -> null
        }
    }

    fun deviceInfo(
        appVersion: String,
        androidVersion: String,
        sdk: Int,
        maker: String,
        model: String,
    ): String = "Lelaps $appVersion · Android $androidVersion (API $sdk) · $maker $model"

    fun payload(
        text: String,
        email: String,
        device: String?,
        diagnostics: String? = null,
    ): String =
        buildString {
            append("{\"message\":").append(quote(text.trim()))
            if (email.isNotBlank()) append(",\"email\":").append(quote(email.trim()))
            if (device != null) append(",\"device\":").append(quote(device))
            if (diagnostics != null) append(",\"diagnostics\":").append(quote(diagnostics))
            append('}')
        }

    fun mailBody(
        text: String,
        device: String?,
        diagnostics: String? = null,
    ): String = listOfNotNull(text.trim(), device, diagnostics).joinToString("\n\n—\n")

    private fun quote(s: String): String =
        buildString {
            append('"')
            for (c in s) {
                when {
                    c == '"' -> append("\\\"")
                    c == '\\' -> append("\\\\")
                    c == '\n' -> append("\\n")
                    c == '\r' -> append("\\r")
                    c == '\t' -> append("\\t")
                    c < ' ' -> append("\\u%04x".format(c.code))
                    else -> append(c)
                }
            }
            append('"')
        }
}

enum class FeedbackState { EDITING, SENDING, SENT, FAILED }

@HiltViewModel
class FeedbackViewModel
    @Inject
    constructor(
        private val client: OkHttpClient,
        private val dispatchers: DispatcherProvider,
        @param:ApplicationContext private val context: Context,
        private val diagnostics: DiagnosticReport,
    ) : ViewModel() {
        private val state = MutableStateFlow(FeedbackState.EDITING)
        val status: StateFlow<FeedbackState> = state.asStateFlow()

        /** Phase 31: the report exactly as shown to the user; this same text is sent. Null until it is made. */
        private val reportText = MutableStateFlow<String?>(null)
        val report: StateFlow<String?> = reportText.asStateFlow()

        fun prepareReport() {
            viewModelScope.launch {
                reportText.value =
                    try {
                        diagnostics.build()
                    } catch (e: IOException) {
                        Log.w(TAG, "report not made", e)
                        null
                    } catch (e: IllegalStateException) {
                        Log.w(TAG, "report not made", e)
                        null
                    }
            }
        }

        fun deleteNotes() {
            diagnostics.clearNotes()
            prepareReport()
        }

        val device: String =
            FeedbackRule.deviceInfo(
                appVersion =
                    try {
                        context.packageManager.getPackageInfo(context.packageName, 0).versionName.orEmpty()
                    } catch (_: android.content.pm.PackageManager.NameNotFoundException) {
                        ""
                    },
                androidVersion = Build.VERSION.RELEASE.orEmpty(),
                sdk = Build.VERSION.SDK_INT,
                maker = Build.MANUFACTURER.orEmpty(),
                model = Build.MODEL.orEmpty(),
            )

        fun send(
            text: String,
            email: String,
            withDevice: Boolean,
            withReport: Boolean,
        ) {
            if (FeedbackRule.problem(text, email) != null || state.value == FeedbackState.SENDING) return
            state.value = FeedbackState.SENDING
            viewModelScope.launch {
                // Only the report the user was shown: the screen opens it when the box is ticked.
                val report = if (withReport) reportText.value else null
                if (withReport && report == null) {
                    state.value = FeedbackState.EDITING
                    return@launch
                }
                val body = FeedbackRule.payload(text, email, if (withDevice) device else null, report)
                state.value = if (post(body)) FeedbackState.SENT else FeedbackState.FAILED
            }
        }

        fun edit() {
            if (state.value == FeedbackState.FAILED) state.value = FeedbackState.EDITING
        }

        /** "Send another message": back to an empty form; a new report is made only if the box is ticked again. */
        fun again() {
            if (state.value != FeedbackState.SENT) return
            reportText.value = null
            state.value = FeedbackState.EDITING
        }

        private suspend fun post(json: String): Boolean =
            withContext(dispatchers.io) {
                try {
                    val request =
                        Request
                            .Builder()
                            .url(FeedbackRule.ENDPOINT)
                            .post(json.toRequestBody("application/json; charset=utf-8".toMediaType()))
                            .build()
                    client.newCall(request).execute().use { it.isSuccessful }
                } catch (e: IOException) {
                    // Never log the text or the email: only the kind of error.
                    Log.w(TAG, "feedback not sent: ${e.javaClass.simpleName}")
                    false
                }
            }

        private companion object {
            const val TAG = "Feedback"
        }
    }

/** Fallback: the user's email app with the same text, to info@lelaps.gr. */
fun openEmailApp(
    context: Context,
    subject: String,
    body: String,
): Boolean {
    val intent =
        Intent(Intent.ACTION_SENDTO, Uri.parse("mailto:"))
            .putExtra(Intent.EXTRA_EMAIL, arrayOf(FeedbackRule.ADDRESS))
            .putExtra(Intent.EXTRA_SUBJECT, subject)
            .putExtra(Intent.EXTRA_TEXT, body)
    return try {
        context.startActivity(intent)
        true
    } catch (_: ActivityNotFoundException) {
        false
    }
}

@Composable
fun FeedbackScreen(
    onDone: () -> Unit = {},
    viewModel: FeedbackViewModel = hiltViewModel(),
) {
    val status by viewModel.status.collectAsStateWithLifecycle()
    val context = LocalContext.current
    var text by rememberSaveable { mutableStateOf("") }
    var email by rememberSaveable { mutableStateOf("") }
    var withDevice by rememberSaveable { mutableStateOf(true) }
    var withReport by rememberSaveable { mutableStateOf(false) }
    var showReport by rememberSaveable { mutableStateOf(false) }
    val report by viewModel.report.collectAsStateWithLifecycle()
    // Also after Android closed Lelaps in the background: the ticked box gets its report again.
    LaunchedEffect(withReport) { if (withReport && report == null) viewModel.prepareReport() }
    var tried by rememberSaveable { mutableStateOf(false) }
    val problem = FeedbackRule.problem(text, email)
    if (status == FeedbackState.SENT) {
        FeedbackSent(
            withEmail = email.isNotBlank(),
            withReport = withReport,
            onDone = onDone,
            onAgain = {
                text = ""
                withReport = false
                showReport = false
                tried = false
                viewModel.again()
            },
        )
        return
    }
    Column(
        Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(16.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        Text(stringResource(R.string.feedback_title), style = MaterialTheme.typography.headlineSmall)
        Text(stringResource(R.string.feedback_body), style = MaterialTheme.typography.bodyMedium)
        OutlinedTextField(
            value = text,
            onValueChange = {
                text = it.take(FeedbackRule.MAX_CHARS)
                viewModel.edit()
            },
            label = { Text(stringResource(R.string.feedback_message)) },
            isError = tried && (problem == FeedbackRule.Problem.TOO_SHORT || problem == FeedbackRule.Problem.TOO_LONG),
            supportingText = { Text("${text.trim().length} / ${FeedbackRule.MAX_CHARS}") },
            modifier = Modifier.fillMaxWidth().heightIn(min = 160.dp),
        )
        OutlinedTextField(
            value = email,
            onValueChange = {
                email = it.trim()
                viewModel.edit()
            },
            label = { Text(stringResource(R.string.feedback_email)) },
            isError = tried && problem == FeedbackRule.Problem.BAD_EMAIL,
            supportingText = {
                Text(
                    stringResource(
                        if (tried &&
                            problem == FeedbackRule.Problem.BAD_EMAIL
                        ) {
                            R.string.feedback_bad_email
                        } else {
                            R.string.feedback_email_hint
                        },
                    ),
                )
            },
            singleLine = true,
            keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Email),
            modifier = Modifier.fillMaxWidth(),
        )
        Row(verticalAlignment = Alignment.CenterVertically) {
            Checkbox(checked = withDevice, onCheckedChange = { withDevice = it })
            Column {
                Text(stringResource(R.string.feedback_device), style = MaterialTheme.typography.bodyMedium)
                Text(viewModel.device, style = MaterialTheme.typography.bodySmall)
            }
        }
        Row(verticalAlignment = Alignment.CenterVertically) {
            Checkbox(checked = withReport, onCheckedChange = {
                withReport = it
                if (it) {
                    viewModel.prepareReport()
                    showReport = true
                }
            })
            Column {
                Text(stringResource(R.string.feedback_report), style = MaterialTheme.typography.bodyMedium)
                Text(stringResource(R.string.feedback_report_text), style = MaterialTheme.typography.bodySmall)
            }
        }
        if (withReport) {
            TextButton(onClick = { showReport = true }) { Text(stringResource(R.string.feedback_report_show)) }
        }
        if (showReport) {
            AlertDialog(
                onDismissRequest = { showReport = false },
                title = { Text(stringResource(R.string.feedback_report_title)) },
                text = {
                    Text(
                        report ?: "…",
                        style = MaterialTheme.typography.bodySmall,
                        fontFamily = FontFamily.Monospace,
                        modifier = Modifier.heightIn(max = 420.dp).verticalScroll(rememberScrollState()),
                    )
                },
                confirmButton = {
                    TextButton(onClick = {
                        showReport = false
                    }) { Text(stringResource(R.string.feedback_report_close)) }
                },
                dismissButton = {
                    TextButton(onClick = viewModel::deleteNotes) {
                        Text(stringResource(R.string.feedback_report_delete))
                    }
                },
            )
        }
        if (tried && problem == FeedbackRule.Problem.TOO_SHORT) {
            Text(stringResource(R.string.feedback_too_short), color = MaterialTheme.colorScheme.error)
        }
        Row(horizontalArrangement = Arrangement.spacedBy(12.dp), verticalAlignment = Alignment.CenterVertically) {
            Button(
                onClick = {
                    tried = true
                    viewModel.send(text, email, withDevice, withReport)
                },
                enabled = status != FeedbackState.SENDING && (!withReport || report != null),
            ) { Text(stringResource(R.string.feedback_send)) }
            if (status == FeedbackState.SENDING) CircularProgressIndicator()
        }
        if (status == FeedbackState.FAILED) {
            Text(stringResource(R.string.feedback_failed), color = MaterialTheme.colorScheme.error)
            val subject = stringResource(R.string.feedback_subject)
            OutlinedButton(onClick = {
                val body =
                    FeedbackRule.mailBody(
                        text,
                        if (withDevice) viewModel.device else null,
                        report.takeIf {
                            withReport
                        },
                    )
                if (!openEmailApp(context, subject, body)) Log.w("Feedback", "no email app")
            }) { Text(stringResource(R.string.feedback_open_email)) }
        }
        Text(stringResource(R.string.feedback_privacy), style = MaterialTheme.typography.bodySmall)
    }
}

/** After a successful send: a clear "sent" page with a way back, instead of a line of text and Android's back key. */
@Composable
private fun FeedbackSent(
    withEmail: Boolean,
    withReport: Boolean,
    onDone: () -> Unit,
    onAgain: () -> Unit,
) {
    Column(
        Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(24.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(16.dp, Alignment.CenterVertically),
    ) {
        Icon(
            Icons.Filled.CheckCircle,
            contentDescription = null,
            tint = LelapsTheme.risk.main(RiskLevel.SAFE),
            modifier = Modifier.size(72.dp),
        )
        Text(
            stringResource(R.string.feedback_sent_title),
            style = MaterialTheme.typography.headlineSmall,
            textAlign = TextAlign.Center,
        )
        Text(
            stringResource(R.string.feedback_sent),
            style = MaterialTheme.typography.bodyLarge,
            textAlign = TextAlign.Center,
        )
        if (withReport) {
            Text(
                stringResource(R.string.feedback_sent_report),
                style = MaterialTheme.typography.bodyMedium,
                textAlign = TextAlign.Center,
            )
        }
        Text(
            stringResource(if (withEmail) R.string.feedback_sent_answer else R.string.feedback_sent_no_answer),
            style = MaterialTheme.typography.bodyMedium,
            textAlign = TextAlign.Center,
        )
        Button(onClick = onDone, modifier = Modifier.fillMaxWidth().heightIn(min = 48.dp)) {
            Text(stringResource(R.string.feedback_done))
        }
        TextButton(onClick = onAgain) { Text(stringResource(R.string.feedback_again)) }
    }
}
