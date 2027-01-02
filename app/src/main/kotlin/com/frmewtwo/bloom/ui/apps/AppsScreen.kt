package com.frmewtwo.bloom.ui.apps

import android.content.pm.ApplicationInfo
import android.content.pm.PackageManager
import android.graphics.drawable.Drawable
import android.os.Build
import androidx.compose.animation.animateContentSize
import androidx.compose.animation.core.snap
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Image
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.asPaddingValues
import androidx.compose.foundation.layout.displayCutout
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBars
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBars
import androidx.compose.foundation.layout.union
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Edit
import androidx.compose.material.icons.rounded.Search
import androidx.compose.material.icons.rounded.Visibility
import androidx.compose.material.icons.rounded.VisibilityOff
import androidx.compose.material3.Button
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.core.graphics.drawable.toBitmap
import com.frmewtwo.bloom.brand.BloomPresence
import com.frmewtwo.bloom.data.db.AppOverrideEntity
import com.frmewtwo.bloom.discord.ActivityVerb
import com.frmewtwo.bloom.discord.StatusDisplayMode
import com.frmewtwo.bloom.engine.Categorizer
import com.frmewtwo.bloom.ui.components.BloomHeader
import com.frmewtwo.bloom.ui.components.SegmentedSectionLabel
import com.frmewtwo.bloom.ui.theme.BloomMotion
import com.frmewtwo.bloom.ui.theme.BloomShapeTokens
import com.frmewtwo.bloom.ui.theme.BloomSpacing
import com.frmewtwo.bloom.ui.theme.LocalBloomSemanticColors
import com.frmewtwo.bloom.ui.theme.rememberBloomHaptics
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

enum class AppFilter(val label: String) {
    ALL("All"),
    GAMES("Games"),
    MEDIA("Media"),
    SIDELOADED("Sideloaded"),
    HIDDEN("Hidden"),
}

data class InstalledAppItem(
    val packageName: String,
    val label: String,
    val icon: Drawable?,
    val autoVerb: ActivityVerb,
    val isGame: Boolean,
    val isMedia: Boolean,
    val isSideloaded: Boolean,
)

