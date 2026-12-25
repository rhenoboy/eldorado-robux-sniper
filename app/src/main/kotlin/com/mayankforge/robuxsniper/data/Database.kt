package com.mayankforge.robuxsniper.data

import android.content.Context
import androidx.room.ColumnInfo
import androidx.room.Dao
import androidx.room.Database
import androidx.room.Entity
import androidx.room.Index
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.PrimaryKey
import androidx.room.Query
import androidx.room.Room
import androidx.room.RoomDatabase
import androidx.room.TypeConverter
import androidx.room.TypeConverters
import androidx.room.Upsert
import com.mayankforge.robuxsniper.core.AlertKind
import com.mayankforge.robuxsniper.core.Change
import com.mayankforge.robuxsniper.core.FailureKind
import com.mayankforge.robuxsniper.core.Offer
import com.mayankforge.robuxsniper.core.VolumeDiscount
import java.math.BigDecimal
import kotlinx.coroutines.flow.Flow

@Entity(tableName = "listings", indices = [Index("active")])
data class ListingEntity(
    @PrimaryKey val id: String,
    val seller: String?,
    val price: BigDecimal,
    val discountedPrice: BigDecimal?,
    val currency: String,
    val priceUsd: BigDecimal?,
    val available: Long?,
    val minQuantity: Long?,
    val delivery: String?,
    val url: String?,
    val usdRate: BigDecimal?,
    val deliveryMethod: String?,
    val volumeDiscounts: List<VolumeDiscount>,
    val notes: String?,
    val sellerVerified: Boolean?,
    val ratingCount: Long?,
    val ratingPercent: BigDecimal?,
    val firstSeenAt: Long,
    val lastSeenAt: Long,
    /** When the price last changed, or [firstSeenAt] if it never did. */
    val changedAt: Long,
    val previousPrice: BigDecimal?,
    val lastChange: Change,
    /** Lowest price this listing has already alerted at. */
    val alertedPrice: BigDecimal?,
    val active: Boolean,
) {
    fun toOffer() = Offer(
        id = id,
        seller = seller,
        pricePerRobux = price,
        discountedPricePerRobux = discountedPrice,
        currency = currency,
        pricePerRobuxUsd = priceUsd,
        availableQuantity = available,
        minQuantity = minQuantity,
        deliveryTime = delivery,
        url = url,
        usdRate = usdRate,
        deliveryMethod = deliveryMethod,
        volumeDiscounts = volumeDiscounts,
        notes = notes,
        sellerVerified = sellerVerified,
        ratingCount = ratingCount,
        ratingPercent = ratingPercent,
    )
}

@Entity(tableName = "price_points", indices = [Index("listingId", "at"), Index("at")])
data class PricePoint(
    @PrimaryKey(autoGenerate = true) val key: Long = 0,
    val listingId: String,
    val price: BigDecimal,
    val at: Long,
)

/** The cheapest listing found by one successful scan. */
@Entity(tableName = "market_points")
data class MarketPoint(
    @PrimaryKey val at: Long,
    val lowestPrice: BigDecimal,
    val listings: Int,
    val deals: Int,
)

@Entity(tableName = "alerts", indices = [Index("listingId", "price", unique = true), Index("at")])
data class AlertEntity(
    @PrimaryKey(autoGenerate = true) val key: Long = 0,
    val listingId: String,
    val kind: AlertKind,
    val price: BigDecimal,
    val previousPrice: BigDecimal?,
    val target: BigDecimal,
    val seller: String?,
    val available: Long?,
    val url: String?,
    val at: Long,
    /** Waiting for its Android notification. Survives a crash between saving and notifying. */
    @ColumnInfo(name = "pending") val pending: Boolean,
    /** True once an Android notification was actually posted. */
    val notified: Boolean = false,
)

/** Single row describing the most recent scan, kept so status and back-off survive a restart. */
@Entity(tableName = "scan_state")
data class ScanState(
    @PrimaryKey val id: Int = 0,
    val lastAttemptAt: Long = 0,
    val lastSuccessAt: Long = 0,
    val listings: Int = 0,
    val complete: Boolean = true,
    val skipped: Int = 0,
    val failures: Int = 0,
    val errorKind: FailureKind? = null,
    val errorDetail: String? = null,
    /** Earliest time of the next automatic scan after a failure. */
    val retryAt: Long = 0,
)

