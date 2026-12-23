package com.shop.pos

import android.widget.Toast
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import kotlinx.coroutines.launch
import java.text.SimpleDateFormat
import java.util.*

// Petty cash is kept completely apart from sales. Types: petty_in (refill), petty_out (expense)
@Composable fun PettyDaily(store: Store, admin: Boolean) {
    val all by remember { store.entries() }.collectAsState(emptyList())
    var title by remember { mutableStateOf("") }
    var amount by remember { mutableStateOf("") }
    var refill by remember { mutableStateOf("") }
    var counted by remember { mutableStateOf("") }
    var back by remember { mutableStateOf(0) }
    var doomed by remember { mutableStateOf<Long?>(null) }
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    fun toast(s: String) { signal(context, Signal.ERROR); Toast.makeText(context, s, Toast.LENGTH_SHORT).show() }

    val petty = all.filter { it.type == "petty_in" || it.type == "petty_out" }
    fun balanceOf(list: List<Entry>) = list.sumOf { if (it.type == "petty_in") it.amount else -it.amount }
    val balance = balanceOf(petty)
    val format = SimpleDateFormat("dd-MM-yyyy", Locale.US)
    val date = Calendar.getInstance().apply { add(Calendar.DAY_OF_MONTH, -back) }.time
    val day = format.format(date)
    val today = petty.filter { format.format(Date(it.time)) == day }.reversed()
    val start = Calendar.getInstance().apply {
        time = date
        set(Calendar.HOUR_OF_DAY, 0); set(Calendar.MINUTE, 0); set(Calendar.SECOND, 0); set(Calendar.MILLISECOND, 0)
    }.timeInMillis
    val opening = balanceOf(petty.filter { it.time < start })
    val spent = today.filter { it.type == "petty_out" }.sumOf { it.amount }
    val added = today.filter { it.type == "petty_in" }.sumOf { it.amount }
    val report = "Daily Petty Cash and Expenses Statement\nDate: $day\n\nOpening balance: ${tk(opening)}\nRefill: ${tk(added)}\n\n" +
        today.filter { it.type == "petty_out" }.joinToString("") { "${it.title} = ${tk(it.amount)}\n" } +
        "\nTotal expense: ${tk(spent)}\nClosing balance: ${tk(opening + added - spent)}"

    Column {
        Text("Petty cash balance")
        Text(tk(balance), style = MaterialTheme.typography.headlineLarge, color = MaterialTheme.colorScheme.primary)
        Input("Expense for what?", title) { title = it }
        Input("Expense amount", amount, true) { amount = it }
        Button({
            val a = paisa(amount)
            if (title.isBlank() || a == null || a == 0L) toast("Enter details and amount")
            else if (a > balance) toast("Not enough petty cash")
            else {
                val e = Entry(time = System.currentTimeMillis(), type = "petty_out", title = title.trim(), amount = a)
                title = ""; amount = ""; back = 0
                scope.launch { store.add(e); signal(context, Signal.SUCCESS) }
            }
        }, Modifier.fillMaxWidth()) { Text("Save expense") }
        if (admin) {
            Input("Refill amount (admin)", refill, true) { refill = it }
            OutlinedButton({
                val a = paisa(refill)
                if (a == null || a == 0L) toast("Enter an amount")
                else {
                    refill = ""; back = 0
                    scope.launch { store.add(Entry(time = System.currentTimeMillis(), type = "petty_in", title = "Refill", amount = a)) }
                }
            }, Modifier.fillMaxWidth()) { Text("Refill petty cash") }
        }
        Input("Count the cash in hand", counted, true) { counted = it }
        val cash = paisa(counted)
        if (counted.isNotBlank() && cash != null) Text(
            if (cash == balance) "✅ Cash matches" else if (cash < balance) "Short by ${tk(balance - cash)}" else "Extra ${tk(cash - balance)}",
            style = MaterialTheme.typography.titleLarge)

        Row(verticalAlignment = Alignment.CenterVertically) {
            TextButton({ back++ }) { Text("◀") }
            Text("Statement $day", Modifier.weight(1f), style = MaterialTheme.typography.titleMedium)
            TextButton({ back-- }, enabled = back > 0) { Text("▶") }
        }
        Text("Opening: ${tk(opening)}   Refill: ${tk(added)}")
        today.forEach { e ->
            val sign = if (e.type == "petty_in") "+" else "−"
            Line("${e.title}   $sign${tk(e.amount)}", if (doomed == e.id) "Tap again to delete" else "") {
                if (admin) {
                    if (doomed != e.id) doomed = e.id
                    else { doomed = null; scope.launch { store.deleteEntry(e) } }
                }
            }
        }
        Text("Total expense: ${tk(spent)}\nClosing balance: ${tk(opening + added - spent)}", style = MaterialTheme.typography.titleMedium)
        Text("Date-wise record (tap a date to open)", style = MaterialTheme.typography.titleMedium)
        var running = 0L
        val record = petty.sortedBy { it.time }.groupBy { format.format(Date(it.time)) }.map { (d, list) ->
            val open = running
            running += balanceOf(list)
            val refilled = list.filter { it.type == "petty_in" }.sumOf { it.amount }
            val used = list.filter { it.type == "petty_out" }.sumOf { it.amount }
            Triple(d, list.first().time, "Opening ${tk(open)}  Refill ${tk(refilled)}\nExpense ${tk(used)}  Closing ${tk(running)}")
        }.reversed()
        record.forEach { (d, stamp, summary) ->
            Line(d, summary) {
                val then = Calendar.getInstance().apply {
                    timeInMillis = stamp
                    set(Calendar.HOUR_OF_DAY, 0); set(Calendar.MINUTE, 0); set(Calendar.SECOND, 0); set(Calendar.MILLISECOND, 0)
                }.timeInMillis
                val now = Calendar.getInstance().apply {
                    set(Calendar.HOUR_OF_DAY, 0); set(Calendar.MINUTE, 0); set(Calendar.SECOND, 0); set(Calendar.MILLISECOND, 0)
                }.timeInMillis
                back = Math.round((now - then) / 86400000.0).toInt()
            }
        }
        Button({ share(context, "Petty Cash Record\n\n" + record.joinToString("\n\n") { "${it.first}\n${it.third}" }) }) { Text("Share full record") }
        Row {
            Button({ share(context, report) }) { Text("Share") }
            TextButton({ print(context, "petty-$day", report) }) { Text("Print / PDF") }
        }
    }
}

