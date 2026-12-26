package com.socialreset.app.data

import android.content.Context
import androidx.room.Room
import androidx.sqlite.db.SupportSQLiteDatabase
import androidx.sqlite.db.SupportSQLiteOpenHelper
import androidx.sqlite.db.framework.FrameworkSQLiteOpenHelperFactory
import com.socialreset.app.core.time.FakeTimeSource
import com.socialreset.app.data.db.AppDatabase
import com.socialreset.app.data.db.MIGRATION_1_2
import com.socialreset.app.data.repository.toDomain
import com.socialreset.app.passes.PassManager
import com.socialreset.app.rules.AppRef
import com.socialreset.app.rules.DailyLimit
import com.socialreset.app.rules.Rule
import com.socialreset.app.rules.Schedule
import kotlinx.coroutines.test.runTest
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import java.io.File

/** Builds a real v1 file from the exported v1 schema. Room itself checks the result against v2 when it opens. */
@RunWith(RobolectricTestRunner::class)
class MigrationTest {
    private val context: Context = RuntimeEnvironment.getApplication()
    private val name = "migration.db"

    private fun createV1(fill: (SupportSQLiteDatabase) -> Unit) {
        val schema = Json.parseToJsonElement(
            File("schemas/com.socialreset.app.data.db.AppDatabase/1.json").readText()
        ).jsonObject["database"]!!.jsonObject
        val callback = object : SupportSQLiteOpenHelper.Callback(1) {
            override fun onCreate(db: SupportSQLiteDatabase) {
                schema["entities"]!!.jsonArray.map { it.jsonObject }.forEach { entity ->
                    val table = entity["tableName"]!!.jsonPrimitive.content
                    val indices = (entity["indices"] as? JsonArray).orEmpty().map { it.jsonObject }
                    (listOf(entity) + indices).forEach {
                        db.execSQL(it["createSql"]!!.jsonPrimitive.content.replace("\${TABLE_NAME}", table))
                    }
                }
                schema["setupQueries"]!!.jsonArray.forEach { db.execSQL(it.jsonPrimitive.content) }
            }

            override fun onUpgrade(db: SupportSQLiteDatabase, oldVersion: Int, newVersion: Int) = Unit
        }
        val helper = FrameworkSQLiteOpenHelperFactory().create(
            SupportSQLiteOpenHelper.Configuration.builder(context).name(name).callback(callback).build()
        )
        helper.writableDatabase.use(fill)
        helper.close()
    }

    private fun openV2() = Room.databaseBuilder(context, AppDatabase::class.java, name)
        .addMigrations(MIGRATION_1_2).allowMainThreadQueries().build()

    @Test
    fun `v1 rules, peers, sessions, grants and a live unlock arrive in v2`() = runTest {
        createV1 { db ->
            db.execSQL("INSERT INTO blocked_apps VALUES ('a.always', 'It''s \"A\"', 'pa', 1, 120)")
            db.execSQL("INSERT INTO blocked_apps VALUES ('b.scheduled', 'B', 'pb', 1, 120)")
            db.execSQL("INSERT INTO blocked_apps VALUES ('c.off', 'C', 'pc', 0, 120)")
            db.execSQL("INSERT INTO schedules VALUES ('s1', 'b.scheduled', 'Work', '1,2,3,4,5', 540, 1020, 1)")
            db.execSQL("INSERT INTO schedules VALUES ('s2', 'b.scheduled', 'All day', '6,7', 0, 0, 1)")
            db.execSQL("INSERT INTO trusted_peers VALUES ('peer', 'Ana', 'key', 'BLUE', 5, 'ACTIVE', 1)")
            db.execSQL("INSERT INTO reset_sessions VALUES ('rs', 'me', 'peer', 'a.always', 'pa', 'FRIEND_ACCEPTED', 'WAITING_FOR_PEER', 1, 2, 3, 4, NULL, NULL)")
            db.execSQL("INSERT INTO consumed_grants VALUES ('old', 'rs', 'a.always', 1, 2)")
            db.execSQL("INSERT INTO unlock_windows VALUES (0, 'a.always', 'pa', 'live', 'rs', 1000, 1600, 700000, 'boot')")
        }

        val db = openV2()
        val rules = db.ruleDao().all().map { it.toDomain() }.associateBy { it!!.id }
        val a = AppRef("a.always", "It's \"A\"")
        val b = AppRef("b.scheduled", "B")
        assertEquals(
            mapOf(
                "v1-a.always" to DailyLimit("It's \"A\"", listOf(a), 0, id = "v1-a.always", policyId = "pa"),
                "v1-c.off" to DailyLimit("C", listOf(AppRef("c.off", "C")), 0, enabled = false, id = "v1-c.off", policyId = "pc"),
                "s1" to Schedule("Work", listOf(b), 540, 1020, days = setOf(1, 2, 3, 4, 5), id = "s1", policyId = "pb"),
                "s2" to Schedule("All day", listOf(b), 0, 1439, days = setOf(6, 7), id = "s2", policyId = "pb"),
            ),
            rules,
        )
        assertEquals(Rule.EVERY_DAY, rules["v1-a.always"]!!.days)
        assertEquals("Ana", db.trustedPeerDao().byId("peer")!!.displayName)
        val session = db.resetSessionDao().byId("rs")!!.toDomain()
        assertEquals("3 4 600 null", session.run { "$lastAcceptedSequence $nextOutboundSequence $requestedSeconds $appLabel" })
        assertNotNull(db.passDao().consumedGrant("old"))

        val time = FakeTimeSource(wallSeconds = 1300, elapsedMillis = 400_000, boot = "boot")
        assertEquals(1600L, PassManager(db.passDao(), time).activeFor("a.always")!!.expiresAt)
        db.close()
    }

    @Test
    fun `an empty v1 database opens too`() = runTest {
        createV1 { }
        val db = openV2()
        assertEquals(0, db.ruleDao().all().size)
        db.close()
    }
}
