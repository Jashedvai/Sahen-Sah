package com.example

import android.content.Context
import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import com.example.core.format.Formatters
import com.example.data.db.DatabaseSeeder
import com.example.data.db.SahenSahDatabase
import com.example.data.repository.AuthRepository
import com.example.domain.PasswordHasher
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.Robolectric
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import java.util.Locale

@RunWith(RobolectricTestRunner::class)
class AppStartupCompatibilityRobolectricTest {

    @Test
    @Config(sdk = [24])
    fun `cold launch on Android 7 API 24 initializes app and MainActivity without crash`() {
        val controller = Robolectric.buildActivity(MainActivity::class.java).setup()
        val activity = controller.get()
        assertNotNull(activity)
        controller.pause().stop().destroy()
    }

    @Test
    @Config(sdk = [35])
    fun `cold launch on Android 15 API 35 initializes app and MainActivity without crash`() {
        val controller = Robolectric.buildActivity(MainActivity::class.java).setup()
        val activity = controller.get()
        assertNotNull(activity)
        controller.pause().stop().destroy()
    }

    @Test
    @Config(sdk = [24])
    fun `database seeding and login work cleanly on Android 7 API 24`() = runBlocking {
        val context = ApplicationProvider.getApplicationContext<Context>()
        val db = Room.inMemoryDatabaseBuilder(context, SahenSahDatabase::class.java)
            .allowMainThreadQueries()
            .build()
        try {
            val authRepo = AuthRepository(db)
            val ownerSession = authRepo.login("jashim", "901786").getOrThrow()
            assertEquals("jashim", ownerSession.user.username)
            assertEquals("Owner", ownerSession.role.name)

            val viewerSession = authRepo.login("viewer", "123456").getOrThrow()
            assertEquals("viewer", viewerSession.user.username)
            assertEquals("Viewer", viewerSession.role.name)
        } finally {
            db.close()
        }
    }

    @Test
    @Config(sdk = [24])
    fun `password hasher fallback matches SecretKeyFactory bit-for-bit and verifies Base64`() {
        val salt = PasswordHasher.generateSalt()
        val saltBytes = PasswordHasher.decodeBase64(salt)
        assertEquals(16, saltBytes.size)
        assertEquals(salt, PasswordHasher.encodeBase64(saltBytes))

        val pin = "123456".toCharArray()
        val hashFromFactory = PasswordHasher.hashPassword(pin, salt)
        val macBytes = PasswordHasher.pbkdf2HmacSha256WithMac(
            password = "123456".toCharArray(),
            salt = saltBytes,
            iterations = 10_000,
            keyLengthBytes = 32
        )
        assertArrayEquals(PasswordHasher.decodeBase64(hashFromFactory), macBytes)
        assertTrue(PasswordHasher.verifyPassword("123456".toCharArray(), salt, hashFromFactory))
    }

    @Test
    @Config(sdk = [24])
    fun `formatters produce consistent ASCII output on Bengali and European locales on API 24`() {
        val originalLocale = Locale.getDefault()
        try {
            for (testLocale in listOf(Locale.forLanguageTag("bn-BD"), Locale.GERMANY)) {
                Locale.setDefault(testLocale)
                assertEquals("৳ 1,250.50", Formatters.currency(125_050L))
                assertEquals("+৳ 500.00", Formatters.signedCurrencyDelta(50_000L))
                assertEquals("1,250", Formatters.count(1250))
                assertEquals("12.5%", Formatters.percent(12.5))

                val todayStart = Formatters.startOfTodayMillis()
                val yesterdayStart = Formatters.daysAgoMillis(1)
                assertEquals(86_400_000L, todayStart - yesterdayStart)
                assertTrue(Formatters.currentYearMonth().matches(Regex("\\d{4}-\\d{2}")))
                assertTrue(Formatters.date(todayStart).matches(Regex("\\d{2} [A-Za-z]{3} \\d{4}")))
                assertTrue(Formatters.shortDay(todayStart).matches(Regex("\\d{2} [A-Za-z]{3}")))
                assertTrue(Formatters.yearMonth(todayStart).matches(Regex("\\d{4}-\\d{2}")))
            }
        } finally {
            Locale.setDefault(originalLocale)
        }
    }

    @Test
    @Config(sdk = [24])
    fun `database seeder ensures seeded recovery on empty database`() = runBlocking {
        val context = ApplicationProvider.getApplicationContext<Context>()
        val db = Room.inMemoryDatabaseBuilder(context, SahenSahDatabase::class.java)
            .allowMainThreadQueries()
            .build()
        try {
            DatabaseSeeder.ensureSeeded(db)
            assertEquals(1, db.coreDao().getAllBranchesSync().size)
            assertEquals("Horinadighi Branch", db.coreDao().getAllBranchesSync().first().name)
            assertEquals(1, db.coreDao().getAllAccountsSync().size)
            assertEquals(2, db.coreDao().getAllUsersSync().size)
            assertEquals(2, db.coreDao().getAllRolesSync().size)
            assertTrue(db.accountingDao().getAllTransactionsSync().isEmpty())
            assertTrue(db.accountingDao().getAllCustomersSync().isEmpty())
        } finally {
            db.close()
        }
    }
}
