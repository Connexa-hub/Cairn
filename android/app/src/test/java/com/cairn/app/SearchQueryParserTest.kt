package com.cairn.app

import com.cairn.app.data.local.entity.CallType
import com.cairn.app.domain.usecase.SearchQueryParser
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test
import java.time.LocalDate
import java.time.YearMonth

class SearchQueryParserTest {

    private val today = LocalDate.of(2026, 12, 16)

    @Test fun missedCallsInMarchUsesMostRecentMarch() {
        val parsed = SearchQueryParser.parse("missed calls in March", 2026, today)
        assertEquals(CallType.MISSED, parsed.callType)
        assertEquals(YearMonth.of(2026, 3), parsed.yearMonth)
        assertNull(parsed.freeText)
    }

    @Test fun monthLaterThanTodayUsesPreviousYear() {
        val parsed = SearchQueryParser.parse("calls in December", 2026, LocalDate.of(2026, 3, 1))
        assertEquals(YearMonth.of(2025, 12), parsed.yearMonth)
    }

    @Test fun nameAndYear() {
        val parsed = SearchQueryParser.parse("David 2023", 2026, today)
        assertEquals(2023, parsed.year)
        assertEquals("david", parsed.freeText)
    }

    @Test fun endingInDigits() {
        val parsed = SearchQueryParser.parse("calls ending in 4421", 2026, today)
        assertEquals("4421", parsed.endsWithDigits)
        assertNull(parsed.freeText)
    }

    @Test fun longerThanMinutes() {
        val parsed = SearchQueryParser.parse("calls longer than 20 minutes", 2026, today)
        assertEquals(1200, parsed.minDurationSeconds)
    }

    @Test fun outgoingThisWeek() {
        val parsed = SearchQueryParser.parse("outgoing this week", 2026, today)
        assertEquals(CallType.OUTGOING, parsed.callType)
        assertEquals(
            today.minusDays(6).atStartOfDay(java.time.ZoneId.systemDefault()).toInstant().toEpochMilli(),
            parsed.rangeStartEpoch
        )
        assertNull(parsed.freeText)
    }

    @Test fun nameContainingMonthSubstringIsNotAMonth() {
        val parsed = SearchQueryParser.parse("Amy", 2026, today)
        assertNull(parsed.yearMonth)
        assertEquals("amy", parsed.freeText)
    }

    @Test fun punctuationOnlyHasNoFreeTextTokens() {
        val parsed = SearchQueryParser.parse("!!!", 2026, today)
        // buildRawQuery must not produce an invalid FTS MATCH
        val query = SearchQueryParser.buildRawQuery(parsed.copy(freeText = "!!!"))
        assertEquals(true, query.sql.contains("1 = 0"))
    }
}
