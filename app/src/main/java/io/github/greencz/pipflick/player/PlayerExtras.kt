package io.github.greencz.pipflick.player

import android.os.SystemClock
import androidx.lifecycle.LiveData
import androidx.lifecycle.MutableLiveData
import androidx.lifecycle.viewModelScope
import androidx.media3.common.C
import androidx.media3.common.PlaybackException
import androidx.media3.common.Player
import io.github.greencz.pipflick.offline.OfflinePlaces
import io.github.greencz.pipflick.offline.NextEpisodes
import io.github.greencz.pipflick.offline.PlaceSync
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import org.jellyfin.mobile.data.dao.DownloadDao
import org.jellyfin.mobile.player.PlayerViewModel
import org.jellyfin.mobile.player.mediasegments.MediaSegmentRepository
import org.jellyfin.mobile.player.source.LocalJellyfinMediaSource
import org.jellyfin.mobile.utils.extensions.start
import org.jellyfin.sdk.api.client.ApiClient
import org.jellyfin.sdk.api.client.exception.ApiClientException
import org.jellyfin.sdk.api.client.extensions.userLibraryApi
import org.jellyfin.sdk.model.api.BaseItemDto
import org.jellyfin.sdk.model.api.MediaSegmentType
import org.koin.core.component.KoinComponent
import org.koin.core.component.inject
import timber.log.Timber
import java.util.UUID

/**
 * What PipFlick adds to the player: the sleep timer and the card that says what comes next.
 */
class PlayerExtras(private val viewModel: PlayerViewModel) : KoinComponent {
    private val apiClient: ApiClient by inject()
    private val downloadDao: DownloadDao by inject()
    private val segments: MediaSegmentRepository by inject()
    private val places: OfflinePlaces by inject()
    private val placeSync: PlaceSync by inject()
    private val nextEpisodes: NextEpisodes by inject()
    private val timer = SleepTimer(SystemClock::elapsedRealtime)
    private val connection = LostConnection(SystemClock::elapsedRealtime)

    /** Something that never played may have another problem */
    private var hasPlayed = false

    private val _card = MutableLiveData<PlayerCard?>()
    val card: LiveData<PlayerCard?> get() = _card

    val sleepChoice: SleepChoice get() = timer.choice
    val sleepLeft: Long? get() = timer.left()

    private var current: UUID? = null
    private var next: BaseItemDto? = null
    private var creditsStart: Long? = null
    private var isRefused = false
    private var looks = 0

    /**
     * Looks twice a second, for as long as the player exists
     */
    fun start() {
        viewModel.viewModelScope.launch {
            while (true) {
                look()
                delay(LOOK_EVERY)
            }
        }
    }

    fun sleep(choice: SleepChoice) {
        timer.choose(choice)
        viewModel.playerOrNull?.volume = 1f
        look()
    }

    fun playNext() {
        _card.value = null
        viewModel.skipToNext()
    }

    /** The next one does not start by itself this time */
    fun stay() {
        isRefused = true
        _card.value = null
    }

    /**
     * Asked at the end of a film: may the next one start by itself?
     */
    fun mayGoOn(): Boolean {
        val isOver = timer.choice == SleepChoice.EndOfThis
        if (isOver) timer.choose(SleepChoice.Off)
        return !isOver && !isRefused
    }

    /**
     * @return whether the film just waits for the connection. If not, there is something wrong with it.
     */
    fun waitsAfter(error: PlaybackException): Boolean {
        val waits = hasPlayed && viewModel.mediaSourceOrNull !is LocalJellyfinMediaSource &&
            LostConnection.isMeantBy(error) && connection.onLost()
        if (waits) look() else connection.onBack()
        return waits
    }

    /** The player still knows the film and the place in it */
    fun tryAgain() {
        viewModel.playerOrNull?.prepare()
    }

    val goesOnOffline: Boolean get() = places.goesOn

    fun rememberGoesOn(isOn: Boolean) = places.rememberGoesOn(isOn)

    /**
     * A film from the phone tells the server nothing while it plays, so the place is kept here and sent later
     */
    fun keepPlace(hasEnded: Boolean, isOver: Boolean) {
        val source = viewModel.mediaSourceOrNull as? LocalJellyfinMediaSource ?: return
        val player = viewModel.playerOrNull ?: return
        // Before the film is ready the player says 0, and that would throw the real place away
        if (!hasEnded && player.playbackState != Player.STATE_READY) return
        val place = placeSync.keep(source.download, player.currentPosition, source.runTime.inWholeMilliseconds, hasEnded)
        if (isOver) placeSync.sendSoon()
        if (place.isSeen && (isOver || hasEnded)) nextEpisodes.onSeen(source.download)
    }

    private fun look() {
        val player = viewModel.playerOrNull ?: return
        val source = viewModel.mediaSourceOrNull ?: return
        if (source.itemId != current) {
            current = source.itemId
            next = null
            creditsStart = null
            isRefused = false
            hasPlayed = false
            connection.onBack()
            viewModel.viewModelScope.launch { learn(source.item) }
        }

        if (player.playbackState == Player.STATE_READY) {
            hasPlayed = true
            connection.onBack()
        }
        if (player.playbackState == Player.STATE_IDLE && connection.shouldTry()) tryAgain()

        if (player.isPlaying && ++looks % KEEP_EVERY == 0) keepPlace(hasEnded = false, isOver = false)

        val sleepsIn = timer.left()
        if (sleepsIn != null) player.volume = timer.volume()
        if (sleepsIn == 0L) {
            player.pause()
            timer.choose(SleepChoice.Off)
            player.volume = 1f
        }

        val duration = player.duration.takeIf { it != C.TIME_UNSET } ?: 0L
        val nextIn = NextUp.startsIn(player.currentPosition, duration, creditsStart)
        val following = next
        val showsNext = !isRefused && timer.choice != SleepChoice.EndOfThis && viewModel.goesOnByItself
        _card.value = when {
            connection.isLost -> PlayerCard.Lost
            sleepsIn != null && sleepsIn in 1..SleepTimer.WARNING && player.isPlaying -> PlayerCard.Sleep(sleepsIn)
            following != null && nextIn != null && showsNext -> PlayerCard.Next(following, nextIn)
            else -> null
        }
    }

    private suspend fun learn(item: BaseItemDto?) {
        val asked = current
        val found = viewModel.queueManager.nextId()?.let { id -> withContext(Dispatchers.IO) { find(id) } }
        val credits = item?.let { segments.getSegmentsForItem(it) }?.firstOrNull { it.type == MediaSegmentType.OUTRO }
        if (asked != current) return
        next = found
        creditsStart = credits?.start?.inWholeMilliseconds
    }

    private suspend fun find(id: UUID): BaseItemDto? = downloadDao.getDownloadByItemId(id)?.item ?: try {
        apiClient.userLibraryApi.getItem(itemId = id).content
    } catch (e: ApiClientException) {
        Timber.w(e, "Could not ask what comes next")
        null
    }

    private companion object {
        const val LOOK_EVERY = 500L
        const val KEEP_EVERY = 10
    }
}

sealed interface PlayerCard {
    data object Lost : PlayerCard
    data class Next(val item: BaseItemDto, val startsIn: Long) : PlayerCard
    data class Sleep(val stopsIn: Long) : PlayerCard
}
