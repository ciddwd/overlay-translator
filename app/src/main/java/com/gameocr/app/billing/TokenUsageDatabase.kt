package com.gameocr.app.billing

import androidx.room.Dao
import androidx.room.Database
import androidx.room.Entity
import androidx.room.Index
import androidx.room.Insert
import androidx.room.PrimaryKey
import androidx.room.Query
import androidx.room.RoomDatabase
import androidx.room.Transaction
import androidx.room.Upsert

/** File name; also listed in the backup rules. */
const val TOKEN_USAGE_DATABASE_NAME = "token-usage.db"

/**
 * One cloud LLM request. The price used is stored with the record, so later price changes never
 * reprice history. [currency] is empty when the request was unpriced.
 */
@Entity(
    tableName = "token_usage",
    indices = [Index("localEpochDay"), Index("startedAtMs")],
)
data class TokenUsageEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val startedAtMs: Long,
    /** Device-local calendar day and hour at record time. */
    val localEpochDay: Long,
    val localHour: Int,
    val provider: String,
    val model: String,
    val inputTokens: Long,
    val cachedInputTokens: Long,
    val outputTokens: Long,
    val currency: String,
    /** [RateTier] name, empty when unpriced. */
    val tier: String,
    val inputPriceMicros: Long,
    val cachedInputPriceMicros: Long,
    val outputPriceMicros: Long,
    val costNanos: Long,
)

/** Per-day totals that replace detailed records once they are older than the retention window. */
@Entity(
    tableName = "token_usage_daily",
    primaryKeys = ["localEpochDay", "provider", "model", "currency", "tier"],
)
data class TokenUsageDailyEntity(
    val localEpochDay: Long,
    val provider: String,
    val model: String,
    val currency: String,
    val tier: String,
    val requests: Long,
    val inputTokens: Long,
    val cachedInputTokens: Long,
    val outputTokens: Long,
    val costNanos: Long,
)

/** Aggregate row; [bucket] is an epoch day or an hour of day depending on the query. */
data class TokenUsageSum(
    val bucket: Long,
    val provider: String,
    val model: String,
    val currency: String,
    val tier: String,
    val requests: Long,
    val inputTokens: Long,
    val cachedInputTokens: Long,
    val outputTokens: Long,
    val costNanos: Long,
)

@Dao
abstract class TokenUsageDao {
    @Insert
    abstract suspend fun insert(record: TokenUsageEntity): Long

    @Query(
        """
        SELECT localEpochDay AS bucket, provider, model, currency, tier,
               COUNT(*) AS requests, SUM(inputTokens) AS inputTokens,
               SUM(cachedInputTokens) AS cachedInputTokens, SUM(outputTokens) AS outputTokens,
               SUM(costNanos) AS costNanos
        FROM token_usage
        WHERE localEpochDay BETWEEN :fromDay AND :toDay
        GROUP BY localEpochDay, provider, model, currency, tier
        """
    )
    abstract suspend fun detailedByDay(fromDay: Long, toDay: Long): List<TokenUsageSum>

    @Query(
        """
        SELECT localEpochDay AS bucket, provider, model, currency, tier, requests, inputTokens,
               cachedInputTokens, outputTokens, costNanos
        FROM token_usage_daily
        WHERE localEpochDay BETWEEN :fromDay AND :toDay
        """
    )
    abstract suspend fun rolledUpByDay(fromDay: Long, toDay: Long): List<TokenUsageSum>

    @Query(
        """
        SELECT localHour AS bucket, provider, model, currency, tier,
               COUNT(*) AS requests, SUM(inputTokens) AS inputTokens,
               SUM(cachedInputTokens) AS cachedInputTokens, SUM(outputTokens) AS outputTokens,
               SUM(costNanos) AS costNanos
        FROM token_usage
        WHERE localEpochDay = :day
        GROUP BY localHour, provider, model, currency, tier
        """
    )
    abstract suspend fun detailedByHour(day: Long): List<TokenUsageSum>

    /** Emits whenever either table changes; the Billing tab reloads on it. */
    @Query("SELECT (SELECT COUNT(*) FROM token_usage) + (SELECT COUNT(*) FROM token_usage_daily)")
    abstract fun observeChanges(): kotlinx.coroutines.flow.Flow<Long>

    @Query("SELECT MIN(localEpochDay) FROM token_usage WHERE localEpochDay < :beforeDay")
    abstract suspend fun oldestDetailedDayBefore(beforeDay: Long): Long?

    @Query("SELECT * FROM token_usage_daily WHERE localEpochDay BETWEEN :fromDay AND :toDay")
    abstract suspend fun dailyRows(fromDay: Long, toDay: Long): List<TokenUsageDailyEntity>

    @Upsert
    abstract suspend fun upsertDaily(rows: List<TokenUsageDailyEntity>)

    @Query("DELETE FROM token_usage WHERE localEpochDay < :beforeDay")
    abstract suspend fun deleteDetailedBefore(beforeDay: Long)

    /** Moves detailed records older than [beforeDay] into per-day totals, keeping their stored costs. */
    @Transaction
    open suspend fun rollUpBefore(beforeDay: Long) {
        val from = oldestDetailedDayBefore(beforeDay) ?: return
        val to = beforeDay - 1
        val sums = detailedByDay(from, to)
        if (sums.isEmpty()) return
        val existing = dailyRows(from, to).associateBy { it.key() }
        upsertDaily(
            sums.map { sum ->
                val previous = existing[DailyKey(sum.bucket, sum.provider, sum.model, sum.currency, sum.tier)]
                TokenUsageDailyEntity(
                    localEpochDay = sum.bucket,
                    provider = sum.provider,
                    model = sum.model,
                    currency = sum.currency,
                    tier = sum.tier,
                    requests = sum.requests + (previous?.requests ?: 0L),
                    inputTokens = sum.inputTokens + (previous?.inputTokens ?: 0L),
                    cachedInputTokens = sum.cachedInputTokens + (previous?.cachedInputTokens ?: 0L),
                    outputTokens = sum.outputTokens + (previous?.outputTokens ?: 0L),
                    costNanos = sum.costNanos + (previous?.costNanos ?: 0L),
                )
            }
        )
        deleteDetailedBefore(beforeDay)
    }

    @Query("DELETE FROM token_usage")
    abstract suspend fun clearDetailed()

    @Query("DELETE FROM token_usage_daily")
    abstract suspend fun clearDaily()

    @Transaction
    open suspend fun clearAll() {
        clearDetailed()
        clearDaily()
    }
}

private data class DailyKey(
    val day: Long,
    val provider: String,
    val model: String,
    val currency: String,
    val tier: String,
)

private fun TokenUsageDailyEntity.key() = DailyKey(localEpochDay, provider, model, currency, tier)

@Database(
    entities = [TokenUsageEntity::class, TokenUsageDailyEntity::class],
    version = 1,
    exportSchema = false,
)
abstract class TokenUsageDatabase : RoomDatabase() {
    abstract fun tokenUsageDao(): TokenUsageDao
}
