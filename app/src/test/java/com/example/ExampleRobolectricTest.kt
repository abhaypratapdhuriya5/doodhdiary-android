package com.example

import android.content.Context
import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import com.example.data.ConflictRecordEntity
import com.example.data.DoodhDiaryLocalDatabase
import com.example.models.MilkEntry
import com.example.models.PaymentAllocation
import com.example.models.PaymentRecord
import com.example.models.PeriodType
import com.example.models.WeekStartDay
import com.example.utilities.AccountingEngine
import com.example.utilities.DairyDate
import com.example.utilities.ExportManager
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36])
class ExampleRobolectricTest {

    @Test
    fun `app name matches DoodhDiary`() {
        val context = ApplicationProvider.getApplicationContext<Context>()
        val appName = context.getString(R.string.app_name)
        assertEquals("DoodhDiary", appName)
    }

    @Test
    fun `exportPdfStatement and CSV files generate valid non-empty files`() {
        val context = ApplicationProvider.getApplicationContext<Context>()
        val entries = listOf(
            MilkEntry("e1", "2026-12-07", 2290L, 5742L, 13149L, "Morning buffalo milk")
        )
        val payments = listOf(
            PaymentRecord("p1", "2026-12-08", 13149L, "Cash")
        )
        val allocations = listOf(
            PaymentAllocation("a1", "p1", PeriodType.WEEKLY.name, "2026-12-07", "2026-12-13", 13149L)
        )
        val analytics = AccountingEngine.buildReportAnalytics(
            startDate = DairyDate(2026, 12, 1),
            endDate = DairyDate(2026, 12, 31),
            weekStartDay = WeekStartDay.MONDAY,
            milkEntries = entries,
            payments = payments,
            allocations = allocations
        )

        val pdfFile = ExportManager.exportPdfStatement(context, analytics, allocations, "farmer@example.com")
        assertTrue(pdfFile.exists())
        assertTrue(pdfFile.length() > 100L)
        val header = pdfFile.readBytes().take(5).toByteArray().decodeToString()
        assertEquals("%PDF-", header)

        val milkCsvFile = ExportManager.exportMilkCsvFile(context, analytics)
        assertTrue(milkCsvFile.exists())
        assertTrue(milkCsvFile.readText().contains("131.49"))

        val payCsvFile = ExportManager.exportPaymentsCsvFile(context, analytics, allocations)
        assertTrue(payCsvFile.exists())
        assertTrue(payCsvFile.readText().contains("08 Dec 2026"))
    }

    @Test
    fun `conflict store preserves UID isolation and resolution state`() = runTest {
        val context = ApplicationProvider.getApplicationContext<Context>()
        val db = Room.inMemoryDatabaseBuilder(context, DoodhDiaryLocalDatabase::class.java)
            .allowMainThreadQueries()
            .build()
        try {
            val conflictDao = db.conflictRecordDao()
            conflictDao.upsert(
                ConflictRecordEntity(
                    conflictId = "c1",
                    userId = "uid_user_a",
                    entityType = "MILK_ENTRY",
                    entityId = "e1",
                    localSummary = "10.00 L",
                    cloudSummary = "12.00 L",
                    localUpdatedMillis = 1000L,
                    cloudUpdatedMillis = 2000L,
                    localPayloadJson = "e1|2026-12-07|10000|5742|57420|"
                )
            )
            assertEquals(1, conflictDao.observeUnresolved("uid_user_a").first().size)
            assertEquals(0, conflictDao.observeUnresolved("uid_user_b").first().size)
            conflictDao.markResolved("c1")
            assertTrue(conflictDao.observeUnresolved("uid_user_a").first().isEmpty())
        } finally {
            db.close()
        }
    }
}
