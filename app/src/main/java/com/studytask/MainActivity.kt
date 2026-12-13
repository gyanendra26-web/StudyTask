package com.studytask
import android.app.*
import android.content.Intent
import android.media.RingtoneManager
import android.net.Uri
import android.os.*
import android.provider.Settings
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.unit.*
import java.text.SimpleDateFormat
import java.util.*
import kotlinx.coroutines.delay

@Composable fun Theme(content: @Composable () -> Unit) = MaterialTheme(darkColorScheme(
    primary = Color(0xFF34D399), onPrimary = Color(0xFF04261A), background = Color(0xFF0B1530),
    surface = Color(0xFF0B1530), surfaceVariant = Color(0xFF16244A)), content = content)

fun fmt(p: String, t: Long): String = SimpleDateFormat(p, Locale.getDefault()).format(Date(t))

class MainActivity : ComponentActivity() {
    private var version by mutableIntStateOf(0)
    override fun onResume() { super.onResume(); version++ }
    override fun onCreate(b: Bundle?) {
        super.onCreate(b)
        if (Build.VERSION.SDK_INT >= 33) requestPermissions(arrayOf("android.permission.POST_NOTIFICATIONS"), 1)
        setContent { Theme { App() } }
    }

    @Composable fun App() {
        val db = remember { Db(this) }
        var tab by remember { mutableIntStateOf(0) }
        var editing by remember { mutableStateOf<Task?>(null) }
        var now by remember { mutableLongStateOf(System.currentTimeMillis()) }
        LaunchedEffect(Unit) { while (true) { delay(1000); now = System.currentTimeMillis(); if (now / 1000 % 5 == 0L) version++ } }
        val tasks = remember(version) { db.all() }
        val today = tasks.filter { fmt("yyyyMMdd", it.at) == fmt("yyyyMMdd", now) }
        val done = today.count { it.done }
        Scaffold(
            floatingActionButton = { FloatingActionButton({ editing = Task(title = "", subject = "", detail = "", at = now + 300000) }) { Text("+", fontSize = 28.sp) } },
            bottomBar = { NavigationBar { listOf("Home", "Schedule", "Settings").forEachIndexed { i, n ->
                NavigationBarItem(tab == i, { tab = i }, { Text(listOf("🏠", "📅", "⚙️")[i]) }, label = { Text(n) }) } } }
        ) { pad ->
            Column(Modifier.padding(pad).padding(16.dp).fillMaxSize()) {
                if (tab == 0) {
                    Text(fmt("EEEE, d MMMM", now)); Text(fmt("hh:mm:ss a", now), fontSize = 32.sp)
                    Text("Total ${today.size} · Done $done · Pending ${today.size - done}")
                    LinearProgressIndicator({ if (today.isEmpty()) 0f else done.toFloat() / today.size }, Modifier.fillMaxWidth().padding(vertical = 8.dp))
                    Text("${if (today.isEmpty()) 0 else done * 100 / today.size}% complete")
                    Text("Next: " + (tasks.firstOrNull { !it.done && it.at > now }?.title ?: "nothing scheduled"))
                }
                if (tab == 2) SettingsTab(db) else LazyColumn {
                    items(if (tab == 0) today else tasks, key = { it.id }) { t ->
                        Card({ editing = t }, Modifier.fillMaxWidth().padding(vertical = 4.dp)) {
                            Row(Modifier.padding(8.dp)) {
                                Checkbox(t.done, { d -> Alarms.set(this@MainActivity, db.save(t.copy(done = d))); version++ })
                                Column { Text("${t.subject} — ${t.title}"); Text(fmt("EEE d MMM, hh:mm a", t.at)) }
                            }
                        }
                    }
                }
            }
        }
        editing?.let { Editor(db, it) { editing = null; version++ } }
    }