@Composable fun PettyCash(store: Store, admin: Boolean, modifier: Modifier = Modifier.verticalScroll(rememberScrollState())) {
    var monthly by remember { mutableStateOf(false) }
    Column(modifier) {
        Row {
            FilterChip(selected = !monthly, onClick = { monthly = false }, label = { Text("Daily") })
            Spacer(Modifier.width(8.dp))
            FilterChip(selected = monthly, onClick = { monthly = true }, label = { Text("Monthly") })
        }
        if (monthly) PettyMonthly(store) else PettyDaily(store, admin)
    }
}

@Composable fun PettyMonthly(store: Store) {
    val all by remember { store.entries() }.collectAsState(emptyList())
    var back by remember { mutableStateOf(0) }
    val context = LocalContext.current
    val key = SimpleDateFormat("yyyy-MM", Locale.US)
    val date = Calendar.getInstance().apply { set(Calendar.DAY_OF_MONTH, 1); add(Calendar.MONTH, -back) }.time
    val month = key.format(date)
    val name = SimpleDateFormat("MMMM yyyy", Locale.US).format(date)
    val petty = all.filter { it.type == "petty_in" || it.type == "petty_out" }
    val list = petty.filter { key.format(Date(it.time)) == month }
    val opening = petty.filter { key.format(Date(it.time)) < month }.sumOf { if (it.type == "petty_in") it.amount else -it.amount }
    val refill = list.filter { it.type == "petty_in" }.sumOf { it.amount }
    val expenses = list.filter { it.type == "petty_out" }
    val spent = expenses.sumOf { it.amount }
    // The same description (ignoring capital letters) is added together
    val items = expenses.groupBy { it.title.lowercase() }.values
        .map { group -> group.first().title to group.sumOf { it.amount } }.sortedByDescending { it.second }
    val day = SimpleDateFormat("dd-MM-yyyy", Locale.US)
    val days = expenses.sortedBy { it.time }.groupBy { day.format(Date(it.time)) }
        .map { (d, group) -> d to group.sumOf { it.amount } }
    val summary = "Opening: ${tk(opening)}\nRefill: ${tk(refill)}\nTotal expense: ${tk(spent)}\nClosing: ${tk(opening + refill - spent)}"
    fun rows(data: List<Pair<String, Long>>) = data.joinToString("\n") { "${it.first} = ${tk(it.second)}" }
    val report = "Monthly Petty Cash Statement\n$name\n\n$summary\n\nBy purpose:\n${rows(items)}\n\nBy date:\n${rows(days)}"

    Column {
        Row(verticalAlignment = Alignment.CenterVertically) {
            TextButton({ back++ }) { Text("◀") }
            Text(name, Modifier.weight(1f), style = MaterialTheme.typography.titleMedium)
            TextButton({ back-- }, enabled = back > 0) { Text("▶") }
        }
        Card(Modifier.fillMaxWidth()) { Text(summary, Modifier.padding(16.dp), style = MaterialTheme.typography.titleLarge) }
        Text("Expense by purpose", style = MaterialTheme.typography.titleMedium)
        items.forEach { Line("${it.first}   ${tk(it.second)}") }
        Text("Expense by date", style = MaterialTheme.typography.titleMedium)
        days.forEach { Line("${it.first}   ${tk(it.second)}") }
        Row {
            Button({ share(context, report) }) { Text("Share") }
            TextButton({ print(context, "petty-$month", report) }) { Text("Print / PDF") }
        }
    }
}
