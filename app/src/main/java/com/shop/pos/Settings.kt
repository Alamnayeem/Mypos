package com.shop.pos

import androidx.compose.foundation.clickable
import androidx.compose.ui.Alignment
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
var paper80 by mutableStateOf(false)
// VAT rate in hundredths of a percent: 750 means 7.5%. 0 means no VAT
var vatBp by mutableStateOf(0L)

fun loadSettings(c: Context) {
    val p = c.getSharedPreferences("shop", Context.MODE_PRIVATE)
    themeMode = p.getInt("theme", 0)
    hour24 = p.getBoolean("hour24", false)
    soundOn = p.getBoolean("sound", true)
    paper80 = p.getBoolean("paper80", false)
    vatBp = p.getLong("vat", 0L)
    vibrateOn = p.getBoolean("vibrate", true)
}

@Composable fun SettingsForm() {
    val context = LocalContext.current
    fun save() = context.getSharedPreferences("shop", Context.MODE_PRIVATE).edit()
        .putInt("theme", themeMode).putBoolean("hour24", hour24).putBoolean("sound", soundOn).putBoolean("paper80", paper80).putLong("vat", vatBp).putBoolean("vibrate", vibrateOn).apply()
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
        var vat by remember { mutableStateOf(if (vatBp == 0L) "" else java.math.BigDecimal.valueOf(vatBp, 2).toPlainString()) }
        Input("VAT % (empty = no VAT)", vat, true) { vat = it }
        Button({
            val v = paisa(vat)
            if (v != null && v <= 10000L) { vatBp = v; save(); signal(context, Signal.SUCCESS) } else signal(context, Signal.ERROR)
        }) { Text("Save VAT") }
        Text("Receipt paper")
        Row {
            FilterChip(selected = !paper80, onClick = { paper80 = false; save() }, label = { Text("58 mm") })
            Spacer(Modifier.width(8.dp))
            FilterChip(selected = paper80, onClick = { paper80 = true; save() }, label = { Text("80 mm") })
        }
        Text("Time format")
        Row { listOf(false, true).forEach { full ->
            val t = if (full) "24 hour" else "12 hour"
            TextButton({ hour24 = full; save() }) { Text(if (hour24 == full) "● $t" else t) }
        } }
    }
}

@Composable fun QuickActions(go: (Int) -> Unit) {
    val actions = listOf("🛒 New sale" to 1, "📦 Products" to 2, "🧾 Reports" to 3, "💵 Petty cash" to 4, "🧰 Tools" to 5)
    Column {
        actions.chunked(3).forEach { group ->
            Row { group.forEach { (label, tab) ->
                val (icon, name) = label.split(" ", limit = 2)
                Card(Modifier.weight(1f).padding(4.dp).clickable { go(tab) },
                    colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.secondaryContainer)) {
                    Column(Modifier.fillMaxWidth().padding(14.dp), horizontalAlignment = Alignment.CenterHorizontally) {
                        Text(icon, style = MaterialTheme.typography.headlineMedium)
                        Text(name, style = MaterialTheme.typography.labelMedium)
                    }
                }
            } }
        }
    }
}
