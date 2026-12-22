package com.shop.pos

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.layout.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import kotlinx.coroutines.launch

@Composable fun Customers(store: Store, sales: List<Sale>, entries: List<Entry>) {
    val saved by remember { store.customers() }.collectAsState(emptyList())
    var selected by remember { mutableStateOf<String?>(null) }
    var name by remember { mutableStateOf("") }
    var phone by remember { mutableStateOf("") }
    val scope = rememberCoroutineScope()
    fun open(n: String) { selected = n; name = n; phone = saved.find { it.name == n }?.phone ?: "" }
    fun close() { selected = null; name = ""; phone = "" }
    fun due(n: String) = sales.filter { it.customer == n }.sumOf { it.due } -
        entries.filter { it.type == "collect" && it.title == n }.sumOf { it.amount }
    BackHandler(enabled = selected != null) { close() }

    Column {
        val current = selected
        if (current == null) Input("নতুন কাস্টমার বা খুঁজুন", name) { name = it }
        else Text(current, style = MaterialTheme.typography.titleLarge)
        Input("মোবাইল নম্বর", phone) { phone = it }
        Button({
            val c = Customer(name.trim(), phone.trim())
            if (c.name.isNotEmpty()) { close(); scope.launch { store.saveCustomer(c) } }
        }) { Text("কাস্টমার সেভ") }
        if (current != null) {
            TextButton({ close() }) { Text("ফিরে যান") }
            val history = sales.filter { it.customer == current }
            Text("মোট কেনা: ${tk(history.sumOf { it.total })}\nবাকি: ${tk(due(current))}")
            history.forEach { Line("#${it.id}  ${tk(it.total)}", it.items) }
        } else {
            val names = (saved.map { it.name } + sales.map { it.customer }).filter { it.isNotBlank() }.distinct().sorted()
            names.filter { it.contains(name, true) }.forEach { n ->
                val number = saved.find { it.name == n }?.phone ?: ""
                Line(n, "$number  বাকি ${tk(due(n))}") { open(n) }
            }
        }
    }
}
