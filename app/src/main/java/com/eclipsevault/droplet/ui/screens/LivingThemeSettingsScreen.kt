package com.eclipsevault.droplet.ui.screens

import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.background
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.Saver
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.eclipsevault.droplet.ui.theme.*

private val appearanceSaver = Saver<LivingAppearance, String>(
    save = { LivingAppearance.encode(it) }, restore = { LivingAppearance.decode(it) }
)

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun LivingThemeSettingsScreen(
    saved: LivingAppearance,
    themeMode: AppThemeMode,
    dynamicColor: Boolean,
    onApply: (LivingAppearance) -> Unit,
    onBack: () -> Unit
) {
    var draft by rememberSaveable(saved, stateSaver = appearanceSaver) { mutableStateOf(saved) }
    Scaffold(topBar = {
        TopAppBar(title = { Text("Living Theme") }, navigationIcon = {
            IconButton(onClick = onBack) { Icon(Icons.AutoMirrored.Filled.ArrowBack, "Cancel") }
        }, actions = {
            FilledTonalButton(onClick = { onApply(draft.validated()) }, enabled = draft != saved) { Text("Apply") }
        })
    }) { padding ->
        LazyColumn(Modifier.fillMaxSize().padding(padding),
            contentPadding = PaddingValues(16.dp), verticalArrangement = Arrangement.spacedBy(14.dp)) {
            item {
                OneUiSectionCard {
                    OneUiSwitchRow("Enable Living Theme", "Use your selected palette and scene",
                        checked = draft.enabled, onCheckedChange = { draft = draft.copy(enabled = it) })
                }
            }
            item {
                LivingEditorSection("Choose a scene") {
                    Row(Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(9.dp)) {
                        LivingScene.entries.forEach { scene ->
                            val selected = draft.enabled && draft.scene == scene
                            Surface(
                                onClick = {
                                    draft = draft.copy(enabled = true, sceneId = scene.id, paletteId = scene.id,
                                        wallpaper = LivingWallpaper.LIVE)
                                },
                                shape = RoundedCornerShape(15.dp),
                                color = if (selected) MaterialTheme.colorScheme.secondaryContainer else MaterialTheme.colorScheme.surfaceContainer,
                                contentColor = if (selected) MaterialTheme.colorScheme.onSecondaryContainer else MaterialTheme.colorScheme.onSurface
                            ) {
                                Column(Modifier.width(125.dp).padding(8.dp), verticalArrangement = Arrangement.spacedBy(5.dp)) {
                                    Box(Modifier.fillMaxWidth().height(44.dp).clip(RoundedCornerShape(10.dp))
                                        .background(Brush.linearGradient(listOf(scene.night, scene.secondary, scene.primary))))
                                    Text(scene.label, style = MaterialTheme.typography.labelLarge)
                                    if (selected) Text("Previewing", style = MaterialTheme.typography.labelSmall)
                                }
                            }
                        }
                    }
                }
            }
            item {
                DropletTheme(themeMode, dynamicColor, draft) {
                    LivingThemeHost(draft, wallpaperVisible = true, preview = true,
                        modifier = Modifier.fillMaxWidth().heightIn(min = 213.dp).clip(RoundedCornerShape(22.dp))) {
                        Column(Modifier.padding(start = 16.dp, top = 15.dp, end = 16.dp, bottom = 31.dp),
                            verticalArrangement = Arrangement.spacedBy(9.dp)) {
                            Text(if (draft.enabled) "${draft.scene.label} preview" else "Standard theme preview",
                                style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold)
                            val surface = MaterialTheme.colorScheme.surfaceContainer
                            Surface(shape = RoundedCornerShape(16.dp), color = livingSurfaceColor(surface),
                                contentColor = MaterialTheme.colorScheme.onSurface) {
                                Column(Modifier.fillMaxWidth().livingSurfaceArt(
                                    LivingRole.CARD, surface, TorrentArtwork.DOWNLOADING, downloadRate = 8_808_038
                                ).padding(12.dp),
                                    verticalArrangement = Arrangement.spacedBy(7.dp)) {
                                    Text("Active transfer", style = MaterialTheme.typography.titleSmall)
                                    LinearProgressIndicator(progress = { .62f }, modifier = Modifier.fillMaxWidth())
                                    Text("62% complete  ·  8.4 MiB/s", style = MaterialTheme.typography.labelMedium)
                                }
                            }
                            Surface(shape = RoundedCornerShape(16.dp), color = livingSurfaceColor(surface),
                                contentColor = MaterialTheme.colorScheme.onSurface) {
                                Text("Queue · 2 active", Modifier.fillMaxWidth().livingSurfaceArt(LivingRole.PANEL, surface).padding(10.dp),
                                    style = MaterialTheme.typography.labelLarge)
                            }
                        }
                    }
                }
            }
            if (draft.enabled) {
                item {
                    LivingEditorSection("Scene & palette") {
                        LivingChoices("Wallpaper", LivingWallpaper.entries, draft.wallpaper, { it.label }) { draft = draft.copy(wallpaper = it) }
                        LivingChoices("Palette", LivingScene.entries, draft.palette, { it.label }) { draft = draft.copy(paletteId = it.id) }
                        TextButton(onClick = { draft = draft.copy(paletteId = draft.scene.id) }) { Text("Match palette to scene") }
                    }
                }
                item {
                    LivingEditorSection("Readability") {
                        LivingSlider("Wallpaper brightness", draft.brightness) { draft = draft.copy(brightness = it) }
                        LivingSlider("Wallpaper shading", draft.shading) { draft = draft.copy(shading = it) }
                        LivingChoices("Surface finish", LivingSurface.entries, draft.surface, { it.label }) { draft = draft.copy(surface = it) }
                        LivingSwitch("Enhanced contrast", draft.highContrast) { draft = draft.copy(highContrast = it) }
                    }
                }
                item {
                    LivingEditorSection("Surface artwork") {
                        LivingChoices("Torrent cards", LivingArtwork.entries, draft.cards, { it.label }) { draft = draft.copy(cards = it) }
                        LivingChoices("Information panels", LivingArtwork.entries, draft.panels, { it.label }) { draft = draft.copy(panels = it) }
                        LivingSlider("Artwork strength", draft.artworkStrength) { draft = draft.copy(artworkStrength = it) }
                    }
                }
                item {
                    LivingEditorSection("Motion") {
                        LivingSwitch("No motion", draft.noMotion) { draft = draft.copy(noMotion = it) }
                        LivingSwitch("Adaptive battery and memory limits", draft.adaptive) { draft = draft.copy(adaptive = it) }
                        LivingChoices("Wallpaper frame cap", LivingQuality.entries, draft.quality, { it.label }) { draft = draft.copy(quality = it) }
                        LivingSlider("Travel", draft.travel) { draft = draft.copy(travel = it) }
                        val override = draft.overrides[draft.scene.id]
                        LivingSwitch("Use individual settings for " + draft.scene.label, override != null) { enabled ->
                            draft = draft.copy(overrides = if (enabled) draft.overrides + (draft.scene.id to draft.motion)
                                else draft.overrides - draft.scene.id)
                        }
                        val motion = override ?: draft.motion
                        fun update(value: LivingMotion) {
                            draft = if (draft.scene.id in draft.overrides) draft.copy(overrides = draft.overrides + (draft.scene.id to value))
                                else draft.copy(motion = value)
                        }
                        Row(horizontalArrangement = Arrangement.spacedBy(2.dp)) {
                            TextButton(onClick = { update(motion.copy(speed = .65f, intensity = .28f, frequency = .15f)) }) { Text("Subtle") }
                            TextButton(onClick = { update(motion.copy(speed = 1f, intensity = .55f, frequency = .40f)) }) { Text("Balanced") }
                            TextButton(onClick = { update(motion.copy(speed = 1.20f, intensity = .85f, frequency = .70f)) }) { Text("Expressive") }
                        }
                        LivingSlider("Speed", motion.speed, .35f..1.80f) { update(motion.copy(speed = it)) }
                        LivingSlider("Intensity", motion.intensity) { update(motion.copy(intensity = it)) }
                        LivingSlider("Accent frequency", motion.frequency) { update(motion.copy(frequency = it)) }
                        LivingSwitch("Currents", motion.currents) { update(motion.copy(currents = it)) }
                        LivingSwitch("Atmosphere", motion.atmosphere) { update(motion.copy(atmosphere = it)) }
                        LivingSwitch("Light and reflections", motion.highlights) { update(motion.copy(highlights = it)) }
                    }
                }
                item {
                    TextButton(onClick = { draft = LivingAppearance(enabled = true) }) { Text("Reset theme settings") }
                }
            }
        }
    }
}

@Composable
private fun LivingEditorSection(title: String, content: @Composable ColumnScope.() -> Unit) {
    OneUiSectionCard {
        Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(9.dp)) {
            Text(title, style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold)
            content()
        }
    }
}

@Composable
private fun <T> LivingChoices(title: String, choices: List<T>, selected: T, label: (T) -> String, select: (T) -> Unit) {
    Text(title, style = MaterialTheme.typography.labelLarge)
    Row(Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(7.dp)) {
        choices.forEach { choice -> FilterChip(choice == selected, { select(choice) }, { Text(label(choice)) }) }
    }
}

@Composable
private fun LivingSlider(title: String, value: Float, range: ClosedFloatingPointRange<Float> = 0f..1f, change: (Float) -> Unit) {
    Text(title + " · " + (value * 100).toInt() + "%", style = MaterialTheme.typography.labelLarge)
    Slider(value, change, valueRange = range)
}

@Composable
private fun LivingSwitch(title: String, checked: Boolean, change: (Boolean) -> Unit) {
    OneUiSwitchRow(title = title, checked = checked, onCheckedChange = change)
}
