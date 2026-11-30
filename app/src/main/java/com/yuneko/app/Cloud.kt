package com.yuneko.app

import android.content.Context
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody
import org.json.JSONArray
import org.json.JSONObject
import java.net.URLEncoder
import java.time.Instant
import java.time.OffsetDateTime
import java.util.concurrent.TimeUnit

// Тот же проект Supabase, что и в оригинале (CLOUD_DEFAULT из index.html). Ключ публичный (publishable).
const val CLOUD_URL = "https://snmoxuberstvbigozlzr.supabase.co"
const val CLOUD_KEY = "sb_publishable__jhZEfdoKio2DBBADDShMw_UZH_qQJ9"

/** Нативный прогресс лежит в отдельной записи, чтобы не затереть данные веб-версии (там profile = main). */
const val CLOUD_PROFILE = "native"

const val PREM_PRICE = 10000   // искр за 30 дней премиума (как premPrice в оригинале)
const val FREE_HABITS = 5      // привычек без премиума (freeHabits в оригинале)

private val JSON_MT = "application/json".toMediaType()

class Resp(val code: Int, val text: String) {
    val ok: Boolean get() = code in 200..299
    fun obj(): JSONObject? = try { JSONObject(text.trim()) } catch (e: Exception) { null }
    fun arr(): JSONArray? = try { JSONArray(text.trim()) } catch (e: Exception) { null }
}

private fun JSONObject.str(k: String): String = if (isNull(k)) "" else optString(k, "")

class Person(
    val id: String,
    val username: String,
    val name: String,
    val lastSeen: String,
    val hideSeen: Boolean,
    val hasStats: Boolean,
    val streak: Int,
    val weekMin: Int,
    val lessons: Int,
    val achN: Int,
    val title: String,
    val spark: Int = 0,
    val wk: List<Int> = emptyList(),          // минуты за 7 дней, от старых к новым
    val ts: Long = 0L,                        // когда сводка собрана (мс)
    val du: List<Triple<String, String, Int>> = emptyList(),   // дуэли, которые друг объявил: кому, с какого дня, сколько дней
    val premium: Boolean = false,
) {
    val shown: String get() = (if (premium) "⭐ " else "") + name.ifEmpty { username }
}

private fun person(o: JSONObject): Person {
    val st = o.optJSONObject("stats")
    var wk = 0
    val wkList = ArrayList<Int>()
    st?.optJSONArray("wk")?.let { a -> for (i in 0 until a.length()) { wkList.add(a.optInt(i, 0)); wk += a.optInt(i, 0) } }
    val du = ArrayList<Triple<String, String, Int>>()
    st?.optJSONArray("du")?.let { a ->
        for (i in 0 until a.length()) {
            val x = a.optJSONObject(i) ?: continue
            du.add(Triple(x.str("u"), x.str("t"), x.optInt("l", 0)))
        }
    }
    return Person(
        id = o.str("user_id"), username = o.str("username"), name = o.str("name"),
        lastSeen = o.str("last_seen"), hideSeen = o.optBoolean("hide_seen", false),
        hasStats = st != null, streak = st?.optInt("streak", 0) ?: 0, weekMin = wk,
        lessons = st?.optInt("lessons", 0) ?: 0, achN = st?.optInt("ac", 0) ?: 0,
        title = st?.str("ti") ?: "",
        spark = st?.optInt("spark", 0) ?: 0, wk = wkList, ts = st?.optLong("ts", 0L) ?: 0L, du = du,
        premium = o.str("premium_until").let { pu ->
            pu.isNotEmpty() && try { OffsetDateTime.parse(pu).toInstant().toEpochMilli() > System.currentTimeMillis() } catch (e: Exception) { false }
        },
    )
}

private val PW_BAD = listOf(
    "password", "passw0rd", "qwerty", "123456", "12345678", "iloveyou", "admin", "letmein", "welcome", "monkey",
    "dragon", "football", "111111", "000000", "abc123", "пароль", "йцукен", "виток", "vitok", "yuneko",
)

