package com.example.ui.studio

import android.graphics.Bitmap
import android.widget.VideoView
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.PickVisualMediaRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.AutoAwesome
import androidx.compose.material.icons.filled.ContentCut
import androidx.compose.material.icons.filled.Download
import androidx.compose.material.icons.filled.Movie
import androidx.compose.material.icons.filled.Pause
import androidx.compose.material.icons.filled.PhotoLibrary
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.filled.Share
import androidx.compose.material3.AssistChip
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.RangeSlider
import androidx.compose.material3.SegmentedButton
import androidx.compose.material3.SegmentedButtonDefaults
import androidx.compose.material3.SingleChoiceSegmentedButtonRow
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.viewinterop.AndroidView
import com.example.ui.PhotoEditUiState
import com.example.ui.VideoDirectorUiState
import com.example.ui.VideoStudioState

private val photoPresets = listOf(
    "Golden Hour" to "Enhance with warm golden hour sunlight, soft glowing skin tones, and cozy atmospheric warmth.",
    "Bollywood Glow" to "Make it vibrant cinematic portrait lighting with rich colors, gentle bokeh, and joyful energy.",
    "Soft Pastel" to "Apply dreamy soft pastel colors with peaceful morning light and calm aesthetic.",
    "Vintage Film" to "Style as nostalgic 35mm analog film with warm tones and subtle grain.",
    "Cheerful Pop" to "Brighten the mood with crisp vivid colors and cheerful sunny contrast."
)

private val videoFilters = listOf("Original", "Warm Golden", "Soft Vintage", "Calm Cool", "Vibrant Joy")

