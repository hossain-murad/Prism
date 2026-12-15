package com.prism.music.ui.tv

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.focus.focusProperties
import androidx.compose.ui.focus.focusRequester
import androidx.compose.foundation.focusGroup
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.tv.material3.Icon
import androidx.tv.material3.ListItem
import androidx.tv.material3.ListItemDefaults
import androidx.tv.material3.MaterialTheme
import androidx.tv.material3.Switch
import androidx.tv.material3.Text
import com.prism.music.ui.theme.PrismIcons

/**
 * One setting on the TV: a title, its value (a choice) or a switch, and an explanation behind ⓘ (never shown as a note).
 * [choices]: a short choice (2–4 words) picked right in the row, as chips ([chosen] the one in use).
 */
data class TvSetting(
    val title: String,
    val value: String? = null,
    val on: Boolean? = null,
    val info: String? = null,
    val choices: List<String>? = null,
    val chosen: Int = -1,
)

/** A group of settings in the left column. */
data class TvSettingGroup(val title: String, val icon: ImageVector, val settings: List<TvSetting>)

/**
 * Settings (TV): the short TV set (account, language, sound quality, lyrics, Sing, ambient screen, text size, about
 * and updates). Groups on the left; moving along them shows each group's settings on the right, where Right enters.
 * OK changes a setting (a switch flips, a choice opens its list); a setting with ⓘ has its explanation one step Right.
 * Built on the phone's settings layout (1.8.0's settings clean-up): the same groups, names and words.
 */
