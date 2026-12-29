package app.materialbox.tube.ui

import app.materialbox.common.PageSlides
import app.materialbox.common.SlidingPage
import androidx.compose.animation.AnimatedContentScope
import androidx.compose.foundation.background
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp

/** A [SlidingPage] on this app's background. Pages with the nav bar ([tab] is a name for them) also carry it in and out. */
@Composable
internal fun AnimatedContentScope.Page(slides: PageSlides, tab: String? = null, content: @Composable () -> Unit) =
    SlidingPage(slides, Modifier.background(MaterialTheme.colorScheme.background), tab) {
        // Its own room at the bottom, so nothing shifts while two pages are seen.
        CompositionLocalProvider(LocalBottomSpace provides LocalBottomSpace.current + if (tab != null) NavBarSpace else 0.dp, content = content)
    }
