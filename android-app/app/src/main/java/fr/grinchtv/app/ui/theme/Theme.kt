package fr.grinchtv.app.ui.theme

import android.app.UiModeManager
import android.content.Context
import android.content.res.Configuration
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.Indication
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsFocusedAsState
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Typography
import androidx.compose.material3.darkColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.composed
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.graphics.drawOutline
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.zIndex

object GrinchColors {
    val Background = Color(0xFF070907)
    val Surface = Color(0xFF0F130F)
    val SurfaceElevated = Color(0xFF151B15)
    val SurfaceHover = Color(0xFF1B231B)
    val Border = Color(0xFF1F271F)
    val BorderLight = Color(0xFF2E3A2E)

    val Accent = Color(0xFF65C429)
    val AccentBright = Color(0xFF7BE03E)
    val AccentSoft = Color(0x2665C429)
    val AccentDark = Color(0xFF244510)

    val TextPrimary = Color(0xFFF3F5F1)
    val TextSecondary = Color(0xFF9AA39A)
    val TextMuted = Color(0xFF667066)

    val Danger = Color(0xFFEF4444)
    val DangerSoft = Color(0x26EF4444)
    val FocusRed = Color(0xFFFF2E2E)
    val FocusRedSoft = Color(0x22FF2E2E)
    val Warning = Color(0xFFEAB308)
    val WarningSoft = Color(0x26EAB308)
    val Info = Color(0xFF38BDF8)

    val Black = Color(0xFF000000)
    val OnAccent = Color(0xFF061103)
}

private val GrinchDarkColorScheme = darkColorScheme(
    primary = GrinchColors.Accent,
    onPrimary = GrinchColors.OnAccent,
    primaryContainer = GrinchColors.AccentDark,
    onPrimaryContainer = GrinchColors.AccentBright,
    secondary = GrinchColors.AccentBright,
    onSecondary = GrinchColors.OnAccent,
    background = GrinchColors.Background,
    onBackground = GrinchColors.TextPrimary,
    surface = GrinchColors.Surface,
    onSurface = GrinchColors.TextPrimary,
    surfaceVariant = GrinchColors.SurfaceElevated,
    onSurfaceVariant = GrinchColors.TextSecondary,
    outline = GrinchColors.Border,
    error = GrinchColors.Danger,
    onError = Color.White
)

private val GrinchTypography = Typography(
    displaySmall = TextStyle(
        fontWeight = FontWeight.ExtraBold,
        fontSize = 30.sp,
        lineHeight = 36.sp,
        letterSpacing = (-0.5).sp,
        color = GrinchColors.TextPrimary
    ),
    headlineMedium = TextStyle(
        fontWeight = FontWeight.Bold,
        fontSize = 24.sp,
        lineHeight = 30.sp,
        letterSpacing = (-0.3).sp,
        color = GrinchColors.TextPrimary
    ),
    titleLarge = TextStyle(
        fontWeight = FontWeight.Bold,
        fontSize = 19.sp,
        lineHeight = 25.sp,
        color = GrinchColors.TextPrimary
    ),
    titleMedium = TextStyle(
        fontWeight = FontWeight.SemiBold,
        fontSize = 15.sp,
        lineHeight = 21.sp,
        color = GrinchColors.TextPrimary
    ),
    bodyMedium = TextStyle(
        fontWeight = FontWeight.Normal,
        fontSize = 13.sp,
        lineHeight = 19.sp,
        color = GrinchColors.TextSecondary
    ),
    labelLarge = TextStyle(
        fontWeight = FontWeight.SemiBold,
        fontSize = 13.sp,
        lineHeight = 18.sp,
        color = GrinchColors.TextPrimary
    ),
    labelSmall = TextStyle(
        fontWeight = FontWeight.Medium,
        fontSize = 11.sp,
        lineHeight = 14.sp,
        color = GrinchColors.TextSecondary
    )
)

@Composable
fun GrinchTvTheme(content: @Composable () -> Unit) {
    MaterialTheme(
        colorScheme = GrinchDarkColorScheme,
        typography = GrinchTypography,
        content = content
    )
}

