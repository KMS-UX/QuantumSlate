package com.quantumslate.dashboard.data.brief

import android.content.Context
import com.quantumslate.dashboard.data.device.NextAlarm
import com.quantumslate.dashboard.data.insight.ChainedInsightProvider
import com.quantumslate.dashboard.data.insight.InsightTier
import com.quantumslate.dashboard.data.insight.WritingRequest
import com.quantumslate.dashboard.data.local.PreferencesManager
import com.quantumslate.dashboard.data.repository.CalendarRepository
import com.quantumslate.dashboard.data.repository.NewsRepository
import com.quantumslate.dashboard.data.repository.WeatherRepository
import com.quantumslate.dashboard.domain.day.DayTimelineBuilder
import com.quantumslate.dashboard.domain.day.EntryStatus
import com.quantumslate.dashboard.domain.day.TimelineEvent
import dagger.hilt.android.qualifiers.ApplicationContext
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import java.text.SimpleDateFormat
import java.util.Calendar
import java.util.Date
import java.util.Locale
import javax.inject.Inject
import javax.inject.Singleton

data class Edition(val title: String, val text: String, val tier: InsightTier, val generatedAt: Long)

/**
 * One edition per theme per part of the day, kept until the next part begins, so a dashboard
 * that is on all day makes at most three model calls per theme — and none when the chain is
 * set to "No AI".
 */
@Singleton
class EditionRepository @Inject constructor(
    @ApplicationContext private val context: Context,
    private val chain: ChainedInsightProvider,
    private val preferences: PreferencesManager,
    private val weatherRepository: WeatherRepository,
    private val calendarRepository: CalendarRepository,
    private val newsRepository: NewsRepository
) {
    private val mutex = Mutex()

    suspend fun edition(voice: BriefVoice, force: Boolean = false, now: Long = System.currentTimeMillis()): Edition =
        mutex.withLock {
            val slot = EditionSlot.at(Calendar.getInstance().apply { timeInMillis = now }.get(Calendar.HOUR_OF_DAY))
            val stamp = "${SimpleDateFormat("yyyyMMdd", Locale.US).format(Date(now))}-${slot.name}"
            val key = "edition_${voice.name}"

            if (!force) {
                preferences.getString(key)?.split("|", limit = 4)?.takeIf { it.size == 4 && it[0] == stamp }?.let { saved ->
                    return@withLock Edition(
                        title = MorningEditionWriter.title(voice, slot),
                        text = saved[3],
                        tier = InsightTier.entries.firstOrNull { it.name == saved[1] } ?: InsightTier.DETERMINISTIC,
                        generatedAt = saved[2].toLongOrNull() ?: now
                    )
                }
            }

            val facts = gatherFacts(slot, now)
            val outcome = chain.write(
                WritingRequest(MorningEditionWriter.prompt(facts, voice)) { MorningEditionWriter.offline(facts, voice) }
            )
            // Only a brief made from real data is kept for the slot; an empty one is retried next time.
            if (!facts.isEmpty) preferences.putString(key, "$stamp|${outcome.tier.name}|$now|${outcome.text.replace("|", "/")}")
            Edition(MorningEditionWriter.title(voice, slot), outcome.text, outcome.tier, now)
        }

    private suspend fun gatherFacts(slot: EditionSlot, now: Long): BriefFacts {
        val weather = runCatching { weatherRepository.getCachedWeather() }.getOrNull()
        val events = runCatching { calendarRepository.getCachedEvents() }.getOrNull().orEmpty()
        val timeline = DayTimelineBuilder.build(
            events.map { TimelineEvent(it.id, it.title, it.startTime, it.endTime, it.isAllDay) }, now
        )
        val clock = SimpleDateFormat("HH:mm", Locale.getDefault())
        val headlines = runCatching { newsRepository.getCachedNews() }.getOrNull().orEmpty().take(3).map { it.title }
        val alarm = NextAlarm.triggerTime(context)?.takeIf { it - now in 1..DAY_MS }?.let { clock.format(Date(it)) }

        return BriefFacts(
            slot = slot,
            place = weather?.location?.takeIf { it.isNotBlank() && it != "Your location" },
            temperature = weather?.temperature,
            condition = weather?.condition,
            high = weather?.highTemp,
            low = weather?.lowTemp,
            rainChance = weather?.rainChanceToday,
            nextEvent = timeline.focus?.let { Triple(it.title, clock.format(Date(it.start)), DayTimelineBuilder.countdown(it, now)) },
            eventsToday = timeline.today.count { it.status != EntryStatus.PAST },
            headlines = headlines,
            alarm = alarm,
            clock = clock.format(Date(now))
        )
    }

    private companion object {
        const val DAY_MS = 24 * 3_600_000L
    }
}
