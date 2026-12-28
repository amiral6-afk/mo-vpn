package com.v2ray.ang.ui.compose

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Button
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import coil3.compose.AsyncImage
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import com.v2ray.ang.R
import com.v2ray.ang.dto.AppAd

/** Placements the panel can pick for an ad; the app draws each one on its own screen. */
internal const val AD_PLACEMENT_HOME = "home"
internal const val AD_PLACEMENT_PLANS = "plans"
internal const val AD_PLACEMENT_ACCOUNT = "account"

/** Wide banner ratio: a full-width ad keeps a short header instead of a tall picture. */
private const val AD_IMAGE_RATIO = 3.4f

/**
 * Ads the owner placed on [placement]. A row without a title or a link cannot be opened, so it is
 * dropped instead of taking a slot with a dead button.
 */
internal fun adsForPlacement(ads: List<AppAd>, placement: String): List<AppAd> =
    ads.filter { ad ->
        ad.placement == placement && ad.title.isNotBlank() && !ad.linkUrl.isNullOrBlank()
    }

/**
 * Promotional cards the owner publishes in the panel, scrolled sideways.
 *
 * The picture is optional: an ad without one keeps the gradient header, so the card never shows an
 * empty frame. Tapping the button opens the ad's page in the browser.
 */
@Composable
internal fun InAppAdCards(
    ads: List<AppAd>,
    onOpenLink: (String) -> Unit,
    modifier: Modifier = Modifier,
    /** Called when a card is actually laid out on screen; the panel counts it as a view. */
    onShown: (AppAd) -> Unit = {}
) {
    if (ads.isEmpty()) return
    val listState = rememberLazyListState()
    // The row moves on its own so a second ad is actually seen; a finger drag pauses the timer.
    LaunchedEffect(ads.size) {
        if (ads.size < 2) return@LaunchedEffect
        while (true) {
            delay(4000)
            if (!listState.isScrollInProgress) {
                val next = (listState.firstVisibleItemIndex + 1) % ads.size
                listState.animateScrollToItem(next)
            }
        }
    }
    val currentIndex by remember {
        derivedStateOf { listState.firstVisibleItemIndex.coerceIn(0, ads.lastIndex) }
    }
    val scope = rememberCoroutineScope()
    Column(modifier = modifier.fillMaxWidth()) {
        // One ad per full-width page: the card touches both edges, so the next page is always a
        // complete slide and the dots below can follow (and drive) the current one.
        LazyRow(
            state = listState,
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(0.dp),
            contentPadding = PaddingValues(horizontal = 0.dp)
        ) {
            items(ads, key = { it.id }) { ad ->
                AdCard(
                    ad = ad,
                    onOpenLink = onOpenLink,
                    onShown = { onShown(ad) },
                    modifier = Modifier.fillParentMaxWidth(1f)
                )
            }
        }
        if (ads.size > 1) {
            Spacer(Modifier.height(8.dp))
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.Center
            ) {
                ads.indices.forEach { index ->
                    Box(
                        modifier = Modifier
                            // The tap target is the padded box, not just the 8dp circle.
                            .clickable {
                                scope.launch { listState.animateScrollToItem(index) }
                            }
                            .padding(horizontal = 8.dp, vertical = 4.dp)
                            .size(if (index == currentIndex) 10.dp else 8.dp)
                            .background(
                                color = if (index == currentIndex) {
                                    MaterialTheme.colorScheme.primary
                                } else {
                                    MaterialTheme.colorScheme.outlineVariant
                                },
                                shape = CircleShape
                            )
                    )
                }
            }
        }
    }
}

@Composable
private fun AdCard(
    ad: AppAd,
    onOpenLink: (String) -> Unit,
    onShown: () -> Unit,
    modifier: Modifier = Modifier
) {
    val link = ad.linkUrl
    // Only a card that reached composition counts; the panel drops repeats per app run.
    LaunchedEffect(ad.id) { onShown() }
    Surface(
        shape = RoundedCornerShape(18.dp),
        color = MaterialTheme.colorScheme.surface,
        contentColor = MaterialTheme.colorScheme.onSurface,
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.5f)),
        tonalElevation = 2.dp,
        shadowElevation = 1.dp,
        modifier = modifier
    ) {
        Column {
            if (!ad.imageUrl.isNullOrBlank()) {
                AsyncImage(
                    model = ad.imageUrl,
                    contentDescription = null,
                    contentScale = ContentScale.Crop,
                    modifier = Modifier.fillMaxWidth().aspectRatio(AD_IMAGE_RATIO)
                )
            } else {
                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .aspectRatio(AD_IMAGE_RATIO)
                        .background(
                            Brush.linearGradient(
                                listOf(
                                    MaterialTheme.colorScheme.primary,
                                    MaterialTheme.colorScheme.tertiary
                                )
                            )
                        ),
                    contentAlignment = Alignment.Center
                ) {
                    Text(
                        text = stringResource(R.string.mo_ad_brand),
                        style = MaterialTheme.typography.titleMedium,
                        fontWeight = FontWeight.Bold,
                        color = MaterialTheme.colorScheme.onPrimary
                    )
                }
            }
            Column(modifier = Modifier.padding(horizontal = 12.dp, vertical = 10.dp)) {
                Text(
                    text = ad.title,
                    style = MaterialTheme.typography.titleSmall,
                    fontWeight = FontWeight.SemiBold,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
                if (ad.body.isNotBlank()) {
                    Spacer(Modifier.height(2.dp))
                    Text(
                        text = ad.body,
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                }
                if (!link.isNullOrBlank()) {
                    Spacer(Modifier.height(8.dp))
                    Button(
                        onClick = { onOpenLink(link) },
                        modifier = Modifier.fillMaxWidth().heightIn(min = 34.dp),
                        shape = RoundedCornerShape(999.dp),
                        contentPadding = PaddingValues(horizontal = 16.dp, vertical = 0.dp)
                    ) {
                        Text(
                            text = ad.linkLabel?.takeIf { it.isNotBlank() }
                                ?: stringResource(R.string.mo_ad_open),
                            style = MaterialTheme.typography.labelLarge
                        )
                    }
                }
            }
        }
    }
}
