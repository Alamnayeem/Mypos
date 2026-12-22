package com.shop.pos

import android.os.Bundle
import android.widget.Toast
import androidx.activity.ComponentActivity
import androidx.activity.compose.BackHandler
import androidx.activity.compose.setContent
import androidx.compose.foundation.clickable
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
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
            MaterialTheme(colorScheme = if (themeMode == 2 || themeMode == 0 && isSystemInDarkTheme()) darkColorScheme() else lightColorScheme()) { App(db) }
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
            listOf("ড্যাশবোর্ড", "বিক্রি", "পণ্য", "হিসাব", "আরও").forEachIndexed { i, t ->
                NavigationBarItem(selected = tab == i, onClick = { tab = i }, icon = { Text(listOf("🏠", "🛒", "📦", "🧾", "➕")[i]) }, label = { Text(t) })
            }
        }
    }) { pad ->
        Box(Modifier.padding(pad).padding(12.dp).fillMaxSize()) {
            when (tab) {
                0 -> Dashboard(products, sales, entries) { tab = it }
                1 -> Pos(store, products, cart)
                2 -> Products(store, products, cart)
                3 -> Reports(store, sales, entries)
                else -> More(db, products, sales, entries)
            }
        }
    }
}

@Composable fun Line(title: String, sub: String = "", image: String = "", onClick: () -> Unit = {}) {
    Card(Modifier.fillMaxWidth().padding(vertical = 4.dp).clickable(onClick = onClick)) {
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
    fun got(m: String, f: (Sale) -> Long) = m + " জমা" to tk(today.sumOf(f) + now.filter { it.type == "collect" && it.method == m }.sumOf { it.amount })
    val rows = listOf(
        "আজকের বিক্রি" to tk(today.sumOf { it.total }), "আজকের লাভ" to tk(today.sumOf { it.profit }),
        "আজকের খরচ" to tk(expense), "নিট লাভ" to tk(today.sumOf { it.profit } - expense),
        "বিক্রির সংখ্যা" to "${today.size}",
        got("Cash") { it.cash }, got("bKash") { it.bkash }, got("Nagad") { it.nagad },
        got("Rocket") { it.rocket }, got("Bank") { it.bank }, got("Card") { it.card },
        "মোট বাকি" to tk(sales.sumOf { it.due } - entries.filter { it.type == "collect" }.sumOf { it.amount }),
        "মোট পণ্য" to "${products.size}",
        "কম স্টক" to "${products.count { it.stock > 0 && it.stock <= it.minStock }}",
        "স্টক শেষ" to "${products.count { it.stock == 0 }}")
    LazyColumn {
        item { QuickActions(go) }
        items(rows) { Line(it.first + ":  " + it.second) }
        item { Text("যেসব পণ্য কিনতে হবে", style = MaterialTheme.typography.titleMedium) }
        item {
            val context = LocalContext.current
            val low = products.filter { it.stock <= it.minStock }
            if (low.isNotEmpty()) Button({
                val text = low.groupBy { it.supplier.ifBlank { "সাপ্লায়ার লেখা নেই" } }.entries.joinToString("\n\n") { group ->
                    group.key + "\n" + group.value.joinToString("\n") { "• ${it.name} (আছে ${it.stock} ${it.unit})" }
                }
                share(context, "কেনার তালিকা\n\n" + text)
            }) { Text("কেনার তালিকা শেয়ার") }
        }
        items(products.filter { it.stock <= it.minStock }.sortedBy { it.stock }) { p ->
            Line(p.name, "স্টক ${p.stock} ${p.unit}  ${p.supplier}")
        }
    }
}

@Composable fun Products(store: Store, products: List<Product>, cart: MutableMap<Long, Int>) {
    var edit by remember { mutableStateOf<Product?>(null) }
    var search by remember { mutableStateOf("") }
    val e = edit
    if (e != null) { Editor(store, e, products, cart) { edit = null }; return }
    Column {
        Button({ edit = Product(name = "", barcode = "", buy = 0, sell = 0, stock = 0, minStock = 5) }) { Text("+ নতুন পণ্য") }
        Input("নাম, বারকোড, ক্যাটাগরি, সাপ্লায়ার", search) { search = it }
        LazyColumn {
            items(products.filter { it.name.contains(search, true) || it.barcode.contains(search) || it.category.contains(search, true) || it.supplier.contains(search, true) }, key = { it.id }) { p ->
                Line(p.name, "দাম ${tk(p.sell)} • স্টক ${p.stock} ${p.unit} ${p.category}" + if (p.stock <= p.minStock) " ⚠️" else "", p.image) { edit = p }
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
        Input("পণ্যের নাম", name) { name = it }
        Input("বারকোড", code) { code = it }
        TextButton({ scan(context) { code = it } }) { Text("📷 বারকোড স্ক্যান") }
        Input("ক্যাটাগরি", category) { category = it }
        Input("সাপ্লায়ার", supplier) { supplier = it }
        Input("ইউনিট (পিস, প্যাকেট, বক্স)", unit) { unit = it }
        Input("কেনা দাম", buy, true) { buy = it }
        Input("বিক্রয় দাম", sell, true) { sell = it }
        Input("পাইকারি দাম (ঐচ্ছিক)", wholesale, true) { wholesale = it }
        Input("স্টক", stock, true) { stock = it }
        Input("কম স্টক সতর্কতা", min, true) { min = it }
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            Button({
                val b = paisa(buy); val s = paisa(sell); val q = stock.toIntOrNull(); val m = min.toIntOrNull()
                val w = paisa(wholesale)
                val dup = code.isNotBlank() && all.any { it.id != p.id && it.barcode == code.trim() }
                if (name.isBlank() || b == null || s == null || w == null || q == null || q < 0 || m == null || dup)
                    Toast.makeText(context, if (dup) "এই বারকোড আগেই আছে" else "সঠিক তথ্য দিন", Toast.LENGTH_SHORT).show()
                else scope.launch { store.save(Product(p.id, name.trim(), code.trim(), b, s, q, m, category.trim(), supplier.trim(), unit.trim(), image, w)); done() }
            }) { Text("সেভ") }
            OutlinedButton(done) { Text("ফিরে যান") }
            if (p.id != 0L) TextButton({
                if (!confirm) confirm = true else scope.launch { cart.remove(p.id); store.delete(p); done() }
            }) { Text(if (confirm) "নিশ্চিত ডিলিট?" else "ডিলিট") }
        }
    } }
}

@Composable fun Pos(store: Store, products: List<Product>, cart: MutableMap<Long, Int>) {
    var search by remember { mutableStateOf("") }
    var discount by remember { mutableStateOf("") }
    var cash by remember { mutableStateOf("") }
    var bkash by remember { mutableStateOf("") }
    var nagad by remember { mutableStateOf("") }
    var rocket by remember { mutableStateOf("") }
    var bank by remember { mutableStateOf("") }
    var card by remember { mutableStateOf("") }
    var customer by remember { mutableStateOf("") }
    var busy by remember { mutableStateOf(false) }
    val scope = rememberCoroutineScope()
    val context = LocalContext.current
    fun toast(s: String) = Toast.makeText(context, s, Toast.LENGTH_LONG).show()
    var bulk by remember { mutableStateOf(false) }
    val lines = products.filter { it.id in cart }
        .map { if (bulk && it.wholesale > 0) it.copy(sell = it.wholesale) else it }
    val sub = lines.sumOf { it.sell * cart.getValue(it.id) }
    val disc = paisa(discount); val c = paisa(cash); val b = paisa(bkash); val n = paisa(nagad)
    val r = paisa(rocket); val k = paisa(bank); val d = paisa(card)
    val total = sub - (disc ?: 0)
    val due = total - (c ?: 0) - (b ?: 0) - (n ?: 0) - (r ?: 0) - (k ?: 0) - (d ?: 0)
    LazyColumn {
        item {
            Input("পণ্য খুঁজুন / বারকোড", search) { search = it }
            Button({ scan(context) { code ->
                val p = products.find { it.barcode == code }
                if (p == null) toast("এই বারকোডের পণ্য নেই")
                else if ((cart[p.id] ?: 0) >= p.stock) toast("স্টক নেই")
                else cart[p.id] = (cart[p.id] ?: 0) + 1
            } }) { Text("📷 স্ক্যান") }
        }
        if (search.isNotBlank()) items(products.filter { it.name.contains(search, true) || it.barcode == search }.take(10)) { p ->
            Line("+ ${p.name}", "${tk(if (bulk && p.wholesale > 0) p.wholesale else p.sell)} • স্টক ${p.stock}") {
                val q = cart[p.id] ?: 0
                if (q < p.stock) { cart[p.id] = q + 1; search = "" } else toast("স্টক নেই")
            }
        }
        item {
            TextButton({ bulk = !bulk }) { Text(if (bulk) "✅ পাইকারি দামে বিক্রি" else "⬜ পাইকারি দামে বিক্রি") }
        }
        items(lines) { p ->
            val q = cart[p.id] ?: return@items
            Column {
                Text("${p.name}  ${tk(p.sell)} × $q = ${tk(p.sell * q)}")
                Row {
                    TextButton({ if (q > 1) cart[p.id] = q - 1 else cart.remove(p.id) }) { Text("−") }
                    TextButton({ if (q < p.stock) cart[p.id] = q + 1 else toast("স্টক নেই") }) { Text("+") }
                    TextButton({ cart.remove(p.id) }) { Text("বাদ") }
                }
            }
        }
        item {
            Input("ডিসকাউন্ট", discount, true) { discount = it }
            Text("মোট: ${tk(total)}", style = MaterialTheme.typography.headlineSmall)
            Input("Cash", cash, true) { cash = it }
            Input("bKash", bkash, true) { bkash = it }
            Input("Nagad", nagad, true) { nagad = it }
            Input("Rocket", rocket, true) { rocket = it }
            Input("Bank", bank, true) { bank = it }
            Input("Card", card, true) { card = it }
            Input("কাস্টমার (বাকি হলে আবশ্যক)", customer) { customer = it }
            Text("বাকি: ${tk(due)}")
            Button(enabled = !busy && lines.isNotEmpty(), modifier = Modifier.fillMaxWidth(), onClick = {
                if (disc == null || c == null || b == null || n == null || r == null || k == null || d == null || total < 0 || due < 0) toast("টাকার অঙ্ক ঠিক করুন")
                else if (due > 0 && customer.isBlank()) toast("কাস্টমারের নাম দিন")
                else {
                    busy = true
                    val sold = lines.associate { it.id to cart.getValue(it.id) }
                    val sale = Sale(time = System.currentTimeMillis(),
                        items = lines.joinToString("\n") { "${it.name} × ${sold[it.id]} = ${tk(it.sell * sold.getValue(it.id))}" },
                        customer = customer.trim(), total = total,
                        profit = total - lines.sumOf { it.buy * sold.getValue(it.id) }, cash = c, bkash = b, nagad = n, due = due, rocket = r, bank = k, card = d,
                        lines = sold.entries.joinToString(",") { "${it.key}:${it.value}" })
                    scope.launch {
                        try {
                            store.sell(sale, sold)
                            cart.clear(); bulk = false; discount = ""; cash = ""; bkash = ""; nagad = ""; rocket = ""; bank = ""; card = ""; customer = ""
                            toast("বিক্রি সম্পন্ন")
                        } catch (e: Exception) { toast("বিক্রি হয়নি, স্টক দেখুন") }
                        busy = false
                    }
                }
            }) { Text("বিক্রি সম্পন্ন করুন") }
        }
    }
}