/** Те же правила пароля, что в оригинале. Пустая строка = пароль годится. */
fun passwordProblem(p: String, email: String): String {
    if (p.length < 10) return "Пароль: минимум 10 знаков"
    if (p.length > 72) return "Пароль слишком длинный, до 72 знаков"
    var kinds = 0
    listOf(Regex("[a-zа-яё]"), Regex("[A-ZА-ЯЁ]"), Regex("\\d"), Regex("[^A-Za-zА-Яа-яЁё\\d]")).forEach { if (it.containsMatchIn(p)) kinds++ }
    if (kinds < 3) return "Нужны хотя бы 3 вида знаков: строчные, ЗАГЛАВНЫЕ, цифры, символы"
    val l = p.lowercase()
    val loc = email.substringBefore('@').lowercase()
    if (loc.length >= 3 && l.contains(loc)) return "В пароле не должно быть части почты"
    if (PW_BAD.any { l.contains(it) }) return "Слишком простой пароль, придумай другой"
    if (Regex("(.)\\1{3,}").containsMatchIn(p) || listOf("0123", "1234", "2345", "3456", "4567", "5678", "6789", "abcd", "qwer", "asdf", "zxcv", "йцук").any { l.contains(it) }) {
        return "Без повторов и рядов вроде 1234 или qwer"
    }
    if (l.toSet().size < 6) return "Слишком мало разных знаков"
    return ""
}

fun nickProblem(u: String, max: Int = 16): String =
    if (!Regex("^[a-z0-9_]{3,$max}$").matches(u) || !Regex("[a-z]").containsMatchIn(u))
        "Ник: 3–$max знаков, латиница, цифры и _, хотя бы одна буква" + (if (max < 20) ". С премиумом до 20" else "") else ""

class Cloud(ctx: Context) {
    private val prefs = ctx.getSharedPreferences("yuneko_cloud", Context.MODE_PRIVATE)
    private val http = OkHttpClient.Builder()
        .connectTimeout(15, TimeUnit.SECONDS).readTimeout(25, TimeUnit.SECONDS).build()

    var token by mutableStateOf(prefs.getString("token", "") ?: "")
    private var refresh by mutableStateOf(prefs.getString("refresh", "") ?: "")
    var uid by mutableStateOf(prefs.getString("uid", "") ?: "")
    var email by mutableStateOf(prefs.getString("email", "") ?: "")
    var username by mutableStateOf(prefs.getString("username", "") ?: "")
    var name by mutableStateOf(prefs.getString("name", "") ?: "")
    var autoSync by mutableStateOf(prefs.getBoolean("autoSync", false))   // включается после первой выгрузки/загрузки
    var share by mutableStateOf(prefs.getBoolean("share", true))          // показывать прогресс друзьям
    var pending by mutableStateOf(prefs.getString("pending", "") ?: "")   // почта, которую ещё надо подтвердить

    var busy by mutableStateOf(false)
    var note by mutableStateOf("")
    var cloudInfo by mutableStateOf("")                                   // что лежит в облаке
    var friends by mutableStateOf(listOf<Person>())
    var incoming by mutableStateOf(listOf<Person>())
    var outgoing by mutableStateOf(listOf<Person>())
    var results by mutableStateOf<List<Person>?>(null)
    var friendsError by mutableStateOf("")
    var season by mutableStateOf<JSONObject?>(null)
    var seasonNames by mutableStateOf(mapOf<String, String>())
    var seasonErr by mutableStateOf("")

    val loggedIn: Boolean get() = token.isNotEmpty() && uid.isNotEmpty()

    private fun saveAll() {
        prefs.edit()
            .putString("token", token).putString("refresh", refresh).putString("uid", uid)
            .putString("email", email).putString("username", username).putString("name", name)
            .putBoolean("autoSync", autoSync).putBoolean("share", share).putString("pending", pending)
            .apply()
    }

    fun updateShare(v: Boolean) { share = v; saveAll() }

