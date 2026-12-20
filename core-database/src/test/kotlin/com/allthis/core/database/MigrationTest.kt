package com.allthis.core.database

import android.app.Instrumentation
import android.content.Context
import android.content.ContextWrapper
import androidx.room.testing.MigrationTestHelper
import androidx.test.platform.app.InstrumentationRegistry
import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import java.io.File

/**
 * En Windows, androidx.sqlite busca el nombre de la base tras la última «/» y la ruta lleva «\\»: ninguna migración llegaba a empezar.
 * Aquí la misma ruta se da con «/», que Windows también acepta. En los demás sistemas no cambia nada.
 */
private fun instrumentation(): Instrumentation {
    val real = InstrumentationRegistry.getInstrumentation()
    if (File.separatorChar == '/') return real
    val target = object : ContextWrapper(real.targetContext) {
        override fun getApplicationContext(): Context = this
        override fun getDatabasePath(name: String): File = SlashFile(super.getDatabasePath(name).path)
    }
    return object : Instrumentation() {
        override fun getContext(): Context = real.context
        override fun getTargetContext(): Context = target
    }
}

private class SlashFile(path: String) : File(path) {
    override fun getPath() = super.getPath().replace('\\', '/')
    override fun getAbsolutePath() = super.getAbsolutePath().replace('\\', '/')
}

/** Verifica que actualizar de v1 a v2 conserva los datos del usuario y deja el esquema idéntico al esperado. */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35])
class MigrationTest {
    @get:Rule
    val helper = MigrationTestHelper(instrumentation(), AllThisDatabase::class.java)

    @Test fun `v1 a v2 conserva eventos, tareas y notas`() {
        helper.createDatabase("mig.db", 1).apply {
            execSQL("INSERT INTO events (id,title,description,iconKey,colorKey,category,anchorLocal,zoneId,recurrenceType,recurrenceInterval,cycleIndex,startAt,targetAt,status,pinned,alarmsEnabled,showSeconds,isDemo,createdAt,updatedAt) VALUES (1,'Boda','','event','sage','','2027-06-01T12:00','Europe/Madrid','YEARLY',1,0,0,1,'ACTIVE',0,1,0,0,0,0)")
            execSQL("INSERT INTO tasks (id,title,notes,kind,hasTime,priority,notify,done,isDemo,createdAt,updatedAt) VALUES (1,'Pan','','TASK',0,0,0,0,0,0,0)")
            execSQL("INSERT INTO notes (id,title,body,colorKey,tags,pinned,favorite,isDemo,createdAt,updatedAt) VALUES (1,'Idea','texto','sage','',0,0,0,0,0)")
            close()
        }
        val db = helper.runMigrationsAndValidate("mig.db", 2, true, Migrations.M1_2)
        db.query("SELECT title FROM events").use { it.moveToFirst(); assertEquals("Boda", it.getString(0)) }
        db.query("SELECT COUNT(*) FROM tasks").use { it.moveToFirst(); assertEquals(1, it.getInt(0)) }
        db.query("SELECT folder, body FROM notes").use { it.moveToFirst(); assertEquals("", it.getString(0)); assertEquals("texto", it.getString(1)) }
        db.query("SELECT COUNT(*) FROM documents").use { it.moveToFirst(); assertEquals(0, it.getInt(0)) }
        db.execSQL("INSERT INTO search_index (type,refId,title,subtitle,content) VALUES ('NOTE',1,'Idea','','idea texto')")
        db.query("SELECT refId FROM search_index WHERE search_index MATCH 'tex*'").use { assertEquals(1, it.count) }
    }

    @Test fun `v2 a v3 añade la bóveda sin tocar los documentos`() {
        helper.createDatabase("mig3.db", 2).apply {
            execSQL("INSERT INTO documents (id,title,description,category,tags,kind,ocrText,ocrState,inInbox,favorite,isDemo,createdAt,updatedAt) VALUES (1,'DNI','','ID','','FILE','texto','DONE',0,1,0,0,0)")
            close()
        }
        val db = helper.runMigrationsAndValidate("mig3.db", 3, true, Migrations.M2_3)
        db.query("SELECT title, vault, favorite FROM documents").use {
            it.moveToFirst(); assertEquals("DNI", it.getString(0)); assertEquals(0, it.getInt(1)); assertEquals(1, it.getInt(2))
        }
    }

