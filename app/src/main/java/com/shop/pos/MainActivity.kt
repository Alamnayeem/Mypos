package com.shop.pos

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
                NavigationBarItem(selected = tab == i, onClick = { tab = i }, icon = { Text(listOf("🏠", "🛒", "📦", "🧾", "➕", "🧰")[i]) }, label = { Text(t) })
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
    ElevatedCard(Modifier.fillMaxWidth().padding(vertical = 5.dp).clickable(onClick = onClick)) {
        Column(Modifier.padding(12.dp)) { Photo(image); Text(title); if (sub.isNotEmpty()) Text(sub, style = MaterialTheme.typography.bodySmall) }
    }
}

@Composable fun Input(label: String, value: String, number: Boolean = false, set: (String) -> Unit) {
    OutlinedTextField(value, set, Modifier.fillMaxWidth(), label = { Text(label) }, singleLine = true,
        keyboardOptions = KeyboardOptions(keyboardType = if (number) KeyboardType.Decimal else KeyboardType.Text))
}

@Composable fun Dashboard(products: List<Product>, sales: List<Sale>, entries: List<Entry>, go: (Int) -> Unit) {
    val start = Calendar.getInstance().apply {
        set(Calendar.HOUR_OF_DAY, 0); set(Calendar.MINUTE, 0); set(Calendar.SECOND, 0); set(Calendar.MILLISECOND, 0)
    }.timeInMillis
    val today = sales.filter { it.time >= start }
    val now = entries.filter { it.time >= start }
    val expense = now.filter { it.type == "expense" }.sumOf { it.amount }
    fun got(m: String, f: (Sale) -> Long) = m + " received" to tk(today.sumOf(f))
    val rows = listOf(
        "Today's sales" to tk(today.sumOf { it.total }), "Today's profit" to tk(today.sumOf { it.profit }),
        "Number of sales" to "${today.size}",
        got("Cash") { it.cash }, got("bKash") { it.bkash }, got("Nagad") { it.nagad },
        got("Rocket") { it.rocket }, got("Pubali") { it.bank }, got("DBBL") { it.card },
        "Total products" to "${products.size}",
        "Low stock" to "${products.count { it.stock > 0 && it.stock <= it.minStock }}",
        "Out of stock" to "${products.count { it.stock == 0 }}")
    LazyColumn {
        item { QuickActions(go) }
        items(rows.chunked(2)) { pair ->
            Row { pair.forEach { (title, value) ->
                ElevatedCard(Modifier.weight(1f).padding(4.dp)) {
                    Column(Modifier.padding(12.dp)) {
                        Text(title, style = MaterialTheme.typography.labelMedium)
                        Text(value, style = MaterialTheme.typography.titleLarge)
                    }
                }
            } }
        }
        item { Text("Products to buy", style = MaterialTheme.typography.titleMedium) }
        item {
            val context = LocalContext.current
            val low = products.filter { it.stock <= it.minStock }
            if (low.isNotEmpty()) Button({
                val text = low.groupBy { it.supplier.ifBlank { "No supplier" } }.entries.joinToString("\n\n") { group ->
                    group.key + "\n" + group.value.joinToString("\n") { "• ${it.name} (left ${it.stock} ${it.unit})" }
                }
                share(context, "Purchase list\n\n" + text)
            }) { Text("Share purchase list") }
        }
        items(products.filter { it.stock <= it.minStock }.sortedBy { it.stock }) { p ->
            Line(p.name, "Stock ${p.stock} ${p.unit}  ${p.supplier}")
        }
    }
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

