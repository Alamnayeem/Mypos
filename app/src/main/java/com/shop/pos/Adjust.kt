package com.shop.pos

import android.widget.Toast
import androidx.compose.foundation.layout.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.platform.LocalContext
import kotlinx.coroutines.launch

@Composable fun Adjust(store: Store, products: List<Product>, entries: List<Entry>) {
    var search by remember { mutableStateOf("") }
    var count by remember { mutableStateOf("") }
    var reason by remember { mutableStateOf("") }
    var picked by remember { mutableStateOf<Long?>(null) }
    val scope = rememberCoroutineScope()
    val context = LocalContext.current
    Column {
        Input("পণ্য খুঁজুন", search) { search = it; picked = null }
        products.filter { it.name.contains(search, true) }.take(10).forEach { p ->
            Line((if (picked == p.id) "✅ " else "") + p.name, "এখন স্টক ${p.stock}") { picked = p.id }
        }
        Input("গুনে পাওয়া আসল স্টক", count, true) { count = it }
        Input("কারণ (নষ্ট, হারানো, গণনায় ভুল)", reason) { reason = it }
        Button({
            val p = products.find { it.id == picked }
            val q = count.toIntOrNull()
            if (p == null || q == null || q < 0 || q == p.stock || reason.isBlank())
                Toast.makeText(context, "পণ্য, নতুন স্টক ও কারণ দিন", Toast.LENGTH_SHORT).show()
            else {
                val note = "${p.name}: ${p.stock} → $q (${reason.trim()})"
                picked = null; count = ""; reason = ""
                scope.launch { store.adjust(Entry(time = System.currentTimeMillis(), type = "adjust", title = note, amount = 0), p.id, q - p.stock) }
            }
        }) { Text("স্টক ঠিক করুন") }
        entries.filter { it.type == "adjust" }.take(30).forEach { Line(it.title) }
    }
}