    @Test fun `v1 a v3 en cadena`() {
        helper.createDatabase("mig13.db", 1).apply {
            execSQL("INSERT INTO notes (id,title,body,colorKey,tags,pinned,favorite,isDemo,createdAt,updatedAt) VALUES (1,'Idea','texto','sage','',0,0,0,0,0)")
            close()
        }
        val db = helper.runMigrationsAndValidate("mig13.db", 3, true, *AllThisDatabase.MIGRATIONS)
        db.query("SELECT body FROM notes").use { it.moveToFirst(); assertEquals("texto", it.getString(0)) }
    }

    @Test fun `v3 a v4 conserva todo y crea finanzas y trabajo`() {
        helper.createDatabase("mig4.db", 3).apply {
            execSQL("INSERT INTO documents (id,title,description,category,tags,kind,ocrText,ocrState,inInbox,favorite,isDemo,createdAt,updatedAt,vault) VALUES (1,'Contrato','','CONTRACTS','','FILE','texto','DONE',0,0,0,0,0,1)")
            execSQL("INSERT INTO notes (id,title,body,colorKey,tags,folder,pinned,favorite,isDemo,createdAt,updatedAt) VALUES (1,'Idea','texto','sage','','',0,0,0,0,0)")
            execSQL("INSERT INTO search_index (type,refId,title,subtitle,content) VALUES ('NOTES',1,'Idea','','idea texto')")
            close()
        }
        val db = helper.runMigrationsAndValidate("mig4.db", 4, true, Migrations.M3_4)
        db.query("SELECT title, vault FROM documents").use { it.moveToFirst(); assertEquals("Contrato", it.getString(0)); assertEquals(1, it.getInt(1)) }
        db.query("SELECT body FROM notes").use { it.moveToFirst(); assertEquals("texto", it.getString(0)) }
        // El índice (derivado) se recrea vacío con la columna nueva; la app lo reconstruye al arrancar.
        db.query("SELECT COUNT(*) FROM search_index").use { it.moveToFirst(); assertEquals(0, it.getInt(0)) }
        db.execSQL("INSERT INTO search_index (type,refId,title,subtitle,content,kind) VALUES ('WORK',1,'Nomina julio','','nomina julio','payslip')")
        db.query("SELECT kind FROM search_index WHERE search_index MATCH 'nom*'").use { it.moveToFirst(); assertEquals("payslip", it.getString(0)) }
        db.execSQL("INSERT INTO fin_transactions (amountCents,currency,type,status,merchant,merchantKey,categoryKey,categoryAuto,note,occurredAt,source,isDemo,createdAt,updatedAt) VALUES (1234,'EUR','EXPENSE','CONFIRMED','Ficticio','ficticio','otros',0,'',0,'MANUAL',1,0,0)")
        db.query("SELECT amountCents FROM fin_transactions").use { it.moveToFirst(); assertEquals(1234L, it.getLong(0)) }
    }

    @Test fun `v1 a v4 en cadena`() {
        helper.createDatabase("mig14.db", 1).apply {
            execSQL("INSERT INTO tasks (id,title,notes,kind,hasTime,priority,notify,done,isDemo,createdAt,updatedAt) VALUES (1,'Pan','','TASK',0,0,0,0,0,0,0)")
            close()
        }
        val db = helper.runMigrationsAndValidate("mig14.db", 4, true, *AllThisDatabase.MIGRATIONS)
        db.query("SELECT title FROM tasks").use { it.moveToFirst(); assertEquals("Pan", it.getString(0)) }
    }

