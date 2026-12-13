package com.studytask
import android.app.*
import android.content.*
import android.media.*
import android.net.Uri
import android.os.*
import android.speech.tts.*
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.compose.foundation.layout.*
import androidx.compose.material3.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.*

class AlarmService : Service() {
    private var player: MediaPlayer? = null
    private var tts: TextToSpeech? = null
    private val handler = Handler(Looper.getMainLooper())
    private var current = 0L
    override fun onBind(i: Intent?) = null

    override fun onStartCommand(i: Intent?, f: Int, s: Int): Int {
        val id = i?.getLongExtra("id", 0) ?: 0
        val db = Db(this)
        val action = i?.action
        if (action != null) {
            db.get(id)?.let { t ->
                if (action == "done") { db.save(t.copy(done = true)); Alarms.cancel(this, id) }
                if (action == "snooze") Alarms.set(this, db.save(t.copy(at = System.currentTimeMillis() + i.getIntExtra("min", 5) * 60000L)))
            }
            if (id == current || current == 0L) stopSelf()
            return START_NOT_STICKY
        }
        val t = db.get(id) ?: return START_NOT_STICKY
        stopSound()
        current = id
        getSystemService(NotificationManager::class.java).createNotificationChannel(
            NotificationChannel("alarm", "Study alarms", NotificationManager.IMPORTANCE_HIGH).apply { setSound(null, null) })
        val flags = PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        fun act(a: String) = PendingIntent.getService(this, id.toInt(), Intent(this, AlarmService::class.java).setAction(a).putExtra("id", id), flags)
        val full = PendingIntent.getActivity(this, id.toInt(), Intent(this, AlarmActivity::class.java).putExtra("id", id), flags)
        startForeground(1, Notification.Builder(this, "alarm")
            .setSmallIcon(android.R.drawable.ic_lock_idle_alarm)
            .setContentTitle(t.subject).setContentText(t.title)
            .setCategory(Notification.CATEGORY_ALARM)
            .setContentIntent(full).setFullScreenIntent(full, true)
            .addAction(Notification.Action.Builder(null, "Snooze 5m", act("snooze")).build())
            .addAction(Notification.Action.Builder(null, "Complete", act("done")).build())
            .addAction(Notification.Action.Builder(null, "Dismiss", act("dismiss")).build())
            .build())
        val prefs = getSharedPreferences("s", 0)
        val attrs = AudioAttributes.Builder().setUsage(AudioAttributes.USAGE_ALARM).build()
        val uri = prefs.getString("tone", null)?.let { Uri.parse(it) } ?: RingtoneManager.getDefaultUri(RingtoneManager.TYPE_ALARM)
        player = runCatching {
            MediaPlayer().apply { setAudioAttributes(attrs); setDataSource(this@AlarmService, uri); isLooping = true; prepare(); start() }
        }.getOrNull()
        if (prefs.getBoolean("voice", true)) {
            val text = "Attention! It is time to study ${t.subject}. Your task is ${t.title}. ${t.detail}. Please start now."
            val speak = Runnable { player?.setVolume(0.15f, 0.15f); tts?.speak(text, TextToSpeech.QUEUE_FLUSH, null, "v") }
            tts = TextToSpeech(this) { status ->
                if (status != TextToSpeech.SUCCESS) return@TextToSpeech
                tts?.setAudioAttributes(attrs)
                tts?.setOnUtteranceProgressListener(object : UtteranceProgressListener() {
                    override fun onStart(u: String?) {}
                    override fun onDone(u: String?) { player?.setVolume(1f, 1f); handler.postDelayed(speak, 6000) }
                    @Deprecated("Deprecated in Java") override fun onError(u: String?) { player?.setVolume(1f, 1f) }
                })
                handler.postDelayed(speak, 2000)
            }
        }
        return START_NOT_STICKY
    }
    private fun stopSound() {
        handler.removeCallbacksAndMessages(null)
        tts?.shutdown(); tts = null
        player?.release(); player = null
    }
    override fun onDestroy() = stopSound()
}

class AlarmActivity : ComponentActivity() {
    override fun onCreate(b: Bundle?) {
        super.onCreate(b)
        val id = intent.getLongExtra("id", 0)
        val t = Db(this).get(id) ?: return finish()
        fun act(a: String, min: Int = 0) {
            startService(Intent(this, AlarmService::class.java).setAction(a).putExtra("id", id).putExtra("min", min)); finish()
        }
        setContent {
            Theme { Surface(Modifier.fillMaxSize()) {
                Column(Modifier.padding(32.dp), Arrangement.Center, Alignment.CenterHorizontally) {
                    Text(t.subject, fontSize = 32.sp, color = MaterialTheme.colorScheme.primary)
                    Text(t.title, fontSize = 24.sp); Text(t.detail)
                    Spacer(Modifier.height(32.dp))
                    Row { listOf(5, 10, 15).forEach { m -> OutlinedButton({ act("snooze", m) }, Modifier.padding(4.dp)) { Text("$m min") } } }
                    Button({ act("done") }, Modifier.fillMaxWidth()) { Text("Complete") }
                    TextButton({ act("dismiss") }) { Text("Dismiss") }
                }
            } }
        }
    }
}
