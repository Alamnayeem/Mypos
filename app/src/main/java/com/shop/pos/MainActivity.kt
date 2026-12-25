package com.shop.pos

import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.*
import androidx.compose.foundation.background
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.ui.Alignment
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.text.font.FontWeight
import android.os.Bundle
import android.widget.Toast
import androidx.activity.ComponentActivity
import androidx.activity.compose.BackHandler
import androidx.activity.compose.setContent
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import kotlinx.coroutines.launch
import java.text.SimpleDateFormat
import java.util.*

fun tk(v: Long) = "৳" + String.format(Locale.US, "%.2f", v / 100.0)
fun paisa(s: String): Long? = if (s.isBlank()) 0L else s.trim().toBigDecimalOrNull()?.movePointRight(2)?.toLong()?.takeIf { it >= 0 }

class MainActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        val db = Db.get(this)
        loadSettings(this)
        setContent {
            AppTheme(themeMode == 2 || themeMode == 0 && isSystemInDarkTheme()) { Root(db) }
        }
    }
}

@Composable fun App(db: Db) {
    val store = remember { db.store() }
    val entries by remember { store.entries() }.collectAsState(emptyList())
    var tab by remember { mutableStateOf(0) }
    val products by remember { store.products() }.collectAsState(emptyList())
    val sales by remember { store.sales() }.collectAsState(emptyList())
    val cart = remember { mutableStateMapOf<Long, Int>() }
    Scaffold(bottomBar = {
        NavigationBar {
            listOf("Home", "Sales", "Products", "Reports", "More", "Tools").forEachIndexed { i, t ->
                NavigationBarItem(selected = tab == i, onClick = { tab = i }, icon = { Icon(listOf(Icons.Filled.Home, Icons.Filled.ShoppingCart, Icons.Filled.List, Icons.Filled.DateRange, Icons.Filled.Menu, Icons.Filled.Build)[i], contentDescription = null) }, label = { Text(t) })
            }
        }
    }) { pad ->
        Box(Modifier.padding(pad).padding(12.dp).fillMaxSize()) {
            when (tab) {
                0 -> Dashboard(products, sales, entries) { tab = it }
                1 -> Pos(store, products, cart)
                2 -> Products(store, products, cart)
                5 -> Tools(store, products, sales, entries)
                3 -> Reports(store, sales, entries)
                else -> More(db, products, sales, entries)
            }
        }
    }
}

@Composable fun Line(title: String, sub: String = "", image: String = "", onClick: () -> Unit = {}) {
    Card(Modifier.fillMaxWidth().padding(vertical = 4.dp).clickable(onClick = onClick),
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
        elevation = CardDefaults.cardElevation(defaultElevation = 2.dp)) {
        Row(Modifier.padding(12.dp), verticalAlignment = Alignment.CenterVertically) {
            if (image.isNotBlank()) Photo(image)
            else Surface(Modifier.size(42.dp), shape = CircleShape, color = MaterialTheme.colorScheme.primaryContainer) {
                Box(contentAlignment = Alignment.Center) {
                    Text(title.firstOrNull { it.isLetterOrDigit() }?.uppercase() ?: "•", fontWeight = FontWeight.Bold)
                }
            }
            Column(Modifier.padding(start = 12.dp).weight(1f)) {
                Text(title, style = MaterialTheme.typography.titleMedium)
                if (sub.isNotEmpty()) Text(sub, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
        }
    }
}

@Composable fun Input(label: String, value: String, number: Boolean = false, set: (String) -> Unit) {
    OutlinedTextField(value, set, Modifier.fillMaxWidth().padding(vertical = 3.dp), label = { Text(label) }, singleLine = true,
        shape = MaterialTheme.shapes.medium,
        leadingIcon = if (label.startsWith("Search")) ({ Icon(Icons.Filled.Search, contentDescription = null) }) else null,
        colors = OutlinedTextFieldDefaults.colors(focusedContainerColor = MaterialTheme.colorScheme.surface,
            unfocusedContainerColor = MaterialTheme.colorScheme.surface),
        keyboardOptions = KeyboardOptions(keyboardType = if (number) KeyboardType.Decimal else KeyboardType.Text))
}

@Composable fun Dashboard(products: List<Product>, sales: List<Sale>, entries: List<Entry>, go: (Int) -> Unit) {
    val format = SimpleDateFormat("dd-MM-yyyy", Locale.US)
    val day = format.format(Date())
    val today = sales.filter { format.format(Date(it.time)) == day }
    val low = products.filter { it.stock <= it.minStock }.sortedBy { it.stock }
    val context = LocalContext.current
    val paid = listOf("Cash" to today.sumOf { it.cash }, "bKash" to today.sumOf { it.bkash }, "DBBL" to today.sumOf { it.card },
        "Pubali" to today.sumOf { it.bank }, "Nagad" to today.sumOf { it.nagad }, "Rocket" to today.sumOf { it.rocket })
    LazyColumn {
        item {
            Box(Modifier.fillMaxWidth().clip(MaterialTheme.shapes.large)
                .background(Brush.linearGradient(listOf(Color(0xFF0B3B8C), Color(0xFF0F9D8A)))).padding(20.dp)) {
                Column {
                    Text("Today's sales • $day", color = Color.White.copy(alpha = 0.85f))
                    Text(tk(today.sumOf { it.total }), color = Color.White, style = MaterialTheme.typography.displaySmall)
                    Text("${today.size} bills   •   Profit ${tk(today.sumOf { it.profit })}", color = Color.White)
                }
            }
            Row { listOf("Products" to products.size, "Low stock" to low.count { it.stock > 0 }, "Out of stock" to low.count { it.stock == 0 }).forEach { (name, n) ->
                Card(Modifier.weight(1f).padding(4.dp), colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface)) {
                    Column(Modifier.padding(12.dp)) {
                        Text("$n", style = MaterialTheme.typography.headlineSmall, color = MaterialTheme.colorScheme.primary)
                        Text(name, style = MaterialTheme.typography.labelMedium)
                    }
                }
            } }
            SectionTitle("Quick actions")
            QuickActions(go)
            SectionTitle("Payments today")
            Card(Modifier.fillMaxWidth(), colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface)) {
                Column(Modifier.padding(16.dp)) {
                    paid.forEach { (name, amount) ->
                        Row(Modifier.padding(vertical = 4.dp)) {
                            Text(name, Modifier.weight(1f))
                            Text(tk(amount), fontWeight = FontWeight.Bold)
                        }
                    }
                }
            }
            if (low.isNotEmpty()) {
                SectionTitle("Products to buy")
                FilledTonalButton({
                    share(context, "Purchase list\n\n" + low.groupBy { it.supplier.ifBlank { "No supplier" } }.entries.joinToString("\n\n") { group ->
                        group.key + "\n" + group.value.joinToString("\n") { "• ${it.name} (left ${it.stock} ${it.unit})" }
                    })
                }) { Text("Share purchase list") }
            }
        }
        items(low) { p -> Line(p.name, "Stock ${p.stock} ${p.unit}  ${p.supplier}", p.image) { go(2) } }
    }
}

