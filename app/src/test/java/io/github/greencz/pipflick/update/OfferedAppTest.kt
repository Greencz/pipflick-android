package io.github.greencz.pipflick.update

import io.kotest.matchers.shouldBe
import org.junit.jupiter.api.Test

class OfferedAppTest {
    private val offered = OfferedApp.parse(
        """{"Version":"1.2.0","VersionCode":1020099,"Package":"a.b","Size":5,"Sha256":"00","WhatsNew":{"cs":"Novinky","en-us":"News"},"Later":1}""",
    )

    @Test
    fun `only a higher version of the same app is an update`() {
        offered.isUpdateFor("a.b", 1020098) shouldBe true
        offered.isUpdateFor("a.b", 1020099) shouldBe false
        offered.isUpdateFor("a.b.debug", 1) shouldBe false
    }

    @Test
    fun `what is new comes in the language of the phone, or in English`() {
        offered.getNews("cs") shouldBe "Novinky"
        offered.getNews("de") shouldBe "News"
        OfferedApp().getNews("cs") shouldBe null
    }
}
