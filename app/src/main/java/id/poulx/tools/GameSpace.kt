package id.poulx.tools

import android.app.ActivityManager
import android.app.NotificationManager
import android.content.ContentResolver
import android.content.Context
import android.content.Intent
import android.content.pm.ApplicationInfo
import android.media.AudioManager
import android.provider.Settings
import android.view.KeyEvent
import android.webkit.JavascriptInterface
import org.json.JSONObject

/** Jembatan JavaScript untuk panel Game Space (window.PG). Semua aksi memakai API Android resmi. */
class PanelBridge(private val s: OverlayService) {
    private val st = Stats(s)
    private val sp = s.getSharedPreferences("px", 0)
    private fun cf(): JSONObject = try { JSONObject(sp.getString("cfg", "{}")!!) } catch (e: Exception) { JSONObject() }
    private fun push(o: JSONObject) { s.h.post { Overlay.apply(s, o.toString()) } }
    private fun am() = s.getSystemService(Context.AUDIO_SERVICE) as AudioManager

    @JavascriptInterface fun stats(): String = st.json()
    @JavascriptInterface fun cfg(): String = cf().toString()

    /** 0 = mati, 1 = monitor, 2 = crosshair (hanya satu yang dibawa ke game). */
    @JavascriptInterface fun setOverlay(mode: Int): String {
        val o = cf(); o.put("mon", mode == 1); o.put("cross", mode == 2); push(o)
        return when (mode) { 1 -> "Monitor aktif"; 2 -> "Crosshair aktif"; else -> "Overlay mati" }
    }

    @JavascriptInterface fun xz(d: Int): String {
        val o = cf(); val v = (o.optDouble("xz", 24.0) + d).coerceIn(8.0, 80.0); o.put("xz", v); push(o)
        return "Ukuran crosshair " + v.toInt()
    }

    @JavascriptInterface fun boost(): String {
        val before = st.availMb()
        val a = s.getSystemService(Context.ACTIVITY_SERVICE) as ActivityManager
        @Suppress("DEPRECATION")
        s.packageManager.getInstalledApplications(0).forEach {
            if (it.packageName != s.packageName && (it.flags and ApplicationInfo.FLAG_SYSTEM) == 0) a.killBackgroundProcesses(it.packageName)
        }
        Thread.sleep(500)
        val d = (st.availMb() - before).coerceAtLeast(0)
        return if (d > 0) "$d MB dibebaskan" else "Sudah bersih"
    }

    @JavascriptInterface fun dnd(on: Boolean): String {
        val nm = s.getSystemService(NotificationManager::class.java)
        if (!nm.isNotificationPolicyAccessGranted) return "Beri izin Jangan Ganggu dulu (menu Booster)"
        nm.setInterruptionFilter(if (on) NotificationManager.INTERRUPTION_FILTER_PRIORITY else NotificationManager.INTERRUPTION_FILTER_ALL)
        return if (on) "Jangan Ganggu aktif" else "Jangan Ganggu mati"
    }

    @JavascriptInterface fun dndOn(): Boolean {
        val f = s.getSystemService(NotificationManager::class.java).currentInterruptionFilter
        return f != NotificationManager.INTERRUPTION_FILTER_ALL && f != NotificationManager.INTERRUPTION_FILTER_UNKNOWN
    }

    @JavascriptInterface fun bright(): Int = try { Settings.System.getInt(s.contentResolver, Settings.System.SCREEN_BRIGHTNESS) * 100 / 255 } catch (e: Exception) { 50 }

    @JavascriptInterface fun setBright(p: Int): String {
        if (!Settings.System.canWrite(s)) return "Beri izin ubah pengaturan sistem dulu (menu Booster)"
        Settings.System.putInt(s.contentResolver, Settings.System.SCREEN_BRIGHTNESS_MODE, Settings.System.SCREEN_BRIGHTNESS_MODE_MANUAL)
        Settings.System.putInt(s.contentResolver, Settings.System.SCREEN_BRIGHTNESS, p.coerceIn(1, 100) * 255 / 100)
        return "Kecerahan $p%"
    }

    @JavascriptInterface fun vol(): Int { val a = am(); return a.getStreamVolume(AudioManager.STREAM_MUSIC) * 100 / maxOf(1, a.getStreamMaxVolume(AudioManager.STREAM_MUSIC)) }

    @JavascriptInterface fun setVol(p: Int): String {
        val a = am(); a.setStreamVolume(AudioManager.STREAM_MUSIC, p.coerceIn(0, 100) * a.getStreamMaxVolume(AudioManager.STREAM_MUSIC) / 100, 0)
        return "Volume $p%"
    }

    @JavascriptInterface fun media(k: Int): String {
        val code = when (k) { 0 -> KeyEvent.KEYCODE_MEDIA_PREVIOUS; 2 -> KeyEvent.KEYCODE_MEDIA_NEXT; else -> KeyEvent.KEYCODE_MEDIA_PLAY_PAUSE }
        val a = am(); a.dispatchMediaKeyEvent(KeyEvent(KeyEvent.ACTION_DOWN, code)); a.dispatchMediaKeyEvent(KeyEvent(KeyEvent.ACTION_UP, code))
        return "OK"
    }

    @JavascriptInterface fun note(): String = sp.getString("note", "") ?: ""
    @JavascriptInterface fun setNote(t: String): String { sp.edit().putString("note", t).apply(); return "Catatan tersimpan" }

    @JavascriptInterface fun sat(p: Int): String = Sys.sat(s, p)

    /** 0 = hemat, 1 = seimbang, 2 = performa: gabungan aksi nyata (tutup app latar, Jangan Ganggu, kecerahan, sinkron). */
    @JavascriptInterface fun mode(m: Int): String {
        return when (m) {
            2 -> { val b = boost(); dnd(true); "Performa: $b, Jangan Ganggu aktif" }
            0 -> {
                if (Settings.System.canWrite(s)) {
                    if (!sp.contains("bright_prev")) sp.edit().putInt("bright_prev", try { Settings.System.getInt(s.contentResolver, Settings.System.SCREEN_BRIGHTNESS) } catch (e: Exception) { 128 }).apply()
                    setBright(30)
                }
                ContentResolver.setMasterSyncAutomatically(false)
                "Hemat: layar diredupkan, sinkron dimatikan"
            }
            else -> {
                if (Settings.System.canWrite(s) && sp.contains("bright_prev")) {
                    Settings.System.putInt(s.contentResolver, Settings.System.SCREEN_BRIGHTNESS, sp.getInt("bright_prev", 128)); sp.edit().remove("bright_prev").apply()
                }
                ContentResolver.setMasterSyncAutomatically(true); dnd(false)
                "Seimbang: pengaturan dikembalikan"
            }
        }
    }

    @JavascriptInterface fun focus(on: Boolean) { s.h.post { s.panelFocus(on) } }
    @JavascriptInterface fun close() { s.h.post { s.closePanel() } }
    @JavascriptInterface fun openApp() {
        s.h.post {
            s.packageManager.getLaunchIntentForPackage(s.packageName)?.let { it.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK); s.startActivity(it) }
            s.closePanel()
        }
    }
}
