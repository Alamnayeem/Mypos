package com.shop.pos

import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.geometry.Offset
import androidx.compose.material.icons.filled.Search
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.Icons
import androidx.compose.foundation.clickable
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.BorderStroke
import android.widget.Toast
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.material3.*
import androidx.compose.ui.Alignment
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import kotlinx.coroutines.launch

@Composable fun Pos(store: Store, products: List<Product>, cart: MutableMap<Long, Int>, admin: Boolean = true) {
    var search by remember { mutableStateOf("") }
    var category by remember { mutableStateOf("") }
    var bulk by remember { mutableStateOf(false) }
    var exchange by remember { mutableStateOf(false) }
    var backSearch by remember { mutableStateOf("") }
    var backValue by remember { mutableStateOf("") }
    val back = remember { mutableStateMapOf<Long, Int>() }
    var discount by remember { mutableStateOf("") }
    val pay = remember { mutableStateMapOf<String, String>() }
    var method by remember { mutableStateOf("Cash") }
    var customer by remember { mutableStateOf("") }
    var busy by remember { mutableStateOf(false) }
    var bill by remember { mutableStateOf("") }
    var ask by remember { mutableStateOf(false) }
    var result by remember { mutableStateOf<String?>(null) }
    val scope = rememberCoroutineScope()
    val context = LocalContext.current
    fun toast(s: String) { signal(context, Signal.ERROR); Toast.makeText(context, s, Toast.LENGTH_LONG).show() }
    fun add(p: Product) {
        val q = cart[p.id] ?: 0
        if (q < p.stock) { cart[p.id] = q + 1; signal(context, Signal.TAP) } else toast("Out of stock")
    }

    val lines = products.filter { it.id in cart }
        .map { if (bulk && it.wholesale > 0) it.copy(sell = it.wholesale) else it }
    val returned = products.filter { it.id in back }
    val sub = lines.sumOf { it.sell * (cart[it.id] ?: 0) }
    val autoCredit = returned.sumOf { it.sell * (back[it.id] ?: 0) }
    val credit = if (backValue.isBlank() || returned.isEmpty()) autoCredit else paisa(backValue)
    val disc = paisa(discount)
    val base = sub - (disc ?: 0L) - (credit ?: 0L)
    val vat = (base.coerceAtLeast(0L) * vatBp + 5000L) / 10000L
    val total = base + vat
    val typed = listOf("bKash", "Nagad", "Rocket", "DBBL", "Pubali").associateWith { paisa(pay[it] ?: "") }
    // The selected method, left empty, takes everything the other digital methods have not covered
    val digital = typed.mapValues { (m, v) ->
        if (m == method && (pay[m] ?: "").isBlank()) (total - typed.values.sumOf { it ?: 0L }).coerceAtLeast(0L) else v
    }
    val other = digital.values.sumOf { it ?: 0L }
    val need = total - other
    val cashText = pay["Cash"] ?: ""
    val given = if (cashText.isBlank()) need.coerceAtLeast(0) else paisa(cashText)
    val change = (given ?: 0L) - need
    val valid = disc != null && credit != null && given != null && digital.values.all { it != null } &&
        total >= 0 && need >= 0 && change >= 0

    result?.let { message ->
        AlertDialog(onDismissRequest = { result = null }, icon = { Text("✅", style = MaterialTheme.typography.displayMedium) }, title = { Text("Sale completed") },
            text = { Text(message, style = MaterialTheme.typography.headlineSmall) },
            confirmButton = { Button({ result = null }) { Text("OK") } },
            dismissButton = { TextButton({ print(context, "bill", bill) }) { Text("Print bill") } })
    }

    fun submit() {
                if (!valid) toast("Please check the amounts")
                else {
                    busy = true
                    val sold = lines.associate { it.id to (cart[it.id] ?: 0) }
                    val gotBack = returned.associate { it.id to (back[it.id] ?: 0) }
                    fun percent() = java.math.BigDecimal.valueOf(vatBp, 2).stripTrailingZeros().toPlainString()
                    val text = (lines.map { "${it.name} × ${sold[it.id]} = ${tk(it.sell * (sold[it.id] ?: 0))}" } +
                        returned.map { "Returned: ${it.name} × ${gotBack[it.id]}" } +
                        listOfNotNull("Subtotal: ${tk(sub)}",
                            if ((disc ?: 0L) > 0L) "Discount: -${tk(disc ?: 0L)}" else null,
                            if ((credit ?: 0L) > 0L) "Exchange value: -${tk(credit ?: 0L)}" else null,
                            if (vat > 0L) "VAT (${percent()}%): ${tk(vat)}" else null,
                            "Amount received: ${tk((given ?: 0L) + other)}",
                            "Change returned: ${tk(change)}",
                            "Served by: $currentUser")).joinToString("\n")
                    val cost = lines.sumOf { it.buy * (sold[it.id] ?: 0) } - returned.sumOf { it.buy * (gotBack[it.id] ?: 0) }
                    fun paid(m: String) = digital[m] ?: 0L
                    val sale = Sale(time = System.currentTimeMillis(), items = text, customer = customer.trim(), total = total,
                        profit = total - vat - cost, cash = need, bkash = paid("bKash"), nagad = paid("Nagad"),
                        due = 0, rocket = paid("Rocket"), bank = paid("Pubali"), card = paid("DBBL"),
                        lines = (sold.map { "${it.key}:${it.value}" } + gotBack.map { "${it.key}:-${it.value}" }).joinToString(","))
                    val message = "Change to return: ${tk(change)}"
                    scope.launch {
                        try {
                            val id = store.sell(sale, sold, gotBack)
                            bill = invoice(sale.copy(id = id), shopHeader(context))
                            result = message
                            signal(context, Signal.SUCCESS)
                            cart.clear(); back.clear(); pay.clear(); method = "Cash"; bulk = false; exchange = false
                            backValue = ""; discount = ""; customer = ""
                        } catch (e: Exception) { toast("Sale failed, check the stock") }
                        busy = false
                    }
                }
            }
    if (ask) AlertDialog(onDismissRequest = { ask = false }, icon = { Text("🧾", style = MaterialTheme.typography.displaySmall) },
        title = { Text("Confirm sale") },
        text = { Text("Total: ${tk(total)}\n" + digital.filterValues { (it ?: 0L) > 0L }.map { "${it.key}: ${tk(it.value ?: 0L)}\n" }.joinToString("") +
            "Cash: ${tk(need.coerceAtLeast(0L))}\nChange to return: ${tk(change)}", style = MaterialTheme.typography.titleLarge) },
        confirmButton = { Button({ ask = false; submit() }) { Text("Confirm") } },
        dismissButton = { TextButton({ ask = false }) { Text("Edit") } })

    val count = lines.sumOf { cart[it.id] ?: 0 }
    LazyColumn(verticalArrangement = Arrangement.spacedBy(8.dp)) {
        item {
            OutlinedTextField(search, { search = it }, Modifier.fillMaxWidth(), singleLine = true,
                shape = MaterialTheme.shapes.large, placeholder = { Text("Search product or barcode") },
                leadingIcon = { Icon(Icons.Filled.Search, contentDescription = null) },
                trailingIcon = {
                    BarcodeButton {
                        scan(context) { code ->
                            val p = products.find { it.barcode == code }
                            if (p == null) toast("No product with this barcode") else add(p)
                        }
                    }
                })
            Row(Modifier.horizontalScroll(rememberScrollState())) {
                products.map { it.category }.filter { it.isNotBlank() }.distinct().sorted().forEach { name ->
                    FilterChip(selected = category == name, onClick = { category = if (category == name) "" else name },
                        label = { Text(name) }, modifier = Modifier.padding(end = 6.dp))
                }
            }
        }
        if (search.isNotBlank() || category.isNotEmpty()) items(products.filter {
            (category.isEmpty() || it.category == category) && (it.name.contains(search, true) || it.barcode == search)
        }) { p ->
            Line(p.name, "${tk(if (bulk && p.wholesale > 0) p.wholesale else p.sell)} • Stock ${p.stock}", p.image) { add(p); search = "" }
        }
        item {
            SectionTitle("Cart • $count items")
            if (lines.isEmpty()) Panel {
                Text("🛒 Cart is empty. Search or scan a product.", color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
        }
        items(lines) { p ->
            val q = cart[p.id] ?: return@items
            Panel {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Column(Modifier.weight(1f)) {
                        Text(p.name, style = MaterialTheme.typography.titleMedium)
                        Text("${tk(p.sell)} each", style = MaterialTheme.typography.bodySmall)
                    }
                    IconButton({ cart.remove(p.id) }) {
                        Icon(Icons.Filled.Delete, contentDescription = "Remove", tint = MaterialTheme.colorScheme.error)
                    }
                }
                Row(verticalAlignment = Alignment.CenterVertically) {
                    FilledTonalButton({ if (q > 1) cart[p.id] = q - 1 else cart.remove(p.id) }) { Text("−") }
                    Text("$q", Modifier.padding(horizontal = 18.dp), style = MaterialTheme.typography.titleLarge)
                    FilledTonalButton({ add(p) }) { Text("+") }
                    Spacer(Modifier.weight(1f))
                    Text(tk(p.sell * q), style = MaterialTheme.typography.titleLarge, fontWeight = FontWeight.Bold)
                }
            }
        }
        item {
            Row {
                FilterChip(selected = bulk, onClick = { bulk = !bulk }, label = { Text("Wholesale") })
                Spacer(Modifier.width(8.dp))
                FilterChip(selected = exchange, onClick = { exchange = !exchange; back.clear(); backValue = "" }, label = { Text("Exchange") })
            }
            if (exchange) Panel {
                Input("Search returned product", backSearch) { backSearch = it }
                if (backSearch.isNotBlank()) products.filter { it.name.contains(backSearch, true) || it.barcode == backSearch }.take(6).forEach { p ->
                    Line(p.name, tk(p.sell), p.image) { back[p.id] = (back[p.id] ?: 0) + 1; backSearch = "" }
                }
                returned.forEach { p -> Line("Return: ${p.name} × ${back[p.id]}", "Tap to remove") { back.remove(p.id) } }
                if (admin) Input("Exchange value (empty = ${tk(autoCredit)})", backValue, true) { backValue = it }
            }
            Input("Discount", discount, true) { discount = it }
            Panel {
                Amount("Subtotal", sub)
                if ((disc ?: 0L) > 0L) Amount("Discount", -(disc ?: 0L))
                if ((credit ?: 0L) > 0L) Amount("Exchange value", -(credit ?: 0L))
                if (vat > 0L) Amount("VAT", vat)
                HorizontalDivider(Modifier.padding(vertical = 8.dp))
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text("Total payable", Modifier.weight(1f), style = MaterialTheme.typography.titleMedium)
                    Text(tk(total.coerceAtLeast(0L)), style = MaterialTheme.typography.headlineMedium,
                        color = MaterialTheme.colorScheme.primary, fontWeight = FontWeight.Bold)
                }
            }
            if (total < 0) Text("Exchange not allowed: add products worth ${tk(-total)} more", color = MaterialTheme.colorScheme.error)
            else {
                SectionTitle("Payment method")
                listOf("Cash", "bKash", "DBBL", "Pubali", "Nagad", "Rocket").chunked(3).forEach { group ->
                    Row {
                        group.forEach { m ->
                            val chosen = method == m
                            Surface(Modifier.weight(1f).padding(3.dp).height(64.dp).clickable { method = m; if (m == "Cash") pay.clear() },
                                shape = MaterialTheme.shapes.medium,
                                color = if (chosen) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.surface,
                                contentColor = if (chosen) MaterialTheme.colorScheme.onPrimary else MaterialTheme.colorScheme.onSurface,
                                border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant)) {
                                Box(contentAlignment = Alignment.Center) {
                                    Text(if (chosen) "✓ $m" else m, style = MaterialTheme.typography.titleMedium)
                                }
                            }
                        }
                    }
                }
                digital.keys.filter { it == method || !(pay[it] ?: "").isBlank() }.forEach { m ->
                    Input("$m amount (empty = ${tk(digital[m] ?: 0L)})", pay[m] ?: "", true) { pay[m] = it }
                }
                if (need > 0 || cashText.isNotBlank()) {
                    Input("Cash received (to take ${tk(need.coerceAtLeast(0L))})", cashText, true) { pay["Cash"] = it }
                    Row(Modifier.horizontalScroll(rememberScrollState())) {
                        listOf(100, 500, 1000).forEach { note ->
                            OutlinedButton({
                                val now = paisa(pay["Cash"] ?: "") ?: 0L
                                pay["Cash"] = java.math.BigDecimal.valueOf(now + note * 100L, 2).toPlainString()
                            }, Modifier.padding(end = 6.dp)) { Text("+$note") }
                        }
                        TextButton({ pay.remove("Cash") }) { Text("Clear") }
                    }
                }
                Panel {
                    Amount(if (change >= 0) "Change to return" else "Still to pay", if (change >= 0) change else -change)
                }
            }
            Input("Customer name (optional)", customer) { customer = it }
            Button(enabled = !busy && lines.isNotEmpty() && total >= 0,
                modifier = Modifier.fillMaxWidth().padding(vertical = 8.dp).height(56.dp),
                onClick = { if (!valid) toast("Please check the amounts") else ask = true }) {
                Text("COMPLETE SALE • ${tk(total.coerceAtLeast(0L))}", style = MaterialTheme.typography.titleMedium)
            }
        }
    }
}

