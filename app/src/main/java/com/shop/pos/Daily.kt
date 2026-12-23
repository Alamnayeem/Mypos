package com.shop.pos

import androidx.compose.foundation.layout.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import java.text.SimpleDateFormat
import java.util.*

// Daily account sheet. It never shows cost or profit, so the cashier may see it.
@Composable fun DailySheet(sales: List<Sale>) {
    var back by remember { mutableStateOf(0) }
    val context = LocalContext.current
    val format = SimpleDateFormat("dd-MM-yyyy", Locale.US)
    val day = format.format(Calendar.getInstance().apply { add(Calendar.DAY_OF_MONTH, -back) }.time)
    val list = sales.filter { format.format(Date(it.time)) == day }

    val main = listOf("Total Sale" to list.sumOf { it.total },
        "T. Card" to list.sumOf { it.total - it.cash }, "T. Cash" to list.sumOf { it.cash })
    val cards = listOf("bKash" to list.sumOf { it.bkash }, "DBBL" to list.sumOf { it.card },
        "Pubali" to list.sumOf { it.bank }, "Nagad" to list.sumOf { it.nagad }, "Rocket" to list.sumOf { it.rocket })
        .filter { it.first == "bKash" || it.first == "DBBL" || it.first == "Pubali" || it.second != 0L }
    val bank = "BANK" to list.sumOf { it.cash }

    fun text(rows: List<Pair<String, Long>>) = rows.joinToString("\n") { "${it.first} = ${tk(it.second)}" }
    val report = "Date: $day\n\n${text(main)}\n\n${text(cards)}\n\n${text(listOf(bank))}"

    Column {
        Row(verticalAlignment = Alignment.CenterVertically) {
            TextButton({ back++ }) { Text("◀ Previous") }
            Text(day, Modifier.weight(1f), style = MaterialTheme.typography.titleMedium)
            TextButton({ back-- }, enabled = back > 0) { Text("Next ▶") }
        }
        listOf(main, cards, listOf(bank)).forEach { group ->
            Card(Modifier.fillMaxWidth().padding(vertical = 6.dp)) {
                Column(Modifier.padding(16.dp)) {
                    group.forEach { (name, amount) ->
                        Row {
                            Text(name, Modifier.weight(1f), style = MaterialTheme.typography.titleLarge)
                            Text(tk(amount), style = MaterialTheme.typography.titleLarge)
                        }
                    }
                }
            }
        }
        Text("Bills: ${list.size}")
        Row {
            Button({ share(context, report) }) { Text("Share") }
            TextButton({ print(context, "daily-$day", report) }) { Text("Print / PDF") }
        }
    }
}
