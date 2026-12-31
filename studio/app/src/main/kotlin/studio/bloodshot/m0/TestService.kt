package studio.bloodshot.m0

import android.app.*
import android.content.Intent
import android.content.pm.ServiceInfo
import android.os.Build
import android.os.PowerManager
import kotlin.concurrent.thread

/** Runs the tests in the foreground so Android lets them continue with the screen off. */
class TestService : Service() {
    override fun onBind(intent: Intent?) = null

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        val ch = "tests"
        getSystemService(NotificationManager::class.java).createNotificationChannel(NotificationChannel(ch, "Tests", NotificationManager.IMPORTANCE_LOW))
        val n = Notification.Builder(this, ch).setSmallIcon(android.R.drawable.ic_media_play)
            .setContentTitle("Bloodshot test is running").setOngoing(true)
            .setContentIntent(PendingIntent.getActivity(this, 0, Intent(this, MainActivity::class.java), PendingIntent.FLAG_IMMUTABLE)).build()
        if (Build.VERSION.SDK_INT >= 34) startForeground(1, n, ServiceInfo.FOREGROUND_SERVICE_TYPE_SPECIAL_USE) else startForeground(1, n)
        if (busy) return START_NOT_STICKY
        busy = true
        Report.open(this)
        val test = intent?.action ?: "quick"
        Report.running = "Starting"
        thread(name = "tests") {
            val lock = getSystemService(PowerManager::class.java).newWakeLock(PowerManager.PARTIAL_WAKE_LOCK, "bloodshot:m0")
            lock.acquire(40 * 60_000L)
            try {
                val t = Tests(this)
                when (test) {
                    "long" -> t.long()
                    "reply" -> { Report.running = "Checking the reply"; t.reply(intent?.getStringExtra("app") ?: "?", intent?.getStringExtra("text") ?: "") }
                    else -> t.quick()
                }
            } catch (x: Throwable) {
                Report.add(if (test == "reply") "assistant" else test, "test app error", false, "detail" to x.stackTraceToString().take(1500))
            } finally {
                if (lock.isHeld) lock.release()
                Report.running = null; busy = false
                stopForeground(STOP_FOREGROUND_REMOVE); stopSelf()
            }
        }
        return START_NOT_STICKY
    }

    companion object { @Volatile var busy = false }
}