@Composable private fun Panel(content: @Composable ColumnScope.() -> Unit) {
    Card(Modifier.fillMaxWidth().padding(vertical = 2.dp),
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
        elevation = CardDefaults.cardElevation(defaultElevation = 2.dp)) {
        Column(Modifier.padding(14.dp), content = content)
    }
}

@Composable private fun Amount(label: String, value: Long) {
    Row(Modifier.padding(vertical = 2.dp)) {
        Text(label, Modifier.weight(1f))
        Text(tk(value), fontWeight = FontWeight.Bold)
    }
}

// A small barcode picture inside a box; tapping it opens the camera scanner
@Composable private fun BarcodeButton(onClick: () -> Unit) {
    Surface(Modifier.padding(end = 6.dp).size(44.dp).clickable(onClick = onClick),
        shape = MaterialTheme.shapes.small, color = MaterialTheme.colorScheme.primary) {
        val ink = MaterialTheme.colorScheme.onPrimary
        Canvas(Modifier.fillMaxSize().padding(10.dp)) {
            var x = 0f
            val unit = size.width / 17f
            listOf(2, 1, 1, 3, 1, 2, 3).forEach { w ->
                drawRect(ink, topLeft = Offset(x, 0f), size = Size(w * unit, size.height))
                x += (w + 0.5f) * unit
            }
        }
    }
}