@Composable fun SectionTitle(text: String) {
    Text(text, Modifier.padding(top = 16.dp, bottom = 8.dp), style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold)
}

@Composable fun Products(store: Store, products: List<Product>, cart: MutableMap<Long, Int>) {
    var edit by remember { mutableStateOf<Product?>(null) }
    var search by remember { mutableStateOf("") }
    val e = edit
    if (e != null) { Editor(store, e, products, cart) { edit = null }; return }
    Column {
        Button({ edit = Product(name = "", barcode = "", buy = 0, sell = 0, stock = 0, minStock = 5) }) { Text("+ New product") }
        Input("Name, barcode, category, supplier", search) { search = it }
        LazyColumn {
            items(products.filter { it.name.contains(search, true) || it.barcode.contains(search) || it.category.contains(search, true) || it.supplier.contains(search, true) }, key = { it.id }) { p ->
                Line(p.name, "Price ${tk(p.sell)} • Stock ${p.stock} ${p.unit} ${p.category}" + if (p.stock <= p.minStock) " ⚠️" else "", p.image) { edit = p }
            }
        }
    }
}

@Composable fun Editor(store: Store, p: Product, all: List<Product>, cart: MutableMap<Long, Int>, done: () -> Unit) {
    fun money(v: Long) = if (v == 0L) "" else (v / 100.0).toString()
    var name by remember { mutableStateOf(p.name) }
    var code by remember { mutableStateOf(p.barcode) }
    var buy by remember { mutableStateOf(money(p.buy)) }
    var sell by remember { mutableStateOf(money(p.sell)) }
    var stock by remember { mutableStateOf(p.stock.toString()) }
    var min by remember { mutableStateOf(p.minStock.toString()) }
    var category by remember { mutableStateOf(p.category) }
    var supplier by remember { mutableStateOf(p.supplier) }
    var unit by remember { mutableStateOf(p.unit) }
    var image by remember { mutableStateOf(p.image) }
    var wholesale by remember { mutableStateOf(money(p.wholesale)) }
    var confirm by remember { mutableStateOf(false) }
    BackHandler(onBack = done)
    val scope = rememberCoroutineScope()
    val context = LocalContext.current
    LazyColumn { item {
        Photo(image)
        PhotoButton { image = it }
        Input("Product name", name) { name = it }
        Input("Barcode", code) { code = it }
        TextButton({ scan(context) { code = it } }) { Text("📷 Scan barcode") }
        Input("Category", category) { category = it }
        Input("Supplier", supplier) { supplier = it }
        Input("Unit (piece, packet, box)", unit) { unit = it }
        Input("Cost price", buy, true) { buy = it }
        Input("Selling price", sell, true) { sell = it }
        Input("Wholesale price (optional)", wholesale, true) { wholesale = it }
        Input("Stock", stock, true) { stock = it }
        Input("Low stock alert level", min, true) { min = it }
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            Button({
                val b = paisa(buy); val s = paisa(sell); val q = stock.toIntOrNull(); val m = min.toIntOrNull()
                val w = paisa(wholesale)
                val dup = code.isNotBlank() && all.any { it.id != p.id && it.barcode == code.trim() }
                if (name.isBlank() || b == null || s == null || w == null || q == null || q < 0 || m == null || dup)
                    Toast.makeText(context, if (dup) "This barcode already exists" else "Enter valid data", Toast.LENGTH_SHORT).show()
                else scope.launch { store.save(Product(p.id, name.trim(), code.trim(), b, s, q, m, category.trim(), supplier.trim(), unit.trim(), image, w)); done() }
            }) { Text("Save") }
            OutlinedButton(done) { Text("Back") }
            if (p.id != 0L) TextButton({
                if (!confirm) confirm = true else scope.launch { cart.remove(p.id); store.delete(p); done() }
            }) { Text(if (confirm) "Confirm delete?" else "Delete") }
        }
    } }
}

