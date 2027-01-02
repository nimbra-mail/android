package com.riangle.nimbra.features.settings

import androidx.compose.foundation.ScrollState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import com.riangle.nimbra.design.SectionHeader
import com.riangle.nimbra.design.SheetLeading
import com.riangle.nimbra.design.SheetNavBar

/**
 * A screen of Settings (iOS: SettingsScreen): its title in the nav bar (Headline) with Back, and its groups scrolling on the
 * sheet, 20 dp in, 8 apart.
 */
@Composable
fun SettingsScreen(
    title: String,
    leading: SheetLeading,
    onLeading: () -> Unit,
    scroll: ScrollState = rememberScrollState(),
    /** What stays in sight over the groups as they scroll. */
    pinned: (@Composable () -> Unit)? = null,
    content: @Composable ColumnScope.() -> Unit,
) {
    Column(Modifier.fillMaxSize()) {
        SheetNavBar(title, leading, onLeading)
        if (pinned != null) Box(Modifier.padding(start = 20.dp, end = 20.dp, top = 4.dp, bottom = 6.dp)) { pinned() }
        Column(
            Modifier
                .fillMaxSize()
                .verticalScroll(scroll)
                .navigationBarsPadding()
                .padding(start = 20.dp, end = 20.dp, top = 4.dp, bottom = 40.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp),
            content = content,
        )
    }
}

/** The kit's Section Header in Settings: an overline above a group, 4 dp in and 10 below the one before. */
@Composable
fun SettingsHeader(title: String) {
    SectionHeader(title, Modifier.fillMaxWidth().padding(start = 4.dp, top = 10.dp))
}
