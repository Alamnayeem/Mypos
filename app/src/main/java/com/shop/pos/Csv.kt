package com.shop.pos

import android.content.Context
import android.net.Uri
import android.widget.Toast
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.room.withTransaction
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

private const val HEADER = "name,barcode,buy,sell,stock,minStock,category,supplier,unit"

private fun quote(s: String) = "\"" + s.replace("\"", "\"\"") + "\""

private fun parse(text: String): List<List<String>> {
    val rows = mutableListOf<List<String>>()
    var row = mutableListOf<String>()
    val cell = StringBuilder()
    var quoted = false
    var i = 0
    while (i < text.length) {
        val c = text[i]
        if (quoted) {
            if (c != '"') cell.append(c)
            else if (text.getOrNull(i + 1) == '"') { cell.append('"'); i++ }
            else quoted = false
        } else when (c) {
            '"' -> quoted = true
            ',' -> { row.add(cell.toString()); cell.clear() }
            '\n' -> { row.add(cell.toString()); cell.clear(); rows.add(row); row = mutableListOf() }
            '\r' -> {}
            else -> cell.append(c)
        }
        i++
    }
    if (cell.isNotEmpty() || row.isNotEmpty()) { row.add(cell.toString()); rows.add(row) }
    return rows.filter { r -> r.any { it.isNotBlank() } }
}

private suspend fun export(c: Context, db: Db, uri: Uri) {
    val lines = db.store().all().map { p ->
        listOf(quote(p.name), quote(p.barcode), (p.buy / 100.0).toBigDecimal().toPlainString(),
            (p.sell / 100.0).toBigDecimal().toPlainString(), p.stock.toString(), p.minStock.toString(),
            quote(p.category), quote(p.supplier), quote(p.unit)).joinToString(",")
    }
    // BOM so that Excel shows Bengali correctly
    val text = "\uFEFF" + (listOf(HEADER) + lines).joinToString("\n")
    c.contentResolver.openOutputStream(uri, "wt")!!.use { it.write(text.toByteArray()) }
}

// Returns the number of rows; nothing is saved if any row is wrong
private suspend fun load(c: Context, db: Db, uri: Uri): Int {
    val text = c.contentResolver.openInputStream(uri)!!.use { it.readBytes().decodeToString() }.removePrefix("\uFEFF")
    val rows = parse(text).drop(1)
    db.withTransaction {
        rows.forEach { r ->
            require(r.size >= 6 && r[0].isNotBlank())
            val old = db.store().all().find {
                if (r[1].isNotBlank()) it.barcode == r[1].trim() else it.name == r[0].trim()
            }
            val stock = r[4].trim().toInt()
            require(stock >= 0)
            db.store().save(Product(old?.id ?: 0, r[0].trim(), r[1].trim(), paisa(r[2])!!, paisa(r[3])!!, stock,
                r[5].trim().toInt(), r.getOrElse(6) { "" }, r.getOrElse(7) { "" }, r.getOrElse(8) { "" }, old?.image ?: "", old?.wholesale ?: 0))
        }
    }
    return rows.size
}

@Composable fun CsvTools(db: Db) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    fun toast(s: String) = Toast.makeText(context, s, Toast.LENGTH_LONG).show()
    val save = rememberLauncherForActivityResult(ActivityResultContracts.CreateDocument("text/csv")) { u ->
        if (u != null) scope.launch {
            try { withContext(Dispatchers.IO) { export(context, db, u) }; toast("এক্সপোর্ট হয়েছে") }
            catch (e: Exception) { toast("এক্সপোর্ট হয়নি") }
        }
    }
    val pick = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { u ->
        if (u != null) scope.launch {
            try { val n = withContext(Dispatchers.IO) { load(context, db, u) }; toast("$n টি পণ্য আপডেট হয়েছে") }
            catch (e: Exception) { toast("ফাইলে ভুল আছে, কিছু বদলানো হয়নি") }
        }
    }
    Column {
        Text("পণ্যের তালিকা (CSV)")
        OutlinedButton({ save.launch("products.csv") }, Modifier.fillMaxWidth()) { Text("পণ্য এক্সপোর্ট") }
        OutlinedButton({ pick.launch(arrayOf("*/*")) }, Modifier.fillMaxWidth()) { Text("পণ্য ইমপোর্ট") }
    }
}
