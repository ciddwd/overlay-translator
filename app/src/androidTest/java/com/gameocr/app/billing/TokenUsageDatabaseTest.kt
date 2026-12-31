package com.gameocr.app.billing

import androidx.room.Room
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import java.time.DayOfWeek
import java.time.LocalDate
import java.time.ZoneOffset
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith

@RunWith(AndroidJUnit4::class)
class TokenUsageDatabaseTest {
    @Test
    fun mixedCallsRetainTotalsAndOnlyCloudCostsAfterRollup() = runBlocking {
        val context = InstrumentationRegistry.getInstrumentation().targetContext
        val db = Room.inMemoryDatabaseBuilder(context, TokenUsageDatabase::class.java).build()
        try {
            val dao = db.tokenUsageDao()
            val date = LocalDate.of(2026, 11, 14)
            val day = date.toEpochDay()
            val range = BillingRange.of(BillingPeriod.DAY, date, 15, 0, DayOfWeek.MONDAY)
            val pricing = TokenPricingConfig(defaultPrice = TokenPrice(2_000_000, 8_000_000))
            fun record(provider: String, hour: Int) = TokenUsageRecorder.buildRecord(
                provider, "Shared model", TokenUsage(100, 0, 25),
                date.atTime(hour, 0).toInstant(ZoneOffset.UTC).toEpochMilli(), pricing, "CNY", ZoneOffset.UTC,
            )
            val cloud = record("api.example", 11)
            dao.insert(record(TokenUsageProviders.LOCAL, 9))
            dao.insert(record(TokenUsageProviders.LOCAL, 9))
            dao.insert(cloud)
            val live = BillingSummaryBuilder.build(range, dao.detailedByHour(day), true, "CNY")
            assertEquals(3L, live.usage.requests)
            assertEquals(375L, live.usage.totalTokens)
            assertEquals(200L, live.usage.inputBars[9])
            assertEquals(25L, live.usage.outputBars[11])
            assertTrue(live.usage.mixedSources)
            assertTrue(cloud.costNanos > 0L)
            assertEquals(cloud.costNanos, live.views.single().costNanos)

            dao.rollUpBefore(day + 1)
            assertTrue(dao.detailedByHour(day).isEmpty())
            val rolled = BillingSummaryBuilder.build(range, dao.rolledUpByDay(day, day), false, "CNY")
            assertEquals(live.usage.models, rolled.usage.models)
            assertEquals(0L, rolled.usage.inputBars.sum())
            assertEquals(0L, rolled.usage.outputBars.sum())
            assertEquals(cloud.costNanos, rolled.views.single().costNanos)
        } finally {
            db.close()
        }
    }
}
