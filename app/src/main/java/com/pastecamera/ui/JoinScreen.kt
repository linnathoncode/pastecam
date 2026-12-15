package com.pastecamera.ui

// Full-screen Join editor: pick which photos to join (this session's first, earlier ones behind Load older), arrange their order, choose a layout, then Join
// copies one combined image to the clipboard.

import android.graphics.ImageDecoder
import android.net.Uri
import androidx.activity.compose.BackHandler
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateMapOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import com.pastecamera.R
import com.pastecamera.storage.JoinLayout
import com.pastecamera.ui.components.TactileButton
import com.pastecamera.ui.components.TactileButtonVariant
import com.pastecamera.ui.components.TactileIconButton
import com.pastecamera.ui.components.focusRing
import com.pastecamera.ui.theme.DesignRadii
import com.pastecamera.ui.theme.DesignType
import com.pastecamera.ui.theme.PorcelainTheme
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

/** Longest edge of the thumbnails this screen decodes; the real join reads the full photos. */
private const val ThumbEdgePx = 360

@Composable
fun JoinScreen(
    candidates: List<Uri>,
    olderCandidates: List<Uri>,
    isJoining: Boolean,
    onJoin: (List<Uri>, JoinLayout) -> Unit,
    onDismiss: () -> Unit,
) {
    val context = LocalContext.current
    val colors = PorcelainTheme.colors

    // Selection order is join order. The photo the sheet was showing starts as the first one.
    val picked = remember(candidates) { mutableStateListOf<Uri>().apply { candidates.firstOrNull()?.let { add(it) } } }
    var layout by remember { mutableStateOf(JoinLayout.Stack) }
    // The photo in the Order row whose move buttons are showing.
    var focused by remember { mutableStateOf<Uri?>(null) }
    val thumbs = remember { mutableStateMapOf<Uri, ImageBitmap>() }
    // Earlier sessions' photos stay hidden until Load older is tapped.
    var showOlder by remember(olderCandidates) { mutableStateOf(false) }
    val visible = if (showOlder) candidates + olderCandidates else candidates

    LaunchedEffect(visible) {
        for (uri in visible) {
            if (uri in thumbs) continue
            val bitmap = withContext(Dispatchers.IO) {
                runCatching {
                    ImageDecoder.decodeBitmap(ImageDecoder.createSource(context.contentResolver, uri)) { decoder, info, _ ->
                        val w = info.size.width
                        val h = info.size.height
                        val scale = ThumbEdgePx.toFloat() / maxOf(w, h)
                        if (scale < 1f) {
                            decoder.setTargetSize((w * scale).toInt().coerceAtLeast(1), (h * scale).toInt().coerceAtLeast(1))
                        }
                    }.asImageBitmap()
                }.getOrNull()
            }
            if (bitmap != null) thumbs[uri] = bitmap
        }
    }

    BackHandler(onBack = onDismiss)

    fun toggle(uri: Uri) {
        if (uri in picked) {
            picked.remove(uri)
            if (focused == uri) focused = null
        } else {
            picked.add(uri)
        }
    }

    fun move(uri: Uri, by: Int) {
        val from = picked.indexOf(uri)
        val to = from + by
        if (from < 0 || to !in picked.indices) return
        picked.removeAt(from)
        picked.add(to, uri)
    }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .background(colors.bg),
    ) {
        // Top bar: Close | title | Join
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .background(colors.sub)
                .statusBarsPadding()
                .padding(horizontal = 12.dp, vertical = 8.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween,
        ) {
            TactileIconButton(
                iconRes = R.drawable.ic_close,
                contentDescription = "Close",
                onClick = onDismiss,
                iconSize = 22.dp,
            )
            Text(
                text = if (picked.size < 2) "Pick photos to join" else "Join ${picked.size} photos",
                color = colors.ink,
                style = DesignType.Section,
            )
            TactileIconButton(
                iconRes = R.drawable.ic_check,
                contentDescription = "Join and copy",
                active = true,
                enabled = picked.size >= 2 && !isJoining,
                onClick = { onJoin(picked.toList(), layout) },
                iconSize = 24.dp,
            )
        }

        // Live preview of the joined image, from thumbnails.
        Box(
            modifier = Modifier
                .weight(1f)
                .fillMaxWidth()
                .background(Color.Black)
                .padding(16.dp),
            contentAlignment = Alignment.Center,
        ) {
            if (picked.size < 2) {
                Text(
                    text = if (visible.size < 2 && olderCandidates.isNotEmpty() && !showOlder) {
                        "Only one photo from this session so far. Tap Load older to add earlier ones."
                    } else if (visible.size < 2) {
                        "Take at least two photos to join them."
                    } else {
                        "Tap photos below to add them. They join in the order you pick."
                    },
                    color = Color.White.copy(alpha = 0.8f),
                    style = DesignType.Body,
                    textAlign = TextAlign.Center,
                )
            } else {
                JoinPreview(photos = picked.toList(), thumbs = thumbs, layout = layout)
            }
        }

        Column(
            modifier = Modifier
                .fillMaxWidth()
                .background(colors.sub)
                .navigationBarsPadding()
                .padding(vertical = 10.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            // Layout choice
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 12.dp),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                for (option in JoinLayout.entries) {
                    TactileButton(
                        text = option.label,
                        variant = if (option == layout) TactileButtonVariant.Primary else TactileButtonVariant.Neutral,
                        onClick = { layout = option },
                        modifier = Modifier
                            .weight(1f)
                            .semantics { selected = option == layout },
                    )
                }
            }

            // Order: the chosen photos, with buttons to move the tapped one earlier or later.
            if (picked.isNotEmpty()) {
                SectionLabel(
                    text = if (focused != null) "Order: move the highlighted photo" else "Order: tap a photo to move it",
                )
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .horizontalScroll(rememberScrollState())
                        .padding(horizontal = 12.dp),
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    picked.forEachIndexed { index, uri ->
                        val isFocused = focused == uri
                        if (isFocused) {
                            TactileIconButton(
                                iconRes = R.drawable.ic_arrow_left,
                                contentDescription = "Move photo ${index + 1} earlier",
                                enabled = index > 0,
                                onClick = { move(uri, -1) },
                            )
                        }
                        Thumb(
                            bitmap = thumbs[uri],
                            number = index + 1,
                            highlighted = isFocused,
                            description = "Photo ${index + 1} in the join",
                            onClick = { focused = if (isFocused) null else uri },
                        )
                        if (isFocused) {
                            TactileIconButton(
                                iconRes = R.drawable.ic_arrow_right,
                                contentDescription = "Move photo ${index + 1} later",
                                enabled = index < picked.lastIndex,
                                onClick = { move(uri, 1) },
                            )
                        }
                    }
                }
            }

            // This session's photos (and older ones once loaded); tapping adds one to the end of the order or
            // takes it out.
            SectionLabel(
                text = if (showOlder) "Photos: tap to add or remove" else "This session: tap to add or remove",
            )
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .horizontalScroll(rememberScrollState())
                    .padding(horizontal = 12.dp),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                visible.forEach { uri ->
                    val position = picked.indexOf(uri)
                    Thumb(
                        bitmap = thumbs[uri],
                        number = if (position >= 0) position + 1 else null,
                        highlighted = position >= 0,
                        dimmed = position < 0,
                        description = if (position >= 0) "Selected, photo ${position + 1}" else "Not selected",
                        onClick = { toggle(uri) },
                    )
                }
                if (!showOlder && olderCandidates.isNotEmpty()) {
                    LoadOlderTile(count = olderCandidates.size, onClick = { showOlder = true })
                }
            }
        }
    }
}

