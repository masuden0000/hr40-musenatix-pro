package id.musenatix.pro.notifications

import android.Manifest
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.os.Build
import androidx.core.app.NotificationCompat
import androidx.core.app.NotificationManagerCompat
import androidx.core.content.ContextCompat
import androidx.work.Constraints
import androidx.work.CoroutineWorker
import androidx.work.ExistingPeriodicWorkPolicy
import androidx.work.NetworkType
import androidx.work.PeriodicWorkRequestBuilder
import androidx.work.WorkManager
import androidx.work.WorkerParameters
import id.musenatix.pro.MainActivity
import id.musenatix.pro.data.SlotStore
import id.musenatix.pro.data.SupabaseMuseTalkClient
import java.util.concurrent.TimeUnit

object MuseTalkNotifier {
    const val CHANNEL_ID = "musetalk_messages"
    const val EXTRA_OPEN_TAB = "open_tab"
    private const val WORK_NAME = "musetalk_bg_poll"

    fun ensureChannel(context: Context) {
        val mgr = context.getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager
        if (mgr.getNotificationChannel(CHANNEL_ID) == null) {
            val channel = NotificationChannel(
                CHANNEL_ID,
                "Muse Talk Messages",
                NotificationManager.IMPORTANCE_HIGH
            ).apply {
                description = "Notifikasi pesan baru dari ruangan Muse Talk"
            }
            mgr.createNotificationChannel(channel)
        }
    }

    fun showMessageNotification(context: Context, sender: String, room: String, body: String) {
        val cfg = SlotStore.getSupabaseConfig(context)
        if (!cfg.notificationsEnabled) return
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU &&
            ContextCompat.checkSelfPermission(context, Manifest.permission.POST_NOTIFICATIONS) != PackageManager.PERMISSION_GRANTED
        ) {
            return
        }
        ensureChannel(context)

        val intent = Intent(context, MainActivity::class.java).apply {
            flags = Intent.FLAG_ACTIVITY_SINGLE_TOP or Intent.FLAG_ACTIVITY_CLEAR_TOP
            putExtra(EXTRA_OPEN_TAB, "musetalk")
        }
        val pi = PendingIntent.getActivity(
            context,
            2001,
            intent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )

        val roomLabel = if (room.isBlank() || room == "umum") "Muse Talk" else "#$room"
        val notif = NotificationCompat.Builder(context, CHANNEL_ID)
            .setSmallIcon(android.R.drawable.stat_notify_chat)
            .setContentTitle("$sender di $roomLabel")
            .setContentText(body.take(140))
            .setStyle(NotificationCompat.BigTextStyle().bigText(body.take(400)))
            .setPriority(NotificationCompat.PRIORITY_HIGH)
            .setAutoCancel(true)
            .setContentIntent(pi)
            .build()

        NotificationManagerCompat.from(context)
            .notify((System.currentTimeMillis() % 100_000).toInt() + 3000, notif)
    }

    fun syncSchedule(context: Context) {
        val cfg = SlotStore.getSupabaseConfig(context)
        val wm = WorkManager.getInstance(context)
        if (!cfg.isConfigured || !cfg.notificationsEnabled) {
            wm.cancelUniqueWork(WORK_NAME)
            return
        }
        val req = PeriodicWorkRequestBuilder<MuseTalkPollWorker>(15, TimeUnit.MINUTES)
            .setConstraints(
                Constraints.Builder()
                    .setRequiredNetworkType(NetworkType.CONNECTED)
                    .build()
            )
            .build()
        wm.enqueueUniquePeriodicWork(WORK_NAME, ExistingPeriodicWorkPolicy.KEEP, req)
    }
}

class MuseTalkPollWorker(
    appContext: Context,
    params: WorkerParameters
) : CoroutineWorker(appContext, params) {

    override suspend fun doWork(): Result {
        val cfg = SlotStore.getSupabaseConfig(applicationContext)
        if (!cfg.isConfigured || !cfg.notificationsEnabled) return Result.success()

        return try {
            val client = SupabaseMuseTalkClient(cfg)
            val (mode, cursor) = client.probeFingerprint()
            if (mode == SupabaseMuseTalkClient.BackendMode.STAGE2) {
                val lastRev = SlotStore.getLastSeenRev(applicationContext)
                if (lastRev == 0L) {
                    SlotStore.setLastSeenRev(applicationContext, cursor)
                    return Result.success()
                }
                if (cursor > lastRev) {
                    val (nextRev, msgs) = client.fetchDeltaMessagesSince(lastRev)
                    msgs.filter { it.sender != cfg.memberName && it.body.isNotBlank() }
                        .takeLast(3)
                        .forEach { msg ->
                            MuseTalkNotifier.showMessageNotification(
                                applicationContext,
                                msg.sender,
                                msg.room,
                                msg.body
                            )
                        }
                    SlotStore.setLastSeenRev(applicationContext, nextRev)
                }
            } else {
                val lastSeq = SlotStore.getLastSeenSeq(applicationContext)
                if (lastSeq == 0L) {
                    SlotStore.setLastSeenSeq(applicationContext, cursor)
                    return Result.success()
                }
                if (cursor > lastSeq) {
                    val snap = client.fetchSnapshot()
                    snap.messages.lastOrNull { it.sender != cfg.memberName && it.body.isNotBlank() }
                        ?.let { msg ->
                            MuseTalkNotifier.showMessageNotification(
                                applicationContext,
                                msg.sender,
                                msg.room,
                                msg.body
                            )
                        }
                    SlotStore.setLastSeenSeq(applicationContext, snap.legacySeq)
                }
            }
            Result.success()
        } catch (_: Exception) {
            Result.retry()
        }
    }
}
