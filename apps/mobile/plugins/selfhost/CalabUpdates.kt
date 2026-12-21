package io.calab.host

import android.app.Activity
import android.app.AlertDialog
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.net.ConnectivityManager
import android.net.NetworkCapabilities
import android.net.Uri
import android.os.Build
import android.os.Handler
import android.os.Looper
import android.os.SystemClock
import android.provider.Settings
import android.widget.Toast
import androidx.core.content.FileProvider
import org.json.JSONObject
import java.io.ByteArrayOutputStream
import java.io.File
import java.io.OutputStream
import java.net.URL
import java.security.MessageDigest
import java.util.Locale
import java.util.concurrent.Executors
import javax.net.ssl.HttpsURLConnection

class CalabUpdateProvider : FileProvider()

/** Only wired into sideloaded builds. The WebView cannot trigger an install. */
class CalabUpdates(private val activity: Activity, repo: String) {
  private val releases = "https://github.com/$repo/releases"
  private val handler = Handler(Looper.getMainLooper())
  private val poll = Runnable { checkRelease() }
  private val ru get() = Locale.getDefault().language == "ru"
  private var active = false
  private var busy = false
  private var next = 0L
  private var pending: Release? = null
  private var verifiedRelease: Release? = null
  private var awaitingPermission = false
  private var dialog: AlertDialog? = null
  private val apk get() = File(activity.cacheDir, "calab-updates/update.apk")

  private data class Release(val version: String, val code: Int, val size: Long, val hash: String)

  companion object {
    private val worker = Executors.newSingleThreadExecutor()
    private const val INTERVAL = 6 * 60 * 60 * 1000L
    private const val MAX_BYTES = 400L * 1024 * 1024
  }

  fun resume() {
    active = true
    if (awaitingPermission) {
      awaitingPermission = false
      if (canInstall()) pending?.let { download(it, true) }
      else failure()
    } else if (!busy && dialog == null) {
      pending?.let { offer(it, it == verifiedRelease && apk.isFile) }
    }
    schedule()
  }

  fun pause() {
    active = false
    handler.removeCallbacks(poll)
  }

  private fun schedule() {
    handler.removeCallbacks(poll)
    if (active) handler.postDelayed(poll, maxOf(5000L, next - SystemClock.elapsedRealtime()))
  }

  private fun checkRelease() {
    next = SystemClock.elapsedRealtime() + INTERVAL
    schedule()
    if (busy || pending != null || dialog != null) return
    busy = true
    worker.execute {
      val result = runCatching { latest() }
      handler.post {
        busy = false
        if (result.isFailure) {
          next = SystemClock.elapsedRealtime() + 30 * 60 * 1000L
          schedule()
        }
        pending = result.getOrNull()
        if (active) pending?.let { if (wifi()) download(it, false) else offer(it, false) }
      }
    }
  }

  private fun wifi(): Boolean {
    val cm = activity.getSystemService(Context.CONNECTIVITY_SERVICE) as ConnectivityManager
    val net = cm.getNetworkCapabilities(cm.activeNetwork) ?: return false
    return net.hasTransport(NetworkCapabilities.TRANSPORT_WIFI) &&
      net.hasCapability(NetworkCapabilities.NET_CAPABILITY_NOT_METERED)
  }

  private fun fetch(path: String, max: Long, out: OutputStream) {
    val connection = URL("$releases/$path").openConnection() as HttpsURLConnection
    try {
      connection.connectTimeout = 15000
      connection.readTimeout = 30000
      connection.useCaches = false
      check(connection.responseCode == 200)
      check(connection.url.protocol == "https" && connection.url.host in
        setOf("github.com", "release-assets.githubusercontent.com", "objects.githubusercontent.com"))
      connection.inputStream.use { input ->
        val buffer = ByteArray(65536)
        var total = 0L
        while (true) {
          val count = input.read(buffer)
          if (count < 0) break
          total += count
          check(total <= max)
          out.write(buffer, 0, count)
        }
      }
    } finally {
      connection.disconnect()
    }
  }

