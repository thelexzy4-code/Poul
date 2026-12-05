package id.poulx.tools

import android.content.Context
import android.content.pm.PackageManager
import android.provider.Settings
import rikka.shizuku.Shizuku

/** Pembantu bersama untuk panel Game Space. */
object Sys {
    fun shizukuReady(c: Context): Boolean = try {
        c.packageManager.getPackageInfo("moe.shizuku.privileged.api", 0)
        Shizuku.pingBinder() && !Shizuku.isPreV11() && Shizuku.checkSelfPermission() == PackageManager.PERMISSION_GRANTED
    } catch (e: Throwable) { false }

    fun sh(cmd: String): Pair<Int, String> = try {
        val m = Shizuku::class.java.getDeclaredMethod("newProcess", Array<String>::class.java, Array<String>::class.java, String::class.java)
        m.isAccessible = true
        val pr = m.invoke(null, arrayOf("sh", "-c", cmd), null, null) as Process
        val out = (pr.inputStream.bufferedReader().readText() + pr.errorStream.bufferedReader().readText()).trim()
        Pair(pr.waitFor(), out)
    } catch (e: Throwable) { Pair(-1, e.javaClass.simpleName) }

    fun sat(c: Context, pct: Int): String {
        if (shizukuReady(c)) {
            val r = sh("service call SurfaceFlinger 1022 f " + String.format(java.util.Locale.US, "%.2f", pct.coerceIn(80, 200) / 100.0))
            return if (r.first == 0) "Saturasi $pct% diterapkan" else "Gagal lewat Shizuku: " + r.second
        }
        val mode = if (pct < 110) 0 else if (pct < 150) 1 else 2
        var ok = false
        if (c.checkSelfPermission("android.permission.WRITE_SECURE_SETTINGS") == PackageManager.PERMISSION_GRANTED)
            try { Settings.Secure.putInt(c.contentResolver, "display_color_mode", mode); ok = true } catch (e: Exception) { }
        if (Settings.System.canWrite(c)) try { Settings.System.putInt(c.contentResolver, "display_color_mode", mode); ok = true } catch (e: Exception) { }
        return if (ok) "Mode warna: " + listOf("Natural", "Cerah", "Jenuh")[mode] else "Butuh Shizuku atau izin ubah pengaturan sistem (menu Booster)"
    }
}
