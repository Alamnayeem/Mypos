package com.shop.pos

import android.content.Context
import android.print.PrintAttributes
import android.print.PrintManager
import android.text.TextUtils
import android.webkit.WebView
import android.webkit.WebViewClient
import android.widget.Toast
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import com.google.zxing.BarcodeFormat
import com.google.zxing.EncodeHintType
import com.google.zxing.MultiFormatWriter
import kotlinx.coroutines.launch
import java.text.SimpleDateFormat
import java.util.*

private fun toast(c: Context, s: String, ok: Boolean = false) {
    signal(c, if (ok) Signal.SUCCESS else Signal.ERROR)
    Toast.makeText(c, s, Toast.LENGTH_SHORT).show()
}

@Composable fun Tools(store: Store, products: List<Product>, sales: List<Sale>, entries: List<Entry>) {
    var page by remember { mutableStateOf(0) }
    Column(Modifier.verticalScroll(rememberScrollState())) {
        Row {
            listOf("Labels", "Purchases", "Closing").forEachIndexed { i, t ->
                FilterChip(selected = page == i, onClick = { page = i }, label = { Text(t) })
                Spacer(Modifier.width(8.dp))
            }
        }
        when (page) {
            0 -> Labels(store, products)
            1 -> Purchases(store, products, entries)
            else -> Closing(store, sales, entries)
        }
    }
}

private var labelView: WebView? = null

private fun printLabels(c: Context, p: Product, code: String, copies: Int, a4: Boolean) {
    val m = MultiFormatWriter().encode(code, BarcodeFormat.CODE_128, 1, 1, mapOf(EncodeHintType.MARGIN to 10))
    val bars = (0 until m.width).filter { m.get(it, 0) }.joinToString("") { "<rect x='$it' width='1' height='40'/>" }
    val shop = c.getSharedPreferences("shop", Context.MODE_PRIVATE).getString("name", "") ?: ""
    val label = "<div class='l'><b>${TextUtils.htmlEncode(shop)}</b><div>${TextUtils.htmlEncode(p.name)}</div>" +
        "<svg viewBox='0 0 ${m.width} 40' preserveAspectRatio='none' width='100%' height='42'>$bars</svg>" +
        "<div>${TextUtils.htmlEncode(code)}</div><div class='p'>${tk(p.sell)}</div></div>"
    val css = "@page{margin:${if (a4) "8mm" else "0"}}body{margin:0;font-family:sans-serif;font-size:11px;text-align:center}" +
        ".l{box-sizing:border-box;padding:5px;page-break-inside:avoid;border:1px dashed #999;display:inline-block;vertical-align:top;" +
        "width:${if (a4) "33%" else "100%"}}.p{font-size:15px;font-weight:bold}"
    val size = if (a4) PrintAttributes.MediaSize.ISO_A4
        else PrintAttributes.MediaSize("labels", "Labels", if (paper80) 3150 else 2283, 500 + copies * 1300)
    val web = WebView(c)
    web.webViewClient = object : WebViewClient() {
        override fun onPageFinished(view: WebView, url: String?) {
            val manager = c.getSystemService(Context.PRINT_SERVICE) as PrintManager
            manager.print("labels", view.createPrintDocumentAdapter("labels"), PrintAttributes.Builder().setMediaSize(size).build())
        }
    }
    web.loadDataWithBaseURL(null, "<meta charset='utf-8'><style>$css</style>" + label.repeat(copies), "text/html", "utf-8", null)
    labelView = web
}

// Search box that picks one product
@Composable private fun Picker(products: List<Product>, picked: Long?, pick: (Long?) -> Unit) {
    var search by remember { mutableStateOf("") }
    val chosen = products.find { it.id == picked }
    if (chosen != null) Line("✅ ${chosen.name}", "Stock ${chosen.stock} • ${tk(chosen.sell)} • tap to change") { pick(null) }
    else {
        Input("Search product or barcode", search) { search = it }
        products.filter { it.name.contains(search, true) || it.barcode == search }.take(6).forEach { p ->
            Line(p.name, "Stock ${p.stock} • ${tk(p.sell)}") { pick(p.id); search = "" }
        }
    }
}

@Composable private fun Labels(store: Store, products: List<Product>) {
    var picked by remember { mutableStateOf<Long?>(null) }
    var copies by remember { mutableStateOf("10") }
    var a4 by remember { mutableStateOf(false) }
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    Picker(products, picked) { picked = it }
    Input("Number of labels (1-200)", copies, true) { copies = it }
    Row {
        FilterChip(selected = !a4, onClick = { a4 = false }, label = { Text("Roll printer") })
        Spacer(Modifier.width(8.dp))
        FilterChip(selected = a4, onClick = { a4 = true }, label = { Text("A4 sticker sheet") })
    }
    Button({
        val p = products.find { it.id == picked }
        val n = copies.toIntOrNull()
        if (p == null || n == null || n !in 1..200) toast(context, "Pick a product and 1-200 labels")
        else {
            // A product without a barcode gets its own code, which is saved so the scanner finds it
            val code = p.barcode.ifBlank { "P" + p.id.toString().padStart(6, '0') }
            if (code.any { it.code !in 32..126 }) toast(context, "Barcode must use English letters or numbers")
            else {
                if (p.barcode.isBlank()) scope.launch { store.save(p.copy(barcode = code)) }
                printLabels(context, p, code, n, a4)
            }
        }
    }, Modifier.fillMaxWidth()) { Text("Print barcode labels") }
}

