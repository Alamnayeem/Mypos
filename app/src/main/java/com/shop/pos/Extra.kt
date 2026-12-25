package com.shop.pos

import androidx.compose.ui.unit.dp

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
    var page by remember { mutableStateOf(7) }
    var title by remember { mutableStateOf("") }
    var amount by remember { mutableStateOf("") }
    var qty by remember { mutableStateOf("") }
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
            catch (e: Exception) { toast("Action failed") }
            busy = false
        }
    }
    val save = rememberLauncherForActivityResult(ActivityResultContracts.CreateDocument("application/json")) { u ->
        if (u != null) run("Backup saved") { withContext(Dispatchers.IO) { backup(context, db, u) } }
    }
    val open = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { restoreUri = it }
    LazyColumn {
        item {
            Row(Modifier.horizontalScroll(rememberScrollState())) { listOf("", "", "", "Backup", "Shop", "Customer", "Adjust", "Petty cash").forEachIndexed { i, t ->
                if (t.isNotEmpty())
                FilterChip(selected = page == i, onClick = { page = i; doomed = null; title = ""; amount = ""; qty = ""; picked = null }, label = { Text(t) }, modifier = Modifier.padding(end = 6.dp))
            } }
        }
        when (page) {
            0 -> {
                item {
                    Input("Expense details", title) { title = it }
                    Input("Amount", amount, true) { amount = it }
                    Button({
                        val a = paisa(amount)
                        if (title.isBlank() || a == null || a == 0L) toast("Enter valid data")
                        else run("Expense added") { db.store().add(Entry(time = System.currentTimeMillis(), type = "expense", title = title.trim(), amount = a)) }
                    }) { Text("Save expense") }
                }
                items(entries.filter { it.type == "expense" }) { e ->
                    Line("${e.title}: ${tk(e.amount)}", if (doomed == e.id) "Tap again to delete" else "Tap to delete") {
                        if (doomed != e.id) doomed = e.id
                        else { doomed = null; run("Expense deleted") { db.store().deleteEntry(e) } }
                    }
                }
            }
            1 -> {
                item {
                    Input("Search product", title) { title = it; picked = null }
                    Input("Quantity", qty, true) { qty = it }
                    Input("Cost per piece", amount, true) { amount = it }
                    Button({
                        val p = products.find { it.id == picked }
                        val q = qty.toIntOrNull(); val a = paisa(amount)
                        if (p == null || q == null || q <= 0 || a == null || a == 0L) toast("Pick a product and enter valid data")
                        else run("Stock added") {
                            db.store().purchase(Entry(time = System.currentTimeMillis(), type = "purchase", title = "${p.name} × $q", amount = a * q), p.id, q, a)
                        }
                    }) { Text("Save purchase") }
                }
                items(products.filter { it.name.contains(title, true) }.take(20)) { p ->
                    Line((if (picked == p.id) "✅ " else "") + p.name, "Stock ${p.stock}") { picked = p.id }
                }
            }
            3 -> item {
                CsvTools(db)
                Button({ save.launch("pos-backup-${System.currentTimeMillis()}.json") }, Modifier.fillMaxWidth()) { Text("Save backup") }
                OutlinedButton({ open.launch(arrayOf("*/*")) }, Modifier.fillMaxWidth()) { Text("Choose backup file") }
                restoreUri?.let { u ->
                    Text("Restoring will erase all current data.")
                    Button({
                        restoreUri = null
                        run("Restored") { withContext(Dispatchers.IO) { restore(context, db, u) } }
                    }) { Text("Confirm restore") }
                }
            }
            4 -> item { ShopForm(); SettingsForm(); ChangePin(); UsersForm() }
            5 -> item { Customers(db.store(), sales, entries) }
            6 -> item { Adjust(db.store(), products, entries) }
            else -> item { PettyCash(db.store(), true, Modifier) }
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
        Input("Shop name", name) { name = it }
        Input("Address", address) { address = it }
        Input("Mobile number", phone) { phone = it }
        Button({
            prefs.edit().putString("name", name.trim()).putString("address", address.trim()).putString("phone", phone.trim()).apply()
            Toast.makeText(context, "Saved", Toast.LENGTH_SHORT).show()
        }) { Text("Save") }
    }
}