@Composable
fun AppsScreen(
    connectionState: BloomPresence,
    overrides: Map<String, AppOverrideEntity>,
    onUpsertOverride: (AppOverrideEntity) -> Unit,
    modifier: Modifier = Modifier,
) {
    val context = LocalContext.current
    val haptics = rememberBloomHaptics()
    var apps by remember { mutableStateOf<List<InstalledAppItem>>(emptyList()) }
    var filter by remember { mutableStateOf(AppFilter.ALL) }
    var query by remember { mutableStateOf("") }
    var editingApp by remember { mutableStateOf<InstalledAppItem?>(null) }

    LaunchedEffect(Unit) {
        apps = withContext(Dispatchers.IO) {
            val pm = context.packageManager
            val installed = pm.getInstalledApplications(PackageManager.GET_META_DATA)
            installed.mapNotNull { info ->
                if (info.packageName == context.packageName) return@mapNotNull null
                val launchable = pm.getLaunchIntentForPackage(info.packageName) != null
                if (!launchable && (info.flags and ApplicationInfo.FLAG_SYSTEM) != 0) return@mapNotNull null
                val label = runCatching { pm.getApplicationLabel(info).toString() }.getOrDefault(info.packageName)
                val icon = runCatching { pm.getApplicationIcon(info) }.getOrNull()
                val verb = Categorizer.categorizeApp(info)
                val isGame = (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O && info.category == ApplicationInfo.CATEGORY_GAME) ||
                    @Suppress("DEPRECATION") ((info.flags and ApplicationInfo.FLAG_IS_GAME) != 0)
                val isMedia = verb == ActivityVerb.LISTENING || verb == ActivityVerb.WATCHING
                val installer = runCatching {
                    if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
                        pm.getInstallSourceInfo(info.packageName).installingPackageName
                    } else {
                        @Suppress("DEPRECATION")
                        pm.getInstallerPackageName(info.packageName)
                    }
                }.getOrNull()
                val isSideloaded = installer != "com.android.vending" && (info.flags and ApplicationInfo.FLAG_SYSTEM) == 0
                InstalledAppItem(
                    packageName = info.packageName,
                    label = label,
                    icon = icon,
                    autoVerb = verb,
                    isGame = isGame,
                    isMedia = isMedia,
                    isSideloaded = isSideloaded,
                )
            }.sortedBy { it.label.lowercase() }
        }
    }

    val filtered = remember(apps, overrides, filter, query) {
        apps.filter { app ->
            val ov = overrides[app.packageName]
            val matchesQuery = query.isBlank() ||
                app.label.contains(query, ignoreCase = true) ||
                app.packageName.contains(query, ignoreCase = true)
            val matchesFilter = when (filter) {
                AppFilter.ALL -> true
                AppFilter.GAMES -> app.isGame
                AppFilter.MEDIA -> app.isMedia
                AppFilter.SIDELOADED -> app.isSideloaded
                AppFilter.HIDDEN -> ov?.hidden == true
            }
            matchesQuery && matchesFilter
        }
    }

    val enabledApps = remember(filtered, overrides) { filtered.filter { overrides[it.packageName]?.hidden != true } }
    val disabledApps = remember(filtered, overrides) { filtered.filter { overrides[it.packageName]?.hidden == true } }

    val reducedMotion = com.frmewtwo.bloom.ui.theme.rememberReducedMotion()
    val statusBarTop = WindowInsets.statusBars.union(WindowInsets.displayCutout).asPaddingValues().calculateTopPadding()
    val navBarBottom = WindowInsets.navigationBars.asPaddingValues().calculateBottomPadding()

    Column(modifier = modifier.fillMaxSize()) {
        Column(
            modifier = Modifier
                .padding(
                    start = BloomSpacing.ScreenHorizontal,
                    end = BloomSpacing.ScreenHorizontal,
                    top = statusBarTop + BloomSpacing.sm,
                ),
            verticalArrangement = Arrangement.spacedBy(BloomSpacing.xs),
        ) {
            BloomHeader(
                connectionState = connectionState,
                subtitle = "Per-app verbs, overrides & visibility",
            )
            OutlinedTextField(
                value = query,
                onValueChange = { query = it },
                leadingIcon = { Icon(Icons.Rounded.Search, contentDescription = null, modifier = Modifier.size(18.dp)) },
                placeholder = { Text("Search installed apps") },
                singleLine = true,
                shape = CircleShape,
                modifier = Modifier.fillMaxWidth(),
            )
            LazyRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                items(AppFilter.entries) { item ->
                    FilterChip(
                        selected = filter == item,
                        onClick = {
                            haptics.tick()
                            filter = item
                        },
                        label = { Text(item.label, style = MaterialTheme.typography.labelMedium) },
                        shape = CircleShape,
                    )
                }
            }
        }

        Spacer(Modifier.height(BloomSpacing.xs))

        LazyColumn(
            contentPadding = PaddingValues(
                start = BloomSpacing.ScreenHorizontal,
                end = BloomSpacing.ScreenHorizontal,
                bottom = navBarBottom + BloomSpacing.NavBottomClearance,
            ),
            verticalArrangement = Arrangement.spacedBy(BloomSpacing.SegmentedGap),
            modifier = Modifier.animateContentSize(
                animationSpec = if (reducedMotion) snap() else BloomMotion.spatialSpring(),
            ),
        ) {
            if (enabledApps.isNotEmpty() && filter != AppFilter.HIDDEN) {
                item(key = "hdr_enabled") {
                    SegmentedSectionLabel(
                        text = "Enabled (${enabledApps.size})",
                        modifier = Modifier.padding(top = 4.dp, bottom = 2.dp),
                    )
                }
                itemsIndexed(enabledApps, key = { _, it -> "en_${it.packageName}" }) { idx, app ->
                    val ov = overrides[app.packageName]
                    AppRow(
                        item = app,
                        override = ov,
                        index = idx,
                        count = enabledApps.size,
                        onToggleHidden = {
                            haptics.tick()
                            onUpsertOverride(
                                (ov ?: AppOverrideEntity(packageName = app.packageName)).copy(
                                    hidden = true,
                                ),
                            )
                        },
                        onEdit = { editingApp = app },
                    )
                }
            }

            if (disabledApps.isNotEmpty()) {
                item(key = "hdr_disabled") {
                    SegmentedSectionLabel(
                        text = "Hidden (${disabledApps.size})",
                        modifier = Modifier.padding(top = 12.dp, bottom = 2.dp),
                    )
                }
                itemsIndexed(disabledApps, key = { _, it -> "dis_${it.packageName}" }) { idx, app ->
                    val ov = overrides[app.packageName]
                    AppRow(
                        item = app,
                        override = ov,
                        index = idx,
                        count = disabledApps.size,
                        onToggleHidden = {
                            haptics.tick()
                            onUpsertOverride(
                                (ov ?: AppOverrideEntity(packageName = app.packageName)).copy(
                                    hidden = false,
                                ),
                            )
                        },
                        onEdit = { editingApp = app },
                    )
                }
            }
        }
    }

    editingApp?.let { app ->
        val existing = overrides[app.packageName]
        AppOverrideBottomSheet(
            app = app,
            existing = existing,
            onDismiss = { editingApp = null },
            onSave = { updated ->
                onUpsertOverride(updated)
                editingApp = null
            },
        )
    }
}