    @Test fun `v4 a v5 conserva todo, marca los avisos de suscripciones y crea lugares, garaje y compra`() {
        helper.createDatabase("mig5.db", 4).apply {
            execSQL("INSERT INTO tasks (id,title,notes,kind,hasTime,priority,notify,done,isDemo,createdAt,updatedAt) VALUES (7,'Renovación: Servicio Ficticio','9,99 €','REMINDER',1,0,1,0,0,0,0)")
            execSQL("INSERT INTO tasks (id,title,notes,kind,hasTime,priority,notify,done,isDemo,createdAt,updatedAt) VALUES (8,'Comprar pan','','TASK',0,0,0,0,0,0,0)")
            execSQL("INSERT INTO fin_subscriptions (id,name,amountCents,currency,period,status,categoryKey,merchantKey,reminderTaskId,note,isDemo,createdAt,updatedAt) VALUES (1,'Servicio Ficticio',999,'EUR','MONTHLY','ACTIVE','suscripciones','servicio ficticio',7,'',1,0,0)")
            close()
        }
        val db = helper.runMigrationsAndValidate("mig5.db", 5, true, Migrations.M4_5)
        db.query("SELECT ownerModule, title FROM tasks WHERE id = 7").use { it.moveToFirst(); assertEquals("finances", it.getString(0)); assertEquals("Renovación: Servicio Ficticio", it.getString(1)) }
        db.query("SELECT ownerModule FROM tasks WHERE id = 8").use { it.moveToFirst(); assertEquals(true, it.isNull(0)) }
        db.query("SELECT name FROM fin_subscriptions").use { it.moveToFirst(); assertEquals("Servicio Ficticio", it.getString(0)) }
        db.execSQL("INSERT INTO places (name,kind,latitude,longitude,radiusMeters,isDemo,createdAt,updatedAt) VALUES ('Casa de ejemplo','HOME',40.0,-3.0,150,1,0,0)")
        db.execSQL("INSERT INTO shopping_items (name,productKey,quantity,category,note,purchased,archived,sortOrder,isDemo,createdAt,updatedAt) VALUES ('Leche','leche','2','lacteos','',0,0,0,1,0,0)")
        db.query("SELECT COUNT(*) FROM shopping_items WHERE purchased = 0").use { it.moveToFirst(); assertEquals(1, it.getInt(0)) }
    }

    @Test fun `v5 a v6 conserva todo y crea familia, salud, hogar y pedidos`() {
        helper.createDatabase("mig6.db", 5).apply {
            execSQL("INSERT INTO tasks (id,title,notes,kind,hasTime,priority,notify,done,isDemo,createdAt,updatedAt,ownerModule) VALUES (3,'ITV','','REMINDER',1,0,1,0,0,0,0,'mobility')")
            execSQL("INSERT INTO shopping_items (name,productKey,quantity,category,note,purchased,archived,sortOrder,isDemo,createdAt,updatedAt) VALUES ('Pan','pan','','panaderia','',0,0,0,0,0,0)")
            close()
        }
        val db = helper.runMigrationsAndValidate("mig6.db", 6, true, Migrations.M5_6)
        db.query("SELECT ownerModule FROM tasks WHERE id = 3").use { it.moveToFirst(); assertEquals("mobility", it.getString(0)) }
        db.query("SELECT COUNT(*) FROM shopping_items").use { it.moveToFirst(); assertEquals(1, it.getInt(0)) }
        db.execSQL("INSERT INTO family_members (name,relation,phone,email,note,colorKey,isDemo,createdAt,updatedAt) VALUES ('Persona','CHILD','','','','sage',1,0,0)")
        db.execSQL("INSERT INTO health_meds (id,name,dose,instructions,times,startDate,notify,active,prescribedBy,note,isDemo,createdAt,updatedAt) VALUES (1,'Medicamento','','','08:00','2026-12-04',1,1,'','',1,0,0)")
        db.execSQL("INSERT INTO health_dose_tasks (medId,dueAt,taskId) VALUES (1,1,3)")
        db.execSQL("PRAGMA foreign_keys = ON") // Room lo activa al abrir la base de datos; el ayudante de pruebas no
        db.execSQL("DELETE FROM health_meds WHERE id = 1")
        db.query("SELECT COUNT(*) FROM health_dose_tasks").use { it.moveToFirst(); assertEquals(0, it.getInt(0)) } // en cascada
        db.execSQL("INSERT INTO orders (product,store,orderDate,orderNumber,trackingNumber,carrier,trackingUrl,status,note,isDemo,createdAt,updatedAt) VALUES ('Cascos','Tienda','2026-12-01','','','','','SHIPPED','',1,0,0)")
        db.query("SELECT returnDays, warrantyMonths FROM orders").use { it.moveToFirst(); assertEquals(true, it.isNull(0)) }
    }

    @Test fun `v1 a v6 en cadena`() {
        helper.createDatabase("mig15.db", 1).apply {
            execSQL("INSERT INTO tasks (id,title,notes,kind,hasTime,priority,notify,done,isDemo,createdAt,updatedAt) VALUES (1,'Pan','','TASK',0,0,0,0,0,0,0)")
            close()
        }
        val db = helper.runMigrationsAndValidate("mig15.db", 6, true, *AllThisDatabase.MIGRATIONS)
        db.query("SELECT title FROM tasks").use { it.moveToFirst(); assertEquals("Pan", it.getString(0)) }
    }

