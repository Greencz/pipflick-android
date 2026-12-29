package io.github.greencz.pipflick.home

import io.kotest.matchers.shouldBe
import org.junit.jupiter.api.Test

class StartedTest {
    private val items = Started.parse(
        """{"Items":[
            {"Id":"1","Name":"Charade","ImageTags":{"Primary":"a"},"BackdropImageTags":["b"],"UserData":{"PlayedPercentage":54.5,"PlaybackPositionTicks":37200000000}},
            {"Id":"2","Name":"Pilot","SeriesName":"Robins","ParentIndexNumber":1,"IndexNumber":3,"ImageTags":{},"ParentBackdropItemId":"9","UserData":null},
            {"Id":"3","Name":"Bare"}],"TotalRecordCount":3}""",
    )

    @Test
    fun `a film and an episode say what they are`() {
        items.map { it.title } shouldBe listOf("Charade", "Robins", "Bare")
        items.map { it.detail } shouldBe listOf(null, "1×3 · Pilot", null)
        items.map { it.userData.percent.toInt() } shouldBe listOf(54, 0, 0)
    }

    @Test
    fun `the widest picture there is`() {
        items.map { it.picture } shouldBe listOf("/Items/1/Images/Backdrop", "/Items/9/Images/Backdrop", null)
    }

    @Test
    fun `where to go on`() {
        items.map { it.userData.ticks } shouldBe listOf(37_200_000_000, 0, 0)
        Started.parseProgress("""{"PlaybackPositionTicks":600000000,"PlayCount":2,"Played":false,"PlayedPercentage":null}""").ticks shouldBe 600_000_000
    }
}