@Composable
fun StudioScreen(
    sourcePhoto: Bitmap?,
    photoEditState: PhotoEditUiState,
    videoStudioState: VideoStudioState,
    onLoadPhoto: (android.net.Uri) -> Unit,
    onEditPhoto: (String) -> Unit,
    onSavePhoto: (Bitmap) -> Unit,
    onSharePhoto: (Bitmap) -> Unit,
    onLoadVideo: (android.net.Uri) -> Unit,
    onAnalyzeVideo: (String) -> Unit,
    onSelectVideoFilter: (String) -> Unit,
    onUpdateTrimRange: (Long, Long) -> Unit,
    onExportTrimmedVideo: () -> Unit,
    onShareExportedVideo: () -> Unit,
    modifier: Modifier = Modifier
) {
    var selectedTab by remember { mutableIntStateOf(0) }

    Column(
        modifier = modifier
            .fillMaxSize()
            .widthIn(max = 760.dp)
            .verticalScroll(rememberScrollState())
            .padding(16.dp),
        verticalArrangement = Arrangement.spacedBy(16.dp)
    ) {
        Text(
            text = "Anita Creative Studio",
            style = MaterialTheme.typography.headlineSmall
        )
        Text(
            text = "Apni photos ko AI se edit karein aur videos ke best moments trim karke save karein.",
            style = MaterialTheme.typography.bodyMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant
        )

        SingleChoiceSegmentedButtonRow(modifier = Modifier.fillMaxWidth()) {
            SegmentedButton(
                selected = selectedTab == 0,
                onClick = { selectedTab = 0 },
                shape = SegmentedButtonDefaults.itemShape(index = 0, count = 2),
                modifier = Modifier.testTag("studio_photo_tab")
            ) {
                Text("AI Photo Editor")
            }
            SegmentedButton(
                selected = selectedTab == 1,
                onClick = { selectedTab = 1 },
                shape = SegmentedButtonDefaults.itemShape(index = 1, count = 2),
                modifier = Modifier.testTag("studio_video_tab")
            ) {
                Text("Video Editor")
            }
        }

        if (selectedTab == 0) {
            PhotoEditorSection(
                sourcePhoto = sourcePhoto,
                photoEditState = photoEditState,
                onLoadPhoto = onLoadPhoto,
                onEditPhoto = onEditPhoto,
                onSavePhoto = onSavePhoto,
                onSharePhoto = onSharePhoto
            )
        } else {
            VideoEditorSection(
                state = videoStudioState,
                onLoadVideo = onLoadVideo,
                onAnalyzeVideo = onAnalyzeVideo,
                onSelectFilter = onSelectVideoFilter,
                onUpdateTrimRange = onUpdateTrimRange,
                onExportTrim = onExportTrimmedVideo,
                onShareVideo = onShareExportedVideo
            )
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun PhotoEditorSection(
    sourcePhoto: Bitmap?,
    photoEditState: PhotoEditUiState,
    onLoadPhoto: (android.net.Uri) -> Unit,
    onEditPhoto: (String) -> Unit,
    onSavePhoto: (Bitmap) -> Unit,
    onSharePhoto: (Bitmap) -> Unit
) {
    var editPrompt by remember { mutableStateOf("") }
    var showOriginal by remember { mutableStateOf(false) }

    val photoPicker = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.PickVisualMedia()
    ) { uri ->
        if (uri != null) onLoadPhoto(uri)
    }

    Button(
        onClick = {
            photoPicker.launch(
                PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly)
            )
        },
        shape = RoundedCornerShape(16.dp),
        modifier = Modifier
            .fillMaxWidth()
            .height(50.dp)
            .testTag("pick_photo_to_edit_button")
    ) {
        Icon(Icons.Filled.PhotoLibrary, contentDescription = null, modifier = Modifier.size(18.dp))
        Spacer(modifier = Modifier.width(8.dp))
        Text(if (sourcePhoto == null) "Choose Photo to Edit" else "Change Photo")
    }

    if (sourcePhoto != null) {
        val editedBmp = (photoEditState as? PhotoEditUiState.Success)?.editedBitmap
        val displayBmp = if (editedBmp != null && !showOriginal) editedBmp else sourcePhoto

        Card(
            colors = CardDefaults.cardColors(
                containerColor = MaterialTheme.colorScheme.surfaceContainerLow
            ),
            shape = RoundedCornerShape(22.dp),
            modifier = Modifier.fillMaxWidth()
        ) {
            Column(modifier = Modifier.padding(12.dp)) {
                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(290.dp)
                        .clip(RoundedCornerShape(18.dp)),
                    contentAlignment = Alignment.Center
                ) {
                    Image(
                        bitmap = displayBmp.asImageBitmap(),
                        contentDescription = "Photo editing preview",
                        modifier = Modifier.fillMaxSize(),
                        contentScale = ContentScale.Fit
                    )
                    if (photoEditState is PhotoEditUiState.Loading) {
                        Box(
                            modifier = Modifier
                                .fillMaxSize()
                                .background(Color.Black.copy(alpha = 0.45f)),
                            contentAlignment = Alignment.Center
                        ) {
                            Column(horizontalAlignment = Alignment.CenterHorizontally) {
                                CircularProgressIndicator(color = Color.White)
                                Spacer(modifier = Modifier.height(8.dp))
                                Text(
                                    text = "Anita is painting your edit (30-60s)...",
                                    color = Color.White,
                                    style = MaterialTheme.typography.bodySmall
                                )
                            }
                        }
                    }
                }

                if (editedBmp != null) {
                    Spacer(modifier = Modifier.height(10.dp))
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        FilterChip(
                            selected = !showOriginal,
                            onClick = { showOriginal = false },
                            label = { Text("Edited") }
                        )
                        FilterChip(
                            selected = showOriginal,
                            onClick = { showOriginal = true },
                            label = { Text("Original") }
                        )
                        Spacer(modifier = Modifier.weight(1f))
                        OutlinedButton(onClick = { onSavePhoto(editedBmp) }) {
                            Icon(Icons.Filled.Download, contentDescription = "Save photo", modifier = Modifier.size(18.dp))
                        }
                        OutlinedButton(onClick = { onSharePhoto(editedBmp) }) {
                            Icon(Icons.Filled.Share, contentDescription = "Share photo", modifier = Modifier.size(18.dp))
                        }
                    }
                }
            }
        }

        Text(
            text = "Quick Mood Presets",
            style = MaterialTheme.typography.titleSmall
        )
        FlowRow(
            horizontalArrangement = Arrangement.spacedBy(8.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            photoPresets.forEach { (label, prompt) ->
                AssistChip(
                    onClick = {
                        editPrompt = prompt
                        onEditPhoto(prompt)
                    },
                    enabled = photoEditState !is PhotoEditUiState.Loading,
                    label = { Text(label) }
                )
            }
        }

        OutlinedTextField(
            value = editPrompt,
            onValueChange = { editPrompt = it },
            label = { Text("Describe any edit (e.g. Add warm sunset & soft smile)") },
            maxLines = 3,
            shape = RoundedCornerShape(16.dp),
            modifier = Modifier
                .fillMaxWidth()
                .testTag("photo_edit_prompt_input")
        )

        Button(
            onClick = { onEditPhoto(editPrompt) },
            enabled = editPrompt.isNotBlank() && photoEditState !is PhotoEditUiState.Loading,
            shape = RoundedCornerShape(16.dp),
            modifier = Modifier
                .fillMaxWidth()
                .height(50.dp)
                .testTag("apply_photo_edit_button")
        ) {
            Icon(Icons.Filled.AutoAwesome, contentDescription = null, modifier = Modifier.size(18.dp))
            Spacer(modifier = Modifier.width(8.dp))
            Text("Apply AI Photo Edit")
        }

        if (photoEditState is PhotoEditUiState.Error) {
            Surface(
                color = MaterialTheme.colorScheme.errorContainer,
                shape = RoundedCornerShape(14.dp),
                modifier = Modifier.fillMaxWidth()
            ) {
                Text(
                    text = photoEditState.message,
                    color = MaterialTheme.colorScheme.onErrorContainer,
                    style = MaterialTheme.typography.bodySmall,
                    modifier = Modifier.padding(12.dp)
                )
            }
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun VideoEditorSection(
    state: VideoStudioState,
    onLoadVideo: (android.net.Uri) -> Unit,
    onAnalyzeVideo: (String) -> Unit,
    onSelectFilter: (String) -> Unit,
    onUpdateTrimRange: (Long, Long) -> Unit,
    onExportTrim: () -> Unit,
    onShareVideo: () -> Unit
) {
    val context = LocalContext.current
    var userGoal by remember { mutableStateOf("") }
    var isPlaying by remember { mutableStateOf(false) }
    var videoViewRef by remember { mutableStateOf<VideoView?>(null) }

    val videoPicker = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.PickVisualMedia()
    ) { uri ->
        if (uri != null) onLoadVideo(uri)
    }

    Button(
        onClick = {
            videoPicker.launch(
                PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.VideoOnly)
            )
        },
        shape = RoundedCornerShape(16.dp),
        modifier = Modifier
            .fillMaxWidth()
            .height(50.dp)
            .testTag("pick_video_to_edit_button")
    ) {
        Icon(Icons.Filled.Movie, contentDescription = null, modifier = Modifier.size(18.dp))
        Spacer(modifier = Modifier.width(8.dp))
        Text(if (state.sourceUri == null) "Choose Video to Edit" else "Change Video")
    }

    if (state.isLoadingVideo) {
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .padding(24.dp),
            contentAlignment = Alignment.Center
        ) {
            CircularProgressIndicator()
        }
    }

    val uri = state.sourceUri
    if (uri != null && !state.isLoadingVideo) {
        val overlayTint = when (state.selectedFilter) {
            "Warm Golden" -> Color(0x33FF9E44)
            "Soft Vintage" -> Color(0x33C89B6E)
            "Calm Cool" -> Color(0x335B8EC9)
            "Vibrant Joy" -> Color(0x22FF5E7E)
            else -> Color.Transparent
        }

        Card(
            colors = CardDefaults.cardColors(
                containerColor = MaterialTheme.colorScheme.surfaceContainerLow
            ),
            shape = RoundedCornerShape(22.dp),
            modifier = Modifier.fillMaxWidth()
        ) {
            Column(modifier = Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(240.dp)
                        .clip(RoundedCornerShape(18.dp))
                        .background(Color.Black)
                ) {
                    AndroidView(
                        factory = { ctx ->
                            VideoView(ctx).apply {
                                setVideoURI(uri)
                                setOnPreparedListener { mp ->
                                    mp.isLooping = true
                                    start()
                                    isPlaying = true
                                }
                                videoViewRef = this
                            }
                        },
                        update = { view ->
                            videoViewRef = view
                        },
                        modifier = Modifier.fillMaxSize()
                    )
                    if (overlayTint != Color.Transparent) {
                        Box(
                            modifier = Modifier
                                .fillMaxSize()
                                .background(overlayTint)
                        )
                    }
                }

                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    OutlinedButton(
                        onClick = {
                            val vv = videoViewRef
                            if (vv != null) {
                                if (vv.isPlaying) {
                                    vv.pause()
                                    isPlaying = false
                                } else {
                                    vv.start()
                                    isPlaying = true
                                }
                            }
                        }
                    ) {
                        Icon(
                            imageVector = if (isPlaying) Icons.Filled.Pause else Icons.Filled.PlayArrow,
                            contentDescription = null,
                            modifier = Modifier.size(18.dp)
                        )
                        Spacer(modifier = Modifier.width(6.dp))
                        Text(if (isPlaying) "Pause" else "Play")
                    }

                    Text(
                        text = "Filter: ${state.selectedFilter}",
                        style = MaterialTheme.typography.labelMedium,
                        color = MaterialTheme.colorScheme.primary
                    )
                }

                if (state.keyframes.isNotEmpty()) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .horizontalScroll(rememberScrollState()),
                        horizontalArrangement = Arrangement.spacedBy(6.dp)
                    ) {
                        state.keyframes.forEach { frame ->
                            Image(
                                bitmap = frame.asImageBitmap(),
                                contentDescription = "Video keyframe",
                                modifier = Modifier
                                    .size(width = 76.dp, height = 52.dp)
                                    .clip(RoundedCornerShape(10.dp)),
                                contentScale = ContentScale.Crop
                            )
                        }
                    }
                }
            }
        }

        // Mood Filters
        Text(text = "Mood Filter Preview", style = MaterialTheme.typography.titleSmall)
        FlowRow(
            horizontalArrangement = Arrangement.spacedBy(8.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            videoFilters.forEach { filter ->
                FilterChip(
                    selected = state.selectedFilter == filter,
                    onClick = { onSelectFilter(filter) },
                    label = { Text(filter) }
                )
            }
        }

        // Trim Range Slider
        val totalSec = (state.durationMs / 1000f).coerceAtLeast(1f)
        val startSec = (state.trimStartMs / 1000f).coerceIn(0f, totalSec)
        val endSec = (state.trimEndMs / 1000f).coerceIn(startSec, totalSec)

        Column {
            Text(
                text = "Trim Clip: ${"%.1f".format(startSec)}s – ${"%.1f".format(endSec)}s (of ${"%.1f".format(totalSec)}s)",
                style = MaterialTheme.typography.titleSmall
            )
            RangeSlider(
                value = startSec..endSec,
                onValueChange = { range ->
                    val newStartMs = (range.start * 1000L).toLong()
                    val newEndMs = (range.endInclusive * 1000L).toLong()
                        .coerceAtLeast((newStartMs + 500L).coerceAtMost(state.durationMs))
                    onUpdateTrimRange(newStartMs, newEndMs)
                },
                valueRange = 0f..totalSec
            )
        }

        // AI Video Director
        OutlinedTextField(
            value = userGoal,
            onValueChange = { userGoal = it },
            label = { Text("Ask Anita how to edit or caption this video") },
            maxLines = 2,
            shape = RoundedCornerShape(16.dp),
            modifier = Modifier.fillMaxWidth()
        )

        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            OutlinedButton(
                onClick = { onAnalyzeVideo(userGoal) },
                enabled = state.directorState !is VideoDirectorUiState.Loading,
                shape = RoundedCornerShape(16.dp),
                modifier = Modifier
                    .weight(1f)
                    .height(50.dp)
                    .testTag("ai_video_direct_button")
            ) {
                if (state.directorState is VideoDirectorUiState.Loading) {
                    CircularProgressIndicator(modifier = Modifier.size(18.dp), strokeWidth = 2.dp)
                } else {
                    Icon(Icons.Filled.AutoAwesome, contentDescription = null, modifier = Modifier.size(18.dp))
                    Spacer(modifier = Modifier.width(6.dp))
                    Text("AI Direct")
                }
            }

            Button(
                onClick = onExportTrim,
                enabled = !state.isTrimming,
                shape = RoundedCornerShape(16.dp),
                modifier = Modifier
                    .weight(1f)
                    .height(50.dp)
                    .testTag("export_trimmed_video_button")
            ) {
                if (state.isTrimming) {
                    CircularProgressIndicator(
                        modifier = Modifier.size(18.dp),
                        color = MaterialTheme.colorScheme.onPrimary,
                        strokeWidth = 2.dp
                    )
                } else {
                    Icon(Icons.Filled.ContentCut, contentDescription = null, modifier = Modifier.size(18.dp))
                    Spacer(modifier = Modifier.width(6.dp))
                    Text("Trim & Save")
                }
            }
        }

        if (state.exportedFile != null) {
            OutlinedButton(
                onClick = onShareVideo,
                shape = RoundedCornerShape(16.dp),
                modifier = Modifier.fillMaxWidth()
            ) {
                Icon(Icons.Filled.Share, contentDescription = null, modifier = Modifier.size(18.dp))
                Spacer(modifier = Modifier.width(8.dp))
                Text("Share Trimmed Video")
            }
        }

        when (val dir = state.directorState) {
            is VideoDirectorUiState.Success -> {
                val res = dir.result
                Card(
                    colors = CardDefaults.cardColors(
                        containerColor = MaterialTheme.colorScheme.secondaryContainer.copy(alpha = 0.55f)
                    ),
                    shape = RoundedCornerShape(20.dp),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Column(
                        modifier = Modifier.padding(16.dp),
                        verticalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        Text(
                            text = "Anita's Direction • ${res.moodVibe}",
                            style = MaterialTheme.typography.titleSmall.copy(fontWeight = FontWeight.Bold)
                        )
                        Text(text = res.anitaReaction, style = MaterialTheme.typography.bodyMedium)
                        if (res.suggestedCaption.isNotBlank()) {
                            Surface(
                                color = MaterialTheme.colorScheme.surface,
                                shape = RoundedCornerShape(12.dp),
                                modifier = Modifier.fillMaxWidth()
                            ) {
                                Text(
                                    text = "Caption: ${res.suggestedCaption}",
                                    style = MaterialTheme.typography.bodySmall,
                                    modifier = Modifier.padding(10.dp)
                                )
                            }
                        }
                        res.editTips.forEach { tip ->
                            Text(
                                text = "• $tip",
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                    }
                }
            }
            is VideoDirectorUiState.Error -> {
                Text(
                    text = dir.message,
                    color = MaterialTheme.colorScheme.error,
                    style = MaterialTheme.typography.bodySmall
                )
            }
            else -> Unit
        }
    }
}