    @Test fun `v6 a v7 conserva las tareas y crea última vez, gestiones y rutinas`() {
        helper.createDatabase("mig7.db", 6).apply {
            execSQL("INSERT INTO tasks (id,title,notes,kind,dueAt,hasTime,priority,notify,done,isDemo,createdAt,updatedAt,ownerModule) VALUES (5,'Llamar','x','REMINDER',100,1,0,1,0,0,0,0,'health')")
            close()
        }
        val db = helper.runMigrationsAndValidate("mig7.db", 7, true, Migrations.M6_7)
        // La tarea existente sigue igual y sin insistencia (valores por defecto).
        db.query("SELECT title, ownerModule, nagMinutes, nagMax, nagCount, nagPaused, nagEscalate FROM tasks WHERE id = 5").use {
            it.moveToFirst()
            assertEquals("Llamar", it.getString(0)); assertEquals("health", it.getString(1))
            assertEquals(true, it.isNull(2)); assertEquals(12, it.getInt(3)); assertEquals(0, it.getInt(4)); assertEquals(0, it.getInt(5)); assertEquals(0, it.getInt(6))
        }
        db.execSQL("PRAGMA foreign_keys = ON")
        db.execSQL("INSERT INTO last_time_items (id,title,category,notify,note,archived,isDemo,createdAt,updatedAt) VALUES (1,'Cambiar sábanas','',0,'',0,0,0,0)")
        db.execSQL("INSERT INTO last_time_logs (itemId,date,note,createdAt) VALUES (1,'2026-12-01','',0)")
        db.execSQL("INSERT INTO errands (id,title,status,priority,organism,fileNumber,contact,nextAction,documentIds,note,isDemo,createdAt,updatedAt) VALUES (1,'Beca','WAITING','HIGH','','','','','','',0,0,0)")
        db.execSQL("INSERT INTO errand_logs (errandId,at,text) VALUES (1,0,'Presentada')")
        db.execSQL("INSERT INTO routines (id,name,kind,days,minute,notify,active,isDemo,createdAt,updatedAt) VALUES (1,'Mañana','MORNING',127,450,1,1,0,0,0)")
        db.execSQL("INSERT INTO routine_steps (routineId,title,sortOrder) VALUES (1,'Agua',0)")
        db.execSQL("INSERT INTO routine_runs (routineId,date,doneSteps) VALUES (1,'2026-12-04','1')")
        db.execSQL("DELETE FROM last_time_items"); db.execSQL("DELETE FROM errands"); db.execSQL("DELETE FROM routines")
        for (t in listOf("last_time_logs", "errand_logs", "routine_steps", "routine_runs")) {
            db.query("SELECT COUNT(*) FROM $t").use { it.moveToFirst(); assertEquals("$t en cascada", 0, it.getInt(0)) }
        }
    }

    @Test fun `v1 a v7 en cadena`() {
        helper.createDatabase("mig17.db", 1).apply {
            execSQL("INSERT INTO tasks (id,title,notes,kind,hasTime,priority,notify,done,isDemo,createdAt,updatedAt) VALUES (1,'Pan','','TASK',0,0,0,0,0,0,0)")
            close()
        }
        val db = helper.runMigrationsAndValidate("mig17.db", 7, true, *AllThisDatabase.MIGRATIONS)
        db.query("SELECT title, nagMax FROM tasks").use { it.moveToFirst(); assertEquals("Pan", it.getString(0)); assertEquals(12, it.getInt(1)) }
    }

    @Test fun `v7 a v8 conserva los datos y crea historial de QR y temporizadores`() {
        helper.createDatabase("mig8.db", 7).apply {
            execSQL("INSERT INTO tasks (id,title,notes,kind,hasTime,priority,notify,done,isDemo,createdAt,updatedAt,nagMax,nagEscalate,nagCount,nagPaused) VALUES (7,'Llamar','','REMINDER',1,0,1,0,0,0,0,12,0,0,0)")
            execSQL("INSERT INTO routines (id,name,kind,days,minute,notify,active,isDemo,createdAt,updatedAt) VALUES (1,'Mañana','MORNING',127,450,1,1,0,0,0)")
            close()
        }
        val db = helper.runMigrationsAndValidate("mig8.db", 8, true, Migrations.M7_8)
        db.query("SELECT title FROM tasks WHERE id = 7").use { it.moveToFirst(); assertEquals("Llamar", it.getString(0)) }
        db.query("SELECT name FROM routines WHERE id = 1").use { it.moveToFirst(); assertEquals("Mañana", it.getString(0)) }
        db.execSQL("INSERT INTO qr_history (raw,kind,format,source,favorite,label,isDemo,createdAt,updatedAt) VALUES ('https://example.org','URL','QR','SCAN',1,'',0,0,0)")
        db.execSQL("INSERT INTO tool_timers (label,kind,durationSec,state,phase,round,workMin,breakMin,longBreakMin,rounds,sortOrder,isDemo,createdAt,updatedAt) VALUES ('Pasta','TIMER',600,'IDLE','WORK',1,25,5,15,4,0,0,0,0)")
        db.query("SELECT COUNT(*) FROM qr_history WHERE favorite = 1").use { it.moveToFirst(); assertEquals(1, it.getInt(0)) }
        db.query("SELECT endsAt, taskId FROM tool_timers").use { it.moveToFirst(); assertEquals(true, it.isNull(0)); assertEquals(true, it.isNull(1)) }
    }

