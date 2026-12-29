package io.github.greencz.pipflick.links

import io.kotest.core.spec.style.FunSpec
import io.kotest.matchers.shouldBe

class PipLinkTest : FunSpec({
    test("reads the address and the page of an invitation") {
        PipLink.parse("https://films.example/web/#/invitation?code=a_B-9") shouldBe PipLink("https://films.example", "/invitation?code=a_B-9")
        PipLink.parse("http://10.0.0.5:8096/web/index.html#/details?id=1") shouldBe PipLink("http://10.0.0.5:8096", "/details?id=1")
    }

    test("keeps the folder a server lives in") {
        PipLink.parse("https://home.example/films/web/#/home") shouldBe PipLink("https://home.example/films", "/home")
    }

    test("reads a link wrapped for the app") {
        PipLink.parse("pipflick://open?link=https%3A%2F%2Ffilms.example%2Fweb%2F%23%2Finvitation%3Fcode%3Dabc") shouldBe
            PipLink("https://films.example", "/invitation?code=abc")
    }

    test("takes an address without a page") {
        PipLink.parse(" https://films.example/ ") shouldBe PipLink("https://films.example", null)
        PipLink.parse("https://films.example/web/#section") shouldBe PipLink("https://films.example", null)
    }

    test("refuses what is not a server") {
        listOf(
            null, "", "films", "ftp://films.example", "javascript:alert(1)", "pipflick://open", "pipflick://open?link=%zz",
            "pipflick://open?link=file%3A%2F%2F%2Fetc", "https://films.example@evil.example/web/#/home",
        ).forEach { text -> PipLink.parse(text) shouldBe null }
    }

    test("knows the same address again") {
        isSameAddress("https://films.example", "https://FILMS.example:443/") shouldBe true
        isSameAddress("https://films.example", "http://films.example") shouldBe false
        isSameAddress("https://films.example/a", "https://films.example/b") shouldBe false
    }
})
