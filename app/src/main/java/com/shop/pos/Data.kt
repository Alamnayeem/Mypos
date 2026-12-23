package com.shop.pos

import android.content.Context
import androidx.room.*
import androidx.room.migration.Migration
import androidx.sqlite.db.SupportSQLiteDatabase
import kotlinx.coroutines.flow.Flow

// Money is stored in paisa
@Entity data class Product(@PrimaryKey(autoGenerate = true) val id: Long = 0, val name: String, val barcode: String,
    val buy: Long, val sell: Long, val stock: Int, val minStock: Int,
    @ColumnInfo(defaultValue = "''") val category: String = "",
    @ColumnInfo(defaultValue = "''") val supplier: String = "",
    @ColumnInfo(defaultValue = "''") val unit: String = "",
    @ColumnInfo(defaultValue = "''") val image: String = "",
    @ColumnInfo(defaultValue = "0") val wholesale: Long = 0)

@Entity data class Sale(@PrimaryKey(autoGenerate = true) val id: Long = 0, val time: Long, val items: String,
    val customer: String, val total: Long, val profit: Long, val cash: Long, val bkash: Long, val nagad: Long, val due: Long, val rocket: Long = 0, val bank: Long = 0, val card: Long = 0,
    @ColumnInfo(defaultValue = "''") val lines: String = "")

// type: expense, collect, purchase
@Entity data class Entry(@PrimaryKey(autoGenerate = true) val id: Long = 0, val time: Long, val type: String,
    val title: String, val amount: Long, val method: String = "Cash")

@Entity data class Customer(@PrimaryKey val name: String, val phone: String)

@Dao abstract class Store {
    @Query("SELECT * FROM Customer") abstract fun customers(): Flow<List<Customer>>
    @Upsert abstract suspend fun saveCustomer(c: Customer)
    @Query("SELECT * FROM Product ORDER BY name") abstract fun products(): Flow<List<Product>>
    @Query("SELECT * FROM Sale ORDER BY id DESC") abstract fun sales(): Flow<List<Sale>>
    @Query("SELECT * FROM Entry ORDER BY id DESC") abstract fun entries(): Flow<List<Entry>>
    @Insert abstract suspend fun add(e: Entry)
    @Delete abstract suspend fun deleteEntry(e: Entry)
    @Query("UPDATE Product SET stock = stock + :q, buy = :price WHERE id = :id") abstract suspend fun restock(id: Long, q: Int, price: Long): Int
    @Transaction open suspend fun purchase(e: Entry, id: Long, q: Int, price: Long) { check(restock(id, q, price) == 1); add(e) }
    @Query("UPDATE Product SET stock = stock + :q WHERE id = :id") abstract suspend fun putBack(id: Long, q: Int)
    @Transaction open suspend fun adjust(e: Entry, id: Long, change: Int) { putBack(id, change); add(e) }
    @Delete abstract suspend fun remove(s: Sale)
    @Transaction open suspend fun cancel(s: Sale) {
        s.lines.split(",").forEach { val (id, q) = it.split(":"); val n = q.toInt()
            // A negative number is an item returned in an exchange: take it out of stock again
            if (n > 0) putBack(id.toLong(), n) else check(take(id.toLong(), -n) == 1)
        }
        add(Entry(time = System.currentTimeMillis(), type = "adjust", title = "VOID bill #${s.id} (${s.total / 100.0})", amount = 0))
        remove(s)
    }
    @Query("SELECT * FROM Product") abstract suspend fun all(): List<Product>
    @Upsert abstract suspend fun save(p: Product)
    @Delete abstract suspend fun delete(p: Product)
    @Insert abstract suspend fun insert(s: Sale): Long
    @Query("UPDATE Product SET stock = stock - :q WHERE id = :id AND stock >= :q") abstract suspend fun take(id: Long, q: Int): Int
    @Transaction open suspend fun sell(s: Sale, cart: Map<Long, Int>, back: Map<Long, Int>): Long {
        back.forEach { (id, q) -> putBack(id, q) }
        cart.forEach { (id, q) -> check(take(id, q) == 1) }
        return insert(s)
    }
}

@Database(entities = [Product::class, Sale::class, Entry::class, Customer::class], version = 7, exportSchema = false)
abstract class Db : RoomDatabase() {
    abstract fun store(): Store
    companion object {
        private val update = object : Migration(2, 3) {
            override fun migrate(db: SupportSQLiteDatabase) {
                listOf("category", "supplier", "unit").forEach {
                    db.execSQL("ALTER TABLE Product ADD COLUMN `$it` TEXT NOT NULL DEFAULT ''")
                }
            }
        }
        private val saleLines = object : Migration(3, 4) {
            override fun migrate(db: SupportSQLiteDatabase) {
                db.execSQL("ALTER TABLE Sale ADD COLUMN `lines` TEXT NOT NULL DEFAULT ''")
            }
        }
        private val images = object : Migration(4, 5) {
            override fun migrate(db: SupportSQLiteDatabase) {
                db.execSQL("ALTER TABLE Product ADD COLUMN `image` TEXT NOT NULL DEFAULT ''")
            }
        }
        private val customerTable = object : Migration(5, 6) {
            override fun migrate(db: SupportSQLiteDatabase) {
                db.execSQL("CREATE TABLE IF NOT EXISTS `Customer` (`name` TEXT NOT NULL, `phone` TEXT NOT NULL, PRIMARY KEY(`name`))")
            }
        }
        private val wholesalePrice = object : Migration(6, 7) {
            override fun migrate(db: SupportSQLiteDatabase) {
                db.execSQL("ALTER TABLE Product ADD COLUMN `wholesale` INTEGER NOT NULL DEFAULT 0")
            }
        }
        @Volatile private var db: Db? = null
        fun get(c: Context) = db ?: synchronized(this) {
            db ?: Room.databaseBuilder(c.applicationContext, Db::class.java, "pos.db").addMigrations(update, saleLines, images, customerTable, wholesalePrice).build().also { db = it }
        }
    }
}
