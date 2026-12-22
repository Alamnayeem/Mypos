package com.shop.pos

import android.content.Context
import androidx.compose.foundation.layout.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext

// 0 = phone setting, 1 = light, 2 = dark
var themeMode by mutableStateOf(0)
var hour24 by mutableStateOf(false)

fun loadSettings(c: Context) {
    val p = c.getSharedPreferences("shop", Context.MODE_PRIVATE)
    themeMode = p.getInt("theme", 0)
    hour24 = p.getBoolean("hour24", false)
}

@Composable fun SettingsForm() {
    val context = LocalContext.current
    fun save() = context.getSharedPreferences("shop", Context.MODE_PRIVATE).edit()
        .putInt("theme", themeMode).putBoolean("hour24", hour24).apply()
    Column {
        Text("থিম")
        Row { listOf("ফোন অনুযায়ী", "লাইট", "ডার্ক").forEachIndexed { i, t ->
            TextButton({ themeMode = i; save() }) { Text(if (themeMode == i) "● $t" else t) }
        } }
        Text("সময়")
        Row { listOf(false, true).forEach { full ->
            val t = if (full) "২৪ ঘণ্টা" else "১২ ঘণ্টা"
            TextButton({ hour24 = full; save() }) { Text(if (hour24 == full) "● $t" else t) }
        } }
    }
}

@Composable fun QuickActions(go: (Int) -> Unit) {
    val actions = listOf("🛒 নতুন বিক্রি" to 1, "📦 পণ্য" to 2, "🧾 রিপোর্ট" to 3, "➕ খরচ ও স্টক" to 4)
    Column {
        actions.chunked(2).forEach { pair ->
            Row { pair.forEach { (label, tab) ->
                Button({ go(tab) }, Modifier.weight(1f)) { Text(label) }
            } }
        }
    }
}
