package com.shop.pos

import android.content.Context
import android.media.AudioManager
import android.media.ToneGenerator
import android.os.Build
import android.os.VibrationEffect
import android.os.Vibrator
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.unit.dp

var soundOn by mutableStateOf(true)
var vibrateOn by mutableStateOf(true)

enum class Signal(val tone: Int, val millis: Long) {
    TAP(ToneGenerator.TONE_PROP_BEEP, 30), SUCCESS(ToneGenerator.TONE_PROP_ACK, 180), ERROR(ToneGenerator.TONE_PROP_NACK, 350)
}

private val tones by lazy { try { ToneGenerator(AudioManager.STREAM_MUSIC, 80) } catch (e: RuntimeException) { null } }

fun signal(c: Context, s: Signal) {
    if (soundOn) tones?.startTone(s.tone, s.millis.toInt() + 50)
    val vibrator = c.getSystemService(Context.VIBRATOR_SERVICE) as? Vibrator ?: return
    if (!vibrateOn) return
    if (Build.VERSION.SDK_INT >= 26) vibrator.vibrate(VibrationEffect.createOneShot(s.millis, VibrationEffect.DEFAULT_AMPLITUDE))
    else @Suppress("DEPRECATION") vibrator.vibrate(s.millis)
}

@Composable fun AppTheme(dark: Boolean, content: @Composable () -> Unit) {
    val colors = if (dark) darkColorScheme(primary = Color(0xFFA5B4FC), onPrimary = Color(0xFF1E1B4B),
        primaryContainer = Color(0xFF3730A3), secondaryContainer = Color(0xFF312E81),
        background = Color(0xFF0F1020), surface = Color(0xFF0F1020))
    else lightColorScheme(primary = Color(0xFF4F46E5), primaryContainer = Color(0xFFE0E7FF),
        secondaryContainer = Color(0xFFDDD6FE), background = Color(0xFFF6F7FF), surface = Color(0xFFF6F7FF))
    MaterialTheme(colorScheme = colors, shapes = Shapes(extraSmall = RoundedCornerShape(12.dp), small = RoundedCornerShape(14.dp),
        medium = RoundedCornerShape(20.dp), large = RoundedCornerShape(24.dp)), content = content)
}
