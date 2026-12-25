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

private fun esc(s: String) = TextUtils.htmlEncode(s)
private fun row(a: String, b: String, cls: String = "") = "<tr class='$cls'><td>${esc(a)}</td><td class='r'>${esc(b)}</td></tr>"

// Thermal invoice made from the invoice text: header ---- items ---- totals
private fun receiptHtml(text: String): String {
    val parts = text.split("----------------")
    val head = parts[0].lines().filter { it.isNotBlank() }
    val mark = head.indexOfFirst { it.startsWith("INVOICE") }.coerceAtLeast(0)
    val shop = head.take(mark)
    val item = Regex("^(.*) × (\\d+) = (.*)$")
    var number = 0
    val items = parts.getOrElse(1) { "" }.lines().filter { it.isNotBlank() }.joinToString("") { line ->
        val m = item.find(line)
        if (m == null) "<tr><td colspan='2' class='note'>${esc(line)}</td></tr>"
        else {
            val (name, qty, amount) = m.destructured
            val each = paisa(amount.removePrefix("৳"))?.let { it / qty.toLong().coerceAtLeast(1) }
            number++
            "<tr><td colspan='2'><b>$number. ${esc(name)}</b></td></tr>" + row("$qty × ${each?.let { tk(it) } ?: ""}", amount, "line")
        }
    }
    val totals = parts.getOrElse(2) { "" }.lines().filter { it.isNotBlank() && it != "Thank you" }.joinToString("") {
        val cls = if (it.startsWith("Grand total")) "total" else if (it.startsWith("Change returned")) "strong" else ""
        row(it.substringBefore(": "), it.substringAfter(": ", ""), cls)
    }
    val info = head.drop(mark + 1).joinToString("") { row(it.substringBefore(": "), it.substringAfter(": ", "")) }
    return "<div class='c'><div class='shop'>${esc(shop.firstOrNull() ?: "Shop POS")}</div>" +
        shop.drop(1).joinToString("") { "<div>${esc(it)}</div>" } + "</div>" +
        "<div class='title'>${esc(head.getOrElse(mark) { "INVOICE" })}</div><table>$info</table>" +
        "<table><tr class='th'><td>DESCRIPTION</td><td class='r'>AMOUNT</td></tr>$items</table><table class='sum'>$totals</table>" +
        "<hr><div class='c'><b>Thank you for shopping with us!</b><br>Please keep this invoice for exchange</div>"
}

// A4 report: "name = value" and "name: value" lines become table rows
private fun reportHtml(c: Context, title: String, text: String): String {
    val heading = when {
        title.startsWith("daily") -> "Daily Sales Report"
        title.startsWith("petty") -> "Petty Cash Statement"
        else -> "Business Report"
    }
    val rows = text.lines().filter { it.isNotBlank() }.joinToString("") { line ->
        val split = if (" = " in line) " = " else ": "
        if (split in line && !line.startsWith("Report:")) row(line.substringBefore(split), line.substringAfter(split))
        else "<tr class='section'><td colspan='2'>${esc(line.removeSuffix(":"))}</td></tr>"
    }
    return "<div class='banner'><div class='shop'>${esc(shopHeader(c).ifBlank { "Shop POS" }).replace("\n", "<br>")}</div>" +
        "<div>$heading</div></div><table>$rows</table><p class='sign'>Prepared by: ______________ &nbsp; Checked by: ______________</p>"
}

fun print(c: Context, title: String, text: String) {
    val receipt = title.startsWith("invoice") || title.startsWith("bill")
    val base = "body{font-family:sans-serif;color:#000;margin:0}table{width:100%;border-collapse:collapse}.r{text-align:right}.c{text-align:center}"
    val css = if (receipt) base + "@page{margin:0}body{font-size:${if (paper80) 13 else 11}px;padding:4px 8px}.shop{font-size:1.5em;font-weight:bold}" +
        "hr{border:0;border-top:1px dashed #000}td{padding:1px 0;vertical-align:top}.total td{font-size:1.35em;font-weight:bold}.note{font-style:italic}.title{text-align:center;font-weight:bold;font-size:1.3em;letter-spacing:2px;border:2px solid #000;margin:6px 0;padding:3px}" +
        ".th td{border-top:2px solid #000;border-bottom:2px solid #000;font-weight:bold}.line td{border-bottom:1px dotted #777}" +
        ".sum{border-top:2px solid #000;margin-top:4px}.total td{border-top:2px solid #000;border-bottom:2px solid #000}.strong td{font-weight:bold}"
    else base + "@page{margin:14mm}body{font-size:13px}.banner{border-bottom:4px solid #4F46E5;padding-bottom:10px;margin-bottom:14px;text-align:center}" +
        ".shop{font-size:22px;font-weight:bold;color:#4F46E5}td{padding:7px 10px;border-bottom:1px solid #ddd}" +
        ".section td{background:#EEF2FF;font-weight:bold}.sign{margin-top:60px;text-align:center}*{-webkit-print-color-adjust:exact}"
    val body = if (receipt) receiptHtml(text) else reportHtml(c, title, text)
    // Paper sizes are in thousandths of an inch; the roll length grows with the bill
    val size = if (!receipt) PrintAttributes.MediaSize.ISO_A4
        else PrintAttributes.MediaSize("roll", "Receipt", if (paper80) 3150 else 2283, 3000 + text.lines().size * 260)
    val web = WebView(c)
    web.webViewClient = object : WebViewClient() {
        override fun onPageFinished(view: WebView, url: String?) {
            val manager = c.getSystemService(Context.PRINT_SERVICE) as PrintManager
            val attributes = PrintAttributes.Builder().setMediaSize(size)
            if (receipt) attributes.setMinMargins(PrintAttributes.Margins.NO_MARGINS)
            manager.print(title, view.createPrintDocumentAdapter(title), attributes.build())
        }
    }
    web.loadDataWithBaseURL(null, "<html><head><meta charset='utf-8'><style>$css</style></head><body>$body</body></html>", "text/html", "utf-8", null)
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
        .filter { it.second > 0 }.map { "Paid by ${it.first}: ${tk(it.second)}" }
    val (items, info) = s.items.lines().partition { " × " in it }
    val server = info.filter { it.startsWith("Served by") }
    val after = info.filter { it.startsWith("Amount received") || it.startsWith("Change returned") }
    val before = info - server.toSet() - after.toSet()
    val head = listOf(header, "INVOICE #${s.id}", "Date: ${date(s.time)}") +
        (if (s.customer.isNotBlank()) listOf("Customer: ${s.customer}") else emptyList()) + server
    val totals = before + "Grand total: ${tk(s.total)}" + paid + after
    val line = "\n----------------\n"
    return head.filter { it.isNotBlank() }.joinToString("\n") + line + items.joinToString("\n") + line +
        totals.joinToString("\n") + "\nThank you"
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
                Row {
                    Button({ share(context, report) }) { Text("Share report") }
                    TextButton({ print(context, "report", report) }) { Text("Print / PDF") }
                }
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
