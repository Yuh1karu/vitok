package com.yuneko.app

import android.content.Context
import android.content.Intent
import android.net.Uri
import android.provider.Settings
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.core.content.FileProvider
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import okhttp3.OkHttpClient
import okhttp3.Request
import org.json.JSONObject
import java.io.File
import java.util.concurrent.TimeUnit

/**
 * Автообновление через GitHub Releases. Workflow публикует релиз build-N с файлом yuneko.apk,
 * а имя репозитория подставляется в BuildConfig при сборке. Репозиторий должен быть публичным.
 */
class Updater(context: Context) {
    private val app: Context = context.applicationContext
    private val http = OkHttpClient.Builder()
        .connectTimeout(15, TimeUnit.SECONDS).readTimeout(60, TimeUnit.SECONDS).build()

    val current: Int = BuildConfig.BUILD_NUMBER
    val enabled: Boolean = BuildConfig.UPDATE_REPO.isNotEmpty() && BuildConfig.BUILD_NUMBER > 0

    var latest by mutableStateOf(0)
    var url by mutableStateOf("")
    var status by mutableStateOf("")
    var busy by mutableStateOf(false)

    val available: Boolean get() = latest > current && url.isNotEmpty()

    suspend fun check(verbose: Boolean = false) {
        if (!enabled) return
        if (verbose) status = "Проверяю…"
        withContext(Dispatchers.IO) {
            try {
                val req = Request.Builder()
                    .url("https://api.github.com/repos/" + BuildConfig.UPDATE_REPO + "/releases/latest")
                    .header("Accept", "application/vnd.github+json").build()
                http.newCall(req).execute().use { r ->
                    if (!r.isSuccessful) {
                        if (verbose) status = "Не удалось проверить (код ${r.code}). Репозиторий должен быть публичным"
                        return@use
                    }
                    val o = JSONObject(r.body?.string() ?: "{}")
                    val n = o.optString("tag_name", "").removePrefix("build-").toIntOrNull() ?: 0
                    var link = ""
                    val assets = o.optJSONArray("assets")
                    if (assets != null) for (i in 0 until assets.length()) {
                        val a = assets.getJSONObject(i)
                        if (a.optString("name", "").endsWith(".apk")) link = a.optString("browser_download_url", "")
                    }
                    latest = n
                    url = link
                    if (verbose) status = if (n > current && link.isNotEmpty()) "Доступна сборка $n" else "У тебя последняя версия (сборка $current)"
                }
            } catch (e: Exception) {
                if (verbose) status = "Нет связи с GitHub"
            }
        }
    }

    /** Скачивает APK и открывает системный установщик. */
    suspend fun install() {
        if (!available || busy) return
        if (!app.packageManager.canRequestPackageInstalls()) {
            status = "Разреши установку из yuneko в настройках, потом нажми снова"
            val i = Intent(Settings.ACTION_MANAGE_UNKNOWN_APP_SOURCES, Uri.parse("package:" + app.packageName))
            i.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            app.startActivity(i)
            return
        }
        busy = true
        status = "Скачиваю…"
        val file: File? = withContext(Dispatchers.IO) {
            try {
                val dir = File(app.cacheDir, "updates")
                dir.mkdirs()
                val f = File(dir, "yuneko.apk")
                http.newCall(Request.Builder().url(url).build()).execute().use { r ->
                    val body = r.body
                    if (!r.isSuccessful || body == null) return@withContext null
                    f.outputStream().use { out -> body.byteStream().copyTo(out) }
                }
                f
            } catch (e: Exception) {
                null
            }
        }
        busy = false
        if (file == null) {
            status = "Не удалось скачать"
            return
        }
        status = "Открываю установщик"
        val uri = FileProvider.getUriForFile(app, app.packageName + ".fp", file)
        val i = Intent(Intent.ACTION_VIEW)
            .setDataAndType(uri, "application/vnd.android.package-archive")
            .addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION or Intent.FLAG_ACTIVITY_NEW_TASK)
        app.startActivity(i)
    }
}
