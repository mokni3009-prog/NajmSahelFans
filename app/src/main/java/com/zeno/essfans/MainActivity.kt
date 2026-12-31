package com.zeno.essfans

import android.app.Activity
import android.app.AlertDialog
import android.app.DownloadManager
import android.app.job.JobInfo
import android.app.job.JobScheduler
import android.content.BroadcastReceiver
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.content.SharedPreferences
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Color
import android.graphics.Typeface
import android.graphics.drawable.GradientDrawable
import android.graphics.drawable.RippleDrawable
import android.content.res.ColorStateList
import android.net.Uri
import android.os.Build
import android.os.Bundle
import android.os.Environment
import android.os.Handler
import android.os.Looper
import android.provider.Settings
import android.view.Gravity
import android.view.View
import android.view.WindowInsets
import android.webkit.WebChromeClient
import android.webkit.WebView
import android.webkit.WebViewClient
import android.widget.FrameLayout
import android.widget.ImageView
import android.widget.LinearLayout
import android.widget.ProgressBar
import android.widget.ScrollView
import android.widget.Switch
import android.widget.TextView
import android.widget.Toast
import org.json.JSONObject
import java.io.File
import java.net.HttpURLConnection
import java.net.URL
import java.text.SimpleDateFormat
import java.util.Locale
import java.util.TimeZone
import kotlin.concurrent.thread

class MainActivity : Activity() {

    data class Video(val id: String, val title: String, val published: String, val thumb: String, val desc: String)
    data class News(val title: String, val link: String, val date: String, val source: String)
    data class Match(val home: String, val away: String, val date: String, val time: String, val homeScore: String?, val awayScore: String?, val league: String, val round: String)
    data class Standing(val rank: Int, val team: String, val played: Int, val points: Int, val gd: Int)

    private lateinit var prefs: SharedPreferences
    private lateinit var content: LinearLayout
    private lateinit var navBar: LinearLayout
    private var tab = "home"
    private var webView: WebView? = null
    private var countdownView: TextView? = null
    private var nextMatch: Match? = null
    private val handler = Handler(Looper.getMainLooper())
    private val imgCache = mutableMapOf<String, Bitmap>()

    private var videos: List<Video> = emptyList()
    private var news: List<News> = emptyList()
    private var nextMatches: List<Match> = emptyList()
    private var lastMatches: List<Match> = emptyList()
    private var table: List<Standing> = emptyList()
    private var loading = true
    private var loadError = false

    private var downloadId = -1L
    private val downloadReceiver = object : BroadcastReceiver() {
        override fun onReceive(context: Context, intent: Intent) {
            val id = intent.getLongExtra(DownloadManager.EXTRA_DOWNLOAD_ID, -1)
            if (id == downloadId && id != -1L) installDownloaded(id)
        }
    }

    companion object {
        const val RED = 0xFFC8102E.toInt()
        const val RED_DARK = 0xFF7A0819.toInt()
        const val GOLD = 0xFFF6C453.toInt()
        const val GOLD_DARK = 0xFF9A6B12.toInt()
        const val BG = 0xFFFFF7F5.toInt()
        const val CARD = 0xFFFFFFFF.toInt()
        const val INK = 0xFF241318.toInt()
        const val MUTED = 0xFF7A6A6E.toInt()
        const val DEVELOPER = "mouhamed belhaj Hammouda"
        const val CHANNEL_ID = "UCuFmNKDtzgUu9YgrZM5iXXA"
        const val VIDEOS_URL = "https://www.youtube.com/feeds/videos.xml?channel_id=$CHANNEL_ID"
        const val CHANNEL_URL = "https://www.youtube.com/@ESSahel"
        const val SITE_URL = "https://etoile-du-sahel.com"
        const val NEWS_URL = "https://news.google.com/rss/search?q=%22Etoile%20Sportive%20du%20Sahel%22&hl=fr&gl=TN&ceid=TN:fr"
        const val SPORTS = "https://www.thesportsdb.com/api/v1/json/123"
        const val UPDATE_URL = "https://api.github.com/repos/mokni3009-prog/NajmSahelFans/releases/latest"
    }

    private fun dp(v: Int): Int = (v * resources.displayMetrics.density).toInt()

    private fun fancy(bold: Boolean = true): Typeface = try {
        if (Build.VERSION.SDK_INT >= 26)
            resources.getFont(if (bold) R.font.ibm_plex_sans_arabic_bold else R.font.ibm_plex_sans_arabic_regular)
        else Typeface.create(Typeface.DEFAULT, if (bold) Typeface.BOLD else Typeface.NORMAL)
    } catch (t: Throwable) { Typeface.create(Typeface.DEFAULT, if (bold) Typeface.BOLD else Typeface.NORMAL) }

    private fun animateIn(v: View, index: Int) {
        try {
            v.alpha = 0f; v.translationY = dp(18).toFloat()
            v.animate().alpha(1f).translationY(0f)
                .setStartDelay((index.coerceAtMost(8) * 45).toLong())
                .setDuration(320).start()
        } catch (t: Throwable) { v.alpha = 1f; v.translationY = 0f }
    }

