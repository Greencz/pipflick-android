package io.github.greencz.pipflick.welcome

import android.content.Context
import android.net.ConnectivityManager
import android.net.Network
import androidx.activity.compose.LocalActivity
import androidx.compose.foundation.Image
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.Button
import androidx.compose.material.ButtonDefaults
import androidx.compose.material.CircularProgressIndicator
import androidx.compose.material.MaterialTheme
import androidx.compose.material.OutlinedTextField
import androidx.compose.material.Surface
import androidx.compose.material.Text
import androidx.compose.material.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalSoftwareKeyboardController
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardCapitalization
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.core.content.getSystemService
import androidx.fragment.app.FragmentActivity
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.repeatOnLifecycle
import io.github.greencz.pipflick.links.OpenRequests
import io.github.greencz.pipflick.links.PipLink
import io.github.greencz.pipflick.scan.CodeScanner
import io.github.greencz.pipflick.tv.TvWelcome
import io.github.greencz.pipflick.tv.isTv
import kotlinx.coroutines.TimeoutCancellationException
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.withTimeout
import okhttp3.OkHttpClient
import org.jellyfin.mobile.MainViewModel
import org.jellyfin.mobile.R
import org.jellyfin.mobile.app.ApiClientController
import org.jellyfin.mobile.events.ActivityEvent
import org.jellyfin.mobile.events.ActivityEventHandler
import org.jellyfin.mobile.setup.ConnectionHelper
import org.jellyfin.mobile.ui.state.CheckUrlState
import org.koin.compose.koinInject

private val Cream = Color(0xFFFFE6A8)
private val Plum = Color(0xFF2A1040)
private val Muted = Color(0xFFC9BBDF)
internal const val SEARCH_TIME = 6_000L
internal const val LOOK_AGAIN = 4_000L

/** The first thing somebody sees: where is your PipFlick? And later, when it does not answer. */
@Composable
fun WelcomeScreen(mainViewModel: MainViewModel, isUnreachable: Boolean, controller: ApiClientController = koinInject()) {
    var server by remember { mutableStateOf<String?>(null) }
    var isOffline by rememberSaveable { mutableStateOf(isUnreachable) }
    LaunchedEffect(Unit) { server = controller.loadSavedServer()?.hostname }

    if (LocalContext.current.isTv) {
        TvWelcome(server, isUnreachable && isOffline, onOther = { isOffline = false }, onConnected = { mainViewModel.switchServer(it) })
        return
    }
    Surface(color = MaterialTheme.colors.background) {
        Box(modifier = Modifier.fillMaxSize().imePadding(), contentAlignment = Alignment.Center) {
            Column(
                modifier = Modifier.widthIn(max = 440.dp).fillMaxWidth().verticalScroll(rememberScrollState()).padding(24.dp),
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.spacedBy(12.dp),
            ) {
                val known = server
                if (isOffline && known != null) {
                    Offline(known, onRetry = { mainViewModel.switchServer(known) }, onOther = { isOffline = false })
                } else {
                    AddressForm(initial = known.orEmpty(), onConnected = { mainViewModel.switchServer(it) })
                }
            }
        }
    }
}

@Composable
private fun ColumnScope.Offline(server: String, onRetry: suspend () -> Unit, onOther: () -> Unit, events: ActivityEventHandler = koinInject()) {
    val scope = rememberCoroutineScope()
    val helper = koinInject<ConnectionHelper>()
    var isBusy by remember { mutableStateOf(false) }

    fun retry() {
        if (isBusy) return
        isBusy = true
        scope.launch {
            if (helper.checkServerUrl(server) is CheckUrlState.Success) onRetry()
            isBusy = false
        }
    }
    // Below the downloads or a film from the phone it waits: going on would close them
    val activity = LocalActivity.current as? FragmentActivity
    fun isInFront() = activity?.supportFragmentManager?.backStackEntryCount == 0
    OnNetworkBack { if (isInFront()) retry() }
    val http = koinInject<OkHttpClient>()
    LaunchedEffect(server) {
        activity?.repeatOnLifecycle(Lifecycle.State.STARTED) {
            while (true) {
                delay(LOOK_AGAIN)
                if (!isBusy && isInFront() && http.isUp(server)) retry()
            }
        }
    }

    Picture(R.drawable.pipflick_robin)
    Title(stringResource(R.string.offline_title))
    Paragraph(stringResource(R.string.offline_text, server.substringAfter("://")))
    if (isBusy) Busy() else MainButton(stringResource(R.string.offline_again), onClick = ::retry)
    QuietButton(stringResource(R.string.offline_downloads)) { events.emit(ActivityEvent.OpenDownloads) }
    QuietButton(stringResource(R.string.offline_other), onOther)
}

