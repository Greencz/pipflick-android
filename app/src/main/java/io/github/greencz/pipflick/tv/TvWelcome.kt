package io.github.greencz.pipflick.tv

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.CircularProgressIndicator
import androidx.compose.material.MaterialTheme
import androidx.compose.material.OutlinedTextField
import androidx.compose.material.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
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
import androidx.compose.ui.text.input.TextFieldValue
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import io.github.greencz.pipflick.welcome.LOOK_AGAIN
import io.github.greencz.pipflick.welcome.OnNetworkBack
import io.github.greencz.pipflick.welcome.isUp
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import okhttp3.OkHttpClient
import org.jellyfin.mobile.R
import org.jellyfin.mobile.app.ApiClientController
import org.jellyfin.mobile.setup.ConnectionHelper
import org.jellyfin.mobile.ui.state.CheckUrlState
import org.koin.compose.koinInject

private val Background = Brush.radialGradient(
    0f to Color(0xFF321D5A),
    0.5f to Color(0xFF21133A),
    1f to Color(0xFF130C1D),
    center = Offset(960f, -100f),
    radius = 1500f,
)
private val Card = Color(0xFF231834)
private val Muted = Color(0xFFCDC0E0)
private val Focus = Color(0xFFB794FF)
private val CardShape = RoundedCornerShape(21.dp)
private const val USED_SHOWN = 3
private const val DRAWN = 60L

/** The first start on a TV: which PipFlick, asked only once. Later, when it does not answer, it waits here. */
@Composable
fun TvWelcome(known: String?, isUnreachable: Boolean, onOther: () -> Unit, onConnected: suspend (String) -> Unit) {
    var isTyping by rememberSaveable { mutableStateOf(false) }
    val choice = rememberChoice(onConnected)

    Row(modifier = Modifier.fillMaxSize().background(Background).padding(horizontal = 75.dp, vertical = 48.dp)) {
        val isWaiting = isUnreachable && known != null
        Column(modifier = Modifier.width(330.dp).padding(top = 20.dp), verticalArrangement = Arrangement.spacedBy(18.dp)) {
            Image(
                painterResource(if (isWaiting) R.drawable.pipflick_robin else R.drawable.pipflick_robins),
                contentDescription = null,
                modifier = Modifier.size(96.dp),
            )
            Text(
                stringResource(if (isWaiting) R.string.offline_title else R.string.tv_which),
                modifier = Modifier.semantics { heading() },
                color = Color.White,
                fontSize = 40.sp,
                lineHeight = 44.sp,
                fontWeight = FontWeight.Bold,
            )
            Text(
                if (isWaiting) stringResource(R.string.offline_text, known.orEmpty().substringAfter("://")) else stringResource(R.string.tv_which_text),
                color = Muted,
                fontSize = 17.sp,
                lineHeight = 25.sp,
            )
        }
        Column(
            modifier = Modifier.padding(start = 75.dp).fillMaxWidth().verticalScroll(rememberScrollState()).padding(horizontal = 6.dp, vertical = 40.dp),
            verticalArrangement = Arrangement.spacedBy(14.dp),
        ) {
            when {
                isWaiting -> Unreachable(known.orEmpty(), choice, onOther)
                isTyping -> AddressField(known.orEmpty(), choice) {
                    isTyping = false
                    choice.isWrong = false
                }
                else -> Servers(choice, onType = { isTyping = true })
            }
        }
    }
}

/** Looks whether a PipFlick is at an address and opens it. */
private class Choice(private val start: (String) -> Unit) {
    var isBusy by mutableStateOf(false)
    var isWrong by mutableStateOf(false)

    fun open(address: String) {
        if (!isBusy && address.isNotBlank()) start(address.trim())
    }
}

@Composable
private fun rememberChoice(onConnected: suspend (String) -> Unit, helper: ConnectionHelper = koinInject()): Choice {
    val scope = rememberCoroutineScope()
    return remember {
        lateinit var choice: Choice
        choice = Choice { address ->
            choice.isBusy = true
            choice.isWrong = false
            scope.launch {
                val result = helper.checkServerUrl(address)
                if (result is CheckUrlState.Success) onConnected(result.address) else choice.isWrong = true
                choice.isBusy = false
            }
        }
        choice
    }
}

@Composable
private fun ColumnScope.Servers(choice: Choice, onType: () -> Unit, controller: ApiClientController = koinInject(), helper: ConnectionHelper = koinInject()) {
    val context = LocalContext.current
    val found = remember { mutableStateListOf<FoundServer>() }
    val used = remember { mutableStateListOf<String>() }
    var isSearching by remember { mutableStateOf(true) }
    var hasMoved by remember { mutableStateOf(false) }
    val first = remember { FocusRequester() }
    val type = remember { FocusRequester() }

    LaunchedEffect(Unit) {
        used.addAll(controller.loadPreviouslyUsedServers().map { it.hostname }.take(USED_SHOWN))
        helper.findNearby(context).collect { server -> if (found.none { it.address == server.address }) found.add(server) }
        isSearching = false
    }
    LaunchedEffect(Unit) {
        delay(DRAWN)
        if (found.isEmpty()) type.requestFocus()
    }
    // The one that was found is what most people want, unless they are somewhere else already
    LaunchedEffect(found.isNotEmpty()) {
        if (found.isEmpty() || hasMoved) return@LaunchedEffect
        delay(DRAWN)
        first.requestFocus()
    }

    Heading(stringResource(R.string.tv_found))
    found.forEachIndexed { index, server ->
        Option(server.name, server.address.substringAfter("://"), if (index == 0) Modifier.focusRequester(first) else Modifier) { choice.open(server.address) }
    }
    if (found.isEmpty()) Searching(isSearching)
    Problem(choice)
    if (used.isNotEmpty()) {
        Heading(stringResource(R.string.welcome_used), isLater = true)
        used.forEach { address -> Option(address.substringAfter("://"), null, Modifier.onFocusChanged { if (it.isFocused) hasMoved = true }) { choice.open(address) } }
    }
    Heading(stringResource(R.string.tv_elsewhere), isLater = true)
    Option(stringResource(R.string.tv_type), stringResource(R.string.tv_type_example), Modifier.focusRequester(type), onType)
}