@Composable
private fun AppRow(
    item: InstalledAppItem,
    override: AppOverrideEntity?,
    index: Int,
    count: Int,
    onToggleHidden: () -> Unit,
    onEdit: () -> Unit,
) {
    val sem = LocalBloomSemanticColors.current
    val iconBitmap = remember(item.packageName) {
        runCatching { item.icon?.toBitmap(96, 96)?.asImageBitmap() }.getOrNull()
    }
    val verb = override?.verbOverride?.takeIf { !it.equals("Auto", ignoreCase = true) }
        ?.let { ActivityVerb.fromLabel(it) } ?: item.autoVerb
    val shape = BloomShapeTokens.segmentedItemShape(index, count)

    val badgeContainer = when (verb) {
        ActivityVerb.LISTENING, ActivityVerb.WATCHING -> sem.mediaContainer
        ActivityVerb.PLAYING -> sem.connectedContainer
        else -> MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.7f)
    }
    val badgeFg = when (verb) {
        ActivityVerb.LISTENING, ActivityVerb.WATCHING -> sem.media
        ActivityVerb.PLAYING -> sem.connected
        else -> MaterialTheme.colorScheme.primary
    }

    Surface(
        color = MaterialTheme.colorScheme.surfaceContainer,
        contentColor = MaterialTheme.colorScheme.onSurface,
        shape = shape,
        border = BorderStroke(0.5.dp, sem.subtleBorder),
        modifier = Modifier
            .fillMaxWidth()
            .clip(shape)
            .clickable(onClick = onEdit),
    ) {
        Row(
            modifier = Modifier.padding(horizontal = 14.dp, vertical = 11.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            if (iconBitmap != null) {
                Image(
                    bitmap = iconBitmap,
                    contentDescription = item.label,
                    modifier = Modifier
                        .size(42.dp)
                        .clip(BloomShapeTokens.IconTile),
                )
            }
            Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(3.dp)) {
                Text(
                    text = override?.customName?.takeIf { it.isNotBlank() } ?: item.label,
                    style = MaterialTheme.typography.titleMedium,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                ) {
                    Surface(
                        color = badgeContainer,
                        contentColor = badgeFg,
                        shape = RoundedCornerShape(8.dp),
                    ) {
                        Text(
                            text = verb.label,
                            style = MaterialTheme.typography.labelSmall,
                            modifier = Modifier.padding(horizontal = 7.dp, vertical = 2.dp),
                        )
                    }
                    Text(
                        text = override?.customTitle?.takeIf { it.isNotBlank() } ?: item.packageName,
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                }
            }
            IconButton(onClick = onEdit, modifier = Modifier.size(40.dp)) {
                Icon(
                    Icons.Rounded.Edit,
                    contentDescription = "Customize app",
                    modifier = Modifier.size(18.dp),
                    tint = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
            IconButton(onClick = onToggleHidden, modifier = Modifier.size(40.dp)) {
                Icon(
                    imageVector = if (override?.hidden == true) Icons.Rounded.VisibilityOff else Icons.Rounded.Visibility,
                    contentDescription = if (override?.hidden == true) "Unhide" else "Hide",
                    modifier = Modifier.size(18.dp),
                    tint = if (override?.hidden == true) sem.mutedError else MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
        }
    }
}

@Composable
private fun AppOverrideBottomSheet(
    app: InstalledAppItem,
    existing: AppOverrideEntity?,
    onDismiss: () -> Unit,
    onSave: (AppOverrideEntity) -> Unit,
) {
    val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)
    var hidden by remember { mutableStateOf(existing?.hidden ?: false) }
    var privacyMode by remember { mutableStateOf(existing?.privacyMode ?: false) }
    var showArtwork by remember { mutableStateOf(existing?.showArtwork ?: true) }
    var showTimestamps by remember { mutableStateOf(existing?.showTimestamps ?: true) }
    var priority by remember { mutableStateOf(existing?.priority ?: 0) }
    var verbChoice by remember { mutableStateOf(existing?.verbOverride ?: "Auto") }
    var displayChoice by remember { mutableStateOf(existing?.statusDisplayOverride) }
    var customName by remember { mutableStateOf(existing?.customName.orEmpty()) }
    var customTitle by remember { mutableStateOf(existing?.customTitle.orEmpty()) }
    var customDetails by remember { mutableStateOf(existing?.customDetails.orEmpty()) }
    var largeImg by remember { mutableStateOf(existing?.largeImageOverride.orEmpty()) }
    var smallImg by remember { mutableStateOf(existing?.smallImageOverride.orEmpty()) }

    ModalBottomSheet(
        onDismissRequest = onDismiss,
        sheetState = sheetState,
        containerColor = MaterialTheme.colorScheme.surfaceContainerLow,
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .verticalScroll(rememberScrollState())
                .padding(horizontal = BloomSpacing.lg)
                .navigationBarsPadding()
                .padding(bottom = BloomSpacing.lg),
            verticalArrangement = Arrangement.spacedBy(BloomSpacing.sm),
        ) {
            Text(app.label, style = MaterialTheme.typography.headlineSmall)
            Text(
                text = "Templates: {app}, {title}, {artist}, {album}",
                style = MaterialTheme.typography.labelSmall,
                color = MaterialTheme.colorScheme.primary,
            )

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Text("Hide / Exclude app", style = MaterialTheme.typography.titleMedium)
                Switch(checked = hidden, onCheckedChange = { hidden = it })
            }
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Column(modifier = Modifier.weight(1f).padding(end = 8.dp)) {
                    Text("Privacy mode", style = MaterialTheme.typography.titleMedium)
                    Text("Hide titles, buttons & timestamps", style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                }
                Switch(checked = privacyMode, onCheckedChange = { privacyMode = it })
            }
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Text("Show artwork", style = MaterialTheme.typography.titleMedium)
                Switch(checked = showArtwork, onCheckedChange = { showArtwork = it })
            }
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Text("Show timestamps", style = MaterialTheme.typography.titleMedium)
                Switch(checked = showTimestamps, onCheckedChange = { showTimestamps = it })
            }

            Text("Priority / Pin", style = MaterialTheme.typography.titleSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
            LazyRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                val levels = listOf(0 to "Normal", 1 to "High", 2 to "Pinned")
                items(levels) { (value, label) ->
                    FilterChip(
                        selected = priority == value,
                        onClick = { priority = value },
                        label = { Text(label) },
                        shape = CircleShape,
                    )
                }
            }

            Text("Activity Type", style = MaterialTheme.typography.titleSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
            LazyRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                val options = listOf("Auto") + ActivityVerb.entries.map { it.label }
                items(options) { opt ->
                    FilterChip(
                        selected = verbChoice.equals(opt, ignoreCase = true),
                        onClick = { verbChoice = opt },
                        label = { Text(opt) },
                        shape = CircleShape,
                    )
                }
            }

            Text("Status Display Type", style = MaterialTheme.typography.titleSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
            LazyRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                item {
                    FilterChip(
                        selected = displayChoice == null,
                        onClick = { displayChoice = null },
                        label = { Text("Default") },
                        shape = CircleShape,
                    )
                }
                items(StatusDisplayMode.entries) { mode ->
                    FilterChip(
                        selected = displayChoice == mode.sdkValue,
                        onClick = { displayChoice = mode.sdkValue },
                        label = { Text(mode.label) },
                        shape = CircleShape,
                    )
                }
            }

            OutlinedTextField(value = customName, onValueChange = { customName = it.take(128) }, label = { Text("Custom Name") }, singleLine = true, shape = BloomShapeTokens.SmallControl, modifier = Modifier.fillMaxWidth())
            OutlinedTextField(value = customTitle, onValueChange = { customTitle = it.take(128) }, label = { Text("Custom Details / Title") }, singleLine = true, shape = BloomShapeTokens.SmallControl, modifier = Modifier.fillMaxWidth())
            OutlinedTextField(value = customDetails, onValueChange = { customDetails = it.take(128) }, label = { Text("Custom State / Subtitle") }, singleLine = true, shape = BloomShapeTokens.SmallControl, modifier = Modifier.fillMaxWidth())
            OutlinedTextField(value = largeImg, onValueChange = { largeImg = it.take(128) }, label = { Text("Large Image URL (≤128 https://)") }, singleLine = true, shape = BloomShapeTokens.SmallControl, modifier = Modifier.fillMaxWidth())
            OutlinedTextField(value = smallImg, onValueChange = { smallImg = it.take(128) }, label = { Text("Small Image URL (≤128 https://)") }, singleLine = true, shape = BloomShapeTokens.SmallControl, modifier = Modifier.fillMaxWidth())

            Button(
                onClick = {
                    onSave(
                        AppOverrideEntity(
                            packageName = app.packageName,
                            hidden = hidden,
                            customName = customName.trim().ifEmpty { null },
                            customTitle = customTitle.trim().ifEmpty { null },
                            customDetails = customDetails.trim().ifEmpty { null },
                            verbOverride = verbChoice,
                            statusDisplayOverride = displayChoice,
                            largeImageOverride = largeImg.trim().ifEmpty { null },
                            smallImageOverride = smallImg.trim().ifEmpty { null },
                            privacyMode = privacyMode,
                            showArtwork = showArtwork,
                            showTimestamps = showTimestamps,
                            priority = priority,
                        ),
                    )
                },
                shape = CircleShape,
                modifier = Modifier
                    .fillMaxWidth()
                    .height(50.dp),
            ) {
                Text("Save Override", style = MaterialTheme.typography.labelLarge)
            }
        }
    }
}