    // ---------- сеть ----------
    private suspend fun raw(method: String, path: String, body: String?, extra: Map<String, String>, useToken: Boolean): Resp =
        withContext(Dispatchers.IO) {
            try {
                val b = Request.Builder().url(CLOUD_URL + path).header("apikey", CLOUD_KEY)
                if (useToken && token.isNotEmpty()) b.header("Authorization", "Bearer $token")
                extra.forEach { (k, v) -> b.header(k, v) }
                val rb = when {
                    body != null -> body.toRequestBody(JSON_MT)
                    method == "POST" || method == "PATCH" || method == "PUT" -> "{}".toRequestBody(JSON_MT)
                    else -> null
                }
                b.method(method, rb)
                http.newCall(b.build()).execute().use { r -> Resp(r.code, r.body?.string() ?: "") }
            } catch (e: Exception) {
                Resp(0, "")
            }
        }

    private suspend fun call(method: String, path: String, body: String? = null, extra: Map<String, String> = emptyMap()): Resp {
        var r = raw(method, path, body, extra, true)
        if (r.code == 401 && refresh.isNotEmpty() && doRefresh()) r = raw(method, path, body, extra, true)
        return r
    }

    private suspend fun doRefresh(): Boolean {
        val r = raw("POST", "/auth/v1/token?grant_type=refresh_token", JSONObject().put("refresh_token", refresh).toString(), emptyMap(), false)
        val j = r.obj() ?: return false
        val t = j.str("access_token")
        if (t.isEmpty()) return false
        token = t
        refresh = j.str("refresh_token").ifEmpty { refresh }
        saveAll()
        return true
    }

    private fun failText(r: Resp): String {
        val t = r.text
        return when {
            r.code == 0 -> "Нет связи с сервером"
            r.code == 429 || t.contains("rate_limited") -> "Слишком часто. Подожди минуту"
            t.contains("too_many_requests") -> "Слишком много заявок в друзья, подожди"
            t.contains("too_many_friends") -> "Достигнут предел друзей"
            else -> "Не получилось (код ${r.code})"
        }
    }

    // ---------- вход ----------
    private fun finishLogin(j: JSONObject, em: String) {
        token = j.str("access_token")
        refresh = j.str("refresh_token")
        uid = j.optJSONObject("user")?.str("id") ?: ""
        email = em
        pending = ""
        saveAll()
    }

    suspend fun signIn(em: String, pw: String): Boolean {
        if (!Regex("^[^\\s@]+@[^\\s@]+\\.[^\\s@]{2,}$").matches(em)) { note = "Введи настоящую почту"; return false }
        if (pw.isEmpty()) { note = "Введи пароль"; return false }
        busy = true
        try {
            val r = raw("POST", "/auth/v1/token?grant_type=password", JSONObject().put("email", em).put("password", pw).toString(), emptyMap(), false)
            val j = r.obj()
            if (j != null && j.str("access_token").isNotEmpty()) { finishLogin(j, em); note = "Вход выполнен"; return true }
            note = when {
                r.code == 0 -> "Нет связи с сервером"
                j != null && (j.str("error_code") == "email_not_confirmed" || j.str("msg").contains("not confirmed")) -> {
                    pending = em; saveAll(); "Почта не подтверждена: открой письмо и нажми ссылку"
                }
                else -> "Не вышло. Проверь почту и пароль"
            }
            return false
        } finally { busy = false }
    }

    suspend fun signUp(em: String, pw: String): Boolean {
        if (!Regex("^[^\\s@]+@[^\\s@]+\\.[^\\s@]{2,}$").matches(em)) { note = "Введи настоящую почту"; return false }
        val pe = passwordProblem(pw, em)
        if (pe.isNotEmpty()) { note = pe; return false }
        busy = true
        try {
            val r = raw("POST", "/auth/v1/signup", JSONObject().put("email", em).put("password", pw).toString(), emptyMap(), false)
            val j = r.obj()
            if (r.code == 0) { note = "Нет связи с сервером"; return false }
            if (j != null) {
                val ids = j.optJSONArray("identities") ?: j.optJSONObject("user")?.optJSONArray("identities")
                if ((ids != null && ids.length() == 0) || j.str("error_code") == "user_already_exists" ||
                    j.str("msg").contains("already", ignoreCase = true)
                ) { note = "Эта почта уже зарегистрирована. Нажми «Войти»"; return false }
                if (j.str("access_token").isNotEmpty()) { finishLogin(j, em); note = "Аккаунт создан"; return true }
                if (j.has("id") || j.has("user")) {
                    pending = em; saveAll()
                    note = "Письмо отправлено. Подтверди почту и нажми «Войти»"
                    return false
                }
            }
            note = j?.str("msg")?.ifEmpty { null } ?: "Не вышло. Проверь почту и пароль"
            return false
        } finally { busy = false }
    }

