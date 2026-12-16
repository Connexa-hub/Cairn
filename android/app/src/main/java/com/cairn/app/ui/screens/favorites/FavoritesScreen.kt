package com.cairn.app.ui.screens.favorites

import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.systemBars
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.GridItemSpan
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Call
import androidx.compose.material.icons.filled.ChatBubble
import androidx.compose.material.icons.filled.Star
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.cairn.app.data.local.dao.ContactSummary
import com.cairn.app.telephony.CallActions
import com.cairn.app.telephony.rememberCallLauncher
import com.cairn.app.ui.components.CairnAvatar
import com.cairn.app.ui.components.CairnCard
import com.cairn.app.ui.components.CairnHeader
import com.cairn.app.ui.components.EmptyState
import com.cairn.app.ui.components.pressScale
import com.cairn.app.ui.screens.contacts.contactSubtitle
import com.cairn.app.ui.theme.CairnColors

/**
 * Favorites as big tappable people-cards: huge avatar, name, number, and
 * one-tap call/message. Star toggles favorite off (with undo-free simplicity —
 * re-star from the contact page).
 */
@Composable
fun FavoritesScreen(
    onOpenContact: (Long) -> Unit,
    onBack: () -> Unit,
    viewModel: FavoritesViewModel = hiltViewModel()
) {
    val favorites by viewModel.favoriteSummaries
        .collectAsStateWithLifecycle<List<ContactSummary>?>(initialValue = null)
    val context = LocalContext.current
    val launchCall = rememberCallLauncher()

    Scaffold(
        containerColor = MaterialTheme.colorScheme.background,
        contentWindowInsets = WindowInsets.systemBars
    ) { padding ->
        Column(
            Modifier
                .fillMaxSize()
                .padding(padding)
                .padding(top = 16.dp)
        ) {
            CairnHeader(
                title = "Favorites",
                subtitle = when (val favs = favorites) {
                    null -> "Loading…"
                    else -> if (favs.isEmpty()) "Your most important people"
                    else "${favs.size} ${if (favs.size == 1) "person" else "people"} · one tap to call"
                },
                onBack = onBack,
                modifier = Modifier.padding(horizontal = 20.dp)
            )
            Spacer(Modifier.height(16.dp))

            val favs = favorites
            when {
                favs == null -> Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                    CircularProgressIndicator(color = MaterialTheme.colorScheme.primary)
                }
                favs.isEmpty() -> LazyVerticalGrid(
                    columns = GridCells.Fixed(2),
                    modifier = Modifier.fillMaxSize()
                ) {
                    item(span = { GridItemSpan(maxLineSpan) }) {
                        EmptyState(
                            icon = Icons.Filled.Star,
                            title = "No favorites yet",
                            message = "Open any contact and tap the star — they'll live here for instant calling."
                        )
                    }
                }
                else -> LazyVerticalGrid(
                    columns = GridCells.Fixed(2),
                    modifier = Modifier.fillMaxSize(),
                    contentPadding = PaddingValues(horizontal = 20.dp, vertical = 4.dp),
                    horizontalArrangement = Arrangement.spacedBy(12.dp),
                    verticalArrangement = Arrangement.spacedBy(12.dp)
                ) {
                    items(favs, key = { it.id }, contentType = { "favorite" }) { contact ->
                        FavoriteCard(
                            contact = contact,
                            onOpen = { onOpenContact(contact.id) },
                            onCall = { number -> launchCall(number, contact.id) },
                            onMessage = { number -> CallActions.sendMessage(context, number) },
                            onUnfavorite = { viewModel.toggleFavorite(contact) },
                            modifier = Modifier.animateItem()
                        )
                    }
                    item(span = { GridItemSpan(maxLineSpan) }) {
                        Spacer(Modifier.height(20.dp))
                    }
                }
            }
        }
    }
}

@Composable
private fun FavoriteCard(
    contact: ContactSummary,
    onOpen: () -> Unit,
    onCall: (String) -> Unit,
    onMessage: (String) -> Unit,
    onUnfavorite: () -> Unit,
    modifier: Modifier = Modifier
) {
    var unfavorited by remember(contact.id) { mutableStateOf(false) }
    val number = contact.primaryNumber?.takeIf { it.isNotBlank() }

    CairnCard(onClick = onOpen, modifier = modifier) {
        Box(Modifier.fillMaxWidth()) {
            CairnAvatar(
                name = contact.displayName,
                photoUri = contact.photoUri,
                size = 84.dp,
                modifier = Modifier.align(Alignment.Center)
            )
            val starInteraction = remember { MutableInteractionSource() }
            Surface(
                color = if (unfavorited) MaterialTheme.colorScheme.surfaceVariant
                else CairnColors.amber,
                shape = CircleShape,
                modifier = Modifier
                    .align(Alignment.TopEnd)
                    .size(36.dp)
                    .pressScale(starInteraction)
                    .clickable(interactionSource = starInteraction, indication = null) {
                        unfavorited = true
                        onUnfavorite()
                    }
            ) {
                Box(contentAlignment = Alignment.Center) {
                    Icon(
                        Icons.Filled.Star,
                        contentDescription = "Remove ${contact.displayName} from favorites",
                        tint = if (unfavorited) MaterialTheme.colorScheme.onSurfaceVariant
                        else Color.Black,
                        modifier = Modifier.size(19.dp)
                    )
                }
            }
        }
        Spacer(Modifier.height(14.dp))
        Text(
            contact.displayName,
            style = MaterialTheme.typography.titleMedium,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
            textAlign = TextAlign.Center,
            modifier = Modifier.fillMaxWidth()
        )
        Text(
            contactSubtitle(contact),
            style = MaterialTheme.typography.bodyMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
            textAlign = TextAlign.Center,
            modifier = Modifier.fillMaxWidth()
        )
        Spacer(Modifier.height(14.dp))
        Row(
            Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.Center,
            verticalAlignment = Alignment.CenterVertically
        ) {
            if (number != null) {
                val messageInteraction = remember { MutableInteractionSource() }
                Surface(
                    color = MaterialTheme.colorScheme.background,
                    shape = CircleShape,
                    modifier = Modifier.size(48.dp)
                        .pressScale(messageInteraction)
                        .clickable(interactionSource = messageInteraction, indication = null) {
                            onMessage(number)
                        }
                ) {
                    Box(contentAlignment = Alignment.Center) {
                        Icon(
                            Icons.Filled.ChatBubble,
                            contentDescription = "Message ${contact.displayName}",
                            tint = MaterialTheme.colorScheme.onSurface,
                            modifier = Modifier.size(22.dp)
                        )
                    }
                }
                Spacer(Modifier.width(10.dp))
                val callInteraction = remember { MutableInteractionSource() }
                Surface(
                    color = MaterialTheme.colorScheme.primary,
                    shape = CircleShape,
                    modifier = Modifier.size(48.dp)
                        .pressScale(callInteraction)
                        .clickable(interactionSource = callInteraction, indication = null) {
                            onCall(number)
                        }
                ) {
                    Box(contentAlignment = Alignment.Center) {
                        Icon(
                            Icons.Filled.Call,
                            contentDescription = "Call ${contact.displayName}",
                            tint = MaterialTheme.colorScheme.onPrimary,
                            modifier = Modifier.size(22.dp)
                        )
                    }
                }
            } else {
                Text(
                    "No number",
                    style = MaterialTheme.typography.labelMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.padding(vertical = 14.dp)
                )
            }
        }
    }
}
