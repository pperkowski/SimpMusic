package com.maxrave.simpmusic.expect.ui

import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.runtime.Composable
import androidx.navigation.NavController
import com.maxrave.simpmusic.rss.RssFeedScreenContent
import com.maxrave.simpmusic.rss.RssFeedsTabContent

actual val rssFeedsSupported: Boolean = true

@Composable
actual fun RssFeedsTab(
    navController: NavController,
    contentPadding: PaddingValues,
) = RssFeedsTabContent(navController, contentPadding)

@Composable
actual fun RssFeedScreen(
    feedId: String,
    navController: NavController,
    innerPadding: PaddingValues,
) = RssFeedScreenContent(feedId, navController, innerPadding)
