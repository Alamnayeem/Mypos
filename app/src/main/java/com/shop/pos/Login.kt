package com.shop.pos

import android.content.Context
import android.widget.Toast
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.background
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.ui.unit.dp
import java.security.MessageDigest

private fun hash(s: String) = MessageDigest.getInstance("SHA-256").digest(s.toByteArray()).joinToString("") { "%02x".format(it) }
private fun prefs(c: Context) = c.getSharedPreferences("shop", Context.MODE_PRIVATE)

@Composable fun PinField(label: String, value: String, set: (String) -> Unit) {
    OutlinedTextField(value, set, Modifier.fillMaxWidth(), label = { Text(label) }, singleLine = true,
        visualTransformation = PasswordVisualTransformation(),
        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.NumberPassword))
}

@Composable fun Root(db: Db) {
    var role by remember { mutableStateOf("") }
    var pin by remember { mutableStateOf("") }
    val context = LocalContext.current
    fun toast(s: String) = Toast.makeText(context, s, Toast.LENGTH_SHORT).show()
    Surface(Modifier.fillMaxSize()) {
        if (role.isEmpty()) {
            val saved = prefs(context).getString("pin", null)
            Column(Modifier.padding(24.dp), verticalArrangement = Arrangement.Center, horizontalAlignment = Alignment.CenterHorizontally) {
                Surface(shape = MaterialTheme.shapes.large, color = MaterialTheme.colorScheme.primaryContainer) {
                    Text("🛍️", Modifier.padding(24.dp), style = MaterialTheme.typography.displayMedium)
                }
                Text("Shop POS", Modifier.padding(16.dp), style = MaterialTheme.typography.headlineLarge)
                PinField(if (saved == null) "Create admin PIN (4+ digits)" else "Admin PIN", pin) { pin = it }
                Button({
                    if (saved == null && pin.length < 4) toast("Use at least 4 digits")
                    else if (saved != null && hash(pin) != saved) { signal(context, Signal.ERROR); toast("Wrong PIN") }
                    else {
                        if (saved == null) prefs(context).edit().putString("pin", hash(pin)).apply()
                        pin = ""; role = "admin"
                    }
                }, Modifier.fillMaxWidth()) { Text("Admin login") }
                if (saved != null) OutlinedButton({ pin = ""; role = "user" }, Modifier.fillMaxWidth()) { Text("User (cashier) login") }
            }
        } else Column {
            Row(Modifier.background(Brush.horizontalGradient(listOf(Color(0xFF4F46E5), Color(0xFF7C3AED))))
                .padding(horizontal = 16.dp, vertical = 4.dp), verticalAlignment = Alignment.CenterVertically) {
                Text(if (role == "admin") "Admin panel" else "User", Modifier.weight(1f), color = Color.White, style = MaterialTheme.typography.titleLarge)
                TextButton({ role = "" }) { Text("Logout", color = Color.White) }
            }
            Box(Modifier.weight(1f)) { if (role == "admin") App(db) else UserApp(db) }
        }
    }
}

@Composable fun UserApp(db: Db) {
    val store = remember { db.store() }
    val products by remember { store.products() }.collectAsState(emptyList())
    val cart = remember { mutableStateMapOf<Long, Int>() }
    val sales by remember { store.sales() }.collectAsState(emptyList())
    var tab by remember { mutableStateOf(0) }
    var search by remember { mutableStateOf("") }
    Scaffold(bottomBar = {
        NavigationBar {
            listOf("Sale", "Stock", "Daily", "Petty").forEachIndexed { i, t ->
                NavigationBarItem(selected = tab == i, onClick = { tab = i }, icon = { Text(listOf("🛒", "📦", "🧾", "💵")[i]) }, label = { Text(t) })
            }
        }
    }) { pad ->
        Box(Modifier.padding(pad).padding(12.dp).fillMaxSize()) {
            if (tab == 0) Pos(store, products, cart, admin = false)
            else if (tab == 2) Column(Modifier.verticalScroll(rememberScrollState())) { DailySheet(sales) }
            else if (tab == 3) PettyCash(store, admin = false)
            else Column {
                Input("Search stock", search) { search = it }
                LazyColumn {
                    items(products.filter { it.name.contains(search, true) || it.barcode.contains(search) }, key = { it.id }) { p ->
                        Line(p.name, "Price ${tk(p.sell)} • Stock ${p.stock} ${p.unit}", p.image)
                    }
                }
            }
        }
    }
}

@Composable fun ChangePin() {
    val context = LocalContext.current
    var pin by remember { mutableStateOf("") }
    Column {
        PinField("New admin PIN", pin) { pin = it }
        Button({
            if (pin.length >= 4) {
                prefs(context).edit().putString("pin", hash(pin)).apply()
                pin = ""
                Toast.makeText(context, "PIN changed", Toast.LENGTH_SHORT).show()
            } else Toast.makeText(context, "Use at least 4 digits", Toast.LENGTH_SHORT).show()
        }) { Text("Change PIN") }
    }
}
