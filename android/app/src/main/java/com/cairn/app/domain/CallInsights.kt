package com.cairn.app.domain

import com.cairn.app.data.local.entity.CallLogEntity
import com.cairn.app.data.local.entity.CallType
import java.time.DayOfWeek
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import java.time.temporal.TemporalAdjusters
import java.util.Locale

/**
 * Per-number archive insights (v1.6.0): exact direction splits for one
 * number, broken down per day, week (Monday start), month and year.
 * Pure functions over the archived rows — every number shown in the UI
 * comes from real calls, nothing is estimated. Day boundaries are the
 * device's local timezone, the same rule Recents grouping uses.
 */
object CallInsights {

    enum class Period { DAY, WEEK, MONTH, YEAR }

    data class Stats(
        val total: Int = 0,
        val incoming: Int = 0,
        val outgoing: Int = 0,
        val missed: Int = 0,
        val rejected: Int = 0,
        val blocked: Int = 0,
        val unknown: Int = 0,
        val durationSeconds: Int = 0
    ) {
        /** Answered share of calls that rang: incoming / (incoming+missed+rejected). */
        val answerRatePercent: Int?
            get() {
                val rang = incoming + missed + rejected
                return if (rang == 0) null else (incoming * 100 + rang / 2) / rang
            }

        operator fun plus(other: Stats): Stats = Stats(
            total + other.total,
            incoming + other.incoming,
            outgoing + other.outgoing,
            missed + other.missed,
            rejected + other.rejected,
            blocked + other.blocked,
            unknown + other.unknown,
            durationSeconds + other.durationSeconds
        )
    }

    /** One period bucket: its first day, a plain label, and exact stats. */
    data class PeriodStats(
        val start: LocalDate,
        val label: String,
        val stats: Stats
    )

    fun statsOf(calls: List<CallLogEntity>): Stats {
        var stats = Stats()
        for (call in calls) {
            stats = stats.copy(
                total = stats.total + 1,
                incoming = stats.incoming + if (call.callType == CallType.INCOMING) 1 else 0,
                outgoing = stats.outgoing + if (call.callType == CallType.OUTGOING) 1 else 0,
                missed = stats.missed + if (call.callType == CallType.MISSED) 1 else 0,
                rejected = stats.rejected + if (call.callType == CallType.REJECTED) 1 else 0,
                blocked = stats.blocked + if (call.callType == CallType.BLOCKED) 1 else 0,
                unknown = stats.unknown + if (call.callType == CallType.UNKNOWN) 1 else 0,
                durationSeconds = stats.durationSeconds + call.durationSeconds
            )
        }
        return stats
    }

    /** First day of the period [date] falls in. Weeks start on Monday. */
    fun periodStart(date: LocalDate, period: Period): LocalDate = when (period) {
        Period.DAY -> date
        Period.WEEK -> date.with(TemporalAdjusters.previousOrSame(DayOfWeek.MONDAY))
        Period.MONTH -> date.withDayOfMonth(1)
        Period.YEAR -> LocalDate.of(date.year, 1, 1)
    }

    fun periodLabel(
        start: LocalDate,
        period: Period,
        today: LocalDate = LocalDate.now(),
        locale: Locale = Locale.getDefault()
    ): String = when (period) {
        Period.DAY -> RecentsGrouping.dayLabel(start.toString(), today, locale)
        Period.WEEK -> {
            val end = start.plusDays(6)
            val fmt = DateTimeFormatter.ofPattern("MMM d", locale)
            val yearFmt = DateTimeFormatter.ofPattern("MMM d, yyyy", locale)
            when {
                start == periodStart(today, Period.WEEK) -> "This week"
                start == periodStart(today, Period.WEEK).minusWeeks(1) -> "Last week"
                start.year == end.year ->
                    "${start.format(fmt)} – ${end.format(yearFmt)}"
                else -> "${start.format(yearFmt)} – ${end.format(yearFmt)}"
            }
        }
        Period.MONTH -> start.format(
            DateTimeFormatter.ofPattern(
                if (start.year == today.year) "MMMM" else "MMMM yyyy", locale
            )
        )
        Period.YEAR -> start.year.toString()
    }

    /**
     * Breakdown newest period first. Only periods that actually have
     * calls appear — empty periods are honest by their absence, and
     * the UI says so when there is no history at all.
     */
    fun breakdown(
        calls: List<CallLogEntity>,
        period: Period,
        zone: ZoneId = ZoneId.systemDefault(),
        today: LocalDate = LocalDate.now(zone),
        locale: Locale = Locale.getDefault()
    ): List<PeriodStats> =
        calls.groupBy { call ->
            periodStart(
                Instant.ofEpochMilli(call.timestampEpoch).atZone(zone).toLocalDate(),
                period
            )
        }.entries
            .sortedByDescending { it.key }
            .map { (start, bucket) ->
                PeriodStats(start, periodLabel(start, period, today, locale), statsOf(bucket))
            }

    /** Individual calls on one local day, newest first (day-row expansion). */
    fun callsOnDay(
        calls: List<CallLogEntity>,
        day: LocalDate,
        zone: ZoneId = ZoneId.systemDefault()
    ): List<CallLogEntity> = calls
        .filter {
            Instant.ofEpochMilli(it.timestampEpoch).atZone(zone).toLocalDate() == day
        }
        .sortedWith(
            compareByDescending<CallLogEntity> { it.timestampEpoch }
                .thenByDescending { it.id }
        )
}
