package com.prism.music.ui.tv

import android.widget.Toast
import androidx.activity.compose.BackHandler
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.platform.LocalContext
import com.prism.music.AppLanguage
import com.prism.music.BuildConfig
import com.prism.music.R
import com.prism.music.data.prefs.AudioQuality
import com.prism.music.data.looks.BuiltInLooks
import com.prism.music.tr
import com.prism.music.ui.theme.LocalContainer
import com.prism.music.ui.theme.PrismIcons
import kotlinx.coroutines.launch

/** One setting's action on the TV: a switch flips, a choice is picked in its row or on its own page. */
internal sealed interface TvSettingAction {
    data class Flip(val set: (Boolean) -> Unit, val now: Boolean) : TvSettingAction
    /** [stay]: the page stays open after a pick (a look's own choices); [chosen]: the one in use; [dots]: colors shown beside. */
    data class Choose(
        val options: List<Pair<String, () -> Unit>>,
        val stay: Boolean = false,
        val chosen: Int = -1,
        val dots: List<androidx.compose.ui.graphics.Color?>? = null,
        /** Always on its own page, never as chips in the row. */
        val page: Boolean = false,
    ) : TvSettingAction
    data class Run(val run: () -> Unit) : TvSettingAction
}

/** A setting with what OK does on it. */
internal class TvSettingRow(val setting: TvSetting, val action: TvSettingAction)

/**
 * I10 (1.8.8.5, #611): "Translate into" on the TV, as the phone's Lyrics settings have it (Off, or a language). The TV
 * already drew a translation under each line, but only a phone could turn it on.
 */
internal fun tvTranslateRow(s: com.prism.music.data.prefs.AppSettings, prefs: com.prism.music.data.prefs.SettingsRepository): TvSettingRow {
    val off = com.prism.music.ui.screens.settings.LS_TRANSLATE_OFF
    val now = com.prism.music.ui.screens.settings.translateToMerged(s.lyrics.translate, s.lyrics.translateTo)
    val codes = listOf(off) + com.prism.music.ui.screens.settings.LS_TRANSLATE_LANGUAGES.map { it.first }
    return TvSettingRow(
        TvSetting(tr(R.string.translate_into), com.prism.music.ui.screens.settings.translateLabel(now), info = tr(R.string.for_songs_in_another_language_machine)),
        TvSettingAction.Choose(codes.map { code ->
            com.prism.music.ui.screens.settings.translateLabel(code) to {
                if (code == off) prefs.setLyricsTranslate(false) else { prefs.setLyricsTranslateTo(code); prefs.setLyricsTranslate(true) }
            }
        }),
    )
}

/** The crossfade lengths offered on the TV (the phone's slider goes 1 to [com.prism.music.data.prefs.MAX_CROSSFADE_SECONDS] s). */
internal val TV_CROSSFADE_SECONDS = listOf(2, 4, 6, 8, 10, 12, 15, 20, 25, com.prism.music.data.prefs.MAX_CROSSFADE_SECONDS)

/**
 * #617 (1.8.8.5): Crossfade on the TV, under Sound. The phone's four faces (Off, Automatic, Fixed length, Automix) on
 * the same stored settings ([com.prism.music.ui.screens.SoundChoices.setCrossfade]); with a fixed length, its Length row
 * follows (a list of lengths, the TV having no slider; a length set on the phone that isn't listed is offered too).
 */
internal fun tvCrossfadeRows(s: com.prism.music.data.prefs.AppSettings, prefs: com.prism.music.data.prefs.SettingsRepository): List<TvSettingRow> {
    val choices = com.prism.music.ui.screens.SoundChoices
    val now = choices.crossfade(s)
    val seconds: (Int) -> String = { com.prism.music.ui.screens.settings.ListeningResets.seconds(it) }
    return buildList {
        add(
            TvSettingRow(
                TvSetting(tr(R.string.crossfade), now.label, info = com.prism.music.ui.screens.settings.crossfadeInfo(null)),
                TvSettingAction.Choose(com.prism.music.ui.screens.Crossfade.entries.map { x -> x.label to { choices.setCrossfade(prefs, x) } }),
            ),
        )
        // As on the phone: hidden with Off, Automatic and Automix (the last two work the length out for each pair).
        if (now == com.prism.music.ui.screens.Crossfade.FIXED) add(
            TvSettingRow(
                TvSetting(tr(R.string.length), seconds(s.mix.seconds)),
                TvSettingAction.Choose((TV_CROSSFADE_SECONDS + s.mix.seconds).distinct().sorted().map { n -> seconds(n) to { prefs.setMixSeconds(n) } }),
            ),
        )
    }
}