@Composable
fun TvSettingsScreen(
    groups: List<TvSettingGroup>,
    group: Int,
    onGroup: (Int) -> Unit,
    onSetting: (Int) -> Unit,
    onInfo: (Int) -> Unit,
    modifier: Modifier = Modifier,
    focusedSetting: Int? = null,
    /** A chip in a row of [TvSetting.choices]: (row, choice). */
    onChip: (Int, Int) -> Unit = { _, _ -> },
    /** A longer choice's own page, in place of the group's settings (same glass, the theme behind it). */
    subPage: (@Composable () -> Unit)? = null,
) {
    val scheme = MaterialTheme.colorScheme
    val light = tvLight()
    Row(modifier.fillMaxSize().padding(horizontal = 48.dp, vertical = 27.dp).testTag(TAG_SETTINGS)) {
        LazyColumn(
            Modifier.width(300.dp).fillMaxHeight().rememberedFocus(), verticalArrangement = Arrangement.spacedBy(4.dp),
            // Room inside the list for a focused row's growth and ring (a list cuts off what's outside it).
            contentPadding = androidx.compose.foundation.layout.PaddingValues(horizontal = 12.dp, vertical = 8.dp),
        ) {
            itemsIndexed(groups) { i, g ->
                ListItem(
                    selected = i == group,
                    onClick = { onGroup(i) },
                    modifier = Modifier.tvCurrentMark(i == group, light).tvItem("$TAG_SETTINGS/group/$i", entry = i == group && focusedSetting == null).onFocusChanged { if (it.isFocused && i != group) onGroup(i) },
                    leadingContent = { Icon(g.icon, null, Modifier.size(22.dp)) },
                    headlineContent = { Text(g.title, maxLines = 1, overflow = TextOverflow.Ellipsis) },
                    colors = ListItemDefaults.colors(
                        selectedContainerColor = TvGlassFill, focusedContainerColor = scheme.onSurface, focusedContentColor = scheme.surface,
                        focusedSelectedContainerColor = scheme.onSurface, focusedSelectedContentColor = scheme.surface,
                    ),
                    shape = ListItemDefaults.shape(TvShapes.card),
                    border = ListItemDefaults.border(focusedBorder = tvFocusBorder(TvShapes.card, TV_RING_THIN)),

                )
            }
        }
        Spacer(Modifier.width(32.dp))
        val settings = groups.getOrNull(group)?.settings.orEmpty()
        // Right from the groups enters a group's settings at its first one (the design's path), whatever its height.
        val firstSetting = androidx.compose.runtime.remember { androidx.compose.ui.focus.FocusRequester() }
        if (subPage != null) {
            androidx.compose.foundation.layout.Box(Modifier.weight(1f).fillMaxHeight().tvGlass(TvShapes.panel).testTag("$TAG_SETTINGS/subpage")) { subPage() }
            return@Row
        }
        LazyColumn(
            Modifier.weight(1f).fillMaxHeight().tvGlass(TvShapes.panel).testTag("$TAG_SETTINGS/panel")
                .focusProperties { onEnter = { if (byDpad()) firstSetting.requestFocus() } }.focusGroup(),
            verticalArrangement = Arrangement.spacedBy(4.dp),
            // The panel's margin inside the list, so a focused row's growth and ring aren't cut off at its edges.
            contentPadding = androidx.compose.foundation.layout.PaddingValues(20.dp),
        ) {
            itemsIndexed(settings) { i, s ->
                Row(verticalAlignment = Alignment.CenterVertically) {
                    val choices = s.choices
                    // A short choice: its title, then the choices as chips, picked with ← → and OK, right here.
                    if (choices != null) Row(
                        Modifier.weight(1f).padding(start = 16.dp, top = 6.dp, bottom = 6.dp, end = 4.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Text(s.title, Modifier.weight(1f).padding(end = 12.dp), style = MaterialTheme.typography.titleMedium, color = scheme.onSurface, maxLines = 1, overflow = TextOverflow.Ellipsis)
                        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            choices.forEachIndexed { j, label ->
                                val start = if (s.chosen in choices.indices) j == s.chosen else j == 0
                                TvChoiceChip(
                                    label, j == s.chosen, { onChip(i, j) },
                                    Modifier.then(if (i == 0 && start) Modifier.focusRequester(firstSetting) else Modifier)
                                        .tvItem("$TAG_SETTINGS/setting/$i/$j", entry = i == focusedSetting && start),
                                )
                            }
                        }
                    } else ListItem(
                        selected = false,
                        onClick = { onSetting(i) },
                        modifier = Modifier.weight(1f).then(if (i == 0) Modifier.focusRequester(firstSetting) else Modifier).then(Modifier.tvItem("$TAG_SETTINGS/setting/$i", entry = i == focusedSetting)),
                        headlineContent = { Text(s.title, maxLines = 2, overflow = TextOverflow.Ellipsis) },
                        supportingContent = s.value?.let { { Text(it, maxLines = 1, overflow = TextOverflow.Ellipsis) } },
                        trailingContent = s.on?.let { on -> { Switch(checked = on, onCheckedChange = null) } },
                        colors = ListItemDefaults.colors(containerColor = Color.Transparent, focusedContainerColor = scheme.onSurface, focusedContentColor = scheme.surface),
                        shape = ListItemDefaults.shape(TvShapes.card),
                        border = ListItemDefaults.border(focusedBorder = tvFocusBorder(TvShapes.card, TV_RING_THIN)),
                    )
                    if (s.info != null) {
                        Spacer(Modifier.width(8.dp))
                        TvIconButton(PrismIcons.Info, s.info, { onInfo(i) }, Modifier.tvItem("$TAG_SETTINGS/info/$i"))
                    }
                }
            }
        }
    }
}

/**
 * One choice of a short setting, in its row: the one in use on a soft fill ringed in the split light; focused, white
 * as every focused thing on the TV.
 */
