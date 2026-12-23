package com.shop.pos

import android.content.Context
import android.content.Intent
import android.print.PrintAttributes
import android.print.PrintManager
import android.text.TextUtils
import android.webkit.WebView
import android.webkit.WebViewClient
import android.widget.Toast
import androidx.activity.compose.BackHandler
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.platform.LocalContext
import com.google.mlkit.vision.codescanner.GmsBarcodeScanning
import kotlinx.coroutines.launch
import java.text.SimpleDateFormat
import java.util.*

fun scan(c: Context, found: (String) -> Unit) {
    GmsBarcodeScanning.getClient(c).startScan()
        .addOnSuccessListener { code -> code.rawValue?.let(found) }
        .addOnFailureListener { Toast.makeText(c, "Scanner did not start, try again with internet", Toast.LENGTH_LONG).show() }
}

fun share(c: Context, text: String) {
    val send = Intent(Intent.ACTION_SEND).setType("text/plain").putExtra(Intent.EXTRA_TEXT, text)
    c.startActivity(Intent.createChooser(send, "Share"))
}

private var printing: WebView? = null

fun print(c: Context, title: String, text: String) {
    val web = WebView(c)
    web.webViewClient = object : WebViewClient() {
        override fun onPageFinished(view: WebView, url: String?) {
            val manager = c.getSystemService(Context.PRINT_SERVICE) as PrintManager
            manager.print(title, view.createPrintDocumentAdapter(title), PrintAttributes.Builder().build())
        }
    }
    web.loadDataWithBaseURL(null, "<meta charset='utf-8'><pre style='white-space:pre-wrap;font-size:14px'>" +
        TextUtils.htmlEncode(text) + "</pre>", "text/html", "utf-8", null)
    printing = web
}

private fun date(t: Long) = SimpleDateFormat(if (hour24) "dd-MM-yyyy HH:mm" else "dd-MM-yyyy hh:mm a", Locale.US).format(Date(t))

fun shopHeader(c: Context): String {
    val p = c.getSharedPreferences("shop", Context.MODE_PRIVATE)
    return listOf("name", "address", "phone").mapNotNull { p.getString(it, null) }
        .filter { it.isNotBlank() }.joinToString("\n")
}

fun invoice(s: Sale, header: String): String {
    val paid = listOf("Cash" to s.cash, "bKash" to s.bkash, "Nagad" to s.nagad, "Rocket" to s.rocket, "Pubali" to s.bank, "DBBL" to s.card)
        .filter { it.second > 0 }.joinToString("\n") { "${it.first}: ${tk(it.second)}" }
    return "$header\nSales Receipt #${s.id}\n${date(s.time)}\n${s.customer}\n----------------\n${s.items}\n----------------\n" +
        "Grand total: ${tk(s.total)}\n$paid\nThank you"
}

@Composable fun Reports(store: Store, sales: List<Sale>, entries: List<Entry>) {
    var range by remember { mutableStateOf(0) }
    var selected by remember { mutableStateOf<Sale?>(null) }
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val products by remember { store.products() }.collectAsState(emptyList())
    var confirm by remember { mutableStateOf(false) }
    BackHandler(enabled = selected != null) { selected = null; confirm = false }
    val names = listOf("Today", "7 days", "This month", "All")
    val start = Calendar.getInstance().apply {
        set(Calendar.HOUR_OF_DAY, 0); set(Calendar.MINUTE, 0); set(Calendar.SECOND, 0); set(Calendar.MILLISECOND, 0)
        if (range == 1) add(Calendar.DAY_OF_MONTH, -6)
        if (range == 2) set(Calendar.DAY_OF_MONTH, 1)
        if (range == 3) timeInMillis = 0
    }.timeInMillis
    val list = sales.filter { it.time >= start }
    val other = entries.filter { it.time >= start }
    fun sum(type: String) = other.filter { it.type == type }.sumOf { it.amount }
    val profit = list.sumOf { it.profit }
    val cashHand = list.sumOf { it.cash } -
        sum("expense") - sum("purchase")
    val report = "Report: ${names[range]} (${date(System.currentTimeMillis())})\n" +
        "Sales: ${tk(list.sumOf { it.total })} (${list.size})\nProfit: ${tk(profit)}\n" +
        "Stock purchase: ${tk(sum("purchase"))}\n" +
        "Cash in hand (without opening cash): ${tk(cashHand)}"

    LazyColumn {
        val s = selected
        if (s != null) item {
            val text = invoice(s, shopHeader(context))
            Text(text)
            Row {
                Button({ share(context, text) }) { Text("Share") }
                TextButton({ print(context, "invoice-${s.id}", text) }) { Text("Print / PDF") }
                TextButton({ selected = null; confirm = false }) { Text("Back") }
            }
            if (s.lines.isNotBlank()) TextButton({
                if (!confirm) confirm = true
                else scope.launch {
                    try { store.cancel(s); selected = null }
                    catch (e: Exception) { Toast.makeText(context, "Cannot void: a returned item is already sold", Toast.LENGTH_LONG).show() }
                    confirm = false
                }
            }) { Text(if (confirm) "Confirm void bill?" else "Void bill") }
        } else {
            item { DailySheet(sales) }
            item {
                Row { names.forEachIndexed { i, n -> TextButton({ range = i }) { Text(if (range == i) "● $n" else n) } } }
                Text(report)
                Button({ share(context, report) }) { Text("Share report") }
            }
            item {
                Text("Sales in last 7 days")
                val days = (6 downTo 0).map { back ->
                    val day = Calendar.getInstance().apply { add(Calendar.DAY_OF_MONTH, -back) }.time
                    val f = SimpleDateFormat("dd-MM-yyyy", Locale.US)
                    val key = f.format(day)
                    key to sales.filter { f.format(Date(it.time)) == key }.sumOf { it.total }
                }
                val max = days.maxOf { it.second }.coerceAtLeast(1)
                days.forEach { (day, total) ->
                    Text("$day  ${tk(total)}", style = MaterialTheme.typography.bodySmall)
                    Box(Modifier.fillMaxWidth(total.toFloat() / max).height(8.dp).background(MaterialTheme.colorScheme.primary))
                }
            }
            item {
                val sold = mutableMapOf<Long, Int>()
                list.filter { it.lines.isNotBlank() }.forEach { sale ->
                    sale.lines.split(",").forEach {
                        val (id, q) = it.split(":")
                        sold[id.toLong()] = (sold[id.toLong()] ?: 0) + q.toInt()
                    }
                }
                Text("Best sellers (${names[range]})", style = MaterialTheme.typography.titleMedium)
                sold.entries.sortedByDescending { it.value }.take(10).forEach { entry ->
                    Text("${products.find { it.id == entry.key }?.name ?: "Deleted product"}: ${entry.value}")
                }
            }
            items(list, key = { it.id }) { sale ->
                Line("#${sale.id}  ${tk(sale.total)}  ${sale.customer}", date(sale.time)) { selected = sale }
            }
        }
    }
}
