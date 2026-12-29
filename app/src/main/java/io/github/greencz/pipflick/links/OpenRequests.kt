package io.github.greencz.pipflick.links

import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update

/** What the page should open as soon as it can: a link, or the place a notification is about. */
class OpenRequests {
    private val _route = MutableStateFlow<String?>(null)
    private val _suggestedServer = MutableStateFlow<String?>(null)

    val route: StateFlow<String?> = _route.asStateFlow()

    /** A server somebody was invited to, before this app knew any. */
    val suggestedServer: StateFlow<String?> = _suggestedServer.asStateFlow()

    fun open(route: String?) {
        if (route != null) _route.value = route
    }

    /** Takes the page away, so that it opens once. */
    fun take(): String? {
        val taken = _route.value ?: return null
        _route.update { current -> if (current == taken) null else current }
        return taken
    }

    fun suggest(server: String?) {
        _suggestedServer.value = server
    }
}