@Composable
private fun TvChoiceChip(label: String, chosen: Boolean, onClick: () -> Unit, modifier: Modifier = Modifier) {
    val scheme = MaterialTheme.colorScheme
    val ring = tvRing()
    androidx.tv.material3.Surface(
        onClick = onClick,
        modifier = modifier.then(if (chosen) Modifier.border(TV_RING_THIN, ring, CircleShape) else Modifier),
        shape = androidx.tv.material3.ClickableSurfaceDefaults.shape(CircleShape),
        colors = androidx.tv.material3.ClickableSurfaceDefaults.colors(
            containerColor = if (chosen) Color.White.copy(alpha = 0.16f) else TvGlassFill, contentColor = scheme.onSurface,
            focusedContainerColor = scheme.onSurface, focusedContentColor = scheme.surface,
        ),
        border = androidx.tv.material3.ClickableSurfaceDefaults.border(focusedBorder = tvFocusBorder(CircleShape, TV_RING_THIN)),
        scale = androidx.tv.material3.ClickableSurfaceDefaults.scale(focusedScale = 1.05f),
    ) {
        Text(label, Modifier.padding(horizontal = 14.dp, vertical = 8.dp), style = MaterialTheme.typography.labelLarge, maxLines = 1)
    }
}

/**
 * A longer choice's own page (languages, sizes, progress bar styles…): in place of the group's settings, on the same
 * glass with the theme behind it (no panel over the page). The one in use is ticked; OK picks; ← at the top or Back
 * goes back to the settings.
 */
@Composable
fun TvSettingSubPage(
    title: String, options: List<String>, chosen: Int, onPick: (Int) -> Unit, onBack: () -> Unit,
    /** A color beside each choice (Accent color), or none. */
    dots: List<Color?>? = null,
) {
    val scheme = MaterialTheme.colorScheme
    Column(Modifier.fillMaxSize().padding(20.dp)) {
        Row(Modifier.padding(bottom = 12.dp), verticalAlignment = Alignment.CenterVertically) {
            TvIconButton(PrismIcons.ArrowBack, com.prism.music.tr(com.prism.music.R.string.back), onBack, Modifier.size(44.dp).tvItem("$TAG_SETTINGS/sub/back"))
            Spacer(Modifier.width(12.dp))
            Text(title, style = MaterialTheme.typography.headlineSmall, color = scheme.onSurface, maxLines = 1, overflow = TextOverflow.Ellipsis)
        }
        LazyColumn(
            Modifier.fillMaxSize(), verticalArrangement = Arrangement.spacedBy(4.dp),
            contentPadding = androidx.compose.foundation.layout.PaddingValues(horizontal = 4.dp, vertical = 6.dp),
        ) {
            itemsIndexed(options) { k, label ->
                ListItem(
                    selected = false,
                    onClick = { onPick(k) },
                    modifier = Modifier.tvItem("$TAG_SETTINGS/sub/$k", entry = k == chosen.coerceAtLeast(0)),
                    headlineContent = { Text(label, maxLines = 2, overflow = TextOverflow.Ellipsis) },
                    leadingContent = dots?.getOrNull(k)?.let { dot -> {
                        androidx.compose.foundation.layout.Box(Modifier.size(22.dp).background(dot, CircleShape).border(1.dp, Color.White.copy(alpha = 0.5f), CircleShape))
                    } },
                    trailingContent = chosen.takeIf { it == k }?.let { { Icon(PrismIcons.Check, null, Modifier.size(22.dp)) } },
                    colors = ListItemDefaults.colors(containerColor = Color.Transparent, focusedContainerColor = scheme.onSurface, focusedContentColor = scheme.surface),
                    shape = ListItemDefaults.shape(TvShapes.card),
                    border = ListItemDefaults.border(focusedBorder = tvFocusBorder(TvShapes.card, TV_RING_THIN)),
                )
            }
        }
    }
}

/** A setting's explanation (its ⓘ), over the settings until Back or OK. */
@Composable
fun TvInfoCard(title: String, text: String, modifier: Modifier = Modifier) {
    val scheme = MaterialTheme.colorScheme
    Column(modifier.width(520.dp).tvGlass(TvShapes.panel, tvThemePanel()).padding(32.dp).testTag("$TAG_SETTINGS/infocard")) {
        Text(title, style = MaterialTheme.typography.headlineSmall, color = scheme.onSurface)
        Spacer(Modifier.size(12.dp))
        Text(text, style = MaterialTheme.typography.bodyLarge, color = scheme.onSurfaceVariant)
    }
}

const val TAG_SETTINGS = "tv_settings"
