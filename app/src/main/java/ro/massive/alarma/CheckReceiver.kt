package ro.massive.alarma

import android.app.Notification
import android.app.NotificationManager
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent

/** "Ești treaz?" check after dismiss, plus rescheduling after reboot/update. */
class CheckReceiver : BroadcastReceiver() {
    override fun onReceive(c: Context, i: Intent) {
        val id = i.getIntExtra("id", -1)
        val nm = c.getSystemService(NotificationManager::class.java)
        when (i.action) {
            "check" -> {
                Sched.channels(c)
                val awake = Sched.checkPi(c, id, "awake", id * 10 + 4)
                nm.notify(2, Notification.Builder(c, "check")
                    .setSmallIcon(android.R.drawable.ic_lock_idle_alarm)
                    .setContentTitle("Ești treaz?")
                    .setContentText("Apasă în 2 minute, altfel alarma sună din nou.")
                    .setContentIntent(awake).setAutoCancel(true)
                    .addAction(Notification.Action.Builder(null, "Sunt treaz", awake).build())
                    .build())
            }
            "awake" -> {
                Sched.am(c).cancel(Sched.servicePi(c, id * 10 + 2, Sched.ringIntent(c)))
                nm.cancel(2)
            }
            Intent.ACTION_BOOT_COMPLETED, Intent.ACTION_MY_PACKAGE_REPLACED ->
                Store.all(c).forEach { Sched.schedule(c, it) }
        }
    }
}