fun isTvDevice(context: Context): Boolean {
    val uiModeManager = context.getSystemService(Context.UI_MODE_SERVICE) as? UiModeManager
    if (uiModeManager?.currentModeType == Configuration.UI_MODE_TYPE_TELEVISION) return true
    val pm = context.packageManager
    if (pm.hasSystemFeature("android.software.leanback")) return true
    if (pm.hasSystemFeature("amazon.hardware.fire_tv")) return true
    if (!pm.hasSystemFeature("android.hardware.touchscreen")) return true
    return false
}

/**
 * Adds clean touch click + universal high-contrast D-pad focus halo (bright white ring + black inner contrast ring
 * + subtle light sheen + gentle lift). Uses both onFocusChanged and InteractionSource.collectIsFocusedAsState()
 * with a SINGLE FocusTargetNode (via clickable/combinedClickable) so D-pad navigation stays rock-solid across
 * Android TV, Google TV, Xiaomi TV Box S / Mi Box / TV 32, Strong Leap-Nova-X, Fire Stick, Mobile, and Tablet.
 */
@OptIn(ExperimentalFoundationApi::class)
fun Modifier.tvFocusable(
    shape: Shape = RoundedCornerShape(10.dp),
    focusedScale: Float = 1.04f,
    focusedBorderWidth: Dp = 3.dp,
    focusedBorderColor: Color = Color.White,
    unfocusedBorderColor: Color = Color.Transparent,
    unfocusedBorderWidth: Dp = 1.dp,
    indication: Indication? = null,
    enabled: Boolean = true,
    focusRequester: FocusRequester? = null,
    onFocusChange: ((Boolean) -> Unit)? = null,
    onLongClick: (() -> Unit)? = null,
    onClick: () -> Unit
): Modifier = composed {
    var focused by remember { mutableStateOf(false) }
    val interactionSource = remember { MutableInteractionSource() }
    val collectedFocused by interactionSource.collectIsFocusedAsState()
    val showFocus = (focused || collectedFocused) && enabled
    this
        .zIndex(if (showFocus) 8f else 0f)
        .graphicsLayer {
            val s = if (showFocus) focusedScale else 1f
            scaleX = s
            scaleY = s
        }
        .clip(shape)
        .drawWithContent {
            drawContent()
            val outline = shape.createOutline(size, layoutDirection, this)
            if (showFocus) {
                // Subtle sheen makes focus unmistakable on dark posters and colored chips
                drawOutline(
                    outline = outline,
                    color = Color.White.copy(alpha = 0.08f)
                )
                val ringPx = focusedBorderWidth.toPx()
                val contrastPx = 2.dp.toPx()
                // Double width so the half drawn inside the clip remains bold and sharp
                drawOutline(
                    outline = outline,
                    color = Color.Black.copy(alpha = 0.9f),
                    style = Stroke(width = (ringPx + contrastPx) * 2f)
                )
                drawOutline(
                    outline = outline,
                    color = focusedBorderColor,
                    style = Stroke(width = ringPx * 2f)
                )
            } else if (unfocusedBorderColor.alpha > 0f && unfocusedBorderWidth > 0.dp) {
                drawOutline(
                    outline = outline,
                    color = unfocusedBorderColor,
                    style = Stroke(width = unfocusedBorderWidth.toPx() * 2f)
                )
            }
        }
        .then(if (focusRequester != null) Modifier.focusRequester(focusRequester) else Modifier)
        .onFocusChanged {
            val nowFocused = it.isFocused || it.hasFocus
            if (focused != nowFocused) {
                focused = nowFocused
                onFocusChange?.invoke(nowFocused)
            }
        }
        .then(
            if (onLongClick != null) {
                Modifier.combinedClickable(
                    enabled = enabled,
                    interactionSource = interactionSource,
                    indication = indication,
                    onLongClick = onLongClick,
                    onClick = onClick
                )
            } else {
                Modifier.clickable(
                    enabled = enabled,
                    interactionSource = interactionSource,
                    indication = indication,
                    onClick = onClick
                )
            }
        )
}

fun Modifier.tvSurfaceCard(
    shape: Shape = RoundedCornerShape(12.dp),
    backgroundColor: Color = GrinchColors.Surface,
    borderColor: Color = GrinchColors.Border
): Modifier = this
    .clip(shape)
    .background(backgroundColor, shape)
    .border(1.dp, borderColor, shape)
