package com.eclipsevault.droplet.ui.navigation

import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.key

@Composable
internal fun rememberSectionScroll(ownerId: String?): LazyListState =
    key(ownerId) { rememberLazyListState() }
