package com.example.tvlauncher

import android.app.Activity
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.content.pm.ResolveInfo
import android.graphics.BitmapFactory
import android.os.Build
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.provider.Settings
import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
import android.widget.ImageView
import android.widget.TextView
import android.widget.Toast
import androidx.recyclerview.widget.GridLayoutManager
import androidx.recyclerview.widget.LinearLayoutManager
import androidx.recyclerview.widget.RecyclerView
import java.io.File
import java.net.URL
import java.text.SimpleDateFormat
import java.util.Calendar
import java.util.Date
import java.util.Locale

/**
 * Android TV launcher: tam ekran fotoğraf, saat/tarih, alt uygulama şeridi.
 *
 * Duvar kağıdı:
 *  1) adb push foto.jpg /sdcard/Android/data/com.example.tvlauncher/files/wallpaper.jpg
 *     adb shell am broadcast -a com.example.tvlauncher.SET_WALLPAPER
 *  2) adb shell am broadcast -a com.example.tvlauncher.SET_WALLPAPER --es url "https://.../foto.jpg"
 *
 * Favoriler: bir uygulamanın üzerinde OK tuşuna uzun basarak favoriye ekle / çıkar.
 * Şeritteki son düğme tüm uygulamaları açar.
 */
class MainActivity : Activity() {

    data class AppItem(val pkg: String, val label: String, val info: ResolveInfo?)

    companion object {
        const val ALL = "__all__"
        val TR = Locale("tr", "TR")
    }

    private val ui = Handler(Looper.getMainLooper())
    private val prefs by lazy { getSharedPreferences("prefs", MODE_PRIVATE) }

    private lateinit var wallpaper: ImageView
    private lateinit var greeting: TextView
    private lateinit var date: TextView
    private lateinit var dock: RecyclerView
    private lateinit var allApps: RecyclerView
    private lateinit var dockAdapter: AppAdapter

    private var apps: List<AppItem> = emptyList()
    private var leanbackPkgs: Set<String> = emptySet()

    private val wallpaperFile: File
        get() = File(getExternalFilesDir(null), "wallpaper.jpg")

    private val tick = object : Runnable {
        override fun run() {
            updateGreetingAndDate()
            ui.postDelayed(this, 30_000)
        }
    }

    private val receiver = object : BroadcastReceiver() {
        override fun onReceive(context: Context, intent: Intent) {
            val url = intent.getStringExtra("url")
            if (!url.isNullOrBlank()) {
                prefs.edit().putString("wallpaper_url", url).apply()
                downloadWallpaper(url)
            } else {
                loadWallpaper()
            }
        }
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setContentView(R.layout.activity_main)

        wallpaper = findViewById(R.id.wallpaper)
        greeting = findViewById(R.id.greeting)
        date = findViewById(R.id.date)
        dock = findViewById(R.id.dock)
        allApps = findViewById(R.id.all_apps)

        loadApps()

        dockAdapter = AppAdapter(dockItems())
        dock.layoutManager = LinearLayoutManager(this, RecyclerView.HORIZONTAL, false)
        dock.adapter = dockAdapter

        allApps.layoutManager = GridLayoutManager(this, 7)
        allApps.adapter = AppAdapter(apps)

        findViewById<View>(R.id.btn_settings).setOnClickListener {
            openSettings(Settings.ACTION_SETTINGS)
        }
        findViewById<View>(R.id.btn_wifi).setOnClickListener {
            openSettings(Settings.ACTION_WIFI_SETTINGS)
        }
        findViewById<View>(R.id.btn_account).setOnClickListener { openAccount() }

        focusDock()

        val filter = IntentFilter("com.example.tvlauncher.SET_WALLPAPER")
        if (Build.VERSION.SDK_INT >= 33) {
            registerReceiver(receiver, filter, Context.RECEIVER_EXPORTED)
        } else {
            registerReceiver(receiver, filter)
        }

        loadWallpaper()
        prefs.getString("wallpaper_url", null)?.let { downloadWallpaper(it) }
    }

    override fun onResume() {
        super.onResume()
        ui.post(tick)
    }

    override fun onPause() {
        ui.removeCallbacks(tick)
        super.onPause()
    }

    override fun onDestroy() {
        unregisterReceiver(receiver)
        super.onDestroy()
    }

