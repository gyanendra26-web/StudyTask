package com.studytask
import android.app.*
import android.content.*
import android.database.sqlite.*

data class Task(val id: Long = 0, val title: String, val subject: String, val detail: String, val at: Long, val done: Boolean = false)

class Db(c: Context) : SQLiteOpenHelper(c.applicationContext, "study.db", null, 1) {
    override fun onCreate(d: SQLiteDatabase) = d.execSQL("CREATE TABLE t(id INTEGER PRIMARY KEY AUTOINCREMENT,title TEXT,subject TEXT,detail TEXT,at INTEGER,done INTEGER)")
    override fun onUpgrade(d: SQLiteDatabase, a: Int, b: Int) {}
    fun all(): List<Task> = readableDatabase.rawQuery("SELECT id,title,subject,detail,at,done FROM t ORDER BY at", null).use { c ->
        buildList { while (c.moveToNext()) add(Task(c.getLong(0), c.getString(1), c.getString(2), c.getString(3), c.getLong(4), c.getInt(5) == 1)) }
    }
    fun get(id: Long) = all().find { it.id == id }
    fun save(t: Task): Task {
        val v = ContentValues().apply { put("title", t.title); put("subject", t.subject); put("detail", t.detail); put("at", t.at); put("done", if (t.done) 1 else 0) }
        val id = if (t.id == 0L) writableDatabase.insert("t", null, v) else t.id.also { writableDatabase.update("t", v, "id=$it", null) }
        return t.copy(id = id)
    }
    fun delete(id: Long) { writableDatabase.delete("t", "id=$id", null) }
}

object Alarms {
    private fun pi(c: Context, id: Long) = PendingIntent.getBroadcast(c, id.toInt(),
        Intent(c, AlarmReceiver::class.java).putExtra("id", id), PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE)
    fun cancel(c: Context, id: Long) = c.getSystemService(AlarmManager::class.java).cancel(pi(c, id))
    fun set(c: Context, t: Task) {
        cancel(c, t.id)
        if (t.done || t.at <= System.currentTimeMillis()) return
        val am = c.getSystemService(AlarmManager::class.java)
        val show = PendingIntent.getActivity(c, 0, Intent(c, MainActivity::class.java), PendingIntent.FLAG_IMMUTABLE)
        am.setAlarmClock(AlarmManager.AlarmClockInfo(t.at, show), pi(c, t.id))
    }
}

class AlarmReceiver : BroadcastReceiver() {
    override fun onReceive(c: Context, i: Intent) {
        val id = i.getLongExtra("id", 0)
        if (Db(c).get(id)?.done == false) c.startForegroundService(Intent(c, AlarmService::class.java).putExtra("id", id))
    }
}

class BootReceiver : BroadcastReceiver() {
    override fun onReceive(c: Context, i: Intent) = Db(c).all().forEach { Alarms.set(c, it) }
}
