package com.cairn.app

import com.cairn.app.data.local.entity.CallLogEntity
import com.cairn.app.data.local.entity.CallType
import com.cairn.app.domain.CallInsights
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test
import java.time.LocalDate
import java.time.ZoneId

/**
 * v1.6.0 per-number insights: exact direction splits per day, week
 * (Monday start), month and year. Fictional test number only.
 */
class CallInsightsTest {

    private val zone: ZoneId = ZoneId.of("Africa/Lagos")

    private fun call(
        id: Long,
        type: CallType,
        date: LocalDate,
        hour: Int = 10,
        duration: Int = 0
    ) = CallLogEntity(
        id = id,
        rawNumber = "08031234567",
        normalizedNumber = "08031234567",
        callType = type,
        timestampEpoch = date.atTime(hour, 0).atZone(zone)
            .toInstant().toEpochMilli(),
        durationSeconds = duration
    )

    // 2026-12-20 is a Sunday; its week starts Monday 2026-12-14.
    private val sunday = LocalDate.of(2026, 12, 20)
    private val monday = LocalDate.of(2026, 12, 14)
    private val calls = listOf(
        call(1, CallType.INCOMING, sunday, 8, 120),
        call(2, CallType.INCOMING, sunday, 9, 60),
        call(3, CallType.OUTGOING, sunday, 10, 30),
        call(4, CallType.MISSED, sunday, 11),
        call(5, CallType.MISSED, monday, 8),
        call(6, CallType.OUTGOING, monday, 9, 45),
        call(7, CallType.INCOMING, LocalDate.of(2026, 11, 5), 8, 300),
        call(8, CallType.REJECTED, LocalDate.of(2025, 6, 1), 8)
    )

    @Test fun totalsSplitByDirectionAndSum() {
        val stats = CallInsights.statsOf(calls)
        assertEquals(8, stats.total)
        assertEquals(3, stats.incoming)
        assertEquals(2, stats.outgoing)
        assertEquals(2, stats.missed)
        assertEquals(1, stats.rejected)
        assertEquals(
            stats.total,
            stats.incoming + stats.outgoing + stats.missed +
                stats.rejected + stats.blocked + stats.unknown
        )
        assertEquals(555, stats.durationSeconds)
        // Answered 3 of 6 that rang.
        assertEquals(50, stats.answerRatePercent)
    }

    @Test fun answerRateNullWhenNothingRang() {
        val stats = CallInsights.statsOf(
            listOf(call(1, CallType.OUTGOING, sunday))
        )
        assertNull(stats.answerRatePercent)
    }

    @Test fun dayBreakdownNewestFirstWithExactSplits() {
        val days = CallInsights.breakdown(
            calls, CallInsights.Period.DAY, zone, today = sunday
        )
        assertEquals(4, days.size)
        assertEquals(sunday, days[0].start)
        assertEquals("Today", days[0].label)
        assertEquals(4, days[0].stats.total)
        assertEquals(2, days[0].stats.incoming)
        assertEquals(1, days[0].stats.outgoing)
        assertEquals(1, days[0].stats.missed)
        assertEquals(monday, days[1].start)
        assertEquals(2, days[1].stats.total)
    }

    @Test fun weekBreakdownStartsMonday() {
        val weeks = CallInsights.breakdown(
            calls, CallInsights.Period.WEEK, zone, today = sunday
        )
        // Sunday and the preceding Monday share one week bucket.
        assertEquals(monday, weeks[0].start)
        assertEquals("This week", weeks[0].label)
        assertEquals(6, weeks[0].stats.total)
        assertEquals(2, weeks[0].stats.missed)
        assertEquals(
            LocalDate.of(2026, 11, 2),
            weeks[1].start
        )
    }

    @Test fun monthAndYearBreakdowns() {
        val months = CallInsights.breakdown(
            calls, CallInsights.Period.MONTH, zone, today = sunday
        )
        assertEquals(LocalDate.of(2026, 12, 1), months[0].start)
        assertEquals(6, months[0].stats.total)
        assertEquals(LocalDate.of(2026, 11, 1), months[1].start)
        assertEquals(1, months[1].stats.total)

        val years = CallInsights.breakdown(
            calls, CallInsights.Period.YEAR, zone, today = sunday
        )
        assertEquals(2, years.size)
        assertEquals("2026", years[0].label)
        assertEquals(7, years[0].stats.total)
        assertEquals("2025", years[1].label)
        assertEquals(1, years[1].stats.rejected)
        // Period buckets always sum back to the catalog total.
        assertEquals(
            CallInsights.statsOf(calls).total,
            years.sumOf { it.stats.total }
        )
        assertEquals(
            CallInsights.statsOf(calls).total,
            months.sumOf { it.stats.total }
        )
    }

    @Test fun callsOnDayReturnsThatDayOnlyNewestFirst() {
        val dayCalls = CallInsights.callsOnDay(calls, sunday, zone)
        assertEquals(listOf(4L, 3L, 2L, 1L), dayCalls.map { it.id })
        assertEquals(
            0,
            CallInsights.callsOnDay(calls, sunday.plusDays(1), zone).size
        )
    }
}
