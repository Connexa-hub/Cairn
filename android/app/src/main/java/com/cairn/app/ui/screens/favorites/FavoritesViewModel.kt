package com.cairn.app.ui.screens.favorites

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.cairn.app.data.local.dao.ContactSummary
import com.cairn.app.data.repository.ContactRepository
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.launch
import javax.inject.Inject

@HiltViewModel
class FavoritesViewModel @Inject constructor(
    private val contactRepository: ContactRepository
) : ViewModel() {
    /** Legacy entity feed, kept for any other consumer. */
    val favorites = contactRepository.favorites()

    /** Rich rows for the 1.1 favorites grid (photo, number, call stats). */
    val favoriteSummaries = contactRepository.favoriteSummaries()

    fun toggleFavorite(contact: ContactSummary) {
        viewModelScope.launch {
            contactRepository.toggleFavorite(contact.id, !contact.isFavorite)
        }
    }
}
