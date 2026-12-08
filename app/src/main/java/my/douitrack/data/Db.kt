package my.douitrack.data

import android.content.Context
import androidx.room.Dao
import androidx.room.Database
import androidx.room.Entity
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.PrimaryKey
import androidx.room.Query
import androidx.room.Room
import androidx.room.RoomDatabase
import androidx.room.Transaction
import androidx.room.Upsert
import kotlinx.coroutines.flow.Flow

/** Every whitelisted notification we saw + what the parser made of it (never secrets). */
@Entity(tableName = "raw_log")
data class RawLog(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val postedAt: Long,
    val pkg: String,
    val title: String?,
    /** null when the notification was dropped as sensitive */
    val text: String?,
    val result: String,
    val txnId: String? = null,
)

/** Local copy of each txn; doubles as the upload queue (uploaded = false). */
@Entity(tableName = "local_txn")
data class LocalTxn(
    @PrimaryKey val id: String,
    val date: String,
    val amount: Double,
    val merchant: String?,
    val category: String,
    val source: String?,
    val note: String? = null,
    val origin: String = "notif",
    val raw: String? = null,
    val createdAt: Long = System.currentTimeMillis(),
    val uploaded: Boolean = false,
    val attempts: Int = 0,
    val lastError: String? = null,
    /** null = MYR; else the currency the notification showed (amount is the MYR estimate). */
    val currency: String? = null,
    val foreignAmount: Double? = null,
)

@Entity(tableName = "rule")
data class RuleEntity(@PrimaryKey val keyword: String, val category: String)

/** Discovery mode: packages that posted notifications (package name only, never text). */
@Entity(tableName = "seen_pkg")
data class SeenPackage(
    @PrimaryKey val pkg: String,
    val lastSeen: Long,
    val count: Int,
    val hadAmount: Boolean,
)

@Dao
interface RawLogDao {
    @Insert suspend fun insert(row: RawLog): Long
    @Query("SELECT * FROM raw_log ORDER BY id DESC LIMIT 50")
    fun latest(): Flow<List<RawLog>>
    @Query("DELETE FROM raw_log WHERE id NOT IN (SELECT id FROM raw_log ORDER BY id DESC LIMIT 500)")
    suspend fun prune()
    @Query("DELETE FROM raw_log") suspend fun clear()
    /** Which app a queued payment came from (for cross-app dedupe). */
    @Query("SELECT pkg FROM raw_log WHERE txnId = :id LIMIT 1") suspend fun pkgOf(id: String): String?
    @Query("UPDATE raw_log SET result = :result, txnId = :txnId WHERE id = :id") suspend fun mark(id: Long, result: String, txnId: String)
}

@Dao
interface TxnDao {
    /** IGNORE = dedupe: same id (package+amount+merchant+minute) is only queued once. */
    @Insert(onConflict = OnConflictStrategy.IGNORE) suspend fun insertIgnore(t: LocalTxn): Long
    @Upsert suspend fun upsert(t: LocalTxn)
    /** Same amount from any notification within a time window — for cross-app dedupe. */
    @Query("SELECT * FROM local_txn WHERE origin = 'notif' AND amount = :amount AND createdAt BETWEEN :from AND :to")
    suspend fun sameAmountBetween(amount: Double, from: Long, to: Long): List<LocalTxn>
    @Query("SELECT * FROM local_txn WHERE uploaded = 0 ORDER BY createdAt LIMIT :limit")
    suspend fun pending(limit: Int = 200): List<LocalTxn>
    @Query("SELECT COUNT(*) FROM local_txn WHERE uploaded = 0")
    fun pendingCount(): Flow<Int>
    @Query("SELECT * FROM local_txn WHERE uploaded = 0 ORDER BY createdAt DESC")
    fun pendingFlow(): Flow<List<LocalTxn>>
    @Query("UPDATE local_txn SET uploaded = 1, lastError = NULL, category = :category WHERE id = :id")
    suspend fun markUploaded(id: String, category: String)
    @Query("UPDATE local_txn SET attempts = attempts + 1, lastError = :error WHERE id IN (:ids)")
    suspend fun markFailed(ids: List<String>, error: String)
    @Query("DELETE FROM local_txn WHERE id = :id") suspend fun delete(id: String)
    @Query("SELECT COUNT(*) FROM local_txn WHERE id = :id") suspend fun count(id: String): Int
    /** Payments captured from notifications in a time window (Samsung Wallet check). */
    @Query("SELECT COUNT(*) FROM local_txn WHERE origin = 'notif' AND createdAt BETWEEN :from AND :to")
    suspend fun createdBetween(from: Long, to: Long): Int
    @Query("DELETE FROM local_txn WHERE uploaded = 1 AND createdAt < :before")
    suspend fun pruneUploaded(before: Long)
}

@Dao
interface RuleDao {
    @Query("SELECT * FROM rule") suspend fun all(): List<RuleEntity>
    @Query("SELECT COUNT(*) FROM rule") suspend fun count(): Int
    @Upsert suspend fun upsert(r: RuleEntity)
    @Upsert suspend fun upsertAll(r: List<RuleEntity>)
    @Query("DELETE FROM rule") suspend fun clear()
    @Transaction suspend fun replaceAll(r: List<RuleEntity>) { clear(); upsertAll(r) }
}

@Dao
interface SeenDao {
    @Query("SELECT * FROM seen_pkg ORDER BY lastSeen DESC") fun all(): Flow<List<SeenPackage>>
    @Query("SELECT * FROM seen_pkg WHERE pkg = :pkg") suspend fun get(pkg: String): SeenPackage?
    @Upsert suspend fun upsert(s: SeenPackage)
    @Query("DELETE FROM seen_pkg") suspend fun clear()
}

@Database(
    entities = [RawLog::class, LocalTxn::class, RuleEntity::class, SeenPackage::class],
    version = 2,
    exportSchema = true,
)
abstract class AppDb : RoomDatabase() {
    abstract fun rawLog(): RawLogDao
    abstract fun txns(): TxnDao
    abstract fun rules(): RuleDao
    abstract fun seen(): SeenDao

    companion object {
        fun build(context: Context): AppDb =
            Room.databaseBuilder(context, AppDb::class.java, "douitrack.db").addMigrations(MIGRATION_1_2).build()

        /** v2: foreign-currency card spend. */
        val MIGRATION_1_2 = object : androidx.room.migration.Migration(1, 2) {
            override fun migrate(db: androidx.sqlite.db.SupportSQLiteDatabase) {
                db.execSQL("ALTER TABLE local_txn ADD COLUMN currency TEXT")
                db.execSQL("ALTER TABLE local_txn ADD COLUMN foreignAmount REAL")
            }
        }
    }
}
