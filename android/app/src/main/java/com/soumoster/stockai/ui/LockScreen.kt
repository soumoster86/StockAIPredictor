package com.soumoster.stockai.ui

import android.app.KeyguardManager
import android.content.Context
import android.os.Build
import android.view.WindowManager
import androidx.biometric.BiometricManager
import androidx.biometric.BiometricManager.Authenticators.BIOMETRIC_STRONG
import androidx.biometric.BiometricManager.Authenticators.DEVICE_CREDENTIAL
import androidx.biometric.BiometricPrompt
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.systemBarsPadding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Button
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveableStateHolder
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.scale
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.core.content.ContextCompat
import androidx.fragment.app.FragmentActivity
import com.soumoster.stockai.BuildConfig
import com.soumoster.stockai.R
import com.soumoster.stockai.data.AppLock
import com.soumoster.stockai.data.LockAction
import com.soumoster.stockai.data.greetingAt
import java.time.LocalTime

/** Asks for the fingerprint or phone PIN, for anything under [LockHost]. */
val LocalLockPrompt = staticCompositionLocalOf<(LockAction) -> Unit> { error("No LockHost") }

/** Shows [content] unless the app is locked. While it is, the screens are gone, not just covered. */
@Composable
fun LockHost(lock: AppLock, activity: FragmentActivity, content: @Composable () -> Unit) {
    // Made once per activity: after a rotation, a prompt still on screen reports to the new one.
    val prompt = remember(activity) { lockPrompt(activity, lock) }
    val ask = { action: LockAction ->
        if (lock.ask(action)) {
            if (canLock(activity)) {
                try {
                    prompt.authenticate(promptText(action))
                } catch (_: RuntimeException) {
                    lock.refused("Couldn't open the fingerprint prompt.")
                }
            } else {
                lock.refused("Set a fingerprint or screen lock in your phone's settings first.")
            }
        }
    }
    // Keeps the app out of screenshots and the recent apps view.
    LaunchedEffect(lock.enabled) {
        if (lock.enabled) activity.window.addFlags(WindowManager.LayoutParams.FLAG_SECURE)
        else activity.window.clearFlags(WindowManager.LayoutParams.FLAG_SECURE)
    }
    // Remembers the open screen and scroll positions while the content is gone.
    val saved = rememberSaveableStateHolder()
    if (lock.locked) {
        LockScreen(lock.problem, onUnlock = { ask(LockAction.UNLOCK) })
    } else {
        CompositionLocalProvider(LocalLockPrompt provides ask) {
            saved.SaveableStateProvider("app", content)
        }
    }
}

private fun lockPrompt(activity: FragmentActivity, lock: AppLock) = BiometricPrompt(
    activity,
    ContextCompat.getMainExecutor(activity),
    object : BiometricPrompt.AuthenticationCallback() {
        override fun onAuthenticationSucceeded(result: BiometricPrompt.AuthenticationResult) = lock.confirmed()

        override fun onAuthenticationError(errorCode: Int, errString: CharSequence) = lock.refused(
            when (errorCode) {
                BiometricPrompt.ERROR_USER_CANCELED,
                BiometricPrompt.ERROR_NEGATIVE_BUTTON,
                BiometricPrompt.ERROR_CANCELED,
                -> null
                else -> errString.toString()
            },
        )
    },
)

private fun promptText(action: LockAction) = BiometricPrompt.PromptInfo.Builder()
    .setTitle(
        when (action) {
            LockAction.UNLOCK -> "Unlock StockAI Screener"
            LockAction.TURN_ON -> "Turn on app lock"
            LockAction.TURN_OFF -> "Turn off app lock"
        },
    )
    .setSubtitle("Fingerprint or phone PIN")
    .setConfirmationRequired(false)
    .apply {
        // The phone PIN is the fallback, so there is no cancel button to label.
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
            setAllowedAuthenticators(BIOMETRIC_STRONG or DEVICE_CREDENTIAL)
        } else {
            @Suppress("DEPRECATION")
            setDeviceCredentialAllowed(true)
        }
    }
    .build()

private fun canLock(context: Context): Boolean =
    context.getSystemService(KeyguardManager::class.java)?.isDeviceSecure == true ||
        BiometricManager.from(context).canAuthenticate(BIOMETRIC_STRONG) == BiometricManager.BIOMETRIC_SUCCESS