    suspend fun resend() {
        if (pending.isEmpty()) return
        busy = true
        val r = raw("POST", "/auth/v1/resend", JSONObject().put("type", "signup").put("email", pending).toString(), emptyMap(), false)
        note = if (r.ok) "Письмо отправлено ещё раз" else "Не удалось, попробуй позже"
        busy = false
    }

    fun signOut() {
        token = ""; refresh = ""; uid = ""; email = ""; username = ""; name = ""
        autoSync = false; pending = ""
        friends = emptyList(); incoming = emptyList(); outgoing = emptyList(); results = null
        cloudInfo = ""; note = "Ты вышел из аккаунта"
        saveAll()
    }

    // ---------- профиль ----------
    suspend fun loadMe(store: Store) {
        if (!loggedIn) return
        val r = call("GET", "/rest/v1/profiles?user_id=eq.$uid&select=*")
        val a = r.arr() ?: return
        val o = a.optJSONObject(0) ?: return
        username = o.str("username"); name = o.str("name")
        val pu = o.str("premium_until")
        store.setPremium(
            if (pu.isEmpty()) 0L else try { OffsetDateTime.parse(pu).toInstant().toEpochMilli() } catch (e: Exception) { 0L },
        )
        saveAll()
    }

    /** Покупка премиума на 30 дней за искры. Сервер списывает искры по своей копии баланса. */
    suspend fun buyPremium(store: Store) {
        if (!loggedIn) { note = "Сначала войди в аккаунт (вкладка «Друзья»)"; return }
        if (username.isEmpty()) { note = "Сначала придумай ник во вкладке «Друзья»"; return }
        if (store.sparks < PREM_PRICE) { note = "Не хватает ${PREM_PRICE - store.sparks} искр"; return }
        busy = true
        try {
            push(store)   // сервер проверяет баланс по сохранённой в облаке копии
            val r = call("POST", "/rest/v1/rpc/buy_premium_sparks", "{}")
            if (!r.ok) {
                note = when {
                    r.code == 0 -> "Нет связи с сервером"
                    r.text.contains("not_enough") -> "Сервер пока не видит нужных искр. Подожди минуту и повтори"
                    r.text.contains("too_far") -> "Премиум уже куплен больше чем на год"
                    else -> "Не вышло. Выполни supabase-native-patch.sql в Supabase"
                }
                return
            }
            store.premiumBought(PREM_PRICE)
            loadMe(store)
            push(store)
            note = "⭐ Премиум на 30 дней"
        } finally {
            busy = false
        }
    }

    suspend fun saveProfile(nick: String, display: String, premium: Boolean = false): Boolean {
        val u = nick.trim().lowercase().removePrefix("@")
        val np = nickProblem(u, if (premium) 20 else 16)
        if (np.isNotEmpty()) { note = np; return false }
        busy = true
        try {
            val row = JSONObject().put("user_id", uid).put("username", u).put("name", display.trim().take(30).ifEmpty { u })
            val r = call("POST", "/rest/v1/profiles?on_conflict=user_id", row.toString(), mapOf("Prefer" to "resolution=merge-duplicates"))
            if (!r.ok) {
                note = when {
                    r.text.contains("nick_digits") -> "В нике должна быть хотя бы одна буква"
                    r.text.contains("nick_too_long") -> "Ник слишком длинный"
                    r.code == 409 || r.text.contains("duplicate", ignoreCase = true) -> "Этот ник уже занят"
                    else -> failText(r)
                }
                return false
            }
            username = u; name = row.str("name")
            saveAll()
            note = "Профиль сохранён"
            return true
        } finally { busy = false }
    }