@Composable
private fun LoadOlderTile(count: Int, onClick: () -> Unit) {
    val colors = PorcelainTheme.colors
    val shape = RoundedCornerShape(DesignRadii.Control)
    val interaction = remember { MutableInteractionSource() }
    Box(
        modifier = Modifier
            .size(64.dp)
            .focusRing(interaction, shape)
            .clip(shape)
            .background(colors.bg)
            .border(1.dp, colors.lineStrong, shape)
            .clickable(
                interactionSource = interaction,
                indication = null,
                role = Role.Button,
                onClick = onClick,
            )
            .semantics { contentDescription = "Load $count older photos" },
        contentAlignment = Alignment.Center,
    ) {
        Text(
            text = "Load\nolder\n($count)",
            color = colors.ink,
            style = DesignType.Meta,
            textAlign = TextAlign.Center,
        )
    }
}

@Composable
private fun SectionLabel(text: String) {
    Text(
        text = text,
        color = PorcelainTheme.colors.ink2,
        style = DesignType.Meta,
        modifier = Modifier.padding(horizontal = 16.dp),
    )
}

@Composable
private fun Thumb(
    bitmap: ImageBitmap?,
    number: Int?,
    highlighted: Boolean,
    description: String,
    onClick: () -> Unit,
    dimmed: Boolean = false,
) {
    val colors = PorcelainTheme.colors
    val shape = RoundedCornerShape(DesignRadii.Control)
    val interaction = remember { MutableInteractionSource() }
    Box(
        modifier = Modifier
            .size(64.dp)
            .focusRing(interaction, shape)
            .clip(shape)
            .background(Color.Black)
            .border(if (highlighted) 2.dp else 1.dp, if (highlighted) colors.accent else colors.line, shape)
            .clickable(
                interactionSource = interaction,
                indication = null,
                role = Role.Checkbox,
                onClick = onClick,
            )
            .semantics {
                contentDescription = description
                selected = highlighted
            },
    ) {
        if (bitmap != null) {
            Image(
                bitmap = bitmap,
                contentDescription = null,
                contentScale = ContentScale.Crop,
                alpha = if (dimmed) 0.55f else 1f,
                modifier = Modifier.fillMaxSize(),
            )
        }
        if (number != null) {
            Box(
                modifier = Modifier
                    .align(Alignment.TopEnd)
                    .padding(4.dp)
                    .size(20.dp)
                    .clip(CircleShape)
                    .background(colors.accent),
                contentAlignment = Alignment.Center,
            ) {
                Text(text = "$number", color = colors.onCta, style = DesignType.MonoCompact)
            }
        }
    }
}

