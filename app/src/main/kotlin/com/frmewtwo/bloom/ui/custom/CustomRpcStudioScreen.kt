package com.frmewtwo.bloom.ui.custom

import android.net.Uri
import android.widget.Toast
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.rounded.BookmarkAdd
import androidx.compose.material.icons.rounded.Delete
import androidx.compose.material.icons.rounded.Image
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material3.Button
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import com.frmewtwo.bloom.artwork.BitmapProcessor
import com.frmewtwo.bloom.data.api.BloomApiClient
import com.frmewtwo.bloom.data.db.CustomPresetEntity
import com.frmewtwo.bloom.data.prefs.CustomRpcConfig
import com.frmewtwo.bloom.data.prefs.TimestampMode
import com.frmewtwo.bloom.discord.ActivityVerb
import com.frmewtwo.bloom.discord.StatusDisplayMode
import com.frmewtwo.bloom.ui.components.BloomSectionCard
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

@Composable
fun CustomRpcStudioScreen(
    initial: CustomRpcConfig,
    presets: List<CustomPresetEntity>,
    apiBaseUrl: String,
    apiKey: String,
    apiClient: BloomApiClient,
    onBack: () -> Unit,
    onSaveAndApply: (CustomRpcConfig) -> Unit,
    onSavePreset: (CustomPresetEntity) -> Unit,
    onDeletePreset: (String) -> Unit,
    modifier: Modifier = Modifier,
) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()

    var verb by remember(initial) { mutableStateOf(initial.verb) }
    var displayMode by remember(initial) { mutableStateOf(initial.statusDisplayMode) }
    var name by remember(initial) { mutableStateOf(initial.name) }
    var details by remember(initial) { mutableStateOf(initial.details) }
    var state by remember(initial) { mutableStateOf(initial.state) }
    var largeImage by remember(initial) { mutableStateOf(initial.largeImageUrl) }
    var largeText by remember(initial) { mutableStateOf(initial.largeText) }
    var smallImage by remember(initial) { mutableStateOf(initial.smallImageUrl) }
    var smallText by remember(initial) { mutableStateOf(initial.smallText) }
    var tsMode by remember(initial) { mutableStateOf(initial.timestampMode) }
    var customStart by remember(initial) { mutableStateOf(if (initial.customStartEpochSec > 0) initial.customStartEpochSec.toString() else "") }
    var customEnd by remember(initial) { mutableStateOf(if (initial.customEndEpochSec > 0) initial.customEndEpochSec.toString() else "") }
    var btn1Label by remember(initial) { mutableStateOf(initial.button1Label) }
    var btn1Url by remember(initial) { mutableStateOf(initial.button1Url) }
    var btn2Label by remember(initial) { mutableStateOf(initial.button2Label) }
    var btn2Url by remember(initial) { mutableStateOf(initial.button2Url) }
    var presetName by remember { mutableStateOf("") }
    var uploadingSlot by remember { mutableStateOf<String?>(null) }

    fun uploadPickedUri(uri: Uri, target: String) {
        scope.launch {
            uploadingSlot = target
            val uploadedUrl = withContext(Dispatchers.Default) {
                val bytes = BitmapProcessor.decodeUriToJpeg(context.contentResolver, uri) ?: return@withContext null
                apiClient.uploadImage(apiBaseUrl, bytes, "image/jpeg", apiKey)
            }
            uploadingSlot = null
            if (!uploadedUrl.isNullOrBlank()) {
                if (target == "large") largeImage = uploadedUrl else smallImage = uploadedUrl
                Toast.makeText(context, "Uploaded to bloom-api", Toast.LENGTH_SHORT).show()
            } else {
                Toast.makeText(context, "Upload failed", Toast.LENGTH_SHORT).show()
            }
        }
    }

    val largePicker = rememberLauncherForActivityResult(ActivityResultContracts.GetContent()) { uri ->
        if (uri != null) uploadPickedUri(uri, "large")
    }
    val smallPicker = rememberLauncherForActivityResult(ActivityResultContracts.GetContent()) { uri ->
        if (uri != null) uploadPickedUri(uri, "small")
    }

    fun currentConfig() = CustomRpcConfig(
        verb = verb,
        statusDisplayMode = displayMode,
        name = name.trim().take(128).ifEmpty { "Bloom" },
        details = details.trim().take(128),
        state = state.trim().take(128),
        largeImageUrl = largeImage.trim(),
        largeText = largeText.trim().take(128),
        smallImageUrl = smallImage.trim(),
        smallText = smallText.trim().take(128),
        timestampMode = tsMode,
        customStartEpochSec = customStart.toLongOrNull() ?: 0L,
        customEndEpochSec = customEnd.toLongOrNull() ?: 0L,
        button1Label = btn1Label.trim().take(32),
        button1Url = btn1Url.trim(),
        button2Label = btn2Label.trim().take(32),
        button2Url = btn2Url.trim(),
    )

    LazyColumn(
        modifier = modifier.fillMaxSize(),
        contentPadding = PaddingValues(start = 16.dp, end = 16.dp, top = 12.dp, bottom = 48.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        item {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(6.dp),
            ) {
                IconButton(onClick = onBack) {
                    Icon(Icons.AutoMirrored.Rounded.ArrowBack, contentDescription = "Back")
                }
                Column {
                    Text("Custom RPC Studio", style = MaterialTheme.typography.titleLarge)
                    Text(
                        "Buttons, artwork, tooltips, timestamps & presets",
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
            }
        }

        item {
            BloomSectionCard {
                Text("Presets", style = MaterialTheme.typography.titleMedium)
                if (presets.isNotEmpty()) {
                    LazyRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        items(presets, key = { it.name }) { preset ->
                            Surface(
                                color = MaterialTheme.colorScheme.surfaceContainerHigh,
                                contentColor = MaterialTheme.colorScheme.onSurface,
                                shape = CircleShape,
                                modifier = Modifier
                                    .clip(CircleShape)
                                    .clickable {
                                        verb = ActivityVerb.fromLabel(preset.verb)
                                        displayMode = StatusDisplayMode.fromSdkValue(preset.statusDisplayValue)
                                        name = preset.activityName
                                        details = preset.details
                                        state = preset.state
                                        largeImage = preset.largeImageUrl
                                        largeText = preset.largeText
                                        smallImage = preset.smallImageUrl
                                        smallText = preset.smallText
                                        tsMode = runCatching { TimestampMode.valueOf(preset.timestampMode) }.getOrDefault(TimestampMode.ELAPSED)
                                        customStart = if (preset.customStartEpochSec > 0) preset.customStartEpochSec.toString() else ""
                                        customEnd = if (preset.customEndEpochSec > 0) preset.customEndEpochSec.toString() else ""
                                        btn1Label = preset.button1Label
                                        btn1Url = preset.button1Url
                                        btn2Label = preset.button2Label
                                        btn2Url = preset.button2Url
                                        presetName = preset.name
                                    },
                            ) {
                                Row(
                                    verticalAlignment = Alignment.CenterVertically,
                                    modifier = Modifier.padding(start = 12.dp, end = 4.dp, top = 2.dp, bottom = 2.dp),
                                ) {
                                    Text(preset.name, style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.primary)
                                    IconButton(onClick = { onDeletePreset(preset.name) }, modifier = Modifier.size(28.dp)) {
                                        Icon(Icons.Rounded.Delete, contentDescription = "Delete preset", modifier = Modifier.size(16.dp), tint = MaterialTheme.colorScheme.onSurfaceVariant)
                                    }
                                }
                            }
                        }
                    }
                }
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    OutlinedTextField(
                        value = presetName,
                        onValueChange = { presetName = it },
                        label = { Text("Preset name") },
                        singleLine = true,
                        shape = RoundedCornerShape(12.dp),
                        modifier = Modifier.weight(1f),
                    )
                    Button(
                        onClick = {
                            val pn = presetName.trim()
                            if (pn.isEmpty()) return@Button
                            val cfg = currentConfig()
                            onSavePreset(
                                CustomPresetEntity(
                                    name = pn,
                                    verb = cfg.verb.label,
                                    statusDisplayValue = cfg.statusDisplayMode.sdkValue,
                                    activityName = cfg.name,
                                    details = cfg.details,
                                    state = cfg.state,
                                    largeImageUrl = cfg.largeImageUrl,
                                    largeText = cfg.largeText,
                                    smallImageUrl = cfg.smallImageUrl,
                                    smallText = cfg.smallText,
                                    timestampMode = cfg.timestampMode.name,
                                    customStartEpochSec = cfg.customStartEpochSec,
                                    customEndEpochSec = cfg.customEndEpochSec,
                                    button1Label = cfg.button1Label,
                                    button1Url = cfg.button1Url,
                                    button2Label = cfg.button2Label,
                                    button2Url = cfg.button2Url,
                                    updatedAtMs = System.currentTimeMillis(),
                                ),
                            )
                            Toast.makeText(context, "Saved '$pn'", Toast.LENGTH_SHORT).show()
                        },
                        shape = RoundedCornerShape(12.dp),
                    ) {
                        Icon(Icons.Rounded.BookmarkAdd, contentDescription = null, modifier = Modifier.size(18.dp))
                    }
                }
            }
        }

        item {
            BloomSectionCard {
                Text("Activity Type", style = MaterialTheme.typography.titleMedium)
                LazyRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    items(ActivityVerb.entries) { entry ->
                        FilterChip(
                            selected = verb == entry,
                            onClick = { verb = entry },
                            label = { Text(entry.label) },
                            shape = CircleShape,
                        )
                    }
                }
                Text("Status Display Type", style = MaterialTheme.typography.titleMedium)
                Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    StatusDisplayMode.entries.forEach { mode ->
                        FilterChip(
                            selected = displayMode == mode,
                            onClick = { displayMode = mode },
                            label = { Text(mode.label) },
                            shape = CircleShape,
                        )
                    }
                }
            }
        }

        item {
            BloomSectionCard {
                Text("Text", style = MaterialTheme.typography.titleMedium)
                CountedField(name, { name = it.take(128) }, "Name", 128)
                CountedField(details, { details = it.take(128) }, "Details", 128)
                CountedField(state, { state = it.take(128) }, "State", 128)
            }
        }

        item {
            BloomSectionCard {
                Text("Artwork (≤128 chars HTTPS)", style = MaterialTheme.typography.titleMedium)
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
                    OutlinedTextField(
                        value = largeImage,
                        onValueChange = { largeImage = it.take(128) },
                        label = { Text("Large Image URL (${largeImage.length}/128)") },
                        singleLine = true,
                        shape = RoundedCornerShape(12.dp),
                        modifier = Modifier.weight(1f),
                    )
                    OutlinedButton(onClick = { largePicker.launch("image/*") }, shape = RoundedCornerShape(12.dp)) {
                        Icon(Icons.Rounded.Image, contentDescription = "Pick large image", modifier = Modifier.size(18.dp))
                    }
                }
                CountedField(largeText, { largeText = it.take(128) }, "Large Image Tooltip", 128)
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
                    OutlinedTextField(
                        value = smallImage,
                        onValueChange = { smallImage = it.take(128) },
                        label = { Text("Small Image URL (${smallImage.length}/128)") },
                        singleLine = true,
                        shape = RoundedCornerShape(12.dp),
                        modifier = Modifier.weight(1f),
                    )
                    OutlinedButton(onClick = { smallPicker.launch("image/*") }, shape = RoundedCornerShape(12.dp)) {
                        Icon(Icons.Rounded.Image, contentDescription = "Pick small image", modifier = Modifier.size(18.dp))
                    }
                }
                CountedField(smallText, { smallText = it.take(128) }, "Small Image Tooltip", 128)
                if (uploadingSlot != null) {
                    Text("Uploading $uploadingSlot image as 256px JPEG…", style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.primary)
                }
            }
        }

        item {
            BloomSectionCard {
                Text("Timestamps", style = MaterialTheme.typography.titleMedium)
                Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    TimestampMode.entries.forEach { mode ->
                        FilterChip(
                            selected = tsMode == mode,
                            onClick = { tsMode = mode },
                            label = { Text(mode.label) },
                            shape = CircleShape,
                        )
                    }
                }
                if (tsMode == TimestampMode.CUSTOM) {
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        OutlinedTextField(
                            value = customStart,
                            onValueChange = { customStart = it.filter(Char::isDigit) },
                            label = { Text("Start (Unix sec)") },
                            singleLine = true,
                            shape = RoundedCornerShape(12.dp),
                            keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                            modifier = Modifier.weight(1f),
                        )
                        OutlinedTextField(
                            value = customEnd,
                            onValueChange = { customEnd = it.filter(Char::isDigit) },
                            label = { Text("End (Unix sec)") },
                            singleLine = true,
                            shape = RoundedCornerShape(12.dp),
                            keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                            modifier = Modifier.weight(1f),
                        )
                    }
                }
            }
        }

        item {
            BloomSectionCard {
                Text("Buttons (up to 2)", style = MaterialTheme.typography.titleMedium)
                Text(
                    "Discord hides buttons on your own self-view — test from a second account.",
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
                CountedField(btn1Label, { btn1Label = it.take(32) }, "Button 1 Label", 32)
                OutlinedTextField(value = btn1Url, onValueChange = { btn1Url = it }, label = { Text("Button 1 URL") }, singleLine = true, shape = RoundedCornerShape(12.dp), modifier = Modifier.fillMaxWidth())
                CountedField(btn2Label, { btn2Label = it.take(32) }, "Button 2 Label", 32)
                OutlinedTextField(value = btn2Url, onValueChange = { btn2Url = it }, label = { Text("Button 2 URL") }, singleLine = true, shape = RoundedCornerShape(12.dp), modifier = Modifier.fillMaxWidth())
            }
        }

        item {
            Button(
                onClick = { onSaveAndApply(currentConfig()) },
                shape = RoundedCornerShape(16.dp),
                modifier = Modifier.fillMaxWidth().height(48.dp),
            ) {
                Icon(Icons.Rounded.PlayArrow, contentDescription = null, modifier = Modifier.size(18.dp))
                Spacer(Modifier.size(8.dp))
                Text("Apply & Go Custom", style = MaterialTheme.typography.labelLarge)
            }
        }
    }
}

@Composable
private fun CountedField(
    value: String,
    onValueChange: (String) -> Unit,
    label: String,
    maxLen: Int,
) {
    OutlinedTextField(
        value = value,
        onValueChange = onValueChange,
        label = { Text("$label (${value.length}/$maxLen)") },
        singleLine = true,
        shape = RoundedCornerShape(12.dp),
        modifier = Modifier.fillMaxWidth(),
    )
}
