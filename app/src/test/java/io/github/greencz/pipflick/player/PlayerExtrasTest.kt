package io.github.greencz.pipflick.player

import androidx.media3.common.PlaybackException
import io.kotest.core.spec.style.FunSpec
import io.kotest.matchers.shouldBe

class PlayerExtrasTest : FunSpec({
    test("the timer counts down, gets quiet and stops") {
        var time = 1_000L
        val timer = SleepTimer { time }
        timer.left() shouldBe null
        timer.volume() shouldBe 1f

        timer.choose(SleepChoice.After(15))
        timer.left() shouldBe 15 * SleepTimer.MINUTE
        time += 15 * SleepTimer.MINUTE - SleepTimer.FADE / 2
        timer.volume() shouldBe 0.5f
        time += SleepTimer.FADE
        timer.left() shouldBe 0L
        timer.volume() shouldBe 0f
    }

    test("the end of an episode has no time, and off is off") {
        val timer = SleepTimer { 0L }
        timer.choose(SleepChoice.EndOfThis)
        timer.left() shouldBe null
        timer.volume() shouldBe 1f
        timer.choose(SleepChoice.Off)
        timer.left() shouldBe null
    }

    test("what comes next is said shortly before the end") {
        NextUp.startsIn(0, 1_200_000, null) shouldBe null
        NextUp.startsIn(1_169_999, 1_200_000, null) shouldBe null
        NextUp.startsIn(1_170_000, 1_200_000, null) shouldBe 30_000
        NextUp.startsIn(1_200_000, 1_200_000, null) shouldBe null
    }

    test("credits bring it earlier, but only when they are at the end") {
        NextUp.startsIn(1_100_000, 1_200_000, 1_100_000) shouldBe 100_000
        NextUp.startsIn(50_000, 1_200_000, 40_000) shouldBe null
        NextUp.startsIn(1_175_000, 1_200_000, 1_190_000) shouldBe 25_000
    }

    test("a lost connection is tried again now and then, but not for ever") {
        var time = 0L
        val connection = LostConnection { time }
        connection.shouldTry() shouldBe false
        connection.onLost() shouldBe true
        connection.shouldTry() shouldBe false
        time = 3_000
        connection.shouldTry() shouldBe true
        connection.shouldTry() shouldBe false
        time = 15 * 60_000
        connection.onLost() shouldBe false
        connection.onBack()
        connection.isLost shouldBe false
        connection.onLost() shouldBe true
    }

    test("only a missing connection is waited for") {
        LostConnection.isMeantBy(PlaybackException.ERROR_CODE_IO_NETWORK_CONNECTION_FAILED, null) shouldBe true
        LostConnection.isMeantBy(PlaybackException.ERROR_CODE_IO_BAD_HTTP_STATUS, 502) shouldBe true
        LostConnection.isMeantBy(PlaybackException.ERROR_CODE_IO_BAD_HTTP_STATUS, 404) shouldBe false
        LostConnection.isMeantBy(PlaybackException.ERROR_CODE_DECODING_FAILED, null) shouldBe false
    }

    test("a short clip has no card") {
        NextUp.startsIn(100_000, 119_000, null) shouldBe null
    }
})
