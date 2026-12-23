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
        Input("Search product", search) { search = it; picked = null }
        products.filter { it.name.contains(search, true) }.take(10).forEach { p ->
            Line((if (picked == p.id) "✅ " else "") + p.name, "Current stock ${p.stock}") { picked = p.id }
        }
        Input("Actual counted stock", count, true) { count = it }
        Input("Reason (damaged, lost, miscounted)", reason) { reason = it }
        Button({
            val p = products.find { it.id == picked }
            val q = count.toIntOrNull()
            if (p == null || q == null || q < 0 || q == p.stock || reason.isBlank())
                Toast.makeText(context, "Enter product, new stock and reason", Toast.LENGTH_SHORT).show()
            else {
                val note = "${p.name}: ${p.stock} → $q (${reason.trim()})"
                picked = null; count = ""; reason = ""
                scope.launch { store.adjust(Entry(time = System.currentTimeMillis(), type = "adjust", title = note, amount = 0), p.id, q - p.stock) }
            }
        }) { Text("Fix stock") }
        entries.filter { it.type == "adjust" }.take(30).forEach { Line(it.title) }
    }
}