@Composable
private fun LockScreen(problem: String?, onUnlock: () -> Unit) {
    val colors = MaterialTheme.colorScheme
    val muted = colors.onSurfaceVariant
    val haptics = LocalHapticFeedback.current
    val unlock = {
        haptics.performHapticFeedback(HapticFeedbackType.LongPress)
        onUnlock()
    }
    Surface(Modifier.fillMaxSize(), color = colors.background) {
        Glow()
        BoxWithConstraints(Modifier.fillMaxSize().systemBarsPadding()) {
            Column(
                // Spread over the screen, but scrollable when large text needs more room.
                Modifier.fillMaxWidth().verticalScroll(rememberScrollState()).heightIn(min = maxHeight)
                    .padding(horizontal = 24.dp, vertical = 28.dp),
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.SpaceBetween,
            ) {
                Column(horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Emblem()
                    Text(
                        "StockAI Screener",
                        style = MaterialTheme.typography.headlineMedium,
                        fontWeight = FontWeight.Bold,
                        textAlign = TextAlign.Center,
                        modifier = Modifier.padding(top = 8.dp),
                    )
                    val greeting = remember { greetingAt(LocalTime.now().hour) }
                    Row(
                        Modifier.background(Gain.copy(alpha = 0.12f), CircleShape)
                            .border(1.dp, Gain.copy(alpha = 0.25f), CircleShape)
                            .padding(horizontal = 14.dp, vertical = 6.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                    ) {
                        Box(Modifier.size(6.dp).background(Gain, CircleShape))
                        Text(greeting, style = MaterialTheme.typography.labelLarge, color = Gain)
                    }
                }
                Column(
                    Modifier.padding(vertical = 24.dp).fillMaxWidth()
                        .background(colors.surfaceContainer, RoundedCornerShape(26.dp))
                        .border(1.dp, colors.outlineVariant, RoundedCornerShape(26.dp))
                        .padding(24.dp),
                    horizontalAlignment = Alignment.CenterHorizontally,
                    verticalArrangement = Arrangement.spacedBy(16.dp),
                ) {
                    PulsingFingerprint(unlock)
                    Column(horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(4.dp)) {
                        Text("App locked", style = MaterialTheme.typography.titleLarge, fontWeight = FontWeight.SemiBold)
                        Text(
                            "Use your fingerprint or phone PIN.",
                            style = MaterialTheme.typography.bodyMedium,
                            color = muted,
                            textAlign = TextAlign.Center,
                        )
                    }
                    if (problem != null) {
                        Text(
                            problem,
                            style = MaterialTheme.typography.bodyMedium,
                            color = Loss,
                            textAlign = TextAlign.Center,
                            modifier = Modifier.fillMaxWidth()
                                .background(Loss.copy(alpha = 0.12f), RoundedCornerShape(12.dp))
                                .padding(12.dp),
                        )
                    }
                    Button(onClick = unlock, modifier = Modifier.fillMaxWidth().heightIn(min = 50.dp)) {
                        Text("Unlock", style = MaterialTheme.typography.titleMedium)
                    }
                }
                Column(horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(4.dp)) {
                    Text("Version ${BuildConfig.VERSION_NAME}", style = MaterialTheme.typography.bodySmall, color = muted)
                    Credit()
                }
            }
        }
    }
}

@Composable
internal fun Credit() = Text(
    "Designed with ❤️ by SouMoster",
    style = MaterialTheme.typography.bodySmall,
    color = MaterialTheme.colorScheme.onSurfaceVariant,
    // Read as words rather than the emoji's name.
    modifier = Modifier.clearAndSetSemantics { contentDescription = "Designed with love by SouMoster" },
)

/** A soft light behind the emblem. */
@Composable
private fun Glow() = Canvas(Modifier.fillMaxSize()) {
    val center = Offset(size.width / 2, size.height * 0.2f)
    val radius = size.width * 0.85f
    drawCircle(Brush.radialGradient(listOf(Gain.copy(alpha = 0.18f), Color.Transparent), center, radius), radius, center)
}

@Composable
private fun Emblem() {
    val shape = RoundedCornerShape(22.dp)
    Box(
        Modifier.size(80.dp)
            .background(MaterialTheme.colorScheme.surfaceContainer, shape)
            .border(1.5.dp, Brush.linearGradient(listOf(Gain.copy(alpha = 0.7f), Gain.copy(alpha = 0.15f))), shape),
        contentAlignment = Alignment.Center,
    ) {
        Icon(painterResource(R.drawable.ic_trending_up), contentDescription = null, tint = Gain, modifier = Modifier.size(44.dp))
    }
}

@Composable
private fun PulsingFingerprint(onClick: () -> Unit) {
    val pulse by rememberInfiniteTransition(label = "pulse").animateFloat(
        initialValue = 0f,
        targetValue = 1f,
        animationSpec = infiniteRepeatable(tween(1500, easing = FastOutSlowInEasing), RepeatMode.Reverse),
        label = "pulse",
    )
    Box(
        Modifier.clip(CircleShape).clickable(onClickLabel = "Unlock", onClick = onClick),
        contentAlignment = Alignment.Center,
    ) {
        Box(Modifier.size(84.dp).scale(0.9f + 0.1f * pulse).background(Gain.copy(alpha = 0.12f + 0.14f * pulse), CircleShape))
        Icon(
            painterResource(R.drawable.ic_fingerprint),
            contentDescription = "Fingerprint",
            tint = Gain,
            modifier = Modifier.size(40.dp),
        )
    }
}
