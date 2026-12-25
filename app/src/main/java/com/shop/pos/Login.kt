package com.shop.pos

import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.*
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
import androidx.compose.foundation.Image
import androidx.compose.ui.res.painterResource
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

// Name of the person who is logged in; printed on each bill
var currentUser = ""

private fun users(c: Context) = c.getSharedPreferences("users", Context.MODE_PRIVATE)

@Composable fun Root(db: Db) {
    var role by remember { mutableStateOf("") }
    var asAdmin by remember { mutableStateOf(false) }
    var id by remember { mutableStateOf("") }
    var pass by remember { mutableStateOf("") }
    val context = LocalContext.current
    fun fail(s: String) { signal(context, Signal.ERROR); Toast.makeText(context, s, Toast.LENGTH_SHORT).show() }
    fun enter(newRole: String, name: String) { currentUser = name; id = ""; pass = ""; role = newRole; signal(context, Signal.SUCCESS) }
    Surface(Modifier.fillMaxSize()) {
        if (role.isEmpty()) {
            val pin = prefs(context).getString("pin", null)
            Column(Modifier.verticalScroll(rememberScrollState()).padding(24.dp), horizontalAlignment = Alignment.CenterHorizontally) {
                Image(painterResource(R.drawable.logo), contentDescription = null, modifier = Modifier.size(120.dp))
                Text(prefs(context).getString("name", "")?.ifBlank { null } ?: "Shop POS", Modifier.padding(16.dp),
                    style = MaterialTheme.typography.headlineLarge)
                if (pin == null) {
                    PinField("Create admin PIN (4+ digits)", pass) { pass = it }
                    Button({
                        if (pass.length < 4) fail("Use at least 4 digits")
                        else { prefs(context).edit().putString("pin", hash(pass)).apply(); enter("admin", "Admin") }
                    }, Modifier.fillMaxWidth()) { Text("Create admin") }
                } else {
                    Row {
                        FilterChip(selected = !asAdmin, onClick = { asAdmin = false; pass = "" }, label = { Text("User") })
                        Spacer(Modifier.width(8.dp))
                        FilterChip(selected = asAdmin, onClick = { asAdmin = true; pass = "" }, label = { Text("Admin") })
                    }
                    if (!asAdmin) Input("User ID", id) { id = it }
                    OutlinedTextField(pass, { pass = it }, Modifier.fillMaxWidth(), singleLine = true,
                        label = { Text(if (asAdmin) "Admin PIN" else "Password") }, visualTransformation = PasswordVisualTransformation())
                    Button({
                        val name = id.trim().lowercase()
                        if (asAdmin) { if (hash(pass) == pin) enter("admin", "Admin") else fail("Wrong PIN") }
                        else if (users(context).getString(name, null) == hash(pass)) enter("user", name)
                        else fail("Wrong ID or password")
                    }, Modifier.fillMaxWidth()) { Text("Login") }
                }
            }
        } else Column {
            Row(Modifier.background(Brush.horizontalGradient(listOf(Color(0xFF0B3B8C), Color(0xFF0F9D8A))))
                .padding(horizontal = 16.dp, vertical = 4.dp), verticalAlignment = Alignment.CenterVertically) {
                Text(if (role == "admin") "Admin panel" else "👤 $currentUser", Modifier.weight(1f), color = Color.White,
                    style = MaterialTheme.typography.titleLarge)
                TextButton({ role = "" }) { Text("Logout", color = Color.White) }
            }
            Box(Modifier.weight(1f)) { if (role == "admin") App(db) else UserApp(db) }
        }
    }
}

@Composable fun UsersForm() {
    val context = LocalContext.current
    var id by remember { mutableStateOf("") }
    var pass by remember { mutableStateOf("") }
    var doomed by remember { mutableStateOf("") }
    var names by remember { mutableStateOf(users(context).all.keys.sorted()) }
    fun toast(s: String) = Toast.makeText(context, s, Toast.LENGTH_SHORT).show()
    Column {
        Text("Users (cashiers)", style = MaterialTheme.typography.titleLarge)
        Input("User ID", id) { id = it }
        Input("Password (4+ characters)", pass) { pass = it }
        Button({
            val name = id.trim().lowercase()
            if (name.isEmpty() || pass.length < 4) toast("Enter an ID and a 4+ character password")
            else {
                users(context).edit().putString(name, hash(pass)).apply()
                names = (names + name).distinct().sorted(); id = ""; pass = ""; toast("User saved")
            }
        }) { Text("Save user") }
        names.forEach { name ->
            Line("👤 $name", if (doomed == name) "Tap again to delete" else "Tap to delete") {
                if (doomed != name) doomed = name
                else { users(context).edit().remove(name).apply(); names = names - name; doomed = "" }
            }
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
                NavigationBarItem(selected = tab == i, onClick = { tab = i }, icon = { Icon(listOf(Icons.Filled.ShoppingCart, Icons.Filled.List, Icons.Filled.DateRange, Icons.Filled.Menu)[i], contentDescription = null) }, label = { Text(t) })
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