@Suppress("LongMethod")
@Composable
private fun ColumnScope.AddressForm(
    initial: String,
    onConnected: suspend (String) -> Unit,
    controller: ApiClientController = koinInject(),
    helper: ConnectionHelper = koinInject(),
    requests: OpenRequests = koinInject(),
) {
    val scope = rememberCoroutineScope()
    val activity = LocalActivity.current
    val keyboard = LocalSoftwareKeyboardController.current
    val suggested by requests.suggestedServer.collectAsState()
    var address by rememberSaveable { mutableStateOf("") }
    var error by rememberSaveable { mutableStateOf<Int?>(null) }
    var isBusy by remember { mutableStateOf(false) }
    val used = remember { mutableStateListOf<String>() }

    LaunchedEffect(initial) { if (address.isEmpty()) address = initial }
    LaunchedEffect(suggested) { suggested?.let { address = it } }
    LaunchedEffect(Unit) { used.addAll(controller.loadPreviouslyUsedServers().map { it.hostname }) }

    fun connect(typed: String) {
        if (isBusy || typed.isBlank()) return
        keyboard?.hide()
        isBusy = true
        error = null
        scope.launch {
            // Somebody may paste a whole invitation here
            val link = PipLink.parse(typed)
            when (val result = helper.checkServerUrl(link?.server ?: typed.trim())) {
                is CheckUrlState.Success -> {
                    requests.open(link?.route)
                    requests.suggest(null)
                    onConnected(result.address)
                }
                else -> error = R.string.welcome_not_found
            }
            isBusy = false
        }
    }

    Picture(R.drawable.pipflick_robins)
    Title(stringResource(R.string.welcome_title))
    Paragraph(stringResource(if (suggested != null) R.string.welcome_invited else R.string.welcome_text))
    OutlinedTextField(
        value = address,
        onValueChange = {
            address = it
            error = null
        },
        modifier = Modifier.fillMaxWidth(),
        enabled = !isBusy,
        label = { Text(stringResource(R.string.welcome_address)) },
        isError = error != null,
        singleLine = true,
        shape = RoundedCornerShape(14.dp),
        keyboardOptions = KeyboardOptions(
            capitalization = KeyboardCapitalization.None,
            autoCorrectEnabled = false,
            keyboardType = KeyboardType.Uri,
            imeAction = ImeAction.Go,
        ),
        keyboardActions = KeyboardActions(onGo = { connect(address) }),
    )
    error?.let { message ->
        Text(
            text = stringResource(message),
            modifier = Modifier.fillMaxWidth().semantics { liveRegion = LiveRegionMode.Polite },
            color = MaterialTheme.colors.error,
        )
    }
    if (isBusy) {
        Busy()
        return
    }
    MainButton(stringResource(R.string.welcome_continue), isEnabled = address.isNotBlank()) { connect(address) }
    if (CodeScanner.IS_AVAILABLE && activity != null) {
        QuietButton(stringResource(R.string.welcome_scan)) {
            error = null
            CodeScanner.scan(activity, onFailure = { error = R.string.welcome_scan_failed }) { text ->
                if (PipLink.parse(text) == null) {
                    error = R.string.welcome_scan_unknown
                } else {
                    address = text
                    connect(text)
                }
            }
        }
    }
    NetworkSearch(helper) {
        address = it
        connect(it)
    }
    if (used.isNotEmpty()) {
        Text(stringResource(R.string.welcome_used), modifier = Modifier.fillMaxWidth().padding(top = 8.dp), color = Muted)
        used.forEach { server ->
            Choice(server.substringAfter("://"), null) {
                address = server
                connect(server)
            }
        }
    }
}