    // ---------- прогресс в облаке ----------
    suspend fun checkCloud() {
        if (!loggedIn) return
        val r = call("GET", "/rest/v1/vitok_data?profile=eq.$CLOUD_PROFILE&select=updated_at")
        val a = r.arr()
        cloudInfo = when {
            r.code == 0 -> "Нет связи с сервером"
            a == null -> "Облако недоступно. Выполни supabase-all.sql"
            a.length() == 0 -> "В облаке пока ничего нет"
            else -> "В облаке есть сохранение от " + (a.optJSONObject(0)?.str("updated_at")?.take(16)?.replace('T', ' ') ?: "")
        }
    }

    suspend fun push(store: Store): Boolean {
        if (!loggedIn) return false
        val body = JSONObject().put("user_id", uid).put("profile", CLOUD_PROFILE).put("data", store.exportJson())
        val r = call("POST", "/rest/v1/vitok_data?on_conflict=user_id,profile", body.toString(), mapOf("Prefer" to "resolution=merge-duplicates"))
        if (r.ok) { autoSync = true; saveAll() }
        return r.ok
    }

    suspend fun pull(store: Store): Boolean {
        if (!loggedIn) return false
        val r = call("GET", "/rest/v1/vitok_data?profile=eq.$CLOUD_PROFILE&select=data")
        val d = r.arr()?.optJSONObject(0)?.optJSONObject("data")
        if (d == null) { note = if (r.code == 0) "Нет связи с сервером" else "В облаке нет сохранения"; return false }
        return try {
            store.importJson(d)
            autoSync = true; saveAll()
            true
        } catch (e: Exception) {
            note = "Сохранение в облаке повреждено или от другой версии"
            false
        }
    }

    /** Раз в минуту: отметка «в сети», сводка для друзей, выгрузка прогресса, подарки. */
    suspend fun sync(store: Store) {
        if (!loggedIn || username.isEmpty()) return
        val patch = JSONObject().put("last_seen", Instant.now().toString())
        patch.put("stats", if (share) store.myStats() else JSONObject.NULL)
        call("PATCH", "/rest/v1/profiles?user_id=eq.$uid", patch.toString())
        if (autoSync) push(store)
        loadMe(store)        // статус премиума
        loadFriends(store)   // свежие сводки друзей нужны для дуэлей
        val g = call("POST", "/rest/v1/rpc/claim_gifts", "{}")
        if (g.ok) store.gift(g.text.trim().toIntOrNull() ?: 0)
    }

    suspend fun deleteAccount(): Boolean {
        val r = call("POST", "/rest/v1/rpc/delete_my_account", "{}")
        if (!r.ok) { note = failText(r); return false }
        signOut()
        note = "Аккаунт удалён"
        return true
    }

    // ---------- друзья ----------
    suspend fun loadFriends(store: Store) {
        if (!loggedIn || username.isEmpty()) return
        val r = call("GET", "/rest/v1/friendships?select=*&or=(user_id.eq.$uid,friend_id.eq.$uid)")
        val rows = r.arr()
        if (rows == null) {
            friendsError = if (r.code == 0) "Нет связи с сервером" else "Друзья пока не включены на сервере. Выполни supabase-all.sql"
            return
        }
        friendsError = ""
        val ids = LinkedHashSet<String>()
        for (i in 0 until rows.length()) {
            val x = rows.getJSONObject(i)
            ids.add(if (x.str("user_id") == uid) x.str("friend_id") else x.str("user_id"))
        }
        val byId = HashMap<String, Person>()
        if (ids.isNotEmpty()) {
            val pr = call("GET", "/rest/v1/profiles?user_id=in.(" + ids.joinToString(",") + ")&select=*").arr()
            if (pr != null) for (i in 0 until pr.length()) { val p = person(pr.getJSONObject(i)); byId[p.id] = p }
        }
        val fr = ArrayList<Person>(); val inc = ArrayList<Person>(); val out = ArrayList<Person>()
        for (i in 0 until rows.length()) {
            val x = rows.getJSONObject(i)
            val mine = x.str("user_id") == uid
            val p = byId[if (mine) x.str("friend_id") else x.str("user_id")] ?: continue
            if (x.str("status") == "accepted") fr.add(p) else if (mine) out.add(p) else inc.add(p)
        }
        fr.sortByDescending { it.lastSeen }
        friends = fr; incoming = inc; outgoing = out
        store.setFriends(fr.size)
        store.duelSync(uid, fr)
        store.duelSettle(fr)
    }

