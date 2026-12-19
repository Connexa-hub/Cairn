package com.cairn.app

import com.cairn.app.data.preferences.PreferencesRepository
import com.cairn.app.ui.navigation.Routes
import org.junit.Assert.assertEquals
import org.junit.Test

class StartRouteTest {

    @Test fun recentsMapsToTimeline() {
        assertEquals(Routes.timeline(), Routes.startDestination("recents"))
    }

    @Test fun contactsMapsToContacts() {
        assertEquals(Routes.CONTACTS, Routes.startDestination("contacts"))
    }

    @Test fun homeMapsToHome() {
        assertEquals(Routes.HOME, Routes.startDestination("home"))
    }

    @Test fun dialpadMapsToDialerRoute() {
        assertEquals(Routes.dialer(), Routes.startDestination("dialpad"))
    }

    @Test fun unknownValueFallsBackToRecents() {
        assertEquals(Routes.timeline(), Routes.startDestination("settings"))
        assertEquals(Routes.timeline(), Routes.startDestination(""))
        assertEquals(Routes.timeline(), Routes.startDestination("RECENTS"))
    }
}

class SearchHistoryCodecTest {

    @Test fun roundTripPreservesOrder() {
        val history = listOf("mum", "work", "bank")
        assertEquals(
            history,
            PreferencesRepository.decodeSearchHistory(
                PreferencesRepository.encodeSearchHistory(history)
            )
        )
    }

    @Test fun decodeNullOrBlankIsEmpty() {
        assertEquals(emptyList<String>(), PreferencesRepository.decodeSearchHistory(null))
        assertEquals(emptyList<String>(), PreferencesRepository.decodeSearchHistory(""))
        assertEquals(emptyList<String>(), PreferencesRepository.decodeSearchHistory("\n \n"))
    }

    @Test fun encodeTrimsDedupesAndCapsAtTwelve() {
        val input = listOf(" Mum ", "mum", "") + (1..15).map { "q$it" }
        val encoded = PreferencesRepository.encodeSearchHistory(input)
        val decoded = PreferencesRepository.decodeSearchHistory(encoded)
        assertEquals(PreferencesRepository.MAX_SEARCH_HISTORY, decoded.size)
        assertEquals("Mum", decoded.first())
        assertEquals(decoded.distinctBy { it.lowercase() }, decoded)
    }

    @Test fun encodeFlattensNewlinesInsideAQuery() {
        assertEquals(
            listOf("two words"),
            PreferencesRepository.decodeSearchHistory(
                PreferencesRepository.encodeSearchHistory(listOf("two\nwords"))
            )
        )
    }
}