/** Arranges the thumbnails the same way JoinRenderer will, so what you see is what gets copied. */
@Composable
private fun JoinPreview(photos: List<Uri>, thumbs: Map<Uri, ImageBitmap>, layout: JoinLayout) {
    val gap = 4.dp
    @Composable
    fun Photo(uri: Uri, modifier: Modifier) {
        val bitmap = thumbs[uri]
        if (bitmap == null) {
            Box(modifier.aspectRatio(3f / 4f).background(Color.DarkGray))
        } else {
            Image(
                bitmap = bitmap,
                contentDescription = null,
                contentScale = ContentScale.Fit,
                modifier = modifier.aspectRatio(bitmap.width.toFloat() / bitmap.height),
            )
        }
    }

    val frame = Modifier
        .background(Color.White)
        .padding(gap)
    when (layout) {
        JoinLayout.Stack -> Column(
            modifier = frame
                .width(220.dp)
                .verticalScroll(rememberScrollState()),
            verticalArrangement = Arrangement.spacedBy(gap),
        ) {
            photos.forEach { Photo(it, Modifier.fillMaxWidth()) }
        }
        JoinLayout.SideBySide -> Row(
            modifier = frame
                .height(200.dp)
                .horizontalScroll(rememberScrollState()),
            horizontalArrangement = Arrangement.spacedBy(gap),
        ) {
            photos.forEach { Photo(it, Modifier.fillMaxHeight()) }
        }
        JoinLayout.Grid -> Column(
            modifier = frame
                .width(260.dp)
                .verticalScroll(rememberScrollState()),
            verticalArrangement = Arrangement.spacedBy(gap),
        ) {
            photos.chunked(2).forEach { row ->
                Row(
                    horizontalArrangement = Arrangement.spacedBy(gap),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    row.forEach { Photo(it, Modifier.weight(1f)) }
                    if (row.size == 1) Spacer(Modifier.weight(1f))
                }
            }
        }
    }
}
