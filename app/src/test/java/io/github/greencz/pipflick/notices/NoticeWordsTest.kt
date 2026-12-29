package io.github.greencz.pipflick.notices

import io.kotest.core.spec.style.FunSpec
import io.kotest.matchers.shouldBe
import io.kotest.matchers.string.shouldContain
import java.time.ZoneId

class NoticeWordsTest : FunSpec({
    val texts = mapOf(
        "locale" to "en-GB",
        "NoticeKindGroup" to "Groups",
        "NoticeKindPlan" to "Plans",
        "WatchTogetherInvitesItem" to "{0} wants to watch {1} with you",
        "WatchTogetherInvites" to "{0} invites you",
        "NoticeMessage" to "{0} wrote to your group",
        "NoticePlanMade" to "{0} plans {1}, {2}. Are you coming?",
        "NoticePlanSoon" to "{0} starts at {1}",
        "NoticePlanNoTitle" to "a film",
        "NoticeStuck" to "{0} is stuck: {1}",
        "RequestProblemNoSpace" to "the disk is full",
        "NoticeSomething" to "Something new",
        "NoticeTest" to "It works",
    )
    val words = NoticeWords(texts, ZoneId.of("Europe/Prague"))

    fun read(kind: String, event: String, details: String) =
        words.getHeadline(PushPayload.parse("""{"Tag":"t","Notification":{"Id":7,"Kind":"$kind","Event":"$event","Who":"Anna","Details":{$details},"IsRead":false}}""").notice!!)

    test("says who invites, and to what") {
        read("Group", "GroupInvited", """"Title":"Charade","Count":1""") shouldBe NoticeWords.Headline("Groups", "Anna wants to watch Charade with you")
        read("Group", "GroupInvited", """"Count":1""") shouldBe NoticeWords.Headline("Groups", "Anna invites you")
    }

    test("shows the words of a message only when the server sent them") {
        read("Chat", "ChatMessage", """"Count":1,"Text":"Now?"""") shouldBe NoticeWords.Headline("Anna wrote to your group", "Now?")
        read("Chat", "ChatMessage", """"Count":1""") shouldBe NoticeWords.Headline("PipFlick", "Anna wrote to your group")
    }

    test("says a time in the zone of the phone") {
        read("Plan", "PlanSoon", """"Count":1,"Title":"Charade","StartsAt":"2026-12-30T19:30:00.0000000Z"""").body shouldBe "Charade starts at 20:30"
        read("Plan", "PlanMade", """"Count":1,"StartsAt":"2026-12-30T19:30:00Z"""").body shouldBe "Anna plans a film, Wednesday 30 December 20:30. Are you coming?"
    }

    test("does not take a title for a gap") {
        read("Group", "GroupInvited", """"Title":"{0} $1","Count":1""").body shouldBe "Anna wants to watch {0} $1 with you"
    }

    test("puts a text into a text") {
        read("Request", "RequestStuck", """"Title":"Charade","Problem":"NoSpace","Count":1""").body shouldBe "Charade is stuck: the disk is full"
    }

    test("does not fail on what it does not know") {
        read("New", "SomethingNew", """"Count":1,"Future":[1]""") shouldBe NoticeWords.Headline("PipFlick", "Something new")
        NoticeWords(emptyMap()).getHeadline(Notice(kind = "Group", event = "GroupInvited", who = "Anna")).body shouldContain "PipFlick"
        PushPayload.parse("""{"Tag":"t"}""").notice shouldBe null
    }
})
