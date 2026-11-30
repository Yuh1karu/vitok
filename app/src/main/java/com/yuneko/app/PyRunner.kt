package com.yuneko.app

import android.content.Context
import android.webkit.JavascriptInterface
import android.webkit.WebResourceRequest
import android.webkit.WebResourceResponse
import android.webkit.WebView
import android.webkit.WebViewClient
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeoutOrNull
import okhttp3.OkHttpClient
import okhttp3.Request
import org.json.JSONArray
import org.json.JSONObject
import java.io.File
import java.io.FileInputStream
import java.io.IOException
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.TimeUnit
import java.util.concurrent.atomic.AtomicInteger

class PyResult(val out: String, val isError: Boolean)

private const val PY_BASE = "https://cdn.jsdelivr.net/pyodide/v0.26.4/full/"
private val PY_FILES = listOf("pyodide.js", "pyodide.asm.js", "pyodide.asm.wasm", "python_stdlib.zip", "pyodide-lock.json")
private val PY_PACKAGES = listOf("hashlib", "sqlite3", "ssl", "lzma")   // нужны урокам бэкенда

private fun mimeOf(name: String): String = when {
    name.endsWith(".js") -> "text/javascript"
    name.endsWith(".wasm") -> "application/wasm"
    name.endsWith(".json") -> "application/json"
    name.endsWith(".zip") || name.endsWith(".whl") -> "application/zip"
    else -> "application/octet-stream"
}

/**
 * Запуск Python в приложении: скрытый WebView + Pyodide в Web Worker (так же, как в оригинале).
 * Нужен интернет при первом запуске: Pyodide (около 10 МБ) подгружается с jsDelivr и дальше кешируется WebView.
 */
class PyRunner(context: Context) {
    private val ctx: Context = context.applicationContext
    private var web: WebView? = null
    private var ready: CompletableDeferred<Unit>? = null
    private val pending = ConcurrentHashMap<Int, CompletableDeferred<PyResult>>()
    private val seq = AtomicInteger(0)

    // ---- офлайн-режим: файлы Pyodide лежат в памяти приложения, WebView получает их вместо сети ----
    private val dir = File(ctx.filesDir, "pyodide")
    private val dl = OkHttpClient.Builder().connectTimeout(20, TimeUnit.SECONDS).readTimeout(120, TimeUnit.SECONDS).build()
    var offlineReady by mutableStateOf(File(ctx.filesDir, "pyodide/ready").exists())
    var offBusy by mutableStateOf(false)
    var offStatus by mutableStateOf("")

    private fun grab(name: String) {
        val f = File(dir, name)
        if (f.isFile && f.length() > 0) return
        val tmp = File(dir, "$name.part")
        dl.newCall(Request.Builder().url(PY_BASE + name).build()).execute().use { r ->
            val b = r.body
            if (!r.isSuccessful || b == null) throw IOException(name)
            tmp.outputStream().use { o -> b.byteStream().copyTo(o) }
        }
        if (!tmp.renameTo(f)) throw IOException(name)
    }

    /** Скачивает Pyodide и пакеты для бэкенда (около 12 МБ) один раз. */
    suspend fun downloadOffline() {
        if (offBusy) return
        offBusy = true
        offStatus = "Скачиваю…"
        val ok = withContext(Dispatchers.IO) {
            try {
                dir.mkdirs()
                PY_FILES.forEach { grab(it) }
                val pk = JSONObject(File(dir, "pyodide-lock.json").readText()).optJSONObject("packages")
                if (pk != null) {
                    val seen = LinkedHashSet<String>()
                    fun add(n: String) {
                        val p = pk.optJSONObject(n)
                        if (p == null || !seen.add(n)) return
                        val d = p.optJSONArray("depends")
                        if (d != null) for (i in 0 until d.length()) add(d.getString(i))
                    }
                    PY_PACKAGES.forEach { add(it) }
                    for (n in seen) {
                        val fn = pk.getJSONObject(n).optString("file_name", "")
                        if (fn.isNotEmpty()) grab(fn)
                    }
                }
                File(dir, "ready").writeText("1")
                true
            } catch (e: Exception) {
                false
            }
        }
        offlineReady = ok
        offStatus = if (ok) "Готово: Python сохранён" else "Не получилось скачать. Проверь сеть и попробуй ещё раз"
        offBusy = false
    }

    private val beShim: String by lazy { ctx.assets.open("be_shim.py").bufferedReader().use { it.readText() } }
    private val tgShim: String by lazy { ctx.assets.open("tg_shim.py").bufferedReader().use { it.readText() } }

    private inner class Bridge {
        @JavascriptInterface
        fun done(json: String) {
            try {
                val o = JSONObject(json)
                pending.remove(o.getInt("id"))?.complete(PyResult(o.optString("out", ""), o.optInt("err", 0) == 1))
            } catch (e: Exception) {
                // битый ответ игнорируем, сработает тайм-аут
            }
        }
    }

    private suspend fun ensure() {
        withContext(Dispatchers.Main) {
            if (web == null) {
                val r = CompletableDeferred<Unit>()
                ready = r
                val w = WebView(ctx)
                w.settings.javaScriptEnabled = true
                w.settings.domStorageEnabled = true
                w.addJavascriptInterface(Bridge(), "Android")
                w.webViewClient = object : WebViewClient() {
                    override fun shouldInterceptRequest(view: WebView?, request: WebResourceRequest?): WebResourceResponse? {
                        val u = request?.url?.toString() ?: return null
                        if (!u.startsWith(PY_BASE)) return null
                        val name = u.removePrefix(PY_BASE).substringBefore('?').substringBefore('#')
                        if (name.isEmpty() || name.contains("..") || name.contains('/')) return null
                        val f = File(dir, name)
                        if (!f.isFile || f.length() == 0L) return null
                        return try {
                            WebResourceResponse(
                                mimeOf(name), if (name.endsWith(".js") || name.endsWith(".json")) "utf-8" else null,
                                200, "OK", mapOf("Access-Control-Allow-Origin" to "*"), FileInputStream(f),
                            )
                        } catch (e: Exception) {
                            null
                        }
                    }

                    override fun onPageFinished(view: WebView?, url: String?) {
                        view?.evaluateJavascript("setShims(" + JSONObject.quote(beShim) + "," + JSONObject.quote(tgShim) + ")", null)
                        r.complete(Unit)
                    }
                }
                web = w
                val html = ctx.assets.open("pyrunner.html").bufferedReader().use { it.readText() }
                w.loadDataWithBaseURL("https://cdn.jsdelivr.net/", html, "text/html", "UTF-8", null)
            }
        }
        ready?.await()
    }

    /** Выполняет код. Зависший код останавливается через limitMs после старта. */
    suspend fun run(code: String, inputs: List<String> = emptyList(), limitMs: Long = 15000L): PyResult {
        return try {
            ensure()
            val id = seq.incrementAndGet()
            val d = CompletableDeferred<PyResult>()
            pending[id] = d
            withContext(Dispatchers.Main) {
                web?.evaluateJavascript("run($id," + JSONObject.quote(code) + "," + JSONArray(inputs).toString() + ",$limitMs)", null)
            }
            withTimeoutOrNull(limitMs + 150_000L) { d.await() }
                ?: PyResult("Нет ответа от Python", true).also { pending.remove(id) }
        } catch (e: Exception) {
            PyResult("Не удалось запустить Python: " + (e.message ?: ""), true)
        }
    }
}
