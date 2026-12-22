package com.shop.pos

import android.content.ContentValues
import android.content.Context
import android.net.Uri
import android.widget.Toast
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import org.json.JSONArray
import org.json.JSONObject

private val tables = listOf("Product", "Sale", "Entry", "Customer")

fun backup(c: Context, db: Db, uri: Uri) {
    val root = JSONObject()
    db.runInTransaction {
        tables.forEach { t ->
            val rows = JSONArray()
            db.openHelper.writableDatabase.query("SELECT * FROM `$t`").use { q ->
                while (q.moveToNext()) {
                    val o = JSONObject()
                    for (i in 0 until q.columnCount) o.put(q.getColumnName(i), q.getString(i))
                    rows.put(o)
                }
            }
            root.put(t, rows)
        }
    }
    c.contentResolver.openOutputStream(uri, "wt")!!.use { it.write(root.toString().toByteArray()) }
}

fun restore(c: Context, db: Db, uri: Uri) {
    val root = JSONObject(c.contentResolver.openInputStream(uri)!!.use { it.readBytes().decodeToString() })
    db.runInTransaction {
        val sql = db.openHelper.writableDatabase
        tables.forEach { t ->
            // Backups made before version 2.0 have no Customer table
            val rows = if (t == "Customer") root.optJSONArray(t) ?: JSONArray() else root.getJSONArray(t)
            sql.execSQL("DELETE FROM `$t`")
            for (i in 0 until rows.length()) {
                val o = rows.getJSONObject(i)
                val v = ContentValues()
                o.keys().forEach { v.put(it, o.getString(it)) }
                sql.insert(t, 0, v)
            }
        }
    }
}