/** Only when somebody asks for it, because every device on the network hears the question. */
@Composable
private fun ColumnScope.NetworkSearch(helper: ConnectionHelper, onChoose: (String) -> Unit) {
    val scope = rememberCoroutineScope()
    val found = remember { mutableStateListOf<Pair<String, String>>() }
    var isSearching by remember { mutableStateOf(false) }
    var isDone by remember { mutableStateOf(false) }

    if (isSearching) {
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
            CircularProgressIndicator(modifier = Modifier.size(20.dp), strokeWidth = 2.dp)
            Text(stringResource(R.string.welcome_searching), color = Muted)
        }
    } else {
        QuietButton(stringResource(R.string.welcome_search)) {
            found.clear()
            isSearching = true
            scope.launch {
                try {
                    withTimeout(SEARCH_TIME) {
                        helper.discoverServersAsFlow().collect { server ->
                            if (found.none { it.second == server.address }) found.add(server.name to server.address)
                        }
                    }
                } catch (_: TimeoutCancellationException) {
                    // Long enough for a home
                } finally {
                    isSearching = false
                    isDone = true
                }
            }
        }
    }
    found.forEach { (name, address) -> Choice(name, address.substringAfter("://")) { onChoose(address) } }
    if (isDone && !isSearching && found.isEmpty()) Paragraph(stringResource(R.string.welcome_nothing_found))
}

/** Calls [onBack] when the phone gets a network after it had none, or changes to another one. */
@Composable
internal fun OnNetworkBack(onBack: () -> Unit) {
    val context: Context = LocalContext.current
    val current by rememberUpdatedState(onBack)
    DisposableEffect(Unit) {
        val manager = context.getSystemService<ConnectivityManager>()
        // Android tells about the network that is there already, too
        val callback = object : ConnectivityManager.NetworkCallback() {
            private var last: Network? = null

            @Suppress("DEPRECATION")
            private val first = manager?.activeNetworkInfo?.isConnected == true

            override fun onAvailable(network: Network) {
                val isNew = last != null || !first
                last = network
                if (isNew) (context as? android.app.Activity ?: return).runOnUiThread { current() }
            }

            override fun onLost(network: Network) {
                last = network
            }
        }
        val request = android.net.NetworkRequest.Builder().addCapability(android.net.NetworkCapabilities.NET_CAPABILITY_INTERNET).build()
        manager?.registerNetworkCallback(request, callback)
        onDispose { manager?.unregisterNetworkCallback(callback) }
    }
}

@Composable
private fun Picture(id: Int) = Image(painter = painterResource(id), contentDescription = null, modifier = Modifier.size(128.dp))

@Composable
private fun Title(text: String) = Text(
    text = text,
    modifier = Modifier.semantics { heading() },
    fontSize = 26.sp,
    fontWeight = FontWeight.Bold,
    textAlign = TextAlign.Center,
)

@Composable
private fun Paragraph(text: String) = Text(text = text, color = Muted, textAlign = TextAlign.Center, lineHeight = 22.sp)

@Composable
private fun Busy() = CircularProgressIndicator(modifier = Modifier.padding(12.dp))

@Composable
private fun MainButton(text: String, isEnabled: Boolean = true, onClick: () -> Unit) = Button(
    onClick = onClick,
    modifier = Modifier.fillMaxWidth().heightIn(min = 52.dp),
    enabled = isEnabled,
    shape = RoundedCornerShape(26.dp),
    colors = ButtonDefaults.buttonColors(
        backgroundColor = Cream,
        contentColor = Plum,
        disabledBackgroundColor = Color(0xFF3B3149),
        disabledContentColor = Color(0xFFA79BB8),
    ),
    elevation = null,
) {
    Text(text, fontSize = 16.sp, fontWeight = FontWeight.Bold)
}

@Composable
private fun QuietButton(text: String, onClick: () -> Unit) = TextButton(
    onClick = onClick,
    modifier = Modifier.fillMaxWidth().heightIn(min = 48.dp),
    shape = RoundedCornerShape(24.dp),
    colors = ButtonDefaults.textButtonColors(backgroundColor = Color(0xFF2B2140), contentColor = Color.White),
) {
    Text(text, fontSize = 15.sp)
}

@Composable
private fun Choice(title: String, detail: String?, onClick: () -> Unit) = Column(
    modifier = Modifier.fillMaxWidth().clickable(onClick = onClick).heightIn(min = 48.dp).padding(vertical = 8.dp),
    verticalArrangement = Arrangement.Center,
) {
    Text(title, fontSize = 16.sp)
    if (detail != null) Text(detail, color = Muted, fontSize = 13.sp)
}