@Composable
private fun Searching(isSearching: Boolean) = Row(
    modifier = Modifier.padding(vertical = 14.dp).semantics { liveRegion = LiveRegionMode.Polite },
    verticalAlignment = Alignment.CenterVertically,
    horizontalArrangement = Arrangement.spacedBy(14.dp),
) {
    if (isSearching) CircularProgressIndicator(modifier = Modifier.size(22.dp), color = Focus, strokeWidth = 2.dp)
    Text(stringResource(if (isSearching) R.string.welcome_searching else R.string.tv_nothing_found), color = Muted, fontSize = 17.sp)
}

@Composable
private fun AddressField(initial: String, choice: Choice, onClose: () -> Unit) {
    var address by remember { mutableStateOf(TextFieldValue(initial)) }
    val field = remember { FocusRequester() }
    val keyboard = LocalSoftwareKeyboardController.current
    fun open() {
        keyboard?.hide()
        choice.open(address.text)
    }
    BackHandler(onBack = onClose)
    LaunchedEffect(Unit) {
        delay(DRAWN)
        field.requestFocus()
        keyboard?.show()
    }
    // Whoever was wrong wants to correct it
    LaunchedEffect(choice.isWrong) { if (choice.isWrong) field.requestFocus() }

    Heading(stringResource(R.string.welcome_address))
    OutlinedTextField(
        value = address,
        onValueChange = {
            address = it
            choice.isWrong = false
        },
        modifier = Modifier.fillMaxWidth().focusRequester(field),
        placeholder = { Text(stringResource(R.string.tv_type_example), color = Muted) },
        isError = choice.isWrong,
        singleLine = true,
        textStyle = MaterialTheme.typography.body1.copy(color = Color.White, fontSize = 20.sp),
        shape = RoundedCornerShape(16.dp),
        keyboardOptions = KeyboardOptions(
            capitalization = KeyboardCapitalization.None,
            autoCorrectEnabled = false,
            keyboardType = KeyboardType.Uri,
            imeAction = ImeAction.Go,
        ),
        keyboardActions = KeyboardActions(onGo = { open() }),
    )
    Problem(choice)
    Option(stringResource(R.string.welcome_continue), null, onClick = ::open)
    Option(stringResource(R.string.tv_back), null, onClick = onClose)
}

@Composable
private fun Unreachable(server: String, choice: Choice, onOther: () -> Unit, http: OkHttpClient = koinInject()) {
    val again = remember { FocusRequester() }
    OnNetworkBack { choice.open(server) }
    LaunchedEffect(server) {
        delay(DRAWN)
        again.requestFocus()
        while (true) {
            delay(LOOK_AGAIN)
            if (!choice.isBusy && http.isUp(server)) choice.open(server)
        }
    }
    Option(stringResource(R.string.offline_again), server.substringAfter("://"), Modifier.focusRequester(again)) { choice.open(server) }
    Problem(choice)
    Option(stringResource(R.string.offline_other), null, onClick = onOther)
}

@Composable
private fun Problem(choice: Choice) {
    if (choice.isBusy) CircularProgressIndicator(modifier = Modifier.padding(6.dp).size(26.dp), color = Focus, strokeWidth = 3.dp)
    if (choice.isWrong) {
        Text(
            stringResource(R.string.welcome_not_found),
            modifier = Modifier.semantics { liveRegion = LiveRegionMode.Polite },
            color = Color(0xFFFFB4C0),
            fontSize = 17.sp,
        )
    }
}

@Composable
private fun Heading(text: String, isLater: Boolean = false) = Text(
    text,
    modifier = Modifier.padding(top = if (isLater) 14.dp else 0.dp).semantics { heading() },
    color = Color.White,
    fontSize = 21.sp,
    fontWeight = FontWeight.SemiBold,
)

@Composable
private fun Option(title: String, detail: String?, modifier: Modifier = Modifier, onClick: () -> Unit) {
    var isFocused by remember { mutableStateOf(false) }
    Column(
        modifier = modifier
            .fillMaxWidth()
            .onFocusChanged { isFocused = it.isFocused }
            .border(BorderStroke(4.dp, if (isFocused) Focus else Color.Transparent), CardShape)
            .padding(6.dp)
            .clip(RoundedCornerShape(16.dp))
            .background(Card)
            .clickable(onClick = onClick)
            .padding(horizontal = 18.dp, vertical = 14.dp),
        verticalArrangement = Arrangement.spacedBy(3.dp),
    ) {
        Text(title, color = Color.White, fontSize = 20.sp, fontWeight = FontWeight.Bold, maxLines = 1, overflow = TextOverflow.Ellipsis)
        if (detail != null) Text(detail, color = Muted, fontSize = 16.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
    }
}
