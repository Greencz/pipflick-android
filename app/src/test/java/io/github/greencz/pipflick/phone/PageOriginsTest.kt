package io.github.greencz.pipflick.phone

import io.kotest.core.spec.style.FunSpec
import io.kotest.matchers.shouldBe

class PageOriginsTest : FunSpec({
    test("only the server itself may talk to the app") {
        getPageOrigins("http://192.168.1.20:8096/") shouldBe setOf("http://192.168.1.20:8096", "https://192.168.1.20")
        getPageOrigins("https://films.example.com/pipflick") shouldBe setOf("https://films.example.com")
        getPageOrigins("http://films.example.com") shouldBe setOf("http://films.example.com", "https://films.example.com")
        getPageOrigins("http://[fd00::1]:8096") shouldBe setOf("http://[fd00::1]:8096", "https://[fd00::1]")
    }

    test("nobody may when the address is none") {
        getPageOrigins("films") shouldBe emptySet<String>()
    }
})