@Composable private fun Purchases(store: Store, products: List<Product>, entries: List<Entry>) {
    var picked by remember { mutableStateOf<Long?>(null) }
    var qty by remember { mutableStateOf("") }
    var cost by remember { mutableStateOf("") }
    var supplier by remember { mutableStateOf("") }
    var find by remember { mutableStateOf("") }
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    Text("New purchase", style = MaterialTheme.typography.titleMedium)
    Picker(products, picked) { id -> picked = id; supplier = products.find { it.id == id }?.supplier ?: "" }
    Input("Supplier", supplier) { supplier = it }
    Input("Quantity", qty, true) { qty = it }
    Input("Cost per piece", cost, true) { cost = it }
    Button({
        val p = products.find { it.id == picked }
        val q = qty.toIntOrNull()
        val a = paisa(cost)
        if (p == null || q == null || q <= 0 || a == null || a == 0L) toast(context, "Pick a product, quantity and cost")
        else {
            val note = "${p.name} × $q @ ${tk(a)} | ${supplier.trim().ifEmpty { "No supplier" }}"
            picked = null; qty = ""; cost = ""; supplier = ""
            scope.launch {
                store.purchase(Entry(time = System.currentTimeMillis(), type = "purchase", title = note, amount = a * q), p.id, q, a)
                toast(context, "Stock added", true)
            }
        }
    }, Modifier.fillMaxWidth()) { Text("Save purchase") }
    Text("Purchase history", style = MaterialTheme.typography.titleMedium)
    Input("Search product, supplier or month (12-2026)", find) { find = it }
    val format = SimpleDateFormat("dd-MM-yyyy", Locale.US)
    val list = entries.filter { it.type == "purchase" && (it.title + " " + format.format(Date(it.time))).contains(find, true) }
    Text("${list.size} purchases, total ${tk(list.sumOf { it.amount })}")
    list.take(100).forEach { Line(it.title, "${format.format(Date(it.time))} • ${tk(it.amount)}") }
}

@Composable private fun Closing(store: Store, sales: List<Sale>, entries: List<Entry>) {
    var opening by remember { mutableStateOf("") }
    var out by remember { mutableStateOf("") }
    var counted by remember { mutableStateOf("") }
    var doomed by remember { mutableStateOf<Long?>(null) }
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val format = SimpleDateFormat("dd-MM-yyyy", Locale.US)
    val day = format.format(Date())
    val today = sales.filter { format.format(Date(it.time)) == day }
    val closings = entries.filter { it.type == "closing" }
    val done = closings.any { it.method == day }
    val cashSale = today.sumOf { it.cash }
    val start = paisa(opening)
    val taken = paisa(out)
    val expected = (start ?: 0L) + cashSale - (taken ?: 0L)
    val real = paisa(counted)

    Text("Daily Closing $day", style = MaterialTheme.typography.titleLarge)
    Text("Total sale: ${tk(today.sumOf { it.total })}\nCash sale: ${tk(cashSale)}\nOther payments: ${tk(today.sumOf { it.total - it.cash })}")
    if (done) Text("✅ Today is already closed")
    else {
        Input("Opening cash in drawer", opening, true) { opening = it }
        Input("Cash taken out (bank, payments)", out, true) { out = it }
        Input("Counted cash now", counted, true) { counted = it }
        val diff = (real ?: 0L) - expected
        val result = if (diff == 0L) "Matched" else if (diff < 0) "Short ${tk(-diff)}" else "Extra ${tk(diff)}"
        Text("Expected cash: ${tk(expected)}", style = MaterialTheme.typography.titleLarge)
        if (counted.isNotBlank()) Text(result, style = MaterialTheme.typography.titleLarge)
        Button({
            if (counted.isBlank() || real == null || start == null || taken == null) toast(context, "Enter the counted cash")
            else {
                val note = "Sale ${tk(today.sumOf { it.total })}, opening ${tk(start)}, cash sale ${tk(cashSale)}, " +
                    "taken out ${tk(taken)}, expected ${tk(expected)}, counted ${tk(real)}: $result"
                scope.launch {
                    store.add(Entry(time = System.currentTimeMillis(), type = "closing", title = note, amount = real, method = day))
                    toast(context, "Day closed", true)
                }
            }
        }, Modifier.fillMaxWidth()) { Text("Close the day") }
    }
    Text("Closing history (tap twice to delete)", style = MaterialTheme.typography.titleMedium)
    closings.take(60).forEach { e ->
        Line(e.method, if (doomed == e.id) "Tap again to delete\n${e.title}" else e.title) {
            if (doomed != e.id) doomed = e.id else { doomed = null; scope.launch { store.deleteEntry(e) } }
        }
    }
    if (closings.isNotEmpty()) Button({
        print(context, "report", "Report: Daily Closing\n" + closings.take(31).joinToString("\n") { "${it.method}\n" + it.title.replace(", ", "\n") })
    }) { Text("Print history") }
}
