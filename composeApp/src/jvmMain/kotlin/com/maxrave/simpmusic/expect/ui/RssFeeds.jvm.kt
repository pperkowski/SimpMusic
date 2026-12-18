package com.maxrave.simpmusic.expect.ui

import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.runtime.Composable
import androidx.navigation.NavController

actual val rssFeedsSupported: Boolean = false

@Composable
actual fun RssFeedsTab(
    navController: NavController,
    contentPadding: PaddingValues,
) = Unit

@Composable
actual fun RssFeedScreen(
    feedId: String,
    navController: NavController,
    innerPadding: PaddingValues,
) = Unit