    // Home tuşuna basılınca ana görünüme dön
    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        showAllApps(false)
        dock.scrollToPosition(0)
        focusDock()
    }

    // Geri tuşu launcher'dan çıkmasın; tüm uygulamalar açıksa kapatsın
    @Deprecated("Deprecated in Java")
    override fun onBackPressed() {
        if (allApps.visibility == View.VISIBLE) showAllApps(false)
    }

    private fun focusDock() {
        dock.post { dock.getChildAt(0)?.requestFocus() }
    }

    private fun showAllApps(show: Boolean) {
        allApps.visibility = if (show) View.VISIBLE else View.GONE
        if (show) {
            allApps.scrollToPosition(0)
            allApps.post { allApps.getChildAt(0)?.requestFocus() }
        } else {
            focusDock()
        }
    }

    private fun updateGreetingAndDate() {
        val hour = Calendar.getInstance().get(Calendar.HOUR_OF_DAY)
        greeting.text = when (hour) {
            in 5..11 -> "GÜNAYDIN"
            in 12..17 -> "İYİ GÜNLER"
            in 18..21 -> "İYİ AKŞAMLAR"
            else -> "İYİ GECELER"
        }
        date.text = SimpleDateFormat("d MMMM EEEE", TR).format(Date()).uppercase(TR)
    }

    // Google'ın "birincil hesabı seçin" sayfası; açılamazsa Ayarlar'a düşer
    private fun openAccount() {
        try {
            startActivity(
                Intent().setClassName(
                    "com.google.android.tvlauncher",
                    "com.google.android.tvlauncher.useraccounts.accountselector.view.AccountSelectorActivity"
                ).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            )
        } catch (_: Exception) {
            openSettings(Settings.ACTION_SYNC_SETTINGS)
        }
    }

    private fun openSettings(action: String) {
        try {
            startActivity(Intent(action).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
        } catch (_: Exception) {
            try {
                startActivity(Intent(Settings.ACTION_SETTINGS).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
            } catch (_: Exception) {
            }
        }
    }

    // ---------- Duvar kağıdı ----------

    private fun loadWallpaper() {
        val f = wallpaperFile
        if (!f.exists()) return
        Thread {
            val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
            BitmapFactory.decodeFile(f.absolutePath, bounds)
            var sample = 1
            while (bounds.outWidth / sample > 2400) sample *= 2
            val opts = BitmapFactory.Options().apply { inSampleSize = sample }
            val bmp = BitmapFactory.decodeFile(f.absolutePath, opts) ?: return@Thread
            ui.post { wallpaper.setImageBitmap(bmp) }
        }.start()
    }

    private fun downloadWallpaper(url: String) {
        Thread {
            try {
                URL(url).openStream().use { input ->
                    wallpaperFile.parentFile?.mkdirs()
                    wallpaperFile.outputStream().use { input.copyTo(it) }
                }
                loadWallpaper()
            } catch (_: Exception) {
                // ağ yoksa mevcut fotoğraf kalsın
            }
        }.start()
    }

    // ---------- Uygulamalar ve favoriler ----------

    private fun loadApps() {
        val pm = packageManager
        val leanback = pm.queryIntentActivities(
            Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_LEANBACK_LAUNCHER), 0
        )
        val normal = pm.queryIntentActivities(
            Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_LAUNCHER), 0
        )
        leanbackPkgs = leanback.map { it.activityInfo.packageName }.toSet()
        val seen = mutableSetOf<String>()
        apps = (leanback + normal)
            .filter { it.activityInfo.packageName != packageName }
            .filter { seen.add(it.activityInfo.packageName) }
            .map { AppItem(it.activityInfo.packageName, it.loadLabel(pm).toString(), it) }
            .sortedBy { it.label.lowercase() }
    }

    private fun favPackages(): List<String> {
        val saved = prefs.getString("favorites", null)
        return if (saved == null) {
            apps.filter { it.pkg in leanbackPkgs }.map { it.pkg }
        } else {
            saved.split(",").filter { it.isNotEmpty() }
        }
    }

    private fun dockItems(): List<AppItem> =
        favPackages().mapNotNull { p -> apps.find { it.pkg == p } } +
            AppItem(ALL, "Tüm uygulamalar", null)

    private fun toggleFavorite(item: AppItem) {
        val list = favPackages().toMutableList()
        val msg = if (list.remove(item.pkg)) {
            "${item.label} favorilerden çıkarıldı"
        } else {
            list.add(item.pkg)
            "${item.label} favorilere eklendi"
        }
        prefs.edit().putString("favorites", list.joinToString(",")).apply()
        dockAdapter.items = dockItems()
        dockAdapter.notifyDataSetChanged()
        Toast.makeText(this, msg, Toast.LENGTH_SHORT).show()
    }

    private fun launch(item: AppItem) {
        val pm = packageManager
        val intent = pm.getLeanbackLaunchIntentForPackage(item.pkg)
            ?: pm.getLaunchIntentForPackage(item.pkg)
        intent?.let { startActivity(it) }
    }

    private inner class AppAdapter(var items: List<AppItem>) :
        RecyclerView.Adapter<AppAdapter.VH>() {

        inner class VH(v: View) : RecyclerView.ViewHolder(v) {
            val icon: ImageView = v.findViewById(R.id.icon)
            val label: TextView = v.findViewById(R.id.label)
        }

        override fun onCreateViewHolder(parent: ViewGroup, viewType: Int) =
            VH(LayoutInflater.from(parent.context).inflate(R.layout.item_app, parent, false))

        override fun onBindViewHolder(h: VH, position: Int) {
            val item = items[position]
            val pm = packageManager
            val density = resources.displayMetrics.density

            if (item.pkg == ALL) {
                h.icon.setPadding((30 * density).toInt(), (14 * density).toInt(), (30 * density).toInt(), (14 * density).toInt())
                h.icon.scaleType = ImageView.ScaleType.FIT_CENTER
                h.icon.setImageResource(R.drawable.ic_apps)
                h.label.visibility = View.GONE
                h.itemView.setOnClickListener { showAllApps(true) }
                h.itemView.setOnLongClickListener(null)
            } else {
                val info = item.info!!
                val banner = info.activityInfo.loadBanner(pm)
                if (banner != null) {
                    h.icon.setPadding(0, 0, 0, 0)
                    h.icon.scaleType = ImageView.ScaleType.CENTER_CROP
                    h.icon.setImageDrawable(banner)
                    h.label.visibility = View.GONE
                } else {
                    h.icon.setPadding(0, (6 * density).toInt(), 0, (18 * density).toInt())
                    h.icon.scaleType = ImageView.ScaleType.FIT_CENTER
                    h.icon.setImageDrawable(info.loadIcon(pm))
                    h.label.text = item.label
                    h.label.visibility = View.VISIBLE
                }
                h.itemView.setOnClickListener { launch(item) }
                h.itemView.setOnLongClickListener { toggleFavorite(item); true }
            }
            h.itemView.setOnFocusChangeListener { v, focused ->
                v.animate().scaleX(if (focused) 1.12f else 1f)
                    .scaleY(if (focused) 1.12f else 1f).setDuration(120).start()
            }
        }

        override fun getItemCount() = items.size
    }
}