    @Composable fun Editor(db: Db, task: Task, close: () -> Unit) {
        var t by remember { mutableStateOf(task) }
        fun cal() = Calendar.getInstance().apply { timeInMillis = t.at }
        AlertDialog(onDismissRequest = close,
            title = { Text(if (task.id == 0L) "New task" else "Edit task") },
            text = { Column(Modifier.verticalScroll(rememberScrollState())) {
                OutlinedTextField(t.subject, { t = t.copy(subject = it) }, label = { Text("Subject") })
                OutlinedTextField(t.title, { t = t.copy(title = it) }, label = { Text("Task title") })
                OutlinedTextField(t.detail, { t = t.copy(detail = it) }, label = { Text("Description / notes") })
                TextButton({ val c = cal(); DatePickerDialog(this@MainActivity, { _, y, m, d -> c.set(y, m, d); t = t.copy(at = c.timeInMillis) },
                    c[Calendar.YEAR], c[Calendar.MONTH], c[Calendar.DAY_OF_MONTH]).show() }) { Text(fmt("EEE, d MMM yyyy", t.at)) }
                TextButton({ val c = cal(); TimePickerDialog(this@MainActivity, { _, h, m -> c.set(Calendar.HOUR_OF_DAY, h); c.set(Calendar.MINUTE, m); c.set(Calendar.SECOND, 0); t = t.copy(at = c.timeInMillis) },
                    c[Calendar.HOUR_OF_DAY], c[Calendar.MINUTE], false).show() }) { Text(fmt("hh:mm a", t.at)) }
                if (db.all().any { it.id != t.id && !it.done && it.at / 60000 == t.at / 60000 }) Text("⚠ Another task is at this time", color = Color.Yellow)
            } },
            confirmButton = { Button({ Alarms.set(this@MainActivity, db.save(t.copy(done = false))); close() },
                enabled = t.title.isNotBlank() && t.subject.isNotBlank() && t.at > System.currentTimeMillis()) { Text("Save") } },
            dismissButton = { if (task.id != 0L) TextButton({ Alarms.cancel(this@MainActivity, task.id); db.delete(task.id); close() }) { Text("Delete") } })
    }

    @Composable fun SettingsTab(db: Db) {
        val prefs = getSharedPreferences("s", 0)
        var voice by remember { mutableStateOf(prefs.getBoolean("voice", true)) }
        Row { Text("Voice reminder  "); Switch(voice, { voice = it; prefs.edit().putBoolean("voice", it).apply() }) }
        Button({ startActivityForResult(Intent(RingtoneManager.ACTION_RINGTONE_PICKER)
            .putExtra(RingtoneManager.EXTRA_RINGTONE_TYPE, RingtoneManager.TYPE_ALARM), 2) }) { Text("Choose ringtone") }
        Button({ Alarms.set(this, db.save(Task(title = "Test alarm", subject = "Database Management System", detail = "Revise normalization", at = System.currentTimeMillis() + 10000))) }) { Text("Test alarm (10 seconds)") }
        Button({ startActivity(Intent(Settings.ACTION_SOUND_SETTINGS)) }) { Text("Alarm volume") }
        Button({ startActivity(Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS, Uri.parse("package:$packageName"))) }) { Text("App permissions and battery") }
        if (Build.VERSION.SDK_INT >= 34 && !getSystemService(NotificationManager::class.java).canUseFullScreenIntent())
            Button({ startActivity(Intent(Settings.ACTION_MANAGE_APP_USE_FULL_SCREEN_INTENT, Uri.parse("package:$packageName"))) }) { Text("Allow full-screen alarm") }
    }

    @Deprecated("Deprecated in Java")
    override fun onActivityResult(code: Int, result: Int, data: Intent?) {
        super.onActivityResult(code, result, data)
        @Suppress("DEPRECATION")
        val uri = data?.getParcelableExtra<Uri>(RingtoneManager.EXTRA_RINGTONE_PICKED_URI) ?: return
        if (code == 2) getSharedPreferences("s", 0).edit().putString("tone", uri.toString()).apply()
    }
}
