package io.github.greencz.pipflick.offline

import io.kotest.core.spec.style.FunSpec
import io.kotest.matchers.shouldBe
import io.kotest.matchers.shouldNotBe
import org.jellyfin.sdk.model.api.BaseItemDto
import org.jellyfin.sdk.model.api.BaseItemKind
import org.jellyfin.sdk.model.api.LocationType
import org.jellyfin.sdk.model.api.UserItemDataDto
import java.time.LocalDateTime
import java.util.UUID
import kotlin.time.Duration
import kotlin.time.Duration.Companion.minutes

class OfflineTest : FunSpec({
    val id = UUID.fromString("9819faf3-45d6-5c1a-bc3d-e6358c949f31")
    fun place(minutes: Int, hasEnded: Boolean = false) =
        OfflinePlace.of(1, 2, id, minutes.minutes.inWholeMilliseconds, 100.minutes.inWholeMilliseconds, hasEnded, 5)

    test("a film goes on where somebody stopped") {
        place(40).startsAt shouldBe 40.minutes
        place(40).isSeen shouldBe false
    }

    test("with the credits it is seen, and starts from the beginning") {
        place(90).isSeen shouldBe true
        place(90).startsAt shouldBe Duration.ZERO
        place(3, hasEnded = true).isSeen shouldBe true
    }

    test("the first moments do not count") {
        place(1).startsAt shouldBe Duration.ZERO
        place(1).isSeen shouldBe false
    }

    test("two episodes with the same name have their own folders") {
        val one = FilmFolder.nameFor(listOf("Night Ferry", "S1E1", "Episode"), "aaaaaaaa-1")
        val two = FilmFolder.nameFor(listOf("Night Ferry", "S1E1", "Episode"), "bbbbbbbb-1")
        one shouldBe "Night Ferry S1E1 Episode [aaaaaaaa]"
        one shouldNotBe two
    }

    test("signs that cannot be in the name of a folder are left out") {
        FilmFolder.nameFor(listOf("Face/Off: What? ..."), "12345678-9") shouldBe "Face Off What [12345678]"
        FilmFolder.nameFor(listOf("x".repeat(300)), "12345678-9").length shouldBe 91
        FilmFolder.nameFor(emptyList(), "12345678-9") shouldBe "[12345678]"
    }

    test("progress is told in small steps, and forgotten at the end") {
        val progress = DownloadProgress()
        progress.report(1, 100, 1000)
        progress.report(1, 101, 1000)
        progress.all.value shouldBe mapOf(1L to 0.1f)
        progress.report(1, 500, 1000)
        progress.report(2, 5, -1)
        progress.all.value shouldBe mapOf(1L to 0.5f)
        progress.end(1)
        progress.all.value shouldBe emptyMap()
    }

    test("an episode does not repeat the name of its series") {
        nameInSeries(1, 2, "The Fog") shouldBe "S1:E2 · The Fog"
        nameInSeries(null, null, "Behind the scenes") shouldBe "Behind the scenes"
    }

    fun known(isPlayed: Boolean, ticks: Long = 0, at: LocalDateTime? = null) = UserItemDataDto(
        playbackPositionTicks = ticks,
        playCount = 1,
        isFavorite = false,
        lastPlayedDate = at,
        played = isPlayed,
        key = "",
        itemId = id,
    )

    val then = LocalDateTime.of(2026, 1, 1, 0, 0)

    test("a film seen on another screen is seen") {
        SeenDownloads.isSeen(null, known(true, at = then), 0) shouldBe true
        SeenDownloads.isSeen(place(40), known(true, at = then), 0) shouldBe true
        SeenDownloads.isSeen(null, null, 0) shouldBe false
    }

    test("a film somebody watches again is still needed") {
        SeenDownloads.isSeen(null, known(true, ticks = 5, at = then), 0) shouldBe false
        SeenDownloads.isSeen(place(40).copy(at = Long.MAX_VALUE), known(true, at = then), 0) shouldBe false
        SeenDownloads.isSeen(place(95), null, 0) shouldBe true
    }

    test("a film that was seen before it came to the phone is still needed") {
        SeenDownloads.isSeen(null, known(true, at = then), Long.MAX_VALUE) shouldBe false
        SeenDownloads.isSeen(null, known(true), 1) shouldBe false
        SeenDownloads.isSeen(place(95), null, 6) shouldBe false
    }

    test("only an answer that stays the same is a refusal") {
        listOf(403, 404, 410).all(DownloadRefusedException::isRefusal) shouldBe true
        // Signed out, busy or starting: that passes
        listOf(401, 408, 429, 500, 503).none(DownloadRefusedException::isRefusal) shouldBe true
    }

    fun episode(number: Int, season: Int = 1, location: LocationType = LocationType.FILE_SYSTEM) = BaseItemDto(
        id = UUID(season.toLong(), number.toLong()),
        type = BaseItemKind.EPISODE,
        parentIndexNumber = season,
        locationType = location,
    )

    test("the next episodes come after the one that was seen, without specials and missing ones") {
        val all = listOf(episode(1), episode(2), episode(1, season = 0), episode(3, location = LocationType.VIRTUAL), episode(1, season = 2))
        NextEpisodes.pickNext(all, episode(1).id, 2).map { it.id } shouldBe listOf(episode(2).id, episode(1, season = 2).id)
        NextEpisodes.pickNext(all, episode(9).id, 2) shouldBe emptyList()
    }

    test("what was seen already is not loaded, unless there is nothing else") {
        val seen = episode(2).copy(userData = known(true))
        NextEpisodes.pickNext(listOf(episode(1), seen, episode(3)), episode(1).id, 1).map { it.id } shouldBe listOf(episode(3).id)
        NextEpisodes.pickNext(listOf(episode(1), seen), episode(1).id, 1) shouldBe listOf(seen)
    }

    test("what comes by itself leaves room on the phone") {
        val sizes = listOf(1L, 3L, 1L).map { it * NextEpisodes.LEAVE_FREE }
        NextEpisodes.howManyFit(sizes, 9 * NextEpisodes.LEAVE_FREE) shouldBe 3
        NextEpisodes.howManyFit(sizes, 4 * NextEpisodes.LEAVE_FREE) shouldBe 1
        NextEpisodes.howManyFit(sizes, NextEpisodes.LEAVE_FREE) shouldBe 0
    }
})
