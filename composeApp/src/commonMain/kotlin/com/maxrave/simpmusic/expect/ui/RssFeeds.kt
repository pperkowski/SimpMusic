package com.maxrave.simpmusic.expect.ui

import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.runtime.Composable
import androidx.navigation.NavController

/** Internet radio and podcasts followed by their RSS feed. Android only; elsewhere the chip is hidden. */
expect val rssFeedsSupported: Boolean

/** The Radio/RSS chip's page in Library: saved stations, then the subscribed feeds. */
@Composable
expect fun RssFeedsTab(
    navController: NavController,
    contentPadding: PaddingValues,
)

/** One feed and its episodes. */
@Composable
expect fun RssFeedScreen(
    feedId: String,
    navController: NavController,
    innerPadding: PaddingValues,
)