    private fun goldDivider(): LinearLayout {
        val row = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL; gravity = Gravity.CENTER_VERTICAL
            layoutParams = LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT)
                .apply { topMargin = dp(2); bottomMargin = dp(10) }
        }
        row.addView(View(this).apply {
            background = GradientDrawable(GradientDrawable.Orientation.LEFT_RIGHT, intArrayOf(GOLD, Color.TRANSPARENT))
                .apply { cornerRadius = dp(2).toFloat() }
            layoutParams = LinearLayout.LayoutParams(dp(64), dp(3))
        })
        row.addView(TextView(this).apply {
            text = " ★ "; textSize = 11f; setTextColor(GOLD_DARK); gravity = Gravity.CENTER
        })
        row.addView(View(this).apply {
            background = GradientDrawable(GradientDrawable.Orientation.LEFT_RIGHT, intArrayOf(Color.TRANSPARENT, GOLD))
                .apply { cornerRadius = dp(2).toFloat() }
            layoutParams = LinearLayout.LayoutParams(0, dp(3), 1f)
        })
        return row
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        prefs = getSharedPreferences("essfans", MODE_PRIVATE)
        try {
            window.decorView.layoutDirection = View.LAYOUT_DIRECTION_RTL
            buildShell()
        } catch (t: Throwable) {
            // Last-resort screen: the app must open even if shell building fails.
            try {
                setContentView(TextView(this).apply {
                    text = "نجم الساحل\nجارٍ التحميل…"
                    textSize = 18f; gravity = Gravity.CENTER
                })
            } catch (t2: Throwable) {}
            return
        }
        loadAll()
        checkForUpdate(silent = true)
        // Defer background-job scheduling until the UI is up; never block startup.
        handler.postDelayed({
            try { if (prefs.getBoolean("notif", true)) scheduleChecks() } catch (t: Throwable) {}
        }, 3000)
    }

    override fun onResume() {
        super.onResume()
        try {
            val filter = IntentFilter(DownloadManager.ACTION_DOWNLOAD_COMPLETE)
            if (Build.VERSION.SDK_INT >= 33) registerReceiver(downloadReceiver, filter, Context.RECEIVER_EXPORTED)
            else registerReceiver(downloadReceiver, filter)
        } catch (t: Throwable) {}
        startCountdown()
    }

    override fun onPause() {
        super.onPause()
        try { unregisterReceiver(downloadReceiver) } catch (e: Exception) {}
        handler.removeCallbacksAndMessages(null)
    }

    @Deprecated("deprecated")
    override fun onBackPressed() {
        val wv = webView
        if (wv != null) {
            if (wv.canGoBack()) wv.goBack() else { closeWeb(); }
            return
        }
        if (tab != "home") { tab = "home"; render(); return }
        super.onBackPressed()
    }

    // ---------- shell ----------
    private fun buildShell() {
        val root = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setBackgroundColor(BG)
            layoutDirection = View.LAYOUT_DIRECTION_RTL
        }
        root.setOnApplyWindowInsetsListener { v, insets ->
            val top: Int; val bottom: Int
            if (Build.VERSION.SDK_INT >= 30) {
                val bars = insets.getInsets(WindowInsets.Type.systemBars())
                top = bars.top; bottom = bars.bottom
            } else { @Suppress("DEPRECATION") top = insets.systemWindowInsetTop; @Suppress("DEPRECATION") bottom = insets.systemWindowInsetBottom }
            v.setPadding(0, top, 0, bottom)
            insets
        }

        // header
        val header = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            setPadding(dp(18), dp(14), dp(18), dp(14))
            background = GradientDrawable(GradientDrawable.Orientation.TL_BR, intArrayOf(0xFF4A0410.toInt(), RED_DARK, RED)).apply { cornerRadius = 0f }
        }
        val star = TextView(this).apply {
            text = "★"; textSize = 30f; setTextColor(GOLD); gravity = Gravity.CENTER
            background = GradientDrawable().apply { shape = GradientDrawable.OVAL; setColor(Color.WHITE); setStroke(dp(2), GOLD) }
            layoutParams = LinearLayout.LayoutParams(dp(52), dp(52))
        }
        header.addView(star)
        val titles = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(dp(12), 0, dp(12), 0)
            layoutParams = LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f)
        }
        titles.addView(TextView(this).apply {
            text = "النجم الرياضي الساحلي"; textSize = 22f; setTextColor(Color.WHITE)
            typeface = fancy()
        })
        titles.addView(TextView(this).apply {
            text = "مدونة الجماهير • تطبيق جماهيري غير رسمي"; textSize = 12.5f; setTextColor(0xFFFFD9DE.toInt())
        })
        header.addView(titles)
        root.addView(header)
        root.addView(View(this).apply {
            setBackgroundColor(GOLD)
            layoutParams = LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, dp(3))
        })

        val scroll = ScrollView(this).apply {
            layoutParams = LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, 0, 1f)
            isFillViewport = true
        }
        content = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(dp(16), dp(16), dp(16), dp(20))
        }
        scroll.addView(content)
        root.addView(scroll)

        root.addView(View(this).apply {
            background = GradientDrawable(GradientDrawable.Orientation.LEFT_RIGHT, intArrayOf(Color.TRANSPARENT, GOLD, Color.TRANSPARENT))
            layoutParams = LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, dp(2))
        })
        navBar = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            setBackgroundColor(Color.WHITE)
            elevation = dp(8).toFloat()
            setPadding(dp(4), dp(6), dp(4), dp(6))
        }
        root.addView(navBar)
        setContentView(root)
        renderNav()
    }

    private fun renderNav() {
        navBar.removeAllViews()
        val items = listOf(
            "home" to ("⌂" to "الرئيسية"),
            "news" to ("📰" to "الأخبار"),
            "videos" to ("▶" to "الفيديوهات"),
            "matches" to ("⚽" to "المباريات"),
            "more" to ("☰" to "المزيد")
        )
        for ((id, pair) in items) {
            val selected = tab == id && webView == null
            val cell = LinearLayout(this).apply {
                orientation = LinearLayout.VERTICAL
                gravity = Gravity.CENTER
                setPadding(0, dp(4), 0, dp(4))
                layoutParams = LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f)
                if (selected) background = GradientDrawable(GradientDrawable.Orientation.TOP_BOTTOM, intArrayOf(0xFFFFF1CF.toInt(), 0xFFFDE8EC.toInt())).apply { cornerRadius = dp(16).toFloat(); setStroke(dp(1), GOLD) }
                setOnClickListener { closeWeb(); tab = id; render() }
            }
            cell.addView(View(this).apply {
                background = GradientDrawable().apply {
                    cornerRadius = dp(3).toFloat()
                    setColor(if (selected) GOLD else Color.TRANSPARENT)
                }
                layoutParams = LinearLayout.LayoutParams(dp(26), dp(4)).apply { bottomMargin = dp(3) }
            })
            cell.addView(TextView(this).apply {
                text = pair.first; textSize = 20f; gravity = Gravity.CENTER
                setTextColor(if (selected) RED else MUTED)
                if (selected) { scaleX = 1.15f; scaleY = 1.15f }
            })
            cell.addView(TextView(this).apply {
                text = pair.second; textSize = 11.5f; gravity = Gravity.CENTER
                setTextColor(if (selected) RED else MUTED)
                if (selected) typeface = fancy()
            })
            navBar.addView(cell)
        }
    }

    // ---------- helpers ----------
    private fun card(): LinearLayout = LinearLayout(this).apply {
        orientation = LinearLayout.VERTICAL
        background = GradientDrawable(GradientDrawable.Orientation.TOP_BOTTOM, intArrayOf(Color.WHITE, 0xFFFFF6F3.toInt())).apply {
            cornerRadius = dp(24).toFloat(); setStroke(dp(1), 0xFFF0D9A8.toInt())
        }
        elevation = dp(6).toFloat()
        setPadding(dp(18), dp(16), dp(18), dp(16))
        layoutParams = LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT).apply {
            bottomMargin = dp(14)
        }
    }

    private fun sectionTitle(t: String): LinearLayout {
        val box = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL }
        val row = LinearLayout(this).apply { orientation = LinearLayout.HORIZONTAL; gravity = Gravity.CENTER_VERTICAL }
        row.addView(TextView(this).apply {
            text = "★"; textSize = 15f; setTextColor(GOLD_DARK); gravity = Gravity.CENTER
            background = GradientDrawable().apply { shape = GradientDrawable.OVAL; setColor(0xFFFFF1CF.toInt()); setStroke(dp(1), GOLD) }
            layoutParams = LinearLayout.LayoutParams(dp(30), dp(30))
        })
        row.addView(TextView(this).apply {
            text = t; textSize = 19f; setTextColor(INK); typeface = fancy()
            setPadding(dp(9), dp(8), dp(9), dp(2))
        })
        box.addView(row)
        box.addView(goldDivider())
        return box
    }

    private fun bodyText(t: String, size: Float = 14.5f, color: Int = INK): TextView = TextView(this).apply {
        text = t; textSize = size; setTextColor(color); setLineSpacing(0f, 1.25f)
    }

    private fun redButton(label: String, onClick: () -> Unit): TextView = TextView(this).apply {
        text = label; textSize = 15f; gravity = Gravity.CENTER; setTextColor(Color.WHITE)
        typeface = Typeface.create(Typeface.DEFAULT, Typeface.BOLD)
        setPadding(dp(16), dp(12), dp(16), dp(12))
        val bg = GradientDrawable(GradientDrawable.Orientation.LEFT_RIGHT, intArrayOf(RED, RED_DARK)).apply {
            cornerRadius = dp(14).toFloat(); setStroke(dp(1), GOLD)
        }
        background = RippleDrawable(ColorStateList.valueOf(0x33FFFFFF), bg, null)
        elevation = dp(3).toFloat()
        layoutParams = LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT).apply { topMargin = dp(8) }
        setOnClickListener { onClick() }
    }

    private fun goldBadge(t: String): TextView = TextView(this).apply {
        text = t; textSize = 11.5f; setTextColor(GOLD_DARK); gravity = Gravity.CENTER
        typeface = Typeface.create(Typeface.DEFAULT, Typeface.BOLD)
        setPadding(dp(10), dp(3), dp(10), dp(3))
        background = GradientDrawable().apply { cornerRadius = dp(20).toFloat(); setColor(0xFFFFF1CF.toInt()); setStroke(dp(1), GOLD) }
    }

    private fun credit() {
        content.addView(TextView(this).apply {
            text = "طوّر التطبيق: $DEVELOPER"; textSize = 12f; setTextColor(MUTED); gravity = Gravity.CENTER
            setPadding(0, dp(10), 0, dp(4))
        })
    }

    private fun loadImage(url: String, iv: ImageView) {
        imgCache[url]?.let { iv.setImageBitmap(it); return }
        thread {
            try {
                val bytes = URL(url).openStream().use { it.readBytes() }
                if (bytes.size > 3_000_000) return@thread
                val opts = BitmapFactory.Options().apply { inSampleSize = 2 }
                val bmp = BitmapFactory.decodeByteArray(bytes, 0, bytes.size, opts)
                if (bmp != null) {
                    if (imgCache.size > 40) imgCache.clear()
                    imgCache[url] = bmp
                    runOnUiThread { try { iv.setImageBitmap(bmp) } catch (t: Throwable) {} }
                }
            } catch (t: Throwable) {}
        }
    }

    private fun fmtDate(iso: String): String {
        return try {
            val inp = SimpleDateFormat("yyyy-MM-dd'T'HH:mm:ss", Locale.US).apply { timeZone = TimeZone.getTimeZone("UTC") }
            val d = inp.parse(iso.take(19)) ?: return iso.take(10)
            SimpleDateFormat("dd/MM/yyyy", Locale.FRANCE).format(d)
        } catch (e: Exception) { iso.take(10) }
    }

    private fun fmtRssDate(s: String): String {
        return try {
            val inp = SimpleDateFormat("EEE, dd MMM yyyy HH:mm:ss Z", Locale.US)
            val d = inp.parse(s) ?: return s
            SimpleDateFormat("dd/MM/yyyy • HH:mm", Locale.FRANCE).format(d)
        } catch (e: Exception) { s }
    }

    // ---------- data ----------
    private fun fetch(url: String, cacheName: String): String? {
        return try {
            val conn = URL(url).openConnection() as HttpURLConnection
            conn.connectTimeout = 15000; conn.readTimeout = 20000
            conn.setRequestProperty("User-Agent", "Mozilla/5.0 (Android) EssFans/1.0")
            if (conn.responseCode !in 200..299) throw java.io.IOException("HTTP " + conn.responseCode)
            // Cap the download so a huge/unexpected page can never exhaust memory.
            val buf = StringBuilder()
            conn.inputStream.bufferedReader(Charsets.UTF_8).use { reader ->
                val chunk = CharArray(8192)
                while (buf.length < 1_500_000) {
                    val n = reader.read(chunk)
                    if (n <= 0) break
                    buf.append(chunk, 0, n)
                }
            }
            conn.disconnect()
            val text = buf.toString()
            if (text.isBlank()) throw java.io.IOException("empty")
            try { File(filesDir, cacheName).writeText(text) } catch (t: Throwable) {}
            text
        } catch (t: Throwable) {
            try { File(filesDir, cacheName).readText().takeIf { it.isNotBlank() } } catch (t2: Throwable) { null }
        }
    }

    private fun unescape(s: String): String {
        var t = s.replace("<![CDATA[", "").replace("]]>", "")
        // Strip any inner markup manually; Html.fromHtml can throw on malformed input.
        val sb = StringBuilder(); var inTag = false
        for (ch in t) {
            when {
                ch == '<' -> inTag = true
                ch == '>' -> inTag = false
                !inTag -> sb.append(ch)
            }
        }
        t = sb.toString()
        t = t.replace("&amp;", "&").replace("&lt;", "<").replace("&gt;", ">")
            .replace("&quot;", "\"").replace("&apos;", "'").replace("&#39;", "'")
            .replace("&nbsp;", " ")
        // Numeric entities like &#1234;
        var guard = 0
        while (guard++ < 50) {
            val i = t.indexOf("&#"); if (i < 0) break
            val j = t.indexOf(';', i); if (j < 0 || j - i > 8) break
            val code = t.substring(i + 2, j).toIntOrNull()
            t = if (code != null && code in 32..0x10FFFF) t.replaceRange(i, j + 1, code.toChar().toString())
                else t.replaceRange(i, j + 1, "")
        }
        return t.trim()
    }

    private fun blocks(xml: String, open: String, close: String, limit: Int): List<String> {
        val out = mutableListOf<String>()
        var from = 0
        while (out.size < limit) {
            val a = xml.indexOf(open, from); if (a < 0) break
            val b = xml.indexOf(close, a + open.length); if (b < 0) break
            out.add(xml.substring(a + open.length, b))
            from = b + close.length
        }
        return out
    }

    private fun tag(block: String, name: String): String {
        val open = "<$name"
        val a = block.indexOf(open); if (a < 0) return ""
        val gt = block.indexOf('>', a); if (gt < 0) return ""
        if (gt > 0 && block[gt - 1] == '/') return ""
        val close = "</$name>"
        val b = block.indexOf(close, gt); if (b < 0) return ""
        return unescape(block.substring(gt + 1, b))
    }

    private fun parseVideos(xml: String): List<Video> {
        val out = mutableListOf<Video>()
        for (b in blocks(xml, "<entry>", "</entry>", 30)) {
            try {
                val id = tag(b, "yt:videoId")
                if (id.isBlank()) continue
                var thumb = "https://i.ytimg.com/vi/$id/hqdefault.jpg"
                val ti = b.indexOf("media:thumbnail url=\"")
                if (ti >= 0) {
                    val start = ti + "media:thumbnail url=\"".length
                    val end = b.indexOf('"', start)
                    if (end > start) thumb = b.substring(start, end)
                }
                out.add(Video(id, tag(b, "title"), tag(b, "published"), thumb, tag(b, "media:description")))
            } catch (t: Throwable) {}
        }
        return out
    }

    private fun parseNews(xml: String): List<News> {
        val out = mutableListOf<News>()
        for (b in blocks(xml, "<item>", "</item>", 30)) {
            try {
                val title = tag(b, "title")
                val link = tag(b, "link")
                if (title.isBlank() || link.isBlank()) continue
                out.add(News(title, link, tag(b, "pubDate"), tag(b, "source")))
            } catch (t: Throwable) {}
        }
        return out
    }

    private fun parseMatches(json: String?, key: String): List<Match> {
        if (json == null) return emptyList()
        return try {
            val arr = JSONObject(json).optJSONArray(key) ?: return emptyList()
            (0 until arr.length()).map { i ->
                val o = arr.getJSONObject(i)
                Match(
                    o.optString("strHomeTeam"), o.optString("strAwayTeam"),
                    o.optString("dateEventLocal").ifBlank { o.optString("dateEvent") },
                    o.optString("strTimeLocal").ifBlank { o.optString("strTime") }.take(5),
                    if (o.isNull("intHomeScore")) null else o.optString("intHomeScore"),
                    if (o.isNull("intAwayScore")) null else o.optString("intAwayScore"),
                    o.optString("strLeague"), o.optString("intRound")
                )
            }
        } catch (t: Throwable) { emptyList() }
    }

    private fun parseTable(json: String?): List<Standing> {
        if (json == null) return emptyList()
        return try {
            val arr = JSONObject(json).optJSONArray("table") ?: return emptyList()
            (0 until arr.length()).map { i ->
                val o = arr.getJSONObject(i)
                Standing(o.optInt("intRank"), o.optString("strTeam"), o.optInt("intPlayed"),
                    o.optInt("intPoints"), o.optInt("intGoalDifference"))
            }.sortedBy { it.rank }
        } catch (t: Throwable) { emptyList() }
    }

    private fun loadAll() {
        loading = true; render()
        thread {
            try {
                val vXml = fetch(VIDEOS_URL, "videos.xml")
                val nXml = fetch(NEWS_URL, "news.xml")
                val nextJson = fetch("$SPORTS/eventsnext.php?id=138999", "next.json")
                val lastJson = fetch("$SPORTS/eventslast.php?id=138999", "last.json")
                val season = currentSeason()
                val tableJson = fetch("$SPORTS/lookuptable.php?l=4828&s=$season", "table.json")
                videos = try { if (vXml != null) parseVideos(vXml) else emptyList() } catch (t: Throwable) { emptyList() }
                news = try { if (nXml != null) parseNews(nXml) else emptyList() } catch (t: Throwable) { emptyList() }
                nextMatches = parseMatches(nextJson, "events")
                lastMatches = parseMatches(lastJson, "results")
                table = parseTable(tableJson)
                nextMatch = nextMatches.firstOrNull()
                // remember newest ids for notifications baseline
                try {
                    if (!prefs.contains("lastVideoId")) prefs.edit().putString("lastVideoId", videos.firstOrNull()?.id ?: "").apply()
                    if (!prefs.contains("lastNewsTitle")) prefs.edit().putString("lastNewsTitle", news.firstOrNull()?.title ?: "").apply()
                } catch (t: Throwable) {}
            } catch (t: Throwable) {
                // A failed/slow source must never kill the app; fall through to UI.
            } finally {
                loading = false
                loadError = videos.isEmpty() && news.isEmpty() && nextMatches.isEmpty() && table.isEmpty()
                runOnUiThread { try { render() } catch (t: Throwable) {} }
            }
        }
    }

    private fun currentSeason(): String {
        val cal = java.util.Calendar.getInstance()
        val y = cal.get(java.util.Calendar.YEAR)
        val m = cal.get(java.util.Calendar.MONTH) + 1
        return if (m >= 7) "$y-${y + 1}" else "${y - 1}-$y"
    }

    // ---------- render ----------
    private fun render() {
        if (webView != null) return
        renderNav()
        content.removeAllViews()
        countdownView = null
        if (loading) {
            content.addView(ProgressBar(this).apply {
                layoutParams = LinearLayout.LayoutParams(dp(48), dp(48)).apply { gravity = Gravity.CENTER; topMargin = dp(60) }
            })
            content.addView(bodyText("جارٍ تحميل آخر أخبار النجم…", 15f, MUTED).apply { gravity = Gravity.CENTER; setPadding(0, dp(14), 0, 0) })
            credit(); return
        }
        if (loadError) {
            val c = card()
            c.addView(bodyText("تعذّر تحميل البيانات. تحقّق من الاتصال بالإنترنت ثم أعد المحاولة.", 15f))
            c.addView(redButton("إعادة المحاولة") { loadAll() })
            content.addView(c); credit(); return
        }
        try {
            when (tab) {
                "home" -> renderHome()
                "news" -> renderNews()
                "videos" -> renderVideos()
                "matches" -> renderMatches()
                "more" -> renderMore()
            }
        } catch (t: Throwable) {
            try {
                val c = card()
                c.addView(bodyText("حدث خطأ أثناء عرض المحتوى. أعد المحاولة.", 15f))
                c.addView(redButton("إعادة المحاولة") { loadAll() })
                content.addView(c)
            } catch (t2: Throwable) {}
        }
        credit()
        for (i in 0 until content.childCount) animateIn(content.getChildAt(i), i)
        startCountdown()
    }

    private fun heroCard(): LinearLayout {
        val c = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            background = GradientDrawable(GradientDrawable.Orientation.TOP_BOTTOM, intArrayOf(RED, RED_DARK)).apply {
                cornerRadius = dp(20).toFloat(); setStroke(dp(1), GOLD)
            }
            elevation = dp(5).toFloat()
            setPadding(dp(18), dp(16), dp(18), dp(16))
            layoutParams = LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT).apply { bottomMargin = dp(16) }
        }
        return c
    }

    private fun stadiumHero() {
        val frame = FrameLayout(this).apply {
            layoutParams = LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, dp(196)).apply { bottomMargin = dp(16) }
            background = GradientDrawable(GradientDrawable.Orientation.TL_BR, intArrayOf(0xFF4A0410.toInt(), RED_DARK, RED))
                .apply { cornerRadius = dp(26).toFloat(); setStroke(dp(1), GOLD) }
            elevation = dp(8).toFloat()
            clipToOutline = true
        }
        val thumb = videos.firstOrNull()?.thumb
        if (thumb != null) {
            val iv = ImageView(this).apply {
                scaleType = ImageView.ScaleType.CENTER_CROP
                layoutParams = FrameLayout.LayoutParams(FrameLayout.LayoutParams.MATCH_PARENT, FrameLayout.LayoutParams.MATCH_PARENT)
            }
            loadImage(thumb, iv)
            frame.addView(iv)
        }
        frame.addView(View(this).apply {
            background = GradientDrawable(GradientDrawable.Orientation.TOP_BOTTOM,
                intArrayOf(0x33000000, 0xCC7A0819.toInt(), 0xF24A0410.toInt()))
            layoutParams = FrameLayout.LayoutParams(FrameLayout.LayoutParams.MATCH_PARENT, FrameLayout.LayoutParams.MATCH_PARENT)
        })
        // decorative gold stars row
        frame.addView(TextView(this).apply {
            text = "★  ★  ★"; textSize = 13f; setTextColor(GOLD); gravity = Gravity.CENTER
            layoutParams = FrameLayout.LayoutParams(FrameLayout.LayoutParams.WRAP_CONTENT, FrameLayout.LayoutParams.WRAP_CONTENT, Gravity.TOP or Gravity.CENTER_HORIZONTAL)
                .apply { topMargin = dp(14) }
        })
        val texts = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL; gravity = Gravity.CENTER
            layoutParams = FrameLayout.LayoutParams(FrameLayout.LayoutParams.MATCH_PARENT, FrameLayout.LayoutParams.WRAP_CONTENT, Gravity.BOTTOM)
                .apply { bottomMargin = dp(16) }
        }
        texts.addView(TextView(this).apply {
            text = "نجم الساحل"; textSize = 34f; setTextColor(Color.WHITE); gravity = Gravity.CENTER; typeface = fancy()
        })
        texts.addView(TextView(this).apply {
            text = "مدونة الجماهير • أخبار وفيديوهات ومباريات"; textSize = 13f
            setTextColor(0xFFFFE3A3.toInt()); gravity = Gravity.CENTER; typeface = fancy(false)
            setPadding(0, dp(2), 0, 0)
        })
        frame.addView(texts)
        content.addView(frame)
    }

    private fun renderHome() {
        stadiumHero()
        // hero: latest video
        val v = videos.firstOrNull()
        if (v != null) {
            val hero = heroCard()
            val row = LinearLayout(this).apply { orientation = LinearLayout.HORIZONTAL; gravity = Gravity.CENTER_VERTICAL }
            row.addView(goldBadge("آخر فيديو من قناة النادي"))
            hero.addView(row)
            val iv = ImageView(this).apply {
                scaleType = ImageView.ScaleType.CENTER_CROP
                layoutParams = LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, dp(190)).apply { topMargin = dp(12) }
                background = GradientDrawable().apply { cornerRadius = dp(14).toFloat(); setColor(0xFF3A0A12.toInt()) }
                clipToOutline = true
            }
            loadImage(v.thumb, iv)
            hero.addView(iv)
            hero.addView(TextView(this).apply {
                text = v.title; textSize = 17f; setTextColor(Color.WHITE)
                typeface = Typeface.create(Typeface.DEFAULT, Typeface.BOLD)
                setPadding(0, dp(12), 0, dp(4)); setLineSpacing(0f, 1.2f)
            })
            hero.addView(TextView(this).apply {
                text = fmtDate(v.published) + " • قناة النجم الرياضي الساحلي على يوتيوب"
                textSize = 12.5f; setTextColor(0xFFFFD9DE.toInt())
            })
            hero.setOnClickListener { openVideo(v) }
            content.addView(hero)
        }

        // next match countdown
        val nm = nextMatch
        if (nm != null) {
            content.addView(sectionTitle("المباراة القادمة"))
            val c = royalCard()
            c.addView(matchLine(nm, big = true, royal = true))
            countdownView = TextView(this).apply {
                textSize = 30f; setTextColor(GOLD); gravity = Gravity.CENTER
                typeface = fancy()
                setPadding(0, dp(12), 0, dp(2))
            }
            c.addView(countdownView)
            c.addView(bodyText("العدّ التنازلي لانطلاق المباراة", 12f, 0xFFFFD9DE.toInt()).apply { gravity = Gravity.CENTER })
            content.addView(c)
        }

        // latest news preview
        if (news.isNotEmpty()) {
            content.addView(sectionTitle("آخر الأخبار"))
            for (n in news.take(4)) content.addView(newsCard(n))
            content.addView(redButton("كل الأخبار") { tab = "news"; render() })
        }

        // latest result
        val lr = lastMatches.firstOrNull()
        if (lr != null) {
            content.addView(sectionTitle("آخر نتيجة"))
            val c = card(); c.addView(matchLine(lr, big = true)); content.addView(c)
        }
    }

    private fun royalCard(): LinearLayout = LinearLayout(this).apply {
        orientation = LinearLayout.VERTICAL
        background = GradientDrawable(GradientDrawable.Orientation.TL_BR, intArrayOf(0xFF4A0410.toInt(), RED_DARK, RED)).apply {
            cornerRadius = dp(26).toFloat(); setStroke(dp(2), GOLD)
        }
        elevation = dp(8).toFloat()
        setPadding(dp(18), dp(18), dp(18), dp(18))
        layoutParams = LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT).apply {
            bottomMargin = dp(14)
        }
    }

    private fun matchLine(m: Match, big: Boolean = false, royal: Boolean = false): LinearLayout {
        val box = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL }
        val row = LinearLayout(this).apply { orientation = LinearLayout.HORIZONTAL; gravity = Gravity.CENTER_VERTICAL }
        fun team(name: String): TextView = TextView(this).apply {
            text = name; textSize = if (big) 17f else 14.5f; setTextColor(if (royal) Color.WHITE else INK); gravity = Gravity.CENTER
            typeface = fancy()
            layoutParams = LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f)
        }
        row.addView(team(m.home))
        val score = if (m.homeScore != null && m.awayScore != null) "${m.homeScore} - ${m.awayScore}" else "ضد"
        row.addView(TextView(this).apply {
            text = score; textSize = if (big) 23f else 17f; setTextColor(if (royal) GOLD else RED); gravity = Gravity.CENTER
            typeface = fancy()
            setPadding(dp(12), dp(5), dp(12), dp(5))
            background = GradientDrawable().apply {
                cornerRadius = dp(14).toFloat()
                setColor(if (royal) 0xFF4A0410.toInt() else 0xFFFDE8EC.toInt()); setStroke(dp(1), GOLD)
            }
        })
        row.addView(team(m.away))
        box.addView(row)
        val meta = listOf(m.league, if (m.round.isNotBlank()) "الجولة ${m.round}" else "", m.date, m.time)
            .filter { it.isNotBlank() }.joinToString(" • ")
        box.addView(bodyText(meta, 12f, if (royal) 0xFFFFD9DE.toInt() else MUTED).apply { gravity = Gravity.CENTER; setPadding(0, dp(8), 0, 0) })
        return box
    }

    private fun newsCard(n: News): LinearLayout {
        val c = card()
        c.addView(View(this).apply {
            background = GradientDrawable(GradientDrawable.Orientation.LEFT_RIGHT, intArrayOf(RED, GOLD, Color.TRANSPARENT))
                .apply { cornerRadius = dp(3).toFloat() }
            layoutParams = LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, dp(4)).apply { bottomMargin = dp(10) }
        })
        val row = LinearLayout(this).apply { orientation = LinearLayout.HORIZONTAL; gravity = Gravity.CENTER_VERTICAL }
        if (n.source.isNotBlank()) row.addView(goldBadge(n.source))
        c.addView(row)
        c.addView(TextView(this).apply {
            text = n.title; textSize = 17f; setTextColor(INK)
            typeface = fancy()
            setPadding(0, dp(9), 0, dp(5)); setLineSpacing(0f, 1.3f)
        })
        c.addView(bodyText(fmtRssDate(n.date), 12f, MUTED))
        c.setOnClickListener { openWeb(n.link, n.title) }
        return c
    }

    private fun renderNews() {
        content.addView(sectionTitle("أخبار النجم الرياضي الساحلي"))
        content.addView(bodyText("عناوين من مصادر إخبارية، والنقر يفتح الخبر كاملًا عند مصدره.", 12.5f, MUTED).apply { setPadding(0, 0, 0, dp(12)) })
        if (news.isEmpty()) content.addView(bodyText("لا توجد أخبار متاحة حاليًا.", 15f, MUTED))
        for (n in news) content.addView(newsCard(n))
    }

    private fun videoCard(v: Video): LinearLayout {
        val c = card()
        val frame = FrameLayout(this)
        val iv = ImageView(this).apply {
            scaleType = ImageView.ScaleType.CENTER_CROP
            layoutParams = FrameLayout.LayoutParams(FrameLayout.LayoutParams.MATCH_PARENT, dp(180))
            background = GradientDrawable().apply { cornerRadius = dp(14).toFloat(); setColor(0xFF3A0A12.toInt()) }
            clipToOutline = true
        }
        loadImage(v.thumb, iv)
        frame.addView(iv)
        frame.addView(TextView(this).apply {
            text = "▶"; textSize = 26f; setTextColor(Color.WHITE); gravity = Gravity.CENTER
            background = GradientDrawable().apply { shape = GradientDrawable.OVAL; setColor(RED); setStroke(dp(2), GOLD) }
            layoutParams = FrameLayout.LayoutParams(dp(58), dp(58), Gravity.CENTER)
        })
        c.addView(frame)
        c.addView(TextView(this).apply {
            text = v.title; textSize = 16f; setTextColor(INK)
            typeface = fancy()
            setPadding(0, dp(10), 0, dp(4)); setLineSpacing(0f, 1.25f)
        })
        c.addView(bodyText(fmtDate(v.published) + " • قناة النادي الرسمية على يوتيوب", 12f, MUTED))
        c.setOnClickListener { openVideo(v) }
        return c
    }

    private fun renderVideos() {
        content.addView(sectionTitle("فيديوهات قناة النادي"))
        content.addView(bodyText("آخر فيديوهات القناة الرسمية للنجم الرياضي الساحلي على يوتيوب، وتُشغَّل بالمشغّل الرسمي.", 12.5f, MUTED).apply { setPadding(0, 0, 0, dp(12)) })
        if (videos.isEmpty()) content.addView(bodyText("لا توجد فيديوهات متاحة حاليًا.", 15f, MUTED))
        for (v in videos) content.addView(videoCard(v))
        content.addView(redButton("فتح قناة النادي على يوتيوب") { openWeb(CHANNEL_URL, "قناة النادي على يوتيوب") })
    }

    private fun renderMatches() {
        content.addView(sectionTitle("المباريات القادمة"))
        if (nextMatches.isEmpty()) {
            val c = card()
            c.addView(bodyText("لا توجد مباريات قادمة مؤكدة في المصدر حاليًا. ستظهر هنا فور توفّرها.", 14.5f, MUTED))
            content.addView(c)
        }
        for ((i, m) in nextMatches.withIndex()) {
            val c = if (i == 0) royalCard() else card(); c.addView(matchLine(m, big = i == 0, royal = i == 0))
            if (i == 0) {
                countdownView = TextView(this).apply {
                    textSize = 28f; setTextColor(GOLD); gravity = Gravity.CENTER
                    typeface = fancy()
                    setPadding(0, dp(12), 0, 0)
                }
                c.addView(countdownView)
            }
            content.addView(c)
        }
        content.addView(sectionTitle("آخر النتائج"))
        if (lastMatches.isEmpty()) content.addView(bodyText("لا توجد نتائج متاحة حاليًا.", 14.5f, MUTED))
        for (m in lastMatches) { val c = card(); c.addView(matchLine(m)); content.addView(c) }

        content.addView(sectionTitle("ترتيب الرابطة المحترفة الأولى"))
        if (table.isEmpty()) {
            content.addView(bodyText("الترتيب غير متاح حاليًا من المصدر.", 14.5f, MUTED))
        } else {
            val c = card()
            val head = LinearLayout(this).apply { orientation = LinearLayout.HORIZONTAL }
            fun hcell(t: String, w: Float): TextView = TextView(this).apply {
                text = t; textSize = 12.5f; setTextColor(GOLD_DARK); gravity = Gravity.CENTER
                typeface = Typeface.create(Typeface.DEFAULT, Typeface.BOLD)
                layoutParams = LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, w)
            }
            head.addView(hcell("#", 0.6f)); head.addView(hcell("الفريق", 3f))
            head.addView(hcell("لعب", 1f)); head.addView(hcell("فارق", 1f)); head.addView(hcell("نقاط", 1f))
            c.addView(head)
            for (s in table) {
                val isEss = s.team.contains("Sahel", true) || s.team.contains("Étoile", true) || s.team.contains("Etoile", true)
                val row = LinearLayout(this).apply {
                    orientation = LinearLayout.HORIZONTAL
                    setPadding(0, dp(6), 0, dp(6))
                    if (isEss) background = GradientDrawable().apply { cornerRadius = dp(10).toFloat(); setColor(0xFFFDE8EC.toInt()); setStroke(dp(1), GOLD) }
                }
                fun cell(t: String, w: Float, bold: Boolean = false): TextView = TextView(this).apply {
                    text = t; textSize = 13.5f; gravity = Gravity.CENTER
                    setTextColor(if (isEss) RED else INK)
                    if (bold || isEss) typeface = Typeface.create(Typeface.DEFAULT, Typeface.BOLD)
                    layoutParams = LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, w)
                }
                row.addView(cell(s.rank.toString(), 0.6f))
                row.addView(cell(s.team, 3f).apply { gravity = Gravity.START })
                row.addView(cell(s.played.toString(), 1f))
                row.addView(cell(if (s.gd > 0) "+${s.gd}" else s.gd.toString(), 1f))
                row.addView(cell(s.points.toString(), 1f, bold = true))
                c.addView(row)
            }
            content.addView(c)
        }
        content.addView(bodyText("بيانات المباريات والترتيب من مصدر رياضي مفتوح (TheSportsDB) وتُحدَّث تلقائيًا.", 11.5f, MUTED).apply { setPadding(0, dp(4), 0, 0) })
    }

    private fun renderMore() {
        content.addView(sectionTitle("المزيد"))
        val site = card()
        site.addView(TextView(this).apply {
            text = "الموقع الرسمي للنادي"; textSize = 16f; setTextColor(INK)
            typeface = Typeface.create(Typeface.DEFAULT, Typeface.BOLD)
        })
        site.addView(bodyText("etoile-du-sahel.com — يُفتح داخل التطبيق.", 13f, MUTED).apply { setPadding(0, dp(4), 0, 0) })
        site.addView(redButton("فتح الموقع الرسمي") { openWeb(SITE_URL, "الموقع الرسمي للنادي") })
        content.addView(site)

        val notif = card()
        val row = LinearLayout(this).apply { orientation = LinearLayout.HORIZONTAL; gravity = Gravity.CENTER_VERTICAL }
        val texts = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            layoutParams = LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f)
        }
        texts.addView(TextView(this).apply {
            text = "تنبيهات الأخبار والفيديوهات"; textSize = 16f; setTextColor(INK)
            typeface = Typeface.create(Typeface.DEFAULT, Typeface.BOLD)
        })
        texts.addView(bodyText("تنبيه عند صدور خبر أو فيديو جديد من قناة النادي.", 13f, MUTED))
        row.addView(texts)
        val sw = Switch(this).apply {
            isChecked = prefs.getBoolean("notif", true)
            setOnCheckedChangeListener { _, checked ->
                prefs.edit().putBoolean("notif", checked).apply()
                if (checked) { requestNotifPermission(); scheduleChecks() } else cancelChecks()
                Toast.makeText(this@MainActivity, if (checked) "فُعّلت التنبيهات" else "أُوقفت التنبيهات", Toast.LENGTH_SHORT).show()
            }
        }
        row.addView(sw)
        notif.addView(row)
        content.addView(notif)

        val upd = card()
        upd.addView(TextView(this).apply {
            text = "تحديث التطبيق"; textSize = 16f; setTextColor(INK)
            typeface = Typeface.create(Typeface.DEFAULT, Typeface.BOLD)
        })
        upd.addView(bodyText("الإصدار الحالي: " + currentVersion(), 13f, MUTED).apply { setPadding(0, dp(4), 0, 0) })
        upd.addView(redButton("التحقق من التحديثات") { checkForUpdate(silent = false) })
        content.addView(upd)

        val about = card()
        about.addView(TextView(this).apply {
            text = "حول التطبيق"; textSize = 16f; setTextColor(INK)
            typeface = Typeface.create(Typeface.DEFAULT, Typeface.BOLD)
        })
        about.addView(bodyText(
            "هذا تطبيق جماهيري غير رسمي من عشّاق النجم الرياضي الساحلي، وغير تابع للنادي ولا يمثّله. " +
            "الفيديوهات من القناة الرسمية للنادي على يوتيوب وتُشغَّل بالمشغّل الرسمي، والأخبار تُفتح عند مصادرها، " +
            "والموقع الرسمي يبقى ملك النادي. جميع العلامات والشعارات ملك لأصحابها.", 13.5f, MUTED
        ).apply { setPadding(0, dp(6), 0, 0) })
        content.addView(about)
    }

    // ---------- countdown ----------
    private fun startCountdown() {
        handler.removeCallbacksAndMessages(null)
        val tick = object : Runnable {
            override fun run() {
                try {
                    val tv = countdownView; val m = nextMatch
                    if (tv != null && m != null) {
                        tv.text = countdownText(m)
                        handler.postDelayed(this, 1000)
                    }
                } catch (t: Throwable) {}
            }
        }
        handler.post(tick)
    }

    private fun countdownText(m: Match): String {
        return try {
            val fmt = SimpleDateFormat("yyyy-MM-dd HH:mm", Locale.US).apply { timeZone = TimeZone.getTimeZone("Africa/Tunis") }
            val target = fmt.parse("${m.date} ${m.time.ifBlank { "14:00" }}") ?: return ""
            var diff = target.time - System.currentTimeMillis()
            if (diff <= 0) return "المباراة اليوم أو انطلقت"
            val d = diff / 86400000; diff %= 86400000
            val h = diff / 3600000; diff %= 3600000
            val min = diff / 60000; val s = (diff % 60000) / 1000
            if (d > 0) "$d يوم و$h ساعة و$min دقيقة" else "%02d:%02d:%02d".format(h, min, s)
        } catch (e: Exception) { "" }
    }

    // ---------- web ----------
    private fun openVideo(v: Video) {
        val html = """
            <html><head><meta name="viewport" content="width=device-width, initial-scale=1">
            <style>body{margin:0;background:#160408}iframe{width:100%;height:56vw;border:0}
            h2{color:#fff;font-family:sans-serif;font-size:17px;line-height:1.5;padding:14px}
            p{color:#e8c9ce;font-family:sans-serif;font-size:14px;line-height:1.7;padding:0 14px;white-space:pre-wrap}</style></head>
            <body dir="rtl">
            <iframe src="https://www.youtube.com/embed/${v.id}?rel=0" allow="accelerometer; autoplay; encrypted-media; picture-in-picture" allowfullscreen></iframe>
            <h2>${v.title}</h2><p>${v.desc}</p>
            </body></html>
        """.trimIndent()
        showWeb { it.loadDataWithBaseURL("https://www.youtube.com", html, "text/html", "UTF-8", null) }
    }

    private fun openWeb(url: String, title: String) {
        showWeb { it.loadUrl(url) }
    }

    private fun showWeb(loader: (WebView) -> Unit) {
        closeWeb()
        val wv = WebView(this).apply {
            layoutParams = LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.MATCH_PARENT)
            settings.javaScriptEnabled = true
            settings.domStorageEnabled = true
            settings.mediaPlaybackRequiresUserGesture = false
            webViewClient = WebViewClient()
            webChromeClient = WebChromeClient()
        }
        webView = wv
        content.removeAllViews()
        content.setPadding(0, 0, 0, 0)
        content.addView(wv.apply { layoutParams = LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, dp(2000)) })
        renderNav()
        loader(wv)
    }

    private fun closeWeb() {
        webView?.let { it.stopLoading(); it.destroy() }
        webView = null
        content.setPadding(dp(16), dp(16), dp(16), dp(20))
    }

    // ---------- notifications ----------
    private fun requestNotifPermission() {
        if (Build.VERSION.SDK_INT >= 33) requestPermissions(arrayOf("android.permission.POST_NOTIFICATIONS"), 7)
    }

    private fun scheduleChecks() {
        try {
            val js = getSystemService(JobScheduler::class.java) ?: return
            val job = JobInfo.Builder(41, ComponentName(this, CheckJobService::class.java))
                .setPeriodic(6 * 60 * 60 * 1000L)
                .setRequiredNetworkType(JobInfo.NETWORK_TYPE_ANY)
                .setPersisted(false)
                .build()
            js.schedule(job)
        } catch (t: Throwable) {}
    }

    private fun cancelChecks() {
        try { getSystemService(JobScheduler::class.java)?.cancel(41) } catch (t: Throwable) {}
    }

    // ---------- update ----------
    private fun currentVersion(): String =
        try { packageManager.getPackageInfo(packageName, 0).versionName ?: "1.0.2" } catch (t: Throwable) { "1.0.2" }

    private fun checkForUpdate(silent: Boolean) {
        thread {
            try {
                val conn = URL(UPDATE_URL).openConnection() as HttpURLConnection
                conn.connectTimeout = 12000; conn.readTimeout = 12000
                conn.setRequestProperty("Accept", "application/vnd.github+json")
                conn.setRequestProperty("User-Agent", "EssFans")
                val json = JSONObject(conn.inputStream.bufferedReader().readText())
                val tag = json.optString("tag_name")
                val assets = json.optJSONArray("assets")
                var apkUrl = ""
                if (assets != null) for (i in 0 until assets.length()) {
                    val a = assets.getJSONObject(i)
                    if (a.optString("name").endsWith(".apk")) apkUrl = a.optString("browser_download_url")
                }
                val current = "v" + currentVersion()
                runOnUiThread {
                    if (tag.isNotBlank() && tag != current && apkUrl.isNotBlank()) showUpdateDialog(tag, apkUrl)
                    else if (!silent) Toast.makeText(this, "التطبيق محدّث إلى آخر إصدار", Toast.LENGTH_SHORT).show()
                }
            } catch (t: Throwable) {
                if (!silent) runOnUiThread {
                    Toast.makeText(this, "تعذّر التحقق من التحديثات، تحقّق من الاتصال", Toast.LENGTH_SHORT).show()
                }
            }
        }
    }

    private fun showUpdateDialog(tag: String, apkUrl: String) {
        AlertDialog.Builder(this)
            .setTitle("تحديث جديد $tag")
            .setMessage("يتوفّر إصدار جديد من التطبيق. هل تريد تنزيله وتثبيته؟")
            .setPositiveButton("تنزيل وتثبيت") { _, _ -> downloadUpdate(apkUrl, tag) }
            .setNegativeButton("لاحقًا", null)
            .show()
    }

    private fun downloadUpdate(apkUrl: String, tag: String) {
        if (Build.VERSION.SDK_INT >= 26 && !packageManager.canRequestPackageInstalls()) {
            Toast.makeText(this, "اسمح بتثبيت التطبيقات من هذا المصدر ثم أعد المحاولة", Toast.LENGTH_LONG).show()
            startActivity(Intent(Settings.ACTION_MANAGE_UNKNOWN_APP_SOURCES, Uri.parse("package:$packageName")))
            return
        }
        val req = DownloadManager.Request(Uri.parse(apkUrl))
            .setTitle("نجم الساحل $tag")
            .setNotificationVisibility(DownloadManager.Request.VISIBILITY_VISIBLE_NOTIFY_COMPLETED)
            .setDestinationInExternalFilesDir(this, Environment.DIRECTORY_DOWNLOADS, "NajmSahel-$tag.apk")
        downloadId = (getSystemService(DownloadManager::class.java)).enqueue(req)
        Toast.makeText(this, "جارٍ تنزيل التحديث…", Toast.LENGTH_SHORT).show()
    }

    private fun installDownloaded(id: Long) {
        try {
            val dm = getSystemService(DownloadManager::class.java)
            val uri = dm.getUriForDownloadedFile(id) ?: return
            val intent = Intent(Intent.ACTION_VIEW).apply {
                setDataAndType(uri, "application/vnd.android.package-archive")
                addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION or Intent.FLAG_ACTIVITY_NEW_TASK)
            }
            startActivity(intent)
        } catch (e: Exception) {
            Toast.makeText(this, "اكتمل التنزيل، ثبّت التحديث من الإشعارات", Toast.LENGTH_LONG).show()
        }
    }
}
