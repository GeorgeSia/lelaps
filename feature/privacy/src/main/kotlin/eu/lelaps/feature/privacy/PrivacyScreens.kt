package eu.lelaps.feature.privacy

import android.content.ActivityNotFoundException
import android.content.Context
import android.content.Intent
import android.content.pm.ApplicationInfo
import android.net.Uri
import android.os.Build
import android.os.Bundle
import android.provider.Settings
import androidx.activity.compose.setContent
import androidx.appcompat.app.AppCompatActivity
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawingPadding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.RadioButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.unit.dp
import androidx.core.os.ConfigurationCompat
import androidx.hilt.lifecycle.viewmodel.compose.hiltViewModel
import androidx.lifecycle.ViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewModelScope
import dagger.hilt.android.AndroidEntryPoint
import dagger.hilt.android.lifecycle.HiltViewModel
import dagger.hilt.android.qualifiers.ApplicationContext
import eu.lelaps.core.common.DispatcherProvider
import eu.lelaps.core.common.Log
import eu.lelaps.core.common.RiskLevel
import eu.lelaps.core.data.rules.RulesProvider
import eu.lelaps.core.rules.TrackerCompany
import eu.lelaps.core.rules.localized
import eu.lelaps.core.ui.components.AlertCard
import eu.lelaps.core.ui.components.ignoreObscuredTouches
import eu.lelaps.core.ui.theme.LelapsTheme
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.File
import javax.inject.Inject

object PrivacyRoutes {
    const val TRACKERS = "privacy/trackers"
    const val UNUSED = "privacy/unused"
    const val AD_ID = "privacy/adid"
    const val GDPR = "privacy/gdpr"
    const val NO_CALL = "privacy/nocall"
    const val ACCESS = "privacy/access"

    fun access(group: AccessGroup) = "$ACCESS/${group.name.lowercase()}"
}