/** The TV's Sound group (its nearest to the phone's Playback): quality, same loudness, then Crossfade and its length. */
internal fun tvSoundRows(s: com.prism.music.data.prefs.AppSettings, prefs: com.prism.music.data.prefs.SettingsRepository): List<TvSettingRow> = listOf(
    TvSettingRow(
        TvSetting(tr(R.string.tv_sound_quality), s.audioQuality.label),
        TvSettingAction.Choose(AudioQuality.entries.map { q -> q.label to { prefs.setAudioQuality(q) } }),
    ),
    TvSettingRow(TvSetting(tr(R.string.tv_same_loudness), on = s.normalize, info = tr(R.string.tv_same_loudness_info)), TvSettingAction.Flip({ prefs.setNormalize(it) }, s.normalize)),
) + tvCrossfadeRows(s, prefs)

/** Choices offered for the lyrics' size and Prism's text size (as on the phone's Text size). */
private val SIZES = listOf(0.85f, 1f, 1.15f, 1.3f)
private val LYRICS_SIZES = listOf(0.75f, 1f, 1.25f, 1.5f)
private val AMBIENT_MINUTES = listOf(1, 3, 5, 10)

/** The TV's Ambient screen row: after N min without the remote, Never, or Keep the player on ([AMBIENT_KEEP_PLAYER]). */
internal fun tvAmbientRow(s: com.prism.music.data.prefs.AppSettings, prefs: com.prism.music.data.prefs.SettingsRepository): TvSettingRow {
    val value = when (s.tv.ambientMinutes) {
        AMBIENT_KEEP_PLAYER -> tr(R.string.tv_ambient_keep_player)
        0 -> tr(R.string.never)
        else -> tr(R.string.tv_ambient_after, s.tv.ambientMinutes)
    }
    return TvSettingRow(
        TvSetting(
            tr(R.string.tv_ambient_screen),
            value,
            info = "${tr(R.string.tv_ambient_info)}\n\n${tr(R.string.tv_ambient_keep_info)}",
        ),
        TvSettingAction.Choose(
            AMBIENT_MINUTES.map { m -> tr(R.string.tv_ambient_after, m) to { prefs.setTvAmbientMinutes(m) } } +
                (tr(R.string.never) to { prefs.setTvAmbientMinutes(0) }) +
                (tr(R.string.tv_ambient_keep_player) to { prefs.setTvAmbientMinutes(AMBIENT_KEEP_PLAYER) }),
        ),
    )
}
/** The background's steps, lighter to darkest ([com.prism.music.data.prefs.TvPrefs.backdropDim]). */
internal val TV_BACKDROP_DIMS = (com.prism.music.data.prefs.TvPrefs.DIM_LIGHTER..com.prism.music.data.prefs.TvPrefs.DIM_DARKEST).toList()

internal fun tvBackdropLabel(dim: Int): String = tr(
    when (dim) {
        -1 -> R.string.tv_backdrop_lighter
        1 -> R.string.tv_backdrop_darker
        2 -> R.string.tv_backdrop_much_darker
        3 -> R.string.tv_backdrop_darkest
        else -> R.string.tv_backdrop_as_it_comes
    },
)

/** Names for the phone's accent swatches ([com.prism.music.ui.theme.AccentSwatches], in that order). */
private val SWATCH_NAMES = listOf("Violet", "Red", "Orange", "Yellow", "Green", "Cyan", "Blue", "Purple", "Pink", "Lime", "Brown", "White")

/** How fast the player's background moves ([com.prism.music.data.prefs.AppSettings.meshSpeed]). */
private val MESH_SPEEDS = listOf("Off" to 0f, "Slow" to 0.35f, "Normal" to 0.7f, "Fast" to 1f)

