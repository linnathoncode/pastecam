package com.pastecamera.ui

// One-time setup for screenshots without Android's prompt: what the service does, and the way to turn it on.

import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import com.pastecamera.R
import com.pastecamera.ui.components.TactileButton
import com.pastecamera.ui.components.TactileButtonVariant
import com.pastecamera.ui.theme.DesignType
import com.pastecamera.ui.theme.PorcelainTheme

@Composable
fun ScreenshotSetupScreen(
    supported: Boolean,
    turnedOn: Boolean,
    mayBeRestricted: Boolean,
    dismissLabel: String,
    onOpenAccessibilitySettings: () -> Unit,
    onOpenAppInfo: () -> Unit,
    onDismiss: () -> Unit,
    onDone: () -> Unit,
) {
    val colors = PorcelainTheme.colors
    Column(
        modifier = Modifier
            .fillMaxSize()
            .background(colors.bg)
            .statusBarsPadding()
            .navigationBarsPadding()
            .verticalScroll(rememberScrollState())
            .padding(horizontal = 28.dp, vertical = 24.dp),
        verticalArrangement = Arrangement.Center,
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        Image(
            painter = painterResource(R.drawable.pastecam_logo),
            contentDescription = null,
            modifier = Modifier
                .size(64.dp)
                .clip(RoundedCornerShape(16.dp)),
        )
        Spacer(Modifier.height(18.dp))
        when {
            !supported -> {
                Title("Android asks every time")
                Body("Screenshots without the prompt need Android 11 or newer. The Paste screenshot tile still works.")
                Spacer(Modifier.height(20.dp))
                PrimaryButton("Done", onDone)
            }

            turnedOn -> {
                Title("Screenshots are ready")
                Body(
                    "The Paste screenshot tile now takes one straight away, with no prompt. " +
                        "You can turn this off any time in accessibility settings.",
                )
                Spacer(Modifier.height(20.dp))
                PrimaryButton("Done", onDone)
                Spacer(Modifier.height(10.dp))
                SecondaryButton("Accessibility settings", onOpenAccessibilitySettings)
            }

            else -> {
                Title("Skip the prompt on every screenshot")
                Body(
                    "Turn on \"pastecam screenshots\" once in accessibility settings, and the Paste screenshot tile " +
                        "stops asking. pastecam uses it only to take a screenshot when you tap the tile. " +
                        "It can't type, tap or follow what you do.",
                )
                Spacer(Modifier.height(20.dp))
                PrimaryButton("Open accessibility settings", onOpenAccessibilitySettings)
                Spacer(Modifier.height(10.dp))
                SecondaryButton(dismissLabel, onDismiss)
                if (mayBeRestricted) {
                    Spacer(Modifier.height(28.dp))
                    Body(
                        "If Android says the setting is restricted, open app info, tap the three dots at the top, " +
                            "choose Allow restricted settings, then try again.",
                        style = DesignType.Meta,
                    )
                    Spacer(Modifier.height(10.dp))
                    SecondaryButton("Open app info", onOpenAppInfo)
                }
            }
        }
    }
}

@Composable
private fun Title(text: String) {
    Text(
        text = text,
        color = PorcelainTheme.colors.ink,
        style = DesignType.Title,
        textAlign = TextAlign.Center,
    )
    Spacer(Modifier.height(8.dp))
}

@Composable
private fun Body(text: String, style: TextStyle = DesignType.Body) {
    Text(
        text = text,
        color = PorcelainTheme.colors.ink2,
        style = style,
        textAlign = TextAlign.Center,
        modifier = Modifier.widthIn(max = 360.dp),
    )
}

@Composable
private fun PrimaryButton(text: String, onClick: () -> Unit) {
    TactileButton(
        text = text,
        variant = TactileButtonVariant.Primary,
        onClick = onClick,
        modifier = Modifier.widthIn(min = 220.dp),
    )
}

@Composable
private fun SecondaryButton(text: String, onClick: () -> Unit) {
    TactileButton(text = text, onClick = onClick, modifier = Modifier.widthIn(min = 220.dp))
}
