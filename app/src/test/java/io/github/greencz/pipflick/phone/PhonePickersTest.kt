package io.github.greencz.pipflick.phone

import io.kotest.core.spec.style.FunSpec
import io.kotest.matchers.shouldBe
import java.util.Calendar

class PhonePickersTest : FunSpec({
    test("reads and writes times like the field of a page") {
        PhonePickers.readTime("20:05") shouldBe Pair(20, 5)
        PhonePickers.readTime("07:30:00") shouldBe Pair(7, 30)
        PhonePickers.writeTime(7, 5) shouldBe "07:05"
        listOf("", "24:00", "7:30", "20:60", "tonight").forEach { PhonePickers.readTime(it) shouldBe null }
    }

    test("reads and writes days, with months that start at zero") {
        val day = requireNotNull(PhonePickers.readDay("2027-01-02"))
        Triple(day[Calendar.YEAR], day[Calendar.MONTH], day[Calendar.DAY_OF_MONTH]) shouldBe Triple(2027, 0, 2)
        day[Calendar.HOUR_OF_DAY] shouldBe 0
        PhonePickers.writeDay(2027, 0, 2) shouldBe "2027-01-02"
        PhonePickers.readDay("2.1.2027") shouldBe null
    }
})
