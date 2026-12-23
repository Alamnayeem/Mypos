package com.shop.pos

import android.content.Context
import androidx.compose.foundation.layout.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp

// 0 = phone setting, 1 = light, 2 = dark
var themeMode by mutableStateOf(0)
var hour24 by mutableStateOf(false)

fun loadSettings(c: Context) {
    val p = c.getSharedPreferences("shop", Context.MODE_PRIVATE)
    themeMode = p.getInt("theme", 0)
    hour24 = p.getBoolean("hour24", false)
    soundOn = p.getBoolean("sound", true)
    vibrateOn = p.getBoolean("vibrate", true)
}

@Composable fun SettingsForm() {
    val context = LocalContext.current
    fun save() = context.getSharedPreferences("shop", Context.MODE_PRIVATE).edit()
        .putInt("theme", themeMode).putBoolean("hour24", hour24).putBoolean("sound", soundOn).putBoolean("vibrate", vibrateOn).apply()
    Column {
        Text("Theme")
        Row { listOf("System", "Light", "Dark").forEachIndexed { i, t ->
            TextButton({ themeMode = i; save() }) { Text(if (themeMode == i) "● $t" else t) }
        } }
        Row {
            FilterChip(selected = soundOn, onClick = { soundOn = !soundOn; save() }, label = { Text("🔊 Sound") })
            Spacer(Modifier.width(8.dp))
            FilterChip(selected = vibrateOn, onClick = { vibrateOn = !vibrateOn; save() }, label = { Text("📳 Vibration") })
        }
        Text("Time format")
        Row { listOf(false, true).forEach { full ->
            val t = if (full) "24 hour" else "12 hour"
            TextButton({ hour24 = full; save() }) { Text(if (hour24 == full) "● $t" else t) }
        } }
    }
}

@Composable fun QuickActions(go: (Int) -> Unit) {
    val actions = listOf("🛒 New sale" to 1, "📦 Products" to 2, "🧾 Report" to 3, "➕ Petty cash & Stock" to 4)
    Column {
        actions.chunked(2).forEach { pair ->
            Row { pair.forEach { (label, tab) ->
                Button({ go(tab) }, Modifier.weight(1f)) { Text(label) }
            } }
        }
    }
}