  @Suppress("DEPRECATION")
  private fun latest(): Release? {
    val bytes = ByteArrayOutputStream()
    fetch("latest/download/latest-android.json", 8192, bytes)
    val feed = JSONObject(bytes.toString("UTF-8"))
    require(feed.getString("package") == activity.packageName)
    val version = feed.getString("version")
    require(version.matches(Regex("""[0-9]{1,4}\.[0-9]{1,3}\.[0-9]{1,3}""")))
    val (major, minor, patch) = version.split(".").map { it.toLong() }
    val code = major * 1000000 + minor * 1000 + patch
    require(code in 1L..2100000000L && code == feed.getLong("versionCode"))
    val installed = activity.packageManager.getPackageInfo(activity.packageName, 0)
    if (code <= installed.versionCode) {
      apk.delete()
      return null
    }
    val size = feed.getLong("size")
    val hash = feed.getString("sha256")
    require(size in 1L..MAX_BYTES && hash.matches(Regex("[a-f0-9]{64}")))
    return Release(version, code.toInt(), size, hash)
  }

  @Suppress("DEPRECATION")
  private fun verified(file: File, release: Release): Boolean {
    if (file.length() != release.size) return false
    val digest = MessageDigest.getInstance("SHA-256")
    file.inputStream().use { input ->
      val buffer = ByteArray(65536)
      while (true) {
        val n = input.read(buffer)
        if (n < 0) break
        digest.update(buffer, 0, n)
      }
    }
    if (digest.digest().joinToString("") { "%02x".format(it) } != release.hash) return false
    // GET_SIGNATURES works on the full supported API range. This fork has one fixed signer.
    val pm = activity.packageManager
    val installed = pm.getPackageInfo(activity.packageName, PackageManager.GET_SIGNATURES)
    val update = pm.getPackageArchiveInfo(file.path, PackageManager.GET_SIGNATURES) ?: return false
    val signer = installed.signatures?.singleOrNull() ?: return false
    return update.packageName == installed.packageName && update.versionName == release.version &&
      update.versionCode == release.code && update.versionCode > installed.versionCode &&
      update.signatures?.singleOrNull() == signer
  }

  private fun download(release: Release, installAfter: Boolean) {
    if (busy) return
    busy = true
    worker.execute {
      val result = runCatching {
        val target = apk
        if (!verified(target, release)) {
          target.parentFile!!.mkdirs()
          val part = File(target.parentFile, "partial.apk")
          try {
            part.outputStream().use { fetch("download/v${release.version}/Calab-${release.version}.apk", release.size, it) }
            check(verified(part, release) && part.renameTo(target))
          } finally {
            part.delete()
          }
        }
      }
      handler.post {
        busy = false
        verifiedRelease = if (result.isSuccess) release else null
        if (result.isFailure) failure()
        else if (active) {
          if (installAfter) install(release) else offer(release, true)
        }
      }
    }
  }

  private fun offer(release: Release, ready: Boolean) {
    if (!active || activity.isFinishing || activity.isDestroyed || dialog != null) return
    val size = (release.size + 1048575) / 1048576
    val text = if (ready) {
      if (ru) "Обновление готово. Установить сейчас?" else "Update ready. Install now?"
    } else {
      if (ru) "Скачать обновление ($size МБ) и установить?" else "Download the update ($size MiB) and install?"
    }
    dialog = AlertDialog.Builder(activity).setTitle("Calab ${release.version}")
      .setMessage(text)
      .setNegativeButton(if (ru) "Позже" else "Later") { _, _ -> pending = null }
      .setOnCancelListener { pending = null }
      .setOnDismissListener { dialog = null }
      .setPositiveButton(if (ru) "Обновить" else "Update") { _, _ -> download(release, true) }
      .show()
  }

  private fun canInstall() = Build.VERSION.SDK_INT < 26 || activity.packageManager.canRequestPackageInstalls()

  private fun install(release: Release) {
    try {
      if (!canInstall()) {
        awaitingPermission = true
        pending = release
        activity.startActivity(Intent(Settings.ACTION_MANAGE_UNKNOWN_APP_SOURCES, Uri.parse("package:${activity.packageName}")))
        return
      }
      val uri = FileProvider.getUriForFile(activity, "${activity.packageName}.updates", apk)
      pending = null
      activity.startActivity(Intent(Intent.ACTION_VIEW).setDataAndType(uri, "application/vnd.android.package-archive")
        .addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION))
    } catch (_: Exception) {
      awaitingPermission = false
      failure()
    }
  }

  private fun failure() {
    pending = null
    if (active) Toast.makeText(activity, if (ru) "Не удалось обновить Calab" else "Calab update failed", Toast.LENGTH_LONG).show()
  }
}
