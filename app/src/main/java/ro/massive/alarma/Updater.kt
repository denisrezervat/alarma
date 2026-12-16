package ro.massive.alarma

import android.app.Activity
import android.app.AlertDialog
import android.content.Intent
import android.net.Uri
import android.os.Build
import android.widget.Toast
import org.json.JSONObject
import java.net.URL

/** Compares the "Alarma build N" release with this build; the browser downloads the APK. */
object Updater {
    private const val API = "https://api.github.com/repos/denisrezervat/alarma/releases/tags/latest"
    private const val APK = "https://github.com/denisrezervat/alarma/releases/download/latest/alarma.apk"

    fun check(a: Activity, silent: Boolean) = Thread {
        val latest = runCatching {
            JSONObject(URL(API).readText()).getString("name").substringAfterLast(' ').toLong()
        }.getOrNull()
        val info = a.packageManager.getPackageInfo(a.packageName, 0)
        @Suppress("DEPRECATION")
        val mine = if (Build.VERSION.SDK_INT >= 28) info.longVersionCode else info.versionCode.toLong()
        a.runOnUiThread {
            if (a.isFinishing) return@runOnUiThread
            when {
                latest == null -> if (!silent) Toast.makeText(a, "Nu pot verifica acum. Verifică internetul.", Toast.LENGTH_LONG).show()
                latest > mine -> AlertDialog.Builder(a).setTitle("Versiune nouă: $latest")
                    .setMessage("Ai versiunea $mine. Descarcă APK-ul, deschide-l și apasă Actualizează. Alarmele rămân.")
                    .setPositiveButton("Descarcă") { _, _ -> a.startActivity(Intent(Intent.ACTION_VIEW, Uri.parse(APK))) }
                    .setNegativeButton("Mai târziu", null).show()
                !silent -> Toast.makeText(a, "Ai deja ultima versiune ($mine).", Toast.LENGTH_LONG).show()
            }
        }
    }.start()
}