    @Test fun `v1 a v8 en cadena`() {
        helper.createDatabase("mig18.db", 1).apply {
            execSQL("INSERT INTO tasks (id,title,notes,kind,hasTime,priority,notify,done,isDemo,createdAt,updatedAt) VALUES (1,'Pan','','TASK',0,0,0,0,0,0,0)")
            close()
        }
        val db = helper.runMigrationsAndValidate("mig18.db", 8, true, *AllThisDatabase.MIGRATIONS)
        db.query("SELECT title FROM tasks").use { it.moveToFirst(); assertEquals("Pan", it.getString(0)) }
    }

    @Test fun `v8 a v9 conserva los datos y crea registros personales y ciclo`() {
        helper.createDatabase("mig9.db", 8).apply {
            execSQL("INSERT INTO tasks (id,title,notes,kind,hasTime,priority,notify,done,isDemo,createdAt,updatedAt,nagMax,nagEscalate,nagCount,nagPaused) VALUES (7,'Llamar','','REMINDER',1,0,1,0,0,0,0,12,0,0,0)")
            execSQL("INSERT INTO qr_history (id,raw,kind,format,source,favorite,label,isDemo,createdAt,updatedAt) VALUES (3,'hola','TEXT','QR','SCAN',1,'',0,0,0)")
            close()
        }
        val db = helper.runMigrationsAndValidate("mig9.db", 9, true, Migrations.M8_9)
        db.query("SELECT title FROM tasks WHERE id = 7").use { it.moveToFirst(); assertEquals("Llamar", it.getString(0)) }
        db.query("SELECT raw FROM qr_history WHERE id = 3").use { it.moveToFirst(); assertEquals("hola", it.getString(0)) }
        db.execSQL("INSERT INTO life_records (id,kind,title,person,place,status,note,tags,direction,unit,done,notify,sortOrder,isDemo,createdAt,updatedAt) VALUES (1,'TRIP','Lisboa','','','','','','','',0,0,0,0,0,0)")
        db.execSQL("INSERT INTO life_records (id,kind,parentId,title,person,place,status,note,tags,direction,unit,done,notify,sortOrder,isDemo,createdAt,updatedAt) VALUES (2,'PACK_ITEM',1,'Cargador','','','','','','','',0,0,0,0,0,0)")
        db.execSQL("INSERT INTO life_record_logs (recordId,date,note,createdAt) VALUES (1,'2026-12-06','',0)")
        db.execSQL("INSERT INTO cycle_days (date,flow,symptoms,mood,sex,protection,note,isDemo,createdAt,updatedAt) VALUES ('2026-12-01','MEDIUM','','',0,'','',0,0,0)")
        db.query("SELECT COUNT(*) FROM life_records WHERE parentId = 1").use { it.moveToFirst(); assertEquals(1, it.getInt(0)) }
        db.query("SELECT flow FROM cycle_days").use { it.moveToFirst(); assertEquals("MEDIUM", it.getString(0)) }
    }

    @Test fun `v1 a v9 en cadena`() {
        helper.createDatabase("mig19.db", 1).apply {
            execSQL("INSERT INTO tasks (id,title,notes,kind,hasTime,priority,notify,done,isDemo,createdAt,updatedAt) VALUES (1,'Pan','','TASK',0,0,0,0,0,0,0)")
            close()
        }
        val db = helper.runMigrationsAndValidate("mig19.db", 9, true, *AllThisDatabase.MIGRATIONS)
        db.query("SELECT title FROM tasks").use { it.moveToFirst(); assertEquals("Pan", it.getString(0)) }
        db.query("SELECT COUNT(*) FROM life_records").use { it.moveToFirst(); assertEquals(0, it.getInt(0)) }
    }
}
