package com.pastecamera.ui

// The app's own update: a small panel under the logo with the version, and the update when there is one.

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import com.pastecamera.ui.components.TactileButton
import com.pastecamera.ui.components.TactileButtonVariant
import com.pastecamera.ui.theme.DesignRadii
import com.pastecamera.ui.theme.DesignType
import com.pastecamera.ui.theme.PorcelainTheme
import com.pastecamera.update.UpdatePress
import com.pastecamera.update.UpdateState
import com.pastecamera.update.words

@Composable
internal fun UpdatePanel(
    state: UpdateState,
    onPress: (UpdatePress) -> Unit,
    modifier: Modifier = Modifier,
) {
    val colors = PorcelainTheme.colors
    val words = state.words()
    val shape = RoundedCornerShape(DesignRadii.Panel)
    Column(
        modifier = modifier
            .widthIn(max = 312.dp)
            .fillMaxWidth()
            .shadow(12.dp, shape)
            .background(colors.bg, shape)
            .border(1.dp, colors.lineStrong, shape)
            .padding(16.dp),
    ) {
        Text(text = words.title, color = colors.ink, style = DesignType.Section)
        state.error?.let {
            Text(
                text = it,
                color = colors.ink,
                style = DesignType.Body,
                modifier = Modifier
                    .padding(top = 4.dp)
                    .semantics { liveRegion = LiveRegionMode.Polite },
            )
        }
        if (words.note.isNotEmpty()) {
            Text(text = words.note, color = colors.ink2, style = DesignType.Body, modifier = Modifier.padding(top = 4.dp))
        }
        if (state.phase == UpdateState.Phase.Downloading) {
            Spacer(Modifier.height(12.dp))
            Box(Modifier.fillMaxWidth().height(4.dp).clip(CircleShape).background(colors.hover)) {
                Box(Modifier.fillMaxWidth(state.percent / 100f).height(4.dp).clip(CircleShape).background(colors.accent))
            }
        }
        if (words.main != null || words.other != null) {
            Row(
                modifier = Modifier.fillMaxWidth().padding(top = 14.dp),
                horizontalArrangement = Arrangement.spacedBy(8.dp, Alignment.End),
            ) {
                words.other?.let { (label, press) ->
                    TactileButton(text = label, enabled = press != UpdatePress.Check || !state.checking, onClick = { onPress(press) })
                }
                words.main?.let { (label, press) ->
                    TactileButton(text = label, variant = TactileButtonVariant.Primary, onClick = { onPress(press) })
                }
            }
        }
    }
}
