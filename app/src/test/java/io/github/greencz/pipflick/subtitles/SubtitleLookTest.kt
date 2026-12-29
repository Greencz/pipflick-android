package io.github.greencz.pipflick.subtitles

import io.kotest.core.spec.style.FunSpec
import io.kotest.matchers.floats.plusOrMinus
import io.kotest.matchers.shouldBe

class SubtitleLookTest : FunSpec({
    test("the look of the page is read") {
        val text = """{"size":160,"color":"#ffe94a","background":60,"backgroundColor":"#000000","outline":1,"outlineColor":"#1d2b6b",
            "isBold":true,"font":"print","height":50,"isForStyled":true}"""
        SubtitleLook.read(text) shouldBe SubtitleLook(160, "#ffe94a", 60, "#000000", 1, "#1d2b6b", true, "print", 50, true)
    }

    test("what is missing, new or wrong does no harm") {
        SubtitleLook.read(null) shouldBe SubtitleLook()
        SubtitleLook.read("no look") shouldBe SubtitleLook()
        SubtitleLook.read("""{"size":"huge"}""") shouldBe SubtitleLook()
        SubtitleLook.read("""{"size":9000,"color":"red","outline":-1,"shine":7}""") shouldBe SubtitleLook(size = 300, outline = 0)
    }

    test("the size is that of the page, and small in a small window") {
        SubtitleSize.of(360f, 100) shouldBe 22f
        SubtitleSize.of(800f, 200) shouldBe 68f
        SubtitleSize.of(200f, 300) shouldBe 10f
    }

    test("the text stays in the picture, however large it is") {
        SubtitleSize.top(1000f, 100f, 0) shouldBe (820f plusOrMinus 0.01f)
        SubtitleSize.top(1000f, 100f, 100) shouldBe (80f plusOrMinus 0.01f)
        SubtitleSize.top(1000f, 900f, 0) shouldBe 50f
        SubtitleSize.top(1000f, 1200f, 50) shouldBe 0f
    }

    test("the code of a shape is no subtitle") {
        isDrawing("m 0 0 l 100 0 100 100 0 100") shouldBe true
        isDrawing("m 0 0") shouldBe false
        isDrawing("m or n, 5 or 6?") shouldBe false
    }
})