    // ---------- сезон ----------
    suspend fun loadSeason() {
        if (!loggedIn) return
        val r = call("POST", "/rest/v1/rpc/season_info", JSONObject().put("lim", 10).toString())
        val o = r.obj()
        if (o == null) {
            season = null
            seasonErr = if (r.code == 0) "Нет связи с сервером" else "Сезоны не включены на сервере. Выполни supabase-all.sql"
            return
        }
        seasonErr = ""
        season = o
        val top = o.optJSONArray("top")
        val ids = ArrayList<String>()
        if (top != null) for (i in 0 until top.length()) ids.add(top.getJSONObject(i).str("uid"))
        if (ids.isNotEmpty()) {
            val pr = call("GET", "/rest/v1/profiles?user_id=in.(" + ids.joinToString(",") + ")&select=user_id,username,name").arr()
            if (pr != null) {
                val m = HashMap<String, String>()
                for (i in 0 until pr.length()) {
                    val p = pr.getJSONObject(i)
                    m[p.str("user_id")] = p.str("name").ifEmpty { p.str("username") }
                }
                seasonNames = m
            }
        }
    }

    suspend fun claimSeason(store: Store) {
        val r = call("POST", "/rest/v1/rpc/season_claim", "{}")
        val o = r.obj()
        if (!r.ok || o == null) { note = "Награда недоступна или уже получена"; return }
        val place = o.optInt("place", 0)
        val amount = o.optInt("amount", 0)
        val days = o.optInt("days", 0)
        store.seasonClaimed(place)
        val g = call("POST", "/rest/v1/rpc/claim_gifts", "{}")
        if (g.ok) store.gift(g.text.trim().toIntOrNull() ?: 0)
        note = "Награда сезона: место $place, +$amount ✨" + if (days > 0) " и $days дн. премиума в веб-версии" else ""
        loadSeason()
    }

    suspend fun search(q0: String) {
        val q = q0.trim().lowercase().removePrefix("@").replace(Regex("[^\\p{L}\\p{N}_ ]"), "").trim()
        if (q.length < 2) { results = null; return }
        val e = URLEncoder.encode(q, "UTF-8").replace("+", "%20")
        val r = call("GET", "/rest/v1/profiles?or=(username.ilike.$e*,name.ilike.*$e*)&select=*&limit=20")
        val a = r.arr()
        results = if (a == null) emptyList() else List(a.length()) { person(a.getJSONObject(it)) }.filter { it.id != uid }
    }

    suspend fun addFriend(id: String, store: Store) {
        if (incoming.any { it.id == id }) { accept(id, store); return }
        val r = call("POST", "/rest/v1/friendships", JSONObject().put("user_id", uid).put("friend_id", id).put("status", "pending").toString())
        note = if (r.ok) "Заявка отправлена" else if (r.code == 409) "Заявка уже есть" else failText(r)
        loadFriends(store)
    }

    suspend fun accept(id: String, store: Store) {
        val r = call("PATCH", "/rest/v1/friendships?user_id=eq.$id&friend_id=eq.$uid", JSONObject().put("status", "accepted").toString())
        note = if (r.ok) "Теперь вы друзья" else failText(r)
        loadFriends(store)
    }

    suspend fun removeFriend(id: String, store: Store) {
        val r = call("DELETE", "/rest/v1/friendships?or=(and(user_id.eq.$uid,friend_id.eq.$id),and(user_id.eq.$id,friend_id.eq.$uid))")
        note = if (r.ok) "Готово" else failText(r)
        loadFriends(store)
    }
}