@Composable fun More(db: Db, products: List<Product>, sales: List<Sale>, entries: List<Entry>) {
    var page by remember { mutableStateOf(0) }
    var title by remember { mutableStateOf("") }
    var amount by remember { mutableStateOf("") }
    var qty by remember { mutableStateOf("") }
    var method by remember { mutableStateOf("Cash") }
    var picked by remember { mutableStateOf<Long?>(null) }
    var doomed by remember { mutableStateOf<Long?>(null) }
    var busy by remember { mutableStateOf(false) }
    var restoreUri by remember { mutableStateOf<Uri?>(null) }
    val scope = rememberCoroutineScope()
    val context = LocalContext.current
    fun toast(s: String) = Toast.makeText(context, s, Toast.LENGTH_LONG).show()
    fun run(done: String, work: suspend () -> Unit) {
        if (busy) return
        busy = true
        scope.launch {
            try { work(); toast(done); title = ""; amount = ""; qty = ""; picked = null }
            catch (e: Exception) { toast("কাজটি হয়নি") }
            busy = false
        }
    }
    val save = rememberLauncherForActivityResult(ActivityResultContracts.CreateDocument("application/json")) { u ->
        if (u != null) run("ব্যাকআপ হয়েছে") { withContext(Dispatchers.IO) { backup(context, db, u) } }
    }
    val open = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { restoreUri = it }
    val dues = (sales.map { it.customer } + entries.filter { it.type == "collect" }.map { it.title }).distinct()
        .associateWith { name ->
            sales.filter { it.customer == name }.sumOf { it.due } -
                entries.filter { it.type == "collect" && it.title == name }.sumOf { it.amount }
        }.filter { it.value > 0 }

    LazyColumn {
        item {
            Row(Modifier.horizontalScroll(rememberScrollState())) { listOf("খরচ", "স্টক কেনা", "বাকি আদায়", "ব্যাকআপ", "দোকান", "কাস্টমার", "অ্যাডজাস্ট").forEachIndexed { i, t ->
                TextButton({ page = i; doomed = null; title = ""; amount = ""; qty = ""; picked = null }) { Text(if (page == i) "● $t" else t) }
            } }
        }
        when (page) {
            0 -> {
                item {
                    Input("খরচের বিবরণ", title) { title = it }
                    Input("টাকা", amount, true) { amount = it }
                    Button({
                        val a = paisa(amount)
                        if (title.isBlank() || a == null || a == 0L) toast("সঠিক তথ্য দিন")
                        else run("খরচ যোগ হয়েছে") { db.store().add(Entry(time = System.currentTimeMillis(), type = "expense", title = title.trim(), amount = a)) }
                    }) { Text("খরচ সেভ") }
                }
                items(entries.filter { it.type == "expense" }) { e ->
                    Line("${e.title}: ${tk(e.amount)}", if (doomed == e.id) "মুছতে আবার চাপুন" else "মুছতে চাপুন") {
                        if (doomed != e.id) doomed = e.id
                        else { doomed = null; run("খরচ মুছে গেছে") { db.store().deleteEntry(e) } }
                    }
                }
            }
            1 -> {
                item {
                    Input("পণ্য খুঁজুন", title) { title = it; picked = null }
                    Input("পরিমাণ", qty, true) { qty = it }
                    Input("প্রতি পিস কেনা দাম", amount, true) { amount = it }
                    Button({
                        val p = products.find { it.id == picked }
                        val q = qty.toIntOrNull(); val a = paisa(amount)
                        if (p == null || q == null || q <= 0 || a == null || a == 0L) toast("পণ্য বেছে সঠিক তথ্য দিন")
                        else run("স্টক যোগ হয়েছে") {
                            db.store().purchase(Entry(time = System.currentTimeMillis(), type = "purchase", title = "${p.name} × $q", amount = a * q), p.id, q, a)
                        }
                    }) { Text("কেনা সেভ") }
                }
                items(products.filter { it.name.contains(title, true) }.take(20)) { p ->
                    Line((if (picked == p.id) "✅ " else "") + p.name, "স্টক ${p.stock}") { picked = p.id }
                }
            }
            2 -> {
                item {
                    Text(if (title.isBlank()) "নিচ থেকে কাস্টমার বাছুন" else "কাস্টমার: $title")
                    Input("আদায়ের টাকা", amount, true) { amount = it }
                    Row { listOf("Cash", "bKash", "Nagad", "Rocket", "Bank", "Card").chunked(3).forEach { group ->
                        Column { group.forEach { m -> TextButton({ method = m }) { Text(if (method == m) "● $m" else m) } } }
                    } }
                    Button({
                        val a = paisa(amount)
                        if (a == null || a == 0L || a > (dues[title] ?: 0L)) toast("কাস্টমার ও সঠিক টাকা দিন")
                        else run("আদায় হয়েছে") { db.store().add(Entry(time = System.currentTimeMillis(), type = "collect", title = title, amount = a, method = method)) }
                    }) { Text("আদায় সেভ") }
                }
                items(dues.toList()) { (name, due) -> Line(name, "বাকি ${tk(due)}") { title = name } }
            }
            3 -> item {
                CsvTools(db)
                Button({ save.launch("pos-backup-${System.currentTimeMillis()}.json") }, Modifier.fillMaxWidth()) { Text("ব্যাকআপ রাখুন") }
                OutlinedButton({ open.launch(arrayOf("*/*")) }, Modifier.fillMaxWidth()) { Text("ব্যাকআপ ফাইল বাছুন") }
                restoreUri?.let { u ->
                    Text("রিস্টোর করলে এখনকার সব ডেটা মুছে যাবে।")
                    Button({
                        restoreUri = null
                        run("রিস্টোর হয়েছে") { withContext(Dispatchers.IO) { restore(context, db, u) } }
                    }) { Text("নিশ্চিত রিস্টোর") }
                }
            }
            4 -> item { ShopForm(); SettingsForm() }
            5 -> item { Customers(db.store(), sales, entries) }
            else -> item { Adjust(db.store(), products, entries) }
        }
    }
}

@Composable fun ShopForm() {
    val context = LocalContext.current
    val prefs = remember { context.getSharedPreferences("shop", Context.MODE_PRIVATE) }
    var name by remember { mutableStateOf(prefs.getString("name", "") ?: "") }
    var address by remember { mutableStateOf(prefs.getString("address", "") ?: "") }
    var phone by remember { mutableStateOf(prefs.getString("phone", "") ?: "") }
    Column {
        Input("দোকানের নাম", name) { name = it }
        Input("ঠিকানা", address) { address = it }
        Input("মোবাইল নম্বর", phone) { phone = it }
        Button({
            prefs.edit().putString("name", name.trim()).putString("address", address.trim()).putString("phone", phone.trim()).apply()
            Toast.makeText(context, "সেভ হয়েছে", Toast.LENGTH_SHORT).show()
        }) { Text("সেভ") }
    }
}
