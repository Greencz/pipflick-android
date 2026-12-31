package io.github.greencz.pipflick.tv

import android.text.TextUtils
import androidx.media3.common.C
import androidx.media3.common.Format
import androidx.media3.common.PlaybackException
import androidx.media3.common.TrackGroup
import androidx.media3.common.Tracks
import io.kotest.core.spec.style.FunSpec
import io.kotest.matchers.shouldBe
import io.mockk.every
import io.mockk.mockkStatic
import io.mockk.unmockkStatic

class VideoStateTest : FunSpec({
    // The names of languages are looked at with something of Android, which is not here
    beforeSpec {
        mockkStatic(TextUtils::class)
        every { TextUtils.isEmpty(any()) } answers { firstArg<CharSequence?>().isNullOrEmpty() }
    }
    afterSpec { unmockkStatic(TextUtils::class) }

    fun group(id: String, mime: String, language: String?, support: Int = C.FORMAT_HANDLED) = Tracks.Group(
        TrackGroup(id, Format.Builder().setSampleMimeType(mime).setLanguage(language).build()),
        false,
        intArrayOf(support),
        booleanArrayOf(false),
    )

    test("sounds stand in the order of the file and not of the decoders") {
        val tracks = Tracks(
            listOf(
                group("0:10", "audio/mp4a-latm", "de"),
                group("0:2", "audio/mp4a-latm", "cs"),
                group("0:0", "video/avc", null),
                group("0:1", "audio/ac3", "en"),
            ),
        )
        tracks.getSoundGroups().map { it.getTrackFormat(0).language } shouldBe listOf("en", "cs", "de")
    }

    test("the place in the file is in the name of the group") {
        getPlaceInFile("3") shouldBe 3
        getPlaceInFile("0:12") shouldBe 12
        getPlaceInFile("main") shouldBe 0
    }

    test("a film without its picture or its sound is not played") {
        val picture = group("0", "video/avc", null)
        val sound = group("1", "audio/ac3", "en")
        MediaErrorCode.of(Tracks(listOf(picture, sound))) shouldBe null
        val unknown = group("1", "audio/vnd.dts", "en", C.FORMAT_UNSUPPORTED_SUBTYPE)
        MediaErrorCode.of(Tracks(listOf(picture, unknown))) shouldBe MediaErrorCode.NOT_SUPPORTED
        // One of the languages is enough
        MediaErrorCode.of(Tracks(listOf(picture, unknown, sound))) shouldBe null
        MediaErrorCode.of(Tracks(listOf(picture))) shouldBe null
    }

    test("errors get the numbers of the web") {
        MediaErrorCode.of(PlaybackException.ERROR_CODE_IO_NETWORK_CONNECTION_FAILED) shouldBe MediaErrorCode.NETWORK
        MediaErrorCode.of(PlaybackException.ERROR_CODE_IO_BAD_HTTP_STATUS) shouldBe MediaErrorCode.NOT_SUPPORTED
        MediaErrorCode.of(PlaybackException.ERROR_CODE_PARSING_CONTAINER_UNSUPPORTED) shouldBe MediaErrorCode.NOT_SUPPORTED
        MediaErrorCode.of(PlaybackException.ERROR_CODE_DECODING_FAILED) shouldBe MediaErrorCode.DECODE
    }
})
