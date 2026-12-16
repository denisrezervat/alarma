package ro.massive.alarma

import android.app.Notification
import android.app.PendingIntent
import android.app.Service
import android.content.Intent
import android.content.pm.ServiceInfo
import android.media.AudioAttributes
import android.media.AudioManager
import android.media.MediaPlayer
import android.media.RingtoneManager
import android.net.Uri
import android.os.Build
import android.os.Handler
import android.os.Looper
import android.os.VibrationEffect
import android.os.Vibrator
import java.util.Calendar
import kotlin.math.max
import kotlin.math.min

class RingService : Service() {
    companion object {
        @Volatile var running = false
        var id = -1
        var ringAt = 0L
        var snoozes = 0
    }

    private val h = Handler(Looper.getMainLooper())
    private var mp: MediaPlayer? = null
    private var vib: Vibrator? = null
    private var oldVol = -1

    override fun onCreate() { super.onCreate(); CrashLog.install(this) }

    override fun onBind(i: Intent?) = null

    override fun onStartCommand(i: Intent?, flags: Int, startId: Int): Int {
        when (i?.action) {
            "dismiss" -> {
                if (Store.get(this, id)?.wakeCheck == true && snoozes < NO_SNOOZE) Sched.wakeCheck(this, id)
                if (SleepService.running && id != TEST_ID) startService(Intent(this, SleepService::class.java).setAction("stop"))
                finishRing(); return START_NOT_STICKY
            }
            "snooze" -> { snoozeOrStop(); return START_NOT_STICKY }
        }
        stopSound()
        val rid = i?.getIntExtra("id", -1) ?: -1
        val a = if (rid == TEST_ID) testAlarm() else Store.get(this, rid)
        id = a?.id ?: -1
        ringAt = i?.getLongExtra("ringAt", 0L)?.takeIf { it > 0 } ?: System.currentTimeMillis()
        snoozes = i?.getIntExtra("snoozes", 0) ?: 0
        running = true
        Sched.channels(this)
        val n = notification(a)
        // startForeground must run within seconds of startForegroundService, even for a deleted alarm
        if (Build.VERSION.SDK_INT >= 29) startForeground(1, n, ServiceInfo.FOREGROUND_SERVICE_TYPE_MEDIA_PLAYBACK)
        else startForeground(1, n)
        if (a == null) { finishRing(); return START_NOT_STICKY }
        if (snoozes == 0 && a.id != TEST_ID) {
            // one-time: also drop the regular ring, which is still pending when smart wake rang early
            if (a.days == 0) { a.enabled = false; Store.put(this, a); Sched.cancel(this, a.id) } else Sched.schedule(this, a)
        }
        h.postDelayed({ startSound(a) }, max(0L, ringAt - System.currentTimeMillis()))
        return START_NOT_STICKY
    }

    private fun notification(a: Alarm?): Notification {
        val pi = PendingIntent.getActivity(this, 0, Intent(this, RingActivity::class.java).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK),
            PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT)
        val cal = Calendar.getInstance().apply { timeInMillis = ringAt }
        return Notification.Builder(this, "ring")
            .setSmallIcon(android.R.drawable.ic_lock_idle_alarm)
            .setContentTitle("Alarmă " + Sched.hm(cal.get(Calendar.HOUR_OF_DAY), cal.get(Calendar.MINUTE)))
            .setContentText(a?.label?.ifEmpty { null } ?: "Atinge pentru a opri")
            .setCategory(Notification.CATEGORY_ALARM)
            .setFullScreenIntent(pi, true).setContentIntent(pi).setOngoing(true).build()
    }

    private fun player(u: Uri) = MediaPlayer().apply {
        setAudioAttributes(AudioAttributes.Builder().setUsage(AudioAttributes.USAGE_ALARM)
            .setContentType(AudioAttributes.CONTENT_TYPE_SONIFICATION).build())
        setDataSource(this@RingService, u); isLooping = true; setVolume(0.05f, 0.05f); prepare(); start()
    }

    private fun startSound(a: Alarm) {
        val am = getSystemService(AudioManager::class.java)
        oldVol = am.getStreamVolume(AudioManager.STREAM_ALARM)
        // crescendo is done by the player volume, so the stream itself goes to max
        am.setStreamVolume(AudioManager.STREAM_ALARM, am.getStreamMaxVolume(AudioManager.STREAM_ALARM), 0)
        val fallback = RingtoneManager.getDefaultUri(RingtoneManager.TYPE_ALARM) ?: RingtoneManager.getDefaultUri(RingtoneManager.TYPE_RINGTONE)
        mp = runCatching { player(if (a.sound.isNotEmpty()) Uri.parse(a.sound) else fallback) }
            .recoverCatching { player(fallback) }.getOrNull()
        var step = 0
        h.postDelayed(object : Runnable {
            override fun run() {
                step++
                val v = min(1f, 0.05f + step / 60f) // full volume after ~1 minute
                mp?.setVolume(v, v)
                if (step == 30 || mp == null && step == 1) vibrate()
                if (step < 60) h.postDelayed(this, 1000)
            }
        }, 1000)
        h.postDelayed({ snoozeOrStop() }, 10 * 60_000L) // ignored for 10 min: snooze if allowed, else stop
    }

    private fun vibrate() {
        vib = getSystemService(Vibrator::class.java)
        vib?.vibrate(VibrationEffect.createWaveform(longArrayOf(0, 800, 800), 0),
            AudioAttributes.Builder().setUsage(AudioAttributes.USAGE_ALARM).build())
    }

    private fun snoozeOrStop() {
        val a = Store.get(this, id)
        if (a != null && snoozes < a.maxSnooze) Sched.snooze(this, id, max(1, a.snooze shr snoozes), snoozes + 1)
        finishRing()
    }

    private fun stopSound() {
        h.removeCallbacksAndMessages(null)
        mp?.release(); mp = null
        vib?.cancel(); vib = null
        if (oldVol >= 0) getSystemService(AudioManager::class.java).setStreamVolume(AudioManager.STREAM_ALARM, oldVol, 0)
        oldVol = -1
    }

    private fun finishRing() {
        stopSound()
        running = false
        stopForeground(STOP_FOREGROUND_REMOVE)
        stopSelf()
    }

    override fun onDestroy() { stopSound(); running = false }
}