internal fun Context.openSafe(intent: Intent) {
    try {
        startActivity(intent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
    } catch (_: ActivityNotFoundException) {
        startActivity(Intent(Settings.ACTION_SETTINGS).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
    }
}

internal fun appSettings(pkg: String) = Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS, Uri.parse("package:$pkg"))

data class AppTrackers(
    val packageName: String,
    val label: String,
    val trackers: List<TrackerCompany>,
)

data class ScanState(
    val progress: Float = 0f,
    val results: List<AppTrackers>? = null,
)

@HiltViewModel
class TrackerScanViewModel
    @Inject
    constructor(
        @param:ApplicationContext private val context: Context,
        private val rules: RulesProvider,
        private val dispatchers: DispatcherProvider,
    ) : ViewModel() {
        private val state = MutableStateFlow(ScanState())
        val ui: StateFlow<ScanState> = state.asStateFlow()

        fun scan() {
            if (state.value.progress in 0.01f..0.99f) return
            viewModelScope.launch {
                val pm = context.packageManager
                val catalog = rules.trackers()
                val apps =
                    withContext(dispatchers.io) {
                        @Suppress("DEPRECATION")
                        pm.getInstalledApplications(0).filter {
                            it.flags and ApplicationInfo.FLAG_SYSTEM == 0 &&
                                it.packageName != context.packageName
                        }
                    }
                val out = mutableListOf<AppTrackers>()
                apps.forEachIndexed { i, app ->
                    val found =
                        withContext(dispatchers.io) {
                            catalog.sdksIn(DexReader.packagesOf(File(app.sourceDir)))
                        }
                    out += AppTrackers(app.packageName, pm.getApplicationLabel(app).toString(), found)
                    state.value = ScanState(progress = (i + 1f) / apps.size.coerceAtLeast(1))
                }
                state.value = ScanState(1f, out.sortedByDescending { it.trackers.size })
            }
        }
    }

/** plan F20: which trackers are inside each app (like Exodus Privacy, on the phone). */
@Composable
fun TrackerScanScreen(viewModel: TrackerScanViewModel = hiltViewModel()) {
    val ui by viewModel.ui.collectAsStateWithLifecycle()
    val context = LocalContext.current
    LaunchedEffect(Unit) { if (ui.results == null) viewModel.scan() }
    LazyColumn(
        Modifier.fillMaxSize(),
        contentPadding = PaddingValues(16.dp),
        verticalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        item {
            Text(stringResource(R.string.trackers_title), style = MaterialTheme.typography.headlineSmall)
            Text(stringResource(R.string.trackers_body), style = MaterialTheme.typography.bodyMedium)
        }
        val results = ui.results
        if (results == null) {
            item { LinearProgressIndicator(progress = { ui.progress }, modifier = Modifier.fillMaxWidth()) }
        } else {
            items(results, key = { it.packageName }) { app ->
                Card(Modifier.fillMaxWidth()) {
                    Column(Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                        Text(app.label, style = MaterialTheme.typography.titleMedium)
                        if (app.trackers.isEmpty()) {
                            Text(stringResource(R.string.trackers_none))
                        } else {
                            Text(stringResource(R.string.trackers_count, app.trackers.size))
                            app.trackers.forEach { Text("• " + it.name, style = MaterialTheme.typography.bodySmall) }
                            OutlinedButton(onClick = { context.openSafe(appSettings(app.packageName)) }) {
                                Text(stringResource(R.string.privacy_app_settings))
                            }
                        }
                    }
                }
            }
        }
    }
}

@HiltViewModel
class UnusedViewModel
    @Inject
    constructor(
        @param:ApplicationContext private val context: Context,
    ) : ViewModel() {
        private val state = MutableStateFlow<List<UnusedAccess>?>(null)
        val ui: StateFlow<List<UnusedAccess>?> = state.asStateFlow()

        fun load() =
            viewModelScope.launch { state.value = withContext(Dispatchers.IO) { PermissionReview.find(context) } }
    }

/** plan F21: camera / microphone / location access in apps not used for 3 months. */
@Composable
fun UnusedPermissionsScreen(viewModel: UnusedViewModel = hiltViewModel()) {
    val list by viewModel.ui.collectAsStateWithLifecycle()
    val context = LocalContext.current
    val res = androidx.compose.ui.platform.LocalResources.current
    LaunchedEffect(Unit) { viewModel.load() }
    LazyColumn(
        Modifier.fillMaxSize(),
        contentPadding = PaddingValues(16.dp),
        verticalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        item {
            Text(stringResource(R.string.unused_title), style = MaterialTheme.typography.headlineSmall)
            Text(stringResource(R.string.unused_body), style = MaterialTheme.typography.bodyMedium)
        }
        val l = list
        when {
            l == null -> item { CircularProgressIndicator() }
            l.isEmpty() ->
                item {
                    AlertCard(
                        RiskLevel.SAFE,
                        stringResource(R.string.unused_none),
                        stringResource(R.string.unused_none_note),
                    )
                }
            else ->
                items(l, key = { it.packageName }) { a ->
                    AlertCard(
                        level = RiskLevel.CAUTION,
                        title = a.label,
                        body =
                            a.permissions.map {
                                res.getString(permissionName(it))
                            }.distinct().joinToString(", "),
                        actionLabel = stringResource(R.string.unused_remove),
                        onAction = { context.openSafe(appSettings(a.packageName)) },
                    )
                }
        }
    }
}

private fun permissionName(p: String): Int =
    when (p) {
        android.Manifest.permission.CAMERA -> R.string.perm_camera
        android.Manifest.permission.RECORD_AUDIO -> R.string.perm_mic
        else -> R.string.perm_location
    }

/** plan F23: how to delete the advertising ID. */
@Composable
fun AdIdGuideScreen() {
    val context = LocalContext.current
    Column(
        Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(16.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        Text(stringResource(R.string.adid_title), style = MaterialTheme.typography.headlineSmall)
        Text(stringResource(R.string.adid_body), style = MaterialTheme.typography.bodyMedium)
        Text(stringResource(R.string.adid_delete_title), style = MaterialTheme.typography.titleMedium)
        Text(stringResource(R.string.adid_steps_new), style = MaterialTheme.typography.bodyLarge)
        Text(stringResource(R.string.adid_switch_title), style = MaterialTheme.typography.titleMedium)
        Text(stringResource(R.string.adid_steps_old), style = MaterialTheme.typography.bodyLarge)
        Text(stringResource(R.string.adid_maker), style = MaterialTheme.typography.bodyMedium)
        Button(onClick = {
            context.openSafe(Intent("com.google.android.gms.settings.ADS_PRIVACY"))
        }) { Text(stringResource(R.string.adid_open)) }
    }
}

/** plan F24: GDPR letter builder. */
@Composable
fun GdprScreen() {
    val context = LocalContext.current
    val phoneLang =
        ConfigurationCompat.getLocales(androidx.compose.ui.platform.LocalConfiguration.current)[0]?.language ?: "en"
    var kind by rememberSaveable { mutableStateOf(GdprLetter.Kind.ACCESS) }
    var law by rememberSaveable { mutableStateOf(GdprLetter.Law.EU) }
    var lang by rememberSaveable { mutableStateOf(if (phoneLang == "el") "el" else "en") }
    var company by rememberSaveable { mutableStateOf("") }
    var companyEmail by rememberSaveable { mutableStateOf("") }
    var name by rememberSaveable { mutableStateOf("") }
    var contact by rememberSaveable { mutableStateOf("") }
    var extra by rememberSaveable { mutableStateOf("") }
    Column(
        Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(16.dp),
        verticalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        Text(stringResource(R.string.gdpr_title), style = MaterialTheme.typography.headlineSmall)
        Text(stringResource(R.string.gdpr_body), style = MaterialTheme.typography.bodyMedium)
        Choice(R.string.gdpr_access, kind == GdprLetter.Kind.ACCESS) { kind = GdprLetter.Kind.ACCESS }
        Choice(R.string.gdpr_erasure, kind == GdprLetter.Kind.ERASURE) { kind = GdprLetter.Kind.ERASURE }
        Row {
            Choice(R.string.gdpr_eu, law == GdprLetter.Law.EU) { law = GdprLetter.Law.EU }
            Choice(R.string.gdpr_uk, law == GdprLetter.Law.UK) { law = GdprLetter.Law.UK }
        }
        // QA J6: the two letter languages are long labels, one per row.
        Choice(R.string.gdpr_lang_el, lang == "el") { lang = "el" }
        Choice(R.string.gdpr_lang_en, lang == "en") { lang = "en" }
        Field(R.string.gdpr_company, company) { company = it }
        Field(R.string.gdpr_company_email, companyEmail) { companyEmail = it }
        Field(R.string.gdpr_name, name) { name = it }
        Field(R.string.gdpr_contact, contact) { contact = it }
        Field(R.string.gdpr_extra, extra) { extra = it }
        Button(
            enabled = company.isNotBlank() && name.isNotBlank(),
            onClick = {
                val input = GdprLetter.Input(kind, law, lang, company, name, contact, extra)
                val intent =
                    Intent(Intent.ACTION_SENDTO, Uri.parse("mailto:" + Uri.encode(companyEmail.trim())))
                        .putExtra(Intent.EXTRA_SUBJECT, GdprLetter.subject(input))
                        .putExtra(Intent.EXTRA_TEXT, GdprLetter.body(input))
                try {
                    context.startActivity(intent)
                } catch (_: ActivityNotFoundException) {
                    context.startActivity(
                        Intent.createChooser(
                            Intent(
                                Intent.ACTION_SEND,
                            ).setType("text/plain").putExtra(Intent.EXTRA_TEXT, GdprLetter.body(input)),
                            null,
                        ),
                    )
                }
            },
            modifier = Modifier.fillMaxWidth(),
        ) { Text(stringResource(R.string.gdpr_send)) }
    }
}

@Composable
private fun Choice(
    label: Int,
    selected: Boolean,
    onClick: () -> Unit,
) {
    // QA B9: the whole row (label too) selects the option.
    Row(
        Modifier
            .ignoreObscuredTouches()
            .selectable(selected = selected, onClick = onClick, role = Role.RadioButton)
            .padding(vertical = 4.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        RadioButton(selected = selected, onClick = null)
        Text(stringResource(label), Modifier.padding(start = 8.dp, end = 12.dp))
    }
}

@Composable
private fun Field(
    label: Int,
    value: String,
    onChange: (String) -> Unit,
) {
    OutlinedTextField(value = value, onValueChange = onChange, label = {
        Text(stringResource(label))
    }, modifier = Modifier.fillMaxWidth())
}

@HiltViewModel
class NoCallViewModel
    @Inject
    constructor(
        val rules: RulesProvider,
    ) : ViewModel()

/** plan F25: no-call list guide from the country pack. */
@Composable
fun NoCallScreen(viewModel: NoCallViewModel = hiltViewModel()) {
    val rules by viewModel.rules.rules.collectAsStateWithLifecycle()
    val context = LocalContext.current
    val lang =
        ConfigurationCompat.getLocales(androidx.compose.ui.platform.LocalConfiguration.current)[0]?.language ?: "en"
    val register = rules?.region?.noCallRegister
    Column(
        Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(16.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        Text(stringResource(R.string.nocall_title), style = MaterialTheme.typography.headlineSmall)
        Text(stringResource(R.string.nocall_body), style = MaterialTheme.typography.bodyMedium)
        if (register == null) {
            Text(stringResource(R.string.nocall_none))
        } else {
            Text(register.name.localized(lang), style = MaterialTheme.typography.titleMedium)
            (register.steps[lang] ?: register.steps["en"].orEmpty()).forEachIndexed { i, s ->
                Text("${i + 1}. $s", style = MaterialTheme.typography.bodyLarge)
            }
            register.url?.let { url ->
                OutlinedButton(onClick = { context.openSafe(Intent(Intent.ACTION_VIEW, Uri.parse(url))) }) { Text(url) }
            }
        }
    }
}

/** plan F22: "Share → Lelaps: remove location" for photos. */
@AndroidEntryPoint
class PhotoCleanActivity : AppCompatActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        PhotoCleaner.clearOld(this)
        // Security check M3: extras another app put in can be broken on purpose; that must not crash Lelaps.
        val uris: List<Uri> =
            try {
                when (intent?.action) {
                    Intent.ACTION_SEND -> listOfNotNull(intent.streamUri())
                    Intent.ACTION_SEND_MULTIPLE -> intent.streamUris().take(PhotoCleaner.MAX_PHOTOS)
                    else -> emptyList()
                }
            } catch (e: RuntimeException) {
                Log.w("PhotoClean", "unreadable share: ${e.javaClass.simpleName}")
                emptyList()
            }
        setContent {
            LelapsTheme {
                Surface(Modifier.fillMaxSize().safeDrawingPadding()) {
                    var cleaned by rememberSaveable { mutableStateOf<List<Uri>?>(null) }
                    val scope = rememberCoroutineScope()
                    LaunchedEffect(Unit) {
                        scope.launch {
                            cleaned =
                                withContext(Dispatchers.IO) {
                                    uris.mapIndexedNotNull {
                                        i,
                                        u,
                                        ->
                                        PhotoCleaner.clean(this@PhotoCleanActivity, u, i)
                                    }
                                }
                        }
                    }
                    Column(Modifier.padding(24.dp), verticalArrangement = Arrangement.spacedBy(16.dp)) {
                        Text(stringResource(R.string.photo_title), style = MaterialTheme.typography.headlineSmall)
                        val c = cleaned
                        if (c == null) {
                            CircularProgressIndicator()
                        } else {
                            Text(stringResource(R.string.photo_done, c.size))
                            Button(onClick = {
                                shareClean(c)
                            }, enabled = c.isNotEmpty()) { Text(stringResource(R.string.photo_share)) }
                        }
                    }
                }
            }
        }
    }

    private fun shareClean(list: List<Uri>) {
        val send =
            if (list.size == 1) {
                Intent(Intent.ACTION_SEND).putExtra(Intent.EXTRA_STREAM, list.first())
            } else {
                Intent(Intent.ACTION_SEND_MULTIPLE).putParcelableArrayListExtra(Intent.EXTRA_STREAM, ArrayList(list))
            }.setType(PhotoCleaner.mimeOf(list)).addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
        startActivity(Intent.createChooser(send, null))
        finish()
    }

    @Suppress("DEPRECATION")
    private fun Intent.streamUri(): Uri? =
        if (Build.VERSION.SDK_INT >=
            Build.VERSION_CODES.TIRAMISU
        ) {
            getParcelableExtra(Intent.EXTRA_STREAM, Uri::class.java)
        } else {
            getParcelableExtra(Intent.EXTRA_STREAM)
        }

    @Suppress("DEPRECATION")
    private fun Intent.streamUris(): List<Uri> =
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            getParcelableArrayListExtra(Intent.EXTRA_STREAM, Uri::class.java).orEmpty()
        } else {
            getParcelableArrayListExtra<Uri>(Intent.EXTRA_STREAM).orEmpty()
        }
}