/** Lyrics earlier / later, in steps of 0.1 s (the phone's slider has the same range). */
private val LYRICS_OFFSETS = (com.prism.music.data.prefs.BehaviorPrefs.LYRICS_OFFSET_MS step 100).toList()

/**
 * A short choice (2–4 short words, not a page that stays open) is picked in its row as chips; anything longer opens its
 * own page in place of the group's settings.
 */
private fun TvSettingAction.Choose.inRow(): Boolean =
    !stay && !page && options.size in 2..4 && options.sumOf { it.first.length } <= 20

/**
 * Settings on the TV (1.8.0, plan §2; reorganised): seven groups on the left (Account, Look, Player, Lyrics, Playback &
 * sound, Home, App), a group's settings on the right. A switch flips with OK; a short choice is picked right in its row;
 * a longer one opens its own page on the same glass (no black panel over the page). The look's own pages (Looks,
 * accent, font, progress bar) stay open after a pick, so the change shows behind them. A setting's explanation is
 * behind its ⓘ.
 */
@Composable
fun TvSettingsPlace(nav: TvNav) {
    val c = LocalContainer.current
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val settings by c.settings.flow.collectAsState()
    val sing by TvSing.state.collectAsState()
    androidx.compose.runtime.LaunchedEffect(Unit) { TvSing.load(context) }
    var group by rememberSaveable { mutableIntStateOf(0) }
    // The open choice page: its row in the current group.
    var sub by remember { mutableStateOf<Int?>(null) }
    var lastRow by remember { mutableStateOf<Int?>(null) }
    var info by remember { mutableStateOf<TvSetting?>(null) }
    var pickingLyricsStyle by remember { mutableStateOf(false) }
    remember { TvPlayerLayout.load(context); true }
    val playerMine by TvPlayerLayout.mine.collectAsState()
    val background by TvPlayerLayout.background.collectAsState()
    val myLooks by c.looks.mine.collectAsState()
    val lookId by c.looks.currentId.collectAsState()
    val say: (String) -> Unit = { Toast.makeText(context, it, Toast.LENGTH_LONG).show() }
    // For an answer that may come after Settings has closed.
    val app = context.applicationContext
    val sayLater: (String) -> Unit = { Toast.makeText(app, it, Toast.LENGTH_LONG).show() }
    // A font file picked with Android's file picker (where the TV has one): for the main font, or another language.
    var pickingLanguage by remember { mutableStateOf(false) }
    var fontVersion by remember { mutableIntStateOf(0) }
    val pickFont = androidx.activity.compose.rememberLauncherForActivityResult(androidx.activity.result.contract.ActivityResultContracts.OpenDocument()) { uri ->
        if (uri != null) { TvFontImport.import(context, uri, language = pickingLanguage); fontVersion++ }
    }
    val chooseFont: (Boolean) -> Unit = { language ->
        pickingLanguage = language
        try { pickFont.launch(TvFontImport.FONT_TYPES) }
        catch (e: android.content.ActivityNotFoundException) { say(TV_NO_PICKER) }
    }
    val languageFonts = remember(fontVersion, settings.fontStamp) { com.prism.music.ui.theme.AppFonts.languageFonts() }
    fun percent(v: Float) = tr(R.string.tv_percent, (v * 100).toInt())
    // #535: what the caches hold, read off the main thread (again after a clear).
    var cacheVersion by remember { mutableIntStateOf(0) }
    val cacheBytes by androidx.compose.runtime.produceState<Long?>(null, cacheVersion) {
        value = kotlinx.coroutines.withContext(kotlinx.coroutines.Dispatchers.IO) { c.caches.bytes() }
    }
    fun flip(title: String, now: Boolean, info: String? = null, set: (Boolean) -> Unit) =
        TvSettingRow(TvSetting(title, on = now, info = info), TvSettingAction.Flip(set, now))
    fun choose(title: String, value: String?, options: List<Pair<String, () -> Unit>>, info: String? = null, stay: Boolean = false, chosen: Int = -1, dots: List<Color?>? = null, page: Boolean = false) =
        TvSettingRow(TvSetting(title, value, info = info), TvSettingAction.Choose(options, stay, chosen, dots, page))
    val importLook = TvSettingRow(
        TvSetting("Import look from phone", "Theme, colors, fonts, icons, progress bar and background", info = IMPORT_LOOK_HOW),
        TvSettingAction.Run { info = TvSetting("Import look from phone", info = IMPORT_LOOK_HOW) },
    )

    val groups: List<Pair<TvSettingGroup, List<TvSettingRow>>> = listOf(
        // ------------------------------------------------------------------ Account
        TvSettingGroup(tr(R.string.account), PrismIcons.Person, emptyList()) to buildList {
            if (settings.isLoggedIn) add(TvSettingRow(TvSetting(tr(R.string.tv_signed_in_as, settings.accountName.ifBlank { settings.accountEmail }), settings.accountEmail.takeIf { it.isNotBlank() }), TvSettingAction.Run {}))
            // Not signed in: OK signs in with the phone (it isn't a row that does nothing).
            else add(TvSettingRow(TvSetting(tr(R.string.tv_not_signed_in), tr(R.string.tv_sign_in_with_phone)), TvSettingAction.Run { nav.go(TvRoute.Pair(signIn = true)) }))
            add(TvSettingRow(TvSetting(tr(R.string.tv_sign_in_with_phone)), TvSettingAction.Run { nav.go(TvRoute.Pair(signIn = true)) }))
            add(TvSettingRow(TvSetting(tr(R.string.tv_phone_as_remote)), TvSettingAction.Run { nav.go(TvRoute.Pair(signIn = false)) }))
            if (settings.isLoggedIn) add(choose(tr(R.string.sign_out), null, listOf(tr(R.string.sign_out) to { tvSignOut(c) })))
        },
        // ------------------------------------------------------------------ Look: for people without the phone, too
        TvSettingGroup("Look", PrismIcons.Palette, emptyList()) to buildList {
            val looks = BuiltInLooks.shown() + myLooks.filter { mine -> BuiltInLooks.all.none { it.id == mine.id } }
            val lookAt = looks.indexOfFirst { it.id == lookId }
            add(choose(
                tr(R.string.looks), looks.getOrNull(lookAt)?.name ?: tr(R.string.custom),
                looks.map { look ->
                    look.name to {
                        scope.launch {
                            c.looks.apply(look)
                            // A look's icons are drawn as Prism starts.
                            if (c.looks.iconsNeedRestart()) tvRestart(context)
                        }
                        Unit
                    }
                },
                info = "Looks set the theme, colors, font, icons and progress bar together. Pick one here, or send your own from your phone (Import look from phone).",
                stay = true, chosen = lookAt,
            ))
            // Accent: the song's cover, or one of the phone's swatches.
            val swatches = com.prism.music.ui.theme.AccentSwatches.map { it.toArgb() }
            val accentAt = when (settings.colorSource) {
                com.prism.music.data.prefs.ColorSource.ARTWORK -> 0
                else -> swatches.indexOf(settings.accent).let { if (it < 0) -1 else it + 1 }
            }
            add(choose(
                tr(R.string.accent_color),
                if (accentAt == 0) "From the song cover" else SWATCH_NAMES.getOrNull(accentAt - 1) ?: tr(R.string.custom),
                listOf("From the song cover" to { c.settings.setColorSource(com.prism.music.data.prefs.ColorSource.ARTWORK) }) +
                    swatches.mapIndexed { k, argb ->
                        SWATCH_NAMES.getOrElse(k) { "#%06X".format(argb and 0xFFFFFF) } to {
                            c.settings.setAccent(argb); c.settings.setColorSource(com.prism.music.data.prefs.ColorSource.CUSTOM)
                        }
                    },
                stay = true, chosen = accentAt,
                dots = listOf(null) + com.prism.music.ui.theme.AccentSwatches,
            ))
            // The highlights' light: Spectrum or White light (the phone's Color setting).
            add(choose(
                "Highlight colors", settings.lightStyle.label,
                com.prism.music.data.prefs.LightStyle.entries.map { l -> l.label to { c.settings.setLightStyle(l) } },
            ))
            add(choose(tr(R.string.text_size), percent(settings.textScale), SIZES.map { v -> percent(v) to { c.settings.setTextScale(v) } }, chosen = SIZES.indexOf(settings.textScale)))
            // Prism's fonts, your own file, or a file picked here.
            val ownFont = com.prism.music.ui.theme.AppFonts.customFile(com.prism.music.ui.theme.AppFonts.FontSlot.APP) != null
            val fonts = com.prism.music.data.prefs.FontChoice.entries.filter { it != com.prism.music.data.prefs.FontChoice.CUSTOM || ownFont }
            val fontName: (com.prism.music.data.prefs.FontChoice) -> String = { f ->
                if (f == com.prism.music.data.prefs.FontChoice.CUSTOM) settings.appFontName.ifBlank { tr(R.string.your_font_2) } else f.label
            }
            add(choose(
                tr(R.string.font), fontName(settings.fontChoice),
                fonts.map { f -> fontName(f) to { c.settings.setFontChoice(f) } } + ("Use a font file…" to { chooseFont(false) }),
                info = TV_FONT_HOW, stay = true, chosen = fonts.indexOf(settings.fontChoice),
            ))
            // Fonts for other languages' text (Bengali, Japanese, Hindi…): they draw what the main font can't, the first
            // in the list that can; added, moved up or taken away here.
            add(choose(
                "Fonts for other languages", languageFonts.joinToString(", ") { it.name }.ifEmpty { "None" },
                buildList {
                    add("Add a font file" to { chooseFont(true) })
                    languageFonts.forEachIndexed { i, f ->
                        if (i > 0) add("Move up: ${f.name}" to { TvFontImport.moveUp(context, f.id); fontVersion++ })
                        add("Remove: ${f.name}" to { TvFontImport.remove(context, f.id); fontVersion++ })
                    }
                },
                info = TV_FONT_HOW, stay = true,
            ))
            add(importLook)
        },
        // ------------------------------------------------------------------ Player
        TvSettingGroup(tr(R.string.player), PrismIcons.Play, emptyList()) to buildList {
            add(choose(
                "Player layout", if (playerMine) "Modern" else "Prism",
                listOf("Prism" to { TvPlayerLayout.set(context, false) }, "Modern" to { TvPlayerLayout.set(context, true) }),
                info = "Prism: the player as Prism comes. Modern: the cover on the left, lyrics or the queue on the right.",
                chosen = if (playerMine) 1 else 0, page = true,
            ))
            add(choose(
                "Background", background.label,
                TvPlayerLayout.Background.entries.map { b -> b.label to { TvPlayerLayout.setBackground(context, b) } },
                info = "Behind the Modern player: the song cover's colors, one color (your accent), or the plain theme background.",
                chosen = background.ordinal, page = true,
            ))
            val speedAt = MESH_SPEEDS.indices.minBy { kotlin.math.abs(MESH_SPEEDS[it].second - settings.meshSpeed) }
            add(choose(
                "Background movement", MESH_SPEEDS[speedAt].first,
                MESH_SPEEDS.map { (label, v) -> label to { c.settings.setMeshSpeed(v) } },
                info = "How fast the cover's colors drift behind the player.", chosen = speedAt, page = true,
            ))
            // How dark the background is behind the player and lyrics (1.8.1, Reddit); as it comes unless picked.
            add(choose(
                tr(R.string.tv_backdrop), tvBackdropLabel(settings.tv.backdropDim),
                TV_BACKDROP_DIMS.map { d -> tvBackdropLabel(d) to { c.settings.setTvBackdropDim(d) } },
                info = tr(R.string.tv_backdrop_info), stay = true, chosen = TV_BACKDROP_DIMS.indexOf(settings.tv.backdropDim),
            ))
            val bars = com.prism.music.data.prefs.ScrubberStyle.entries
            add(choose(
                "Progress bar style", settings.scrubberStyle.label,
                bars.map { b -> b.label to { c.settings.setScrubberStyle(b) } }, stay = true, chosen = bars.indexOf(settings.scrubberStyle),
            ))
            val barColors = com.prism.music.data.prefs.ScrubberColor.entries
            add(choose(
                "Progress bar color", settings.scrubberColor.label,
                barColors.map { b -> b.label to { c.settings.setScrubberColor(b) } }, stay = true, chosen = barColors.indexOf(settings.scrubberColor),
            ))
            add(flip(tr(R.string.best_part), settings.bestPartButton, "A button under the progress bar that jumps to the part most people play.") { c.settings.setBestPartButton(it) })
            add(flip("Quality label", settings.showQuality, "The sound quality under the progress bar (Opus, AAC…).") { c.settings.setShowQuality(it) })
            add(tvAmbientRow(settings, c.settings))
            add(choose(
                tr(R.string.tv_ambient_style),
                if (settings.tv.ambientBlack) tr(R.string.tv_ambient_black) else tr(R.string.tv_ambient_cover),
                listOf(tr(R.string.tv_ambient_cover) to { c.settings.setTvAmbientBlack(false) }, tr(R.string.tv_ambient_black) to { c.settings.setTvAmbientBlack(true) }),
                info = tr(R.string.tv_ambient_black_info), chosen = if (settings.tv.ambientBlack) 1 else 0,
            ))
        },
        // ------------------------------------------------------------------ Lyrics
        TvSettingGroup(tr(R.string.lyrics), PrismIcons.Lyrics, emptyList()) to buildList {
            // The phone's own lyrics style, with a live example of each (TvLyricsStyleChoice).
            add(TvSettingRow(TvSetting(tr(R.string.lyrics_style), settings.lyricsLook.style.label), TvSettingAction.Run { pickingLyricsStyle = true }))
            add(choose(tr(R.string.tv_lyrics_size), percent(settings.tv.lyricsScale), LYRICS_SIZES.map { v -> percent(v) to { c.settings.setTvLyricsScale(v) } }, chosen = LYRICS_SIZES.indexOf(settings.tv.lyricsScale)))
            add(flip(tr(R.string.glow), settings.lyricsLook.haloNow) { c.settings.setLyricsHalo(it) })
            add(flip(tr(R.string.shadow), settings.lyricsShadow) { c.settings.setLyricsShadow(it) })
            add(flip(tr(R.string.progress_line), settings.lyrics.progressLine, "A line under the sung line, filling as it's sung.") { c.settings.setLyricsProgressLine(it) })
            add(tvTranslateRow(settings, c.settings))
            val romanize = com.prism.music.data.prefs.RomanizeMode.entries
            add(choose(tr(R.string.romanize_lyrics), settings.romanize.label, romanize.map { m -> m.label to { c.settings.setRomanize(m) } }, chosen = romanize.indexOf(settings.romanize)))
            add(choose(
                tr(R.string.ls_offset), com.prism.music.ui.screens.settings.lyricsOffsetText(settings.behavior.lyricsOffsetMs),
                LYRICS_OFFSETS.map { ms -> com.prism.music.ui.screens.settings.lyricsOffsetText(ms) to { c.settings.setLyricsOffsetMs(ms) } },
                info = tr(R.string.ls_offset_info), chosen = LYRICS_OFFSETS.indexOf(settings.behavior.lyricsOffsetMs),
            ))
            add(choose(
                tr(R.string.lyrics_source), settings.lyricsSources.firstOrNull()?.label,
                settings.lyricsSources.map { s -> s.label to { c.settings.setLyricsOrder(listOf(s) + settings.lyrics.order.filter { it != s }) } },
                chosen = 0,
            ))
            add(TvSettingRow(
                TvSetting(tr(R.string.tv_sing_on_tv), sing.label(), info = tr(R.string.tv_sing_info)),
                // On the app's scope: leaving Settings doesn't cut the check short (it switches Sing back off itself).
                TvSettingAction.Run { c.scope.launch(kotlinx.coroutines.Dispatchers.Main) { sayLater(TvSing.check(c)) } },
            ))
        },
        // ------------------------------------------------------------------ Playback & sound
        TvSettingGroup(tr(R.string.playback_sound), PrismIcons.Equalizer, emptyList()) to buildList {
            add(flip(tr(R.string.autoplay), settings.autoplay, "When the queue ends, keep playing songs like it.") { c.settings.setAutoplay(it) })
            addAll(tvSoundRows(settings, c.settings))
            val explicit = com.prism.music.data.prefs.ExplicitContent.entries
            add(choose(tr(R.string.explicit_songs), settings.behavior.explicitContent.label, explicit.map { e -> e.label to { c.settings.setExplicitContent(e) } }, chosen = explicit.indexOf(settings.behavior.explicitContent)))
        },
        // ------------------------------------------------------------------ Home: its rows shown or hidden, in what order (TvHomeEditor)
        TvSettingGroup(tr(R.string.home), PrismIcons.Home, emptyList()) to listOf(
            TvSettingRow(
                TvSetting(tr(R.string.customize_home), TvHomeLayout.hiddenCount(settings.tv.homeLayout, settings.home.layout).takeIf { it > 0 }?.let { tr(R.string.tv_home_hidden_count, it) }),
                TvSettingAction.Run { nav.go(TvRoute.HomeEditor) },
            ),
        ),
        // ------------------------------------------------------------------ App
        TvSettingGroup(tr(R.string.root_app), PrismIcons.Settings, emptyList()) to buildList {
            add(choose(
                tr(R.string.language), AppLanguage.picked(context).takeIf { it.isNotBlank() }?.let(AppLanguage::nativeName) ?: tr(R.string.tv_language_tv),
                listOf(tr(R.string.tv_language_tv) to { AppLanguage.pick(context, AppLanguage.PHONE) }) + AppLanguage.available.map { tag -> AppLanguage.nativeName(tag) to { AppLanguage.pick(context, tag) } },
            ))
            add(flip(tr(R.string.performance_mode), settings.performanceMode, "Fewer moving effects, for slower TV boxes.") { c.settings.setPerformanceMode(it) })
            // #535: TV boxes have little room (8 GB); the caches can be emptied here, with OK on a confirmation.
            add(choose(
                tr(R.string.clear_cache), cacheBytes?.let { tr(R.string.using, com.prism.music.data.AppCaches.size(it)) },
                listOf(
                    tr(R.string.clear_cache) to {
                        c.scope.launch {
                            val freed = kotlinx.coroutines.withContext(kotlinx.coroutines.Dispatchers.IO) { c.caches.clear() }
                            kotlinx.coroutines.withContext(kotlinx.coroutines.Dispatchers.Main) {
                                sayLater(tr(R.string.cache_cleared, com.prism.music.data.AppCaches.size(freed)))
                                cacheVersion++
                            }
                        }
                        Unit
                    },
                ),
                info = tr(R.string.clear_cache_info),
            ))
            add(TvSettingRow(TvSetting(tr(R.string.check_for_updates)), TvSettingAction.Run { scope.launch { say(runCatching { c.updates.checkNow()?.let { tr(R.string.tv_update_ready, it) } ?: tr(R.string.you_re_up_to_date) }.getOrElse { it.message ?: tr(R.string.you_re_up_to_date) }) } }))
            add(TvSettingRow(TvSetting(tr(R.string.tv_version, BuildConfig.VERSION_NAME)), TvSettingAction.Run {}))
        },
    )
    val rows = groups.getOrNull(group)?.second.orEmpty()
    // What a choice has in use: its own index, else the one whose label is the row's value.
    fun TvSettingRow.chosen(a: TvSettingAction.Choose): Int =
        a.chosen.takeIf { it >= 0 } ?: a.options.indexOfFirst { it.first == setting.value }
    val open = sub?.let { i -> rows.getOrNull(i)?.let { r -> (r.action as? TvSettingAction.Choose)?.let { r to it } } }
    Box(Modifier.fillMaxSize()) {
        TvSettingsScreen(
            groups.map { (g, r) ->
                g.copy(settings = r.map { row ->
                    val a = row.action
                    if (a is TvSettingAction.Choose && a.inRow()) row.setting.copy(choices = a.options.map { it.first }, chosen = row.chosen(a)) else row.setting
                })
            },
            group, { group = it; sub = null; lastRow = null },
            onSetting = { i ->
                lastRow = i
                when (val a = rows.getOrNull(i)?.action) {
                    is TvSettingAction.Flip -> a.set(!a.now)
                    is TvSettingAction.Choose -> if (!a.inRow()) sub = i
                    is TvSettingAction.Run -> a.run()
                    null -> Unit
                }
            },
            onInfo = { i -> info = rows.getOrNull(i)?.setting },
            focusedSetting = lastRow,
            onChip = { i, j ->
                lastRow = i
                (rows.getOrNull(i)?.action as? TvSettingAction.Choose)?.options?.getOrNull(j)?.second?.invoke()
            },
            subPage = open?.let { (row, a) ->
                {
                    val close = { sub = null }
                    BackHandler { close() }
                    TvPanelBox(LocalTvScreen.current + "/choice/$group/${sub}") {
                        TvSettingSubPage(
                            row.setting.title, a.options.map { it.first }, row.chosen(a),
                            onPick = { k -> a.options.getOrNull(k)?.second?.invoke(); if (!a.stay) close() },
                            onBack = close,
                            dots = a.dots,
                        )
                    }
                }
            },
        )
        if (pickingLyricsStyle) {
            BackHandler { pickingLyricsStyle = false }
            // As the phone's "Start from": the style with its own parts (motion, glow, weight).
            TvPanelBox(LocalTvScreen.current + "/lyricsstyle") {
                TvLyricsStyleChoice(settings.lyricsLook.style) { c.settings.setLyricsStartFrom(it); pickingLyricsStyle = false }
            }
        }
        info?.let { s ->
            BackHandler { info = null }
            Box(Modifier.fillMaxSize().background(tvThemeScrim(0.7f)), contentAlignment = Alignment.Center) {
                TvPanelBox(LocalTvScreen.current + "/info") {
                    TvInfoCard(
                        s.title, s.info.orEmpty(),
                        // No click highlight: it drew a square over the card's rounded corners.
                        Modifier.align(Alignment.Center).tvItem("$TAG_SETTINGS/infoclose", entry = true)
                            .clickable(remember { androidx.compose.foundation.interaction.MutableInteractionSource() }, indication = null) { info = null },
                    )
                }
            }
        }
    }
}

