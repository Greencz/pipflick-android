package io.github.greencz.pipflick.notices

import java.time.Clock
import java.time.LocalDate
import java.time.OffsetDateTime
import java.time.format.DateTimeFormatter
import java.time.format.DateTimeParseException
import java.time.format.FormatStyle
import java.time.temporal.ChronoUnit
import java.util.Locale

/**
 * Says what a notification says, with the texts the page keeps for it.
 * The same as `describe.ts` of PipFlick's page, so change both.
 */
class NoticeWords(private val texts: Map<String, String>, private val clock: Clock = Clock.systemDefaultZone()) {
    private class Words(val key: String, vararg val args: Any)
    private class Moment(val time: String, val isClockOnly: Boolean = false)

    data class Headline(val title: String, val body: String)

    private val locale = texts["locale"]?.let(Locale::forLanguageTag) ?: Locale.getDefault()

    fun getHeadline(notice: Notice): Headline {
        val sentence = describe(notice)
        val written = notice.details.text
        // A line that says what matters, and a line below it. Pages before 1.13 did not keep it.
        val short = texts["${sentence.key}Short"]?.split('\n')?.takeIf { it.size == 2 }
        return when {
            notice.event == "ChatMessage" && !written.isNullOrEmpty() ->
                Headline(notice.who?.takeIf { short != null } ?: fill(sentence), written)
            short != null -> Headline(fill(short[0], sentence.args), fill(short[1], sentence.args))
            notice.event == "Test" -> Headline(APP, fill(sentence))
            else -> Headline(getKind(notice.kind), fill(sentence))
        }
    }

    /** The name of a kind of notification, which is also what the settings of Android call it. */
    fun getKind(kind: String): String = texts["NoticeKind$kind"] ?: APP

    @Suppress("CyclomaticComplexMethod")
    private fun describe(notice: Notice): Words {
        val details = notice.details
        val who = notice.who.orEmpty()
        val title = details.title.orEmpty()
        val askedBy = details.askedBy ?: who
        fun withTitle(key: String, without: String) = if (title.isNotEmpty()) Words(key, who, title) else Words(without, who)
        return when (notice.event) {
            "GroupInvited" -> withTitle("WatchTogetherInvitesItem", "WatchTogetherInvites")
            "GroupStarted" -> withTitle("NoticeStarted", "NoticeStartedNothing")
            "GroupJoined" -> if (details.count > 1) Words("NoticeJoinedMany", who, details.count) else Words("NoticeJoined", who)
            "ChoiceStarted" -> withTitle("NoticeChoice", "NoticeChoiceNothing")
            "PlanMade", "PlanChanged", "PlanCancelled", "PlanSoon", "PlanAccepted", "PlanDeclined" ->
                describePlan(notice.event, who, details)
            "ChatMessage" -> if (details.count > 1) Words("NoticeMessages", who, details.count) else Words("NoticeMessage", who)
            "RequestApproved" -> Words("RequestApprovedToast", title)
            "RequestDeclined" ->
                details.reason?.let { Words("RequestDeclinedReasonToast", title, it) } ?: Words("RequestDeclinedToast", title)
            "RequestPartlyHere" -> Words("RequestPartlyHereToast", title, details.episodesHere ?: 0, details.episodesWanted ?: 0)
            "RequestHere" -> Words("RequestArrivedToast", title)
            "RequestStuck" -> {
                val problem = details.problem?.takeIf { it != "None" } ?: "DownloadFailed"
                Words("NoticeStuck", title, Words("RequestProblem$problem"))
            }
            "RequestQualityChanged" -> {
                val quality = Words("Quality${details.quality ?: "Hd"}")
                details.askedBy?.let { Words("NoticeQualityBy", title, quality, it) } ?: Words("NoticeQuality", title, quality)
            }
            "RequestAsked" -> Words("RequestAskedToast", askedBy, title)
            "RequestStarted" -> Words("RequestStartedToast", askedBy, title)
            "DiskFull" -> Words("RequestDiskFullToast", askedBy, title)
            "AppStopped" -> Words("NoticeAppStopped", title)
            "FriendAsked" -> Words("FriendAskedToast", who)
            "FriendAccepted" -> Words("NoticeFriends", who)
            "NewEpisodes" -> describeEpisodes(title, details)
            "ListAdded" -> describeList(who, details)
            "Test" -> Words("NoticeTest")
            // From a server that is newer than this app
            else -> Words("NoticeSomething")
        }
    }

    private fun describePlan(event: String, who: String, details: NoticeDetails): Words {
        val time = details.startsAt.orEmpty()
        val title = details.title
        if (event == "PlanSoon") {
            val clock = Moment(time, isClockOnly = true)
            return if (title.isNullOrEmpty()) Words("NoticePlanSoonOpen", clock) else Words("NoticePlanSoon", title, clock)
        }
        return Words("Notice$event", who, title ?: Words("NoticePlanNoTitle"), Moment(time))
    }

    private fun describeEpisodes(title: String, details: NoticeDetails) = when {
        details.count > 1 -> Words("NoticeEpisodes", title, details.count)
        details.season != null && details.episode != null -> Words("NoticeEpisode", title, details.season, details.episode)
        else -> Words("NoticeEpisodeUnnumbered", title)
    }

    private fun describeList(who: String, details: NoticeDetails): Words {
        val title = details.title
        val place = details.place
        return when {
            details.count > 1 || title.isNullOrEmpty() ->
                if (place.isNullOrEmpty()) Words("NoticeListMany", who, details.count) else Words("NoticeListManyIn", who, details.count, place)
            place.isNullOrEmpty() -> Words("NoticeList", who, title)
            else -> Words("NoticeListIn", who, title, place)
        }
    }

    /** In one go, so that nothing in a name or a title is taken for a gap. */
    private fun fill(text: String, args: Array<out Any>): String = GAP.replace(text) { gap ->
        // Our own words can begin a sentence. A name stays as it is written.
        fun begin(said: String) = if (gap.range.first == 0) said.replaceFirstChar { it.titlecase(locale) } else said
        when (val arg = args.getOrNull(gap.groupValues[1].toInt())) {
            null -> gap.value
            is Words -> begin(fill(arg))
            is Moment -> begin(say(arg))
            else -> arg.toString()
        }
    }

    private fun fill(words: Words): String = fill(texts[words.key] ?: APP, words.args)

    private fun say(moment: Moment): String {
        val time = try {
            OffsetDateTime.parse(moment.time).atZoneSameInstant(clock.zone)
        } catch (_: DateTimeParseException) {
            return ""
        }
        val hour = DateTimeFormatter.ofLocalizedTime(FormatStyle.SHORT).withLocale(locale).format(time)
        if (moment.isClockOnly) return hour
        // "Tomorrow" would be wrong once it is read after midnight
        val days = ChronoUnit.DAYS.between(LocalDate.now(clock), time.toLocalDate())
        val today = texts["PlanToday"]
        if (days == 0L && today != null) return today.replace("{0}", hour)
        val pattern = when {
            days in 1..DAYS_BY_NAME -> "EEEE"
            locale.language == "cs" -> "EEEE d. MMMM"
            else -> "EEEE d MMMM"
        }
        val day = DateTimeFormatter.ofPattern(pattern, locale).format(time)
        return texts["PlanOnDay"]?.replace("{0}", day)?.replace("{1}", hour) ?: "$day $hour"
    }

    private companion object {
        const val APP = "PipFlick"

        /** How many days ahead the name of the day is enough. */
        const val DAYS_BY_NAME = 6
        val GAP = Regex("""\{(\d)\}""")
    }
}