class Converters {
    @TypeConverter fun decimalToText(value: BigDecimal?): String? = value?.toPlainString()
    @TypeConverter fun textToDecimal(value: String?): BigDecimal? = value?.let(::BigDecimal)
    @TypeConverter fun discountsToText(value: List<VolumeDiscount>): String =
        value.joinToString(";") { "${it.quantity}:${it.percent.toPlainString()}" }
    @TypeConverter fun textToDiscounts(value: String): List<VolumeDiscount> =
        value.split(';').filter { it.isNotEmpty() }.map { VolumeDiscount(it.substringBefore(':').toLong(), BigDecimal(it.substringAfter(':'))) }
}

@Dao
interface SniperDao {
    @Query("SELECT * FROM listings WHERE active = 1")
    fun activeListings(): Flow<List<ListingEntity>>

    @Query("SELECT * FROM listings WHERE id = :id")
    fun listing(id: String): Flow<ListingEntity?>

    @Query("SELECT * FROM listings")
    suspend fun allListings(): List<ListingEntity>

    @Upsert suspend fun upsertListings(items: List<ListingEntity>)

    @Query("UPDATE listings SET active = 0 WHERE active = 1 AND lastSeenAt < :cutoff")
    suspend fun deactivateNotSeenSince(cutoff: Long)

    @Insert suspend fun insertPricePoints(items: List<PricePoint>)

    @Query("SELECT * FROM price_points WHERE listingId = :id ORDER BY at")
    fun pricePoints(id: String): Flow<List<PricePoint>>

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insertMarketPoint(point: MarketPoint)

    @Query("SELECT * FROM market_points WHERE at >= :since ORDER BY at")
    fun marketPoints(since: Long): Flow<List<MarketPoint>>

    @Insert(onConflict = OnConflictStrategy.IGNORE)
    suspend fun insertAlerts(items: List<AlertEntity>)

    @Query("SELECT * FROM alerts ORDER BY at DESC, price LIMIT 500")
    fun alerts(): Flow<List<AlertEntity>>

    @Query("SELECT * FROM alerts WHERE pending = 1 AND at >= :since")
    suspend fun pendingAlerts(since: Long): List<AlertEntity>

    @Query("UPDATE alerts SET pending = 0, notified = :notified WHERE `key` IN (:keys)")
    suspend fun settleAlerts(keys: List<Long>, notified: Boolean)

    @Query("UPDATE alerts SET pending = 0 WHERE pending = 1 AND at < :before")
    suspend fun expirePendingAlerts(before: Long)

    @Query("DELETE FROM alerts")
    suspend fun clearAlerts()

    @Query("SELECT * FROM scan_state WHERE id = 0")
    fun scanState(): Flow<ScanState?>

    @Query("SELECT * FROM scan_state WHERE id = 0")
    suspend fun currentScanState(): ScanState?

    @Upsert suspend fun saveScanState(state: ScanState)

    @Query("DELETE FROM listings WHERE active = 0 AND lastSeenAt < :before")
    suspend fun pruneListings(before: Long)

    @Query("DELETE FROM price_points WHERE at < :before AND listingId NOT IN (SELECT id FROM listings)")
    suspend fun prunePricePoints(before: Long)

    @Query("DELETE FROM market_points WHERE at < :before")
    suspend fun pruneMarketPoints(before: Long)

    @Query("DELETE FROM alerts WHERE at < :before")
    suspend fun pruneAlerts(before: Long)
}

@Database(
    entities = [ListingEntity::class, PricePoint::class, MarketPoint::class, AlertEntity::class, ScanState::class],
    version = 1,
    exportSchema = true,
)
@TypeConverters(Converters::class)
abstract class SniperDatabase : RoomDatabase() {
    abstract fun dao(): SniperDao

    companion object {
        fun open(context: Context): SniperDatabase =
            Room.databaseBuilder(context, SniperDatabase::class.java, "sniper.db").build()
    }
}
