package com.zeno.essfans

import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.app.job.JobParameters
import android.app.job.JobService
import android.content.Intent
import android.os.Build
import java.net.HttpURLConnection
import java.net.URL
import kotlin.concurrent.thread

class CheckJobService : JobService() {

    override fun onStartJob(params: JobParameters?): Boolean {
        thread {
            try { check() } catch (e: Exception) {}
            jobFinished(params, false)
        }
        return true
    }

    override fun onStopJob(params: JobParameters?): Boolean = false

    private fun fetch(url: String): String? = try {
        val conn = URL(url).openConnection() as HttpURLConnection
        conn.connectTimeout = 15000; conn.readTimeout = 20000
        conn.setRequestProperty("User-Agent", "Mozilla/5.0 (Android) EssFans/1.0")
        conn.inputStream.bufferedReader(Charsets.UTF_8).readText()
    } catch (e: Exception) { null }

    private fun check() {
        val prefs = getSharedPreferences("essfans", MODE_PRIVATE)
        if (!prefs.getBoolean("notif", true)) return

        val vXml = fetch(MainActivity.VIDEOS_URL)
        if (vXml != null) {
            val id = Regex("<yt:videoId>([^<]+)</yt:videoId>").find(vXml)?.groupValues?.get(1)
            val title = Regex("<entry>.*?<title>(.*?)</title>", RegexOption.DOT_MATCHES_ALL)
                .find(vXml)?.groupValues?.get(1)?.trim()
            val last = prefs.getString("lastVideoId", "")
            if (id != null && last != null && last.isNotBlank() && id != last) {
                notify(1, "فيديو جديد من قناة النجم", title ?: "شاهد آخر فيديو من قناة النادي")
            }
            if (id != null) prefs.edit().putString("lastVideoId", id).apply()
        }

        val nXml = fetch(MainActivity.NEWS_URL)
        if (nXml != null) {
            val title = Regex("<item>.*?<title>(.*?)</title>", RegexOption.DOT_MATCHES_ALL)
                .find(nXml)?.groupValues?.get(1)?.trim()
            val last = prefs.getString("lastNewsTitle", "")
            if (title != null && last != null && last.isNotBlank() && title != last) {
                notify(2, "خبر جديد عن النجم الرياضي الساحلي", title)
            }
            if (title != null) prefs.edit().putString("lastNewsTitle", title).apply()
        }
    }

    private fun notify(id: Int, title: String, text: String) {
        val nm = getSystemService(NotificationManager::class.java) ?: return
        if (Build.VERSION.SDK_INT >= 26) {
            nm.createNotificationChannel(
                NotificationChannel("ess", "أخبار النجم", NotificationManager.IMPORTANCE_DEFAULT)
            )
        }
        val intent = Intent(this, MainActivity::class.java)
        val pi = PendingIntent.getActivity(
            this, id, intent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )
        val builder = if (Build.VERSION.SDK_INT >= 26)
            android.app.Notification.Builder(this, "ess")
        else
            @Suppress("DEPRECATION") android.app.Notification.Builder(this)
        val n = builder
            .setSmallIcon(android.R.drawable.ic_dialog_info)
            .setContentTitle(title)
            .setContentText(text)
            .setStyle(android.app.Notification.BigTextStyle().bigText(text))
            .setContentIntent(pi)
            .setAutoCancel(true)
            .build()
        try { nm.notify(id, n) } catch (e: SecurityException) {}
    }
}