/** Fonts on the TV: the two ways in. */
private const val TV_FONT_HOW =
    "Send a .ttf or .otf font to this TV with LocalSend, open it on the TV and choose Prism Dev: it asks whether it's " +
        "your main font or a font for another language.\n\nOr pick the file here (on TVs that have Android's file picker).\n\n" +
        "Fonts for other languages (Bengali, Japanese, Hindi…) draw the text your main font can't: song titles, artists " +
        "and lyrics. When two can draw the same text (Chinese and Japanese), the higher one in the list is used. " +
        "Android 10 or newer."

/** Said when this TV has no file picker. */
private const val TV_NO_PICKER =
    "This TV has no file picker. Send the font with LocalSend, open it on the TV and choose Prism Dev."

/** How to send the phone's look here (the phone starts it; the TV can't ask for it). */
private const val IMPORT_LOOK_HOW =
    "On your phone, open Prism and play something. In the player, tap the speaker button, and under Prism devices " +
        "choose this TV. In the remote that opens, tap \"Send my look\".\n\n" +
        "Everything comes over: theme, colors, built-in fonts, icon style, the progress bar's style and color, and how " +
        "the background moves. If the icons change, Prism restarts by itself to show them.\n\n" +
        "A font you imported yourself on the phone can't be sent."

/** Starts Prism again (a Look's icons are drawn as Prism starts). */
internal fun tvRestart(context: android.content.Context) {
    val launch = context.packageManager.getLeanbackLaunchIntentForPackage(context.packageName)
        ?: context.packageManager.getLaunchIntentForPackage(context.packageName) ?: return
    context.startActivity(android.content.Intent.makeRestartActivityTask(launch.component).addFlags(android.content.Intent.FLAG_ACTIVITY_NEW_TASK))
    Runtime.getRuntime().exit(0)
}

/** A panel's own focus memory (a screen key of its own). */
@Composable
private fun TvPanelBox(screen: String, content: @Composable androidx.compose.foundation.layout.BoxScope.() -> Unit) {
    val memory = LocalTvFocusMemory.current
    remember(screen) { memory.opening(screen); true }
    // Focus stays in the panel (Settings' rows behind it can't be reached and pressed unseen).
    androidx.compose.runtime.CompositionLocalProvider(LocalTvScreen provides screen) { Box(Modifier.fillMaxSize().tvHoldsFocus(), content = content) }
}

