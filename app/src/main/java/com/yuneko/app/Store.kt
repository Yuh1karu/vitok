package com.yuneko.app

import android.content.Context
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import org.json.JSONArray
import org.json.JSONObject
import java.text.SimpleDateFormat
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneId
import java.util.Calendar
import kotlin.math.abs
import kotlin.math.max
import kotlin.math.min
import kotlin.math.roundToInt
import java.util.Locale
import java.util.UUID
import kotlin.random.Random

fun dayKey(offset: Int = 0): String {
    val c = Calendar.getInstance()
    c.add(Calendar.DAY_OF_YEAR, offset)
    return SimpleDateFormat("yyyy-MM-dd", Locale.US).format(c.time)
}

private fun JSONObject.strSet(key: String): Set<String>? =
    optJSONArray(key)?.let { a -> List(a.length()) { a.getString(it) }.toSet() }

private fun JSONObject.intMap(key: String): Map<String, Int> =
    optJSONObject(key)?.let { m -> m.keys().asSequence().associateWith { m.optInt(it, 0) } } ?: emptyMap()

/** Всё состояние приложения. Любое изменение сразу сохраняется в SharedPreferences. */
class Night(val s: Long, val e: Long)

/** Дуэль: кто наберёт больше минут фокуса за срок. st: on, won, lost, draw, void. */
data class Duel(
    val id: String, val uid: String, val name: String, val t0: String, val len: Int,
    val st: String = "on", val inc: Boolean = false, val my: Int = 0, val th: Int = 0, val rw: Int = 0,
)

class Store(ctx: Context) {
    private val app: Context = ctx.applicationContext
    private val prefs = ctx.getSharedPreferences("yuneko", Context.MODE_PRIVATE)

    var habits by mutableStateOf(listOf<Habit>())
    var checks by mutableStateOf(mapOf<String, Set<String>>())   // дата -> id выполненных привычек
    var lessonsDone by mutableStateOf(setOf<String>())
    var sparks by mutableStateOf(0)
    var notes by mutableStateOf(mapOf<String, String>())
    var marks by mutableStateOf(setOf<String>())
    var passed by mutableStateOf(setOf<String>())      // "py#0" = часть 1 курса py сдана
    var focusMinutes by mutableStateOf(0)
    var weak by mutableStateOf(setOf<String>())        // id уроков, по которым были ошибки
    var finals by mutableStateOf(setOf<String>())      // id курсов с сданной итоговой аттестацией

    // ---- v4: достижения и магазин. sparks теперь баланс (заработано минус потрачено) ----
    var earned by mutableStateOf(0)                    // искр заработано за всё время
    var okDays by mutableStateOf(setOf<String>())      // дни, когда были выполнены все привычки
    var frozen by mutableStateOf(setOf<String>())      // дни, спасённые заморозкой
    var freezes by mutableStateOf(0)                   // заморозок в запасе (максимум 3)
    var boostUntil by mutableStateOf(0L)               // до какого момента (мс) действует ускоритель
    var titles by mutableStateOf(setOf<String>())      // купленные титулы
    var title by mutableStateOf("")                    // надетый титул ("" = нет)
    var shopN by mutableStateOf(0)                     // покупок всего
    var ach by mutableStateOf(mapOf<String, Long>())   // id достижения -> время получения
    var col by mutableStateOf(mapOf<String, Int>())    // "d:cup" -> сколько выпало
    var colShow by mutableStateOf(listOf<String>())    // витрина профиля (до 3)
    var colDay by mutableStateOf("")
    var colN by mutableStateOf(0)                      // выпадений за colDay
    var focusDays by mutableStateOf(mapOf<String, Int>())  // дата -> минут фокуса
    var toastMsg by mutableStateOf<String?>(null)      // короткое сообщение для Snackbar
    var friendsN by mutableStateOf(0)                  // друзей в облаке (для достижений)

    // ---- v5: мини-проекты, сон ----
    var mpChecks by mutableStateOf(mapOf<String, Set<Int>>())   // id проекта -> отмеченные пункты проверки
    var mpDone by mutableStateOf(setOf<String>())
    var nights by mutableStateOf(listOf<Night>())               // от старых к новым, максимум 120
    var sleepNow by mutableStateOf(0L)                          // когда лёг (0 = не спит)
    var sleepBonus by mutableStateOf(setOf<String>())           // дни, за которые уже выдана награда за сон

    // ---- v7: дуэли и сезоны ----
    var chal by mutableStateOf(listOf<Duel>())                  // дуэли, до 12
    var seasonN by mutableStateOf(0)                            // полученных наград сезона
    var seasonBest by mutableStateOf(0)                         // лучшее место (0 = нет)

    // ---- v9: премиум (источник правды — profiles.premium_until на сервере, здесь кеш) ----
    var premiumUntil by mutableStateOf(0L)

    // ---- v11: тема (цвета бесплатны в пределах набора, остальное только с премиумом) ----
    var themeAccent by mutableStateOf(0L)        // ARGB, 0 = по умолчанию
    var themeAmoled by mutableStateOf(false)     // чисто чёрный фон
    var themeFont by mutableStateOf("")          // "", serif, mono, cursive

    init { load(); applyFreeze() }

    fun say(msg: String) {
        val cur = toastMsg
        toastMsg = if (cur == null) msg else cur + "\n" + msg
    }

    private fun load() {
        val raw = prefs.getString("state", null)
        if (raw == null) {
            habits = listOf(
                Habit(UUID.randomUUID().toString(), "Стакан воды"),
                Habit(UUID.randomUUID().toString(), "Зарядка"),
                Habit(UUID.randomUUID().toString(), "Читать 15 минут"),
            )
            earned = 0
            persist()
            return
        }
        applyJson(JSONObject(raw))
    }

    /** Применяет сохранённое состояние (из SharedPreferences или из облака). */
    private fun applyJson(o: JSONObject) {
        habits = o.getJSONArray("habits").let { a ->
            List(a.length()) {
                val h = a.getJSONObject(it)
                Habit(h.getString("id"), h.getString("name"), h.optString("remind", ""))
            }
        }
        checks = o.getJSONObject("checks").let { c ->
            c.keys().asSequence().associateWith { k ->
                c.getJSONArray(k).let { a -> List(a.length()) { a.getString(it) }.toSet() }
            }
        }
        lessonsDone = o.getJSONArray("done").let { a -> List(a.length()) { a.getString(it) }.toSet() }
        sparks = o.optInt("sparks", 0)
        notes = o.getJSONObject("notes").let { n -> n.keys().asSequence().associateWith { n.getString(it) } }
        marks = o.getJSONArray("marks").let { a -> List(a.length()) { a.getString(it) }.toSet() }
        passed = o.optJSONArray("passed")?.let { a -> List(a.length()) { a.getString(it) }.toSet() } ?: emptySet()
        focusMinutes = o.optInt("focus", 0)
        weak = o.optJSONArray("weak")?.let { a -> List(a.length()) { a.getString(it) }.toSet() } ?: emptySet()
        finals = o.optJSONArray("finals")?.let { a -> List(a.length()) { a.getString(it) }.toSet() } ?: emptySet()
        // v4 (в сохранениях v3 этих полей нет). В v3 искры только копились, поэтому earned = sparks.
        earned = o.optInt("earned", sparks)
        okDays = o.strSet("okDays") ?: checks.keys.filter { dayOk(it) }.toSet()
        frozen = o.strSet("frozen") ?: emptySet()
        freezes = o.optInt("freezes", 0)
        boostUntil = o.optLong("boost", 0L)
        titles = o.strSet("titles") ?: emptySet()
        title = o.optString("title", "")
        shopN = o.optInt("shopN", 0)
        ach = o.optJSONObject("ach")?.let { m -> m.keys().asSequence().associateWith { m.optLong(it, 0L) } } ?: emptyMap()
        col = o.intMap("col")
        colShow = o.optJSONArray("colShow")?.let { a -> List(a.length()) { a.getString(it) } } ?: emptyList()
        colDay = o.optString("colDay", "")
        colN = o.optInt("colN", 0)
        focusDays = o.intMap("focusDays")
        friendsN = o.optInt("frN", 0)
        mpChecks = o.optJSONObject("mpc")?.let { m ->
            m.keys().asSequence().associateWith { k ->
                m.optJSONArray(k)?.let { a -> List(a.length()) { a.getInt(it) }.toSet() } ?: emptySet()
            }
        } ?: emptyMap()
        mpDone = o.strSet("mpd") ?: emptySet()
        nights = o.optJSONArray("nights")?.let { a ->
            List(a.length()) { Night(a.getJSONArray(it).getLong(0), a.getJSONArray(it).getLong(1)) }
        } ?: emptyList()
        sleepNow = o.optLong("sleepNow", 0L)
        sleepBonus = o.strSet("sleepBonus") ?: emptySet()
        chal = o.optJSONArray("chal")?.let { a ->
            List(a.length()) {
                val d = a.getJSONObject(it)
                Duel(
                    d.getString("id"), d.getString("uid"), d.optString("n", ""), d.getString("t0"), d.optInt("len", 3),
                    d.optString("st", "on"), d.optBoolean("inc", false), d.optInt("my", 0), d.optInt("th", 0), d.optInt("rw", 0),
                )
            }
        } ?: emptyList()
        seasonN = o.optInt("seasonN", 0)
        seasonBest = o.optInt("seasonBest", 0)
        premiumUntil = o.optLong("premUntil", 0L)
        themeAccent = o.optLong("thAcc", 0L)
        themeAmoled = o.optBoolean("thAmo", false)
        themeFont = o.optString("thFont", "")
        // достижения, которые уже заслужены прогрессом v3, выдаём одним сообщением
        checkAch(quiet = true)
        persist()
    }

    private fun save() {
        checkAch()
        persist()
    }

    private fun persist() {
        prefs.edit().putString("state", exportJson().toString()).apply()
        try {
            val st = streak()
            YunekoWidget.publish(
                app, st, sparks, focusDays[dayKey()] ?: 0,
                habits.count { isChecked(it.id) }, habits.size, petFor(st).emoji,
            )
        } catch (e: Exception) {
            // виджет не критичен
        }
    }

    fun exportJson(): JSONObject {
        val o = JSONObject()
        o.put("habits", JSONArray().also { a -> habits.forEach { a.put(JSONObject().put("id", it.id).put("name", it.name).put("remind", it.remind)) } })
        o.put("checks", JSONObject().also { c -> checks.forEach { (k, v) -> c.put(k, JSONArray(v.toList())) } })
        o.put("done", JSONArray(lessonsDone.toList()))
        o.put("sparks", sparks)
        o.put("notes", JSONObject().also { n -> notes.forEach { (k, v) -> n.put(k, v) } })
        o.put("marks", JSONArray(marks.toList()))
        o.put("passed", JSONArray(passed.toList()))
        o.put("focus", focusMinutes)
        o.put("weak", JSONArray(weak.toList()))
        o.put("finals", JSONArray(finals.toList()))
        o.put("earned", earned)
        o.put("okDays", JSONArray(okDays.toList()))
        o.put("frozen", JSONArray(frozen.toList()))
        o.put("freezes", freezes)
        o.put("boost", boostUntil)
        o.put("titles", JSONArray(titles.toList()))
        o.put("title", title)
        o.put("shopN", shopN)
        o.put("ach", JSONObject().also { m -> ach.forEach { (k, v) -> m.put(k, v) } })
        o.put("col", JSONObject().also { m -> col.forEach { (k, v) -> m.put(k, v) } })
        o.put("colShow", JSONArray(colShow))
        o.put("colDay", colDay)
        o.put("colN", colN)
        o.put("focusDays", JSONObject().also { m -> focusDays.forEach { (k, v) -> m.put(k, v) } })
        o.put("spent", earned - sparks)   // нужно серверной защите (vitok_data_guard)
        o.put("frN", friendsN)
        o.put("mpc", JSONObject().also { m -> mpChecks.forEach { (k, v) -> m.put(k, JSONArray(v.toList())) } })
        o.put("mpd", JSONArray(mpDone.toList()))
        o.put("nights", JSONArray().also { a -> nights.forEach { a.put(JSONArray().put(it.s).put(it.e)) } })
        o.put("sleepNow", sleepNow)
        o.put("sleepBonus", JSONArray(sleepBonus.toList()))
        o.put("chal", JSONArray().also { a ->
            chal.forEach {
                a.put(
                    JSONObject().put("id", it.id).put("uid", it.uid).put("n", it.name).put("t0", it.t0).put("len", it.len)
                        .put("st", it.st).put("inc", it.inc).put("my", it.my).put("th", it.th).put("rw", it.rw),
                )
            }
        })
        o.put("seasonN", seasonN)
        o.put("seasonBest", seasonBest)
        o.put("premUntil", premiumUntil)
        o.put("thAcc", themeAccent)
        o.put("thAmo", themeAmoled)
        o.put("thFont", themeFont)
        return o
    }

    // ---- привычки ----
    fun addHabit(name: String) {
        val n = name.trim()
        if (n.isEmpty()) return
        if (habits.size >= FREE_HABITS && !isPremium()) {
            say("Бесплатно можно до $FREE_HABITS привычек. Премиум (в Профиле) снимает ограничение")
            return
        }
        habits = habits + Habit(UUID.randomUUID().toString(), n)
        syncToday()
        save()
    }

    fun removeHabit(id: String) {
        habits = habits.filterNot { it.id == id }
        syncToday()
        save()
        Reminders.rescheduleAll(app)
    }

    /** Время напоминания привычки в формате HH:mm, пустая строка снимает напоминание. */
    fun setRemind(id: String, hm: String) {
        habits = habits.map { if (it.id == id) it.copy(remind = hm) else it }
        save()
        Reminders.rescheduleAll(app)
    }

    fun isChecked(id: String, day: String = dayKey()) = checks[day]?.contains(id) == true

    fun toggle(id: String) {
        val day = dayKey()
        val cur = checks[day] ?: emptySet()
        checks = checks + (day to if (id in cur) cur - id else cur + id)
        syncToday()
        save()
    }

    private fun dayOk(day: String): Boolean =
        habits.isNotEmpty() && habits.all { isChecked(it.id, day) }

    /** Запоминаем, что сегодня все привычки выполнены (или нет), чтобы история не зависела от правок списка привычек. */
    private fun syncToday() {
        val t = dayKey()
        okDays = if (dayOk(t)) okDays + t else okDays - t
    }

    private fun good(day: String) = dayOk(day) || day in okDays || day in frozen

    /** Серия дней подряд, когда выполнены все привычки. Сегодняшний день не обрывает серию. День под заморозкой серию держит, но не растит. */
    fun streak(): Int {
        var off = if (good(dayKey(0))) 0 else -1
        var n = 0
        while (good(dayKey(off))) {
            if (dayKey(off) !in frozen) n++
            off--
        }
        return n
    }

    /** Лучшая серия за всё время. */
    fun bestStreak(): Int {
        val days = (okDays + frozen)
            .map { LocalDate.parse(it).toEpochDay() to (it in frozen && it !in okDays) }
            .sortedBy { it.first }
        var best = 0
        var run = 0
        var prev = -1000L
        for ((d, fz) in days) {
            if (d - prev != 1L) run = 0
            if (!fz) run++
            best = maxOf(best, run)
            prev = d
        }
        return maxOf(best, streak())
    }

    /** Если вчера пропущен, а позавчера всё выполнено, заморозка спасает серию. */
    fun applyFreeze() {
        if (freezes <= 0) return
        val y = dayKey(-1)
        if (good(y) || !good(dayKey(-2))) return
        frozen = frozen + y
        freezes--
        say("❄️ Заморозка сохранила твою серию")
        save()
    }

    // ---- уроки ----
    fun completeLesson(l: Lesson) {
        if (l.id in lessonsDone) return
        lessonsDone = lessonsDone + l.id
        earn(l.reward)
        save()
    }

    fun setNote(id: String, text: String) {
        notes = notes + (id to text)
        save()
    }

    fun toggleMark(id: String) {
        marks = if (id in marks) marks - id else marks + id
        save()
    }

    // ---- проверки знаний ----
    fun isPassed(courseId: String, part: Int) = "$courseId#$part" in passed

    fun passCheck(courseId: String, part: Int, bonus: Int) {
        val k = "$courseId#$part"
        if (k in passed) return
        passed = passed + k
        earn(bonus)
        save()
    }

    // ---- повторение ошибок и аттестация ----
    /** Ошибка кладёт тему в список повторения, верный ответ убирает (+1 искра за исправленную тему). */
    fun answered(id: String, right: Boolean) {
        if (right) {
            if (id in weak) { weak = weak - id; earn(1); save() }
        } else if (id !in weak) {
            weak = weak + id
            save()
        }
    }

    fun passFinal(courseId: String, bonus: Int) {
        if (courseId in finals) return
        finals = finals + courseId
        earn(bonus)
        save()
    }

    // ---- фокус ----
    fun addFocus(minutes: Int) {
        focusMinutes += minutes
        val k = dayKey()
        focusDays = focusDays + (k to ((focusDays[k] ?: 0) + minutes))
        earn(minutes / 5)
        colDrop(minutes)
        save()
    }

    // ---- искры, ускоритель, магазин ----
    fun isPremium(): Boolean = premiumUntil > System.currentTimeMillis()

    /** Цвет акцента с учётом премиума: платный цвет без премиума не действует. */
    fun accentNow(): Long =
        if (themeAccent == 0L) ACCENT_DEFAULT
        else if (FREE_ACCENTS.any { it.second == themeAccent } || isPremium()) themeAccent
        else ACCENT_DEFAULT

    fun fontNow(): String = if (themeFont.isNotEmpty() && isPremium()) themeFont else ""

    fun setAccent(c: Long) {
        if (FREE_ACCENTS.none { it.second == c } && !isPremium()) { say("Этот цвет только для премиума (Профиль)"); return }
        themeAccent = c
        save()
    }

    fun setAmoled(v: Boolean) { themeAmoled = v; save() }

    fun setFont(f: String) {
        if (f.isNotEmpty() && !isPremium()) { say("Этот шрифт только для премиума (Профиль)"); return }
        themeFont = f
        save()
    }

    fun setPremium(ms: Long) {
        if (ms == premiumUntil) return
        premiumUntil = ms
        save()
    }

    /** Покупка премиума за искры уже подтверждена сервером: списываем и здесь. */
    fun premiumBought(price: Int) {
        sparks = max(0, sparks - price)
        save()
    }

    /** Множитель искр: премиум даёт x2, ускоритель добавляет ещё +1 (как PRM в оригинале). */
    fun mult(): Int = (if (isPremium()) 2 else 1) + (if (boostUntil > System.currentTimeMillis()) 1 else 0)

    private fun earn(n: Int) {
        val v = n * mult()
        sparks += v
        earned += v
    }

    fun buy(id: String) {
        val price = priceOf(id)
        if (price <= 0) return
        val now = System.currentTimeMillis()
        if (id == "frz" && freezes >= 3) { say("Максимум 3 заморозки"); return }
        if (id == "boost" && boostUntil > now + 3 * DAY_MS - 60_000L) { say("Уже максимум, 3 суток"); return }
        if (id.startsWith("t_") && id.substring(2) in titles) return
        if (sparks < price) { say("Не хватает искр"); return }
        sparks -= price
        if (id == "frz") {
            freezes++
        } else if (id == "boost") {
            boostUntil = minOf(maxOf(boostUntil, now) + DAY_MS, now + 3 * DAY_MS)
        } else {
            val t = id.substring(2)
            titles = titles + t
            title = t
        }
        shopN++
        say("Куплено")
        save()
        applyFreeze()
    }

    // ---- облако ----
    fun setFriends(n: Int) {
        if (n == friendsN) return
        friendsN = n
        save()
    }

    /** Подарок от админа: искры без множителя. */
    fun gift(n: Int) {
        if (n <= 0) return
        sparks += n
        earned += n
        say("🎁 Подарок: +$n ✨")
        save()
    }

    /** Минуты фокуса за последние 7 дней, от старых к сегодняшнему. */
    fun weekMinutes(): List<Int> = (6 downTo 0).map { focusDays[dayKey(-it)] ?: 0 }

    /** Сводка, которую видят друзья. Поле spark не отправляем: сервер сверяет его с профилем main из веб-версии. */
    fun myStats(): JSONObject {
        val o = JSONObject()
        o.put("v", 1)
        o.put("streak", streak())
        o.put("wk", JSONArray(weekMinutes()))
        o.put("ach", JSONArray(ach.keys.toList()))
        o.put("ac", ach.size)
        o.put("lessons", lessonsDone.size)
        o.put("habits", habits.size)
        o.put("ti", titleText(title))
        o.put("cs", JSONArray(showcase()))
        o.put("cn", ITEMS.count { owns(it.id) > 0 })
        o.put("spark", sparks)
        o.put("du", JSONArray().also { a ->
            chal.filter { it.st == "on" && !it.inc }.forEach { a.put(JSONObject().put("u", it.uid).put("t", it.t0).put("l", it.len)) }
        })
        o.put("ts", System.currentTimeMillis())
        return o
    }

    fun importJson(o: JSONObject) {
        applyJson(o)
        Reminders.rescheduleAll(app)
    }

    // ---- мини-проекты ----
    fun mpToggle(id: String, j: Int) {
        val cur = mpChecks[id] ?: emptySet()
        mpChecks = mpChecks + (id to (if (j in cur) cur - j else cur + j))
        save()
    }

    fun mpFinish(p: MiniProject) {
        val c = mpChecks[p.id] ?: emptySet()
        if (p.checks.indices.any { it !in c }) { say("Сначала отметь все пункты проверки"); return }
        mpDone = mpDone + p.id
        say("Проект готов! 🎉")
        save()
    }

    // ---- сон (формулы из оригинала: durPts, score, sleepReward, sleepStreak) ----
    fun isNight(n: Night) = n.e - n.s >= 10_800_000L
    fun slpMs(n: Night) = max(0L, n.e - n.s)

    private fun durPts(h: Double): Double = when {
        h < 3 -> 0.0
        h < 6 -> (h - 3) / 3 * 35
        h < 7.5 -> 35 + (h - 6) / 1.5 * 21
        h < 8 -> 56 + (h - 7.5) / 0.5 * 14
        h <= 9.5 -> 70.0
        else -> max(40.0, 70 - (h - 9.5) * 20)
    }

    private fun bedMin(ts: Long): Int {
        val c = Calendar.getInstance().also { it.timeInMillis = ts }
        val m = c.get(Calendar.HOUR_OF_DAY) * 60 + c.get(Calendar.MINUTE)
        return if (m < 720) m + 1440 else m
    }

    /** Оценка ночи 0..100: длительность (до 70) и ровность времени отхода ко сну (до 30). */
    fun score(n: Night, prev0: List<Night>): Int {
        val prev = prev0.filter { isNight(it) }
        val a = durPts(slpMs(n) / 3_600_000.0)
        var r = if (isNight(n)) 30.0 else 0.0
        if (prev.isNotEmpty() && isNight(n)) {
            val av = prev.sumOf { bedMin(it.s) } / prev.size.toDouble()
            r = 30 * max(0.0, 1 - abs(bedMin(n.s) - av) / 120)
        }
        return (a + r).roundToInt()
    }

    fun scoreAt(i: Int): Int = score(nights[i], nights.subList(max(0, i - 7), i))

    fun sleepReward(ms: Long, v: Int): Int {
        val h = ms / 3_600_000.0
        val b = if (h >= 8) 30 else if (h >= 7) 25 else if (h >= 6) 15 else 0
        return if (b == 0) 0 else b + (if (v >= 80) 15 else if (v >= 60) 5 else 0)
    }

    /** Лучшая серия ночей подряд по 7,5 часа и больше (по дню пробуждения). */
    fun sleepBest(): Int {
        val m = HashMap<Long, Long>()
        for (q in nights) {
            if (!isNight(q)) continue
            val c = Calendar.getInstance().also { it.timeInMillis = q.e }
            val k = LocalDate.of(c.get(Calendar.YEAR), c.get(Calendar.MONTH) + 1, c.get(Calendar.DAY_OF_MONTH)).toEpochDay()
            m[k] = max(m[k] ?: 0L, slpMs(q))
        }
        var best = 0
        var run = 0
        var pk = -9L
        for (k in m.keys.sorted()) {
            if ((m[k] ?: 0L) >= 27_000_000L) {
                run = if (k - pk == 1L && run > 0) run + 1 else 1
                pk = k
            } else {
                run = 0
                pk = -9L
            }
            best = max(best, run)
        }
        return best
    }

    // ---- дуэли (логика оригинала: duelState, duelSync, duelSettle) ----
    private fun dateOf(k: String): LocalDate {
        val p = k.split("-")
        return LocalDate.of(p[0].toInt(), p[1].toInt(), p[2].toInt())
    }

    private fun dateOfTs(ts: Long): LocalDate = Instant.ofEpochMilli(ts).atZone(ZoneId.systemDefault()).toLocalDate()

    fun duelDays(d: Duel): List<String> = (0 until d.len).map { dateOf(d.t0).plusDays(it.toLong()).toString() }

    fun myMinOn(k: String): Int = focusDays[k] ?: 0

    /** Минуты друга за день k по его сводке: wk[i] относится к дню ts минус (6 - i). */
    fun frMinOn(p: Person, k: String): Int {
        val base = dateOfTs(if (p.ts > 0) p.ts else System.currentTimeMillis())
        val target = dateOf(k)
        for (i in 0 until 7) if (base.minusDays((6 - i).toLong()) == target) return p.wk.getOrElse(i) { 0 }
        return 0
    }

    fun duelStart(p: Person, len: Int): String? {
        if (!p.hasStats) return "Друг скрыл прогресс"
        if (chal.count { it.st == "on" } >= 3) return "Можно не больше 3 дуэлей сразу"
        if (chal.any { it.uid == p.id && it.st == "on" }) return "С этим другом уже идёт дуэль"
        val d = Duel(System.currentTimeMillis().toString(), p.id, p.shown, dayKey(), len)
        chal = (listOf(d) + chal).take(12)
        say("⚔️ Дуэль началась, друг увидит её у себя")
        save()
        return null
    }

    fun duelRemove(id: String) {
        chal = chal.filter { it.id != id || it.st == "on" }
        save()
    }

    /** Входящие вызовы: друг пишет их в свою сводку (поле du), мы подхватываем те, что нацелены на нас. */
    fun duelSync(myUid: String, friends: List<Person>) {
        var changed = false
        val today = dayKey()
        for (p in friends) {
            for (x in p.du) {
                if (x.first != myUid || x.third !in 1..14) continue
                if (!Regex("^\\d{4}-\\d{1,2}-\\d{1,2}$").matches(x.second)) continue
                val cid = "in" + p.id.take(8) + x.second
                if (chal.any { it.id == cid } || chal.any { it.uid == p.id && it.st == "on" } || chal.count { it.st == "on" } >= 3) continue
                val d = Duel(cid, p.id, p.shown, x.second, x.third, inc = true)
                if (today !in duelDays(d).map { k -> dateOf(k).toString() }) continue
                chal = (listOf(d) + chal).take(12)
                say("⚔️ " + p.shown + " вызвал(а) тебя на дуэль")
                changed = true
            }
        }
        if (changed) save()
    }

    /** Подводит итоги закончившихся дуэлей. Победа: +40 искр (+80 за 7 дней), ничья +15, минимум 30 минут. */
    fun duelSettle(friends: List<Person>) {
        var changed = false
        val today = LocalDate.now().toEpochDay()
        chal = chal.map { c ->
            if (c.st != "on") return@map c
            val ks = duelDays(c)
            val end = dateOf(ks.last()).toEpochDay()
            if (today <= end) return@map c
            val f = friends.firstOrNull { it.id == c.uid }?.takeIf { it.hasStats }
            val fresh = f != null && f.ts > 0 && dateOfTs(f.ts).toEpochDay() > end
            if (!fresh && today < end + 3) return@map c
            val my = ks.sumOf { myMinOn(it) }
            val th = if (f != null) ks.sumOf { frMinOn(f, it) } else 0
            var res = "lost"
            var rw = 0
            if (f == null) {
                res = "void"
            } else if (my > th && my >= 30) {
                res = "won"; rw = if (c.len >= 7) 80 else 40
            } else if (my == th && my >= 30) {
                res = "draw"; rw = 15
            } else if (my >= 30) {
                rw = 5
            }
            if (rw > 0) { sparks += rw; earned += rw }
            changed = true
            say(
                when (res) {
                    "won" -> "⚔️ Победа над ${c.name}: $my против $th мин, +$rw ✨"
                    "draw" -> "⚔️ Ничья с ${c.name}, +$rw ✨"
                    "lost" -> "⚔️ Дуэль проиграна: $my против $th мин" + if (rw > 0) ", +$rw ✨" else ""
                    else -> "⚔️ Дуэль не засчитана"
                },
            )
            c.copy(st = res, my = my, th = th, rw = rw)
        }
        if (changed) save()
    }

    // ---- сезоны ----
    fun seasonClaimed(place: Int) {
        seasonN++
        if (place > 0) seasonBest = if (seasonBest == 0) place else min(seasonBest, place)
        save()
    }

    /** Кнопка «Лёг спать» / «Проснулся». */
    fun sleepToggle() {
        val now = System.currentTimeMillis()
        if (sleepNow == 0L) {
            sleepNow = now
            say("Спокойной ночи")
            save()
            return
        }
        val n = Night(sleepNow, now)
        sleepNow = 0L
        if (n.e - n.s < 1_200_000L) {
            say("Меньше 20 минут, не записал")
            save()
            return
        }
        nights = (nights + n).takeLast(120)
        val k = dayKey()
        var g = 0
        if (k !in sleepBonus && isNight(n)) {
            g = sleepReward(slpMs(n), scoreAt(nights.size - 1))
            if (g > 0) { sleepBonus = sleepBonus + k; earn(g) }
        }
        say("Записал: " + hm(slpMs(n)) + if (g > 0) ", +${g * mult()} ✨" else "")
        save()
    }

    /** Ручная запись ночи. Возвращает текст ошибки или null. */
    fun sleepAdd(bedH: Int, bedM: Int, wakeH: Int, wakeM: Int): String? {
        val e = Calendar.getInstance().also { it.set(Calendar.HOUR_OF_DAY, wakeH); it.set(Calendar.MINUTE, wakeM); it.set(Calendar.SECOND, 0); it.set(Calendar.MILLISECOND, 0) }
        if (e.timeInMillis > System.currentTimeMillis()) e.add(Calendar.DAY_OF_YEAR, -1)
        val s = Calendar.getInstance().also { it.timeInMillis = e.timeInMillis; it.set(Calendar.HOUR_OF_DAY, bedH); it.set(Calendar.MINUTE, bedM) }
        if (s.timeInMillis >= e.timeInMillis) s.add(Calendar.DAY_OF_YEAR, -1)
        val d = e.timeInMillis - s.timeInMillis
        if (d > 57_600_000L || d < 1_200_000L) return "Проверь время: сон от 20 минут до 16 часов"
        if (nights.any { s.timeInMillis < it.e && e.timeInMillis > it.s }) return "Эта ночь пересекается с уже записанной"
        nights = (nights + Night(s.timeInMillis, e.timeInMillis)).sortedBy { it.e }.takeLast(120)
        say("Записал: " + hm(d))
        save()
        return null
    }

    fun sleepRemove(e: Long) {
        nights = nights.filterNot { it.e == e }
        save()
    }

    fun hm(ms: Long): String {
        val m = max(0L, ms / 60_000L)
        return "${m / 60} ч ${m % 60} м"
    }

    fun wearTitle(id: String) {
        if (id.isNotEmpty() && id !in titles) return
        title = id
        save()
    }

    // ---- достижения ----
    fun achValue(id: String): Int = when (id) {
        "first", "a10", "a30", "a100" -> okDays.size
        "s3", "s7", "s14", "s30", "s100", "s365" -> bestStreak()
        "f1", "f10", "f50", "f100", "f500", "f1000" -> focusMinutes
        "l10", "l50", "l100" -> lessonsDone.size
        "e500", "e5000", "e25000" -> earned
        "sh1", "sh5" -> shopN
        "fr1", "fr5" -> friendsN
        "sl1", "sl7", "sl30", "sl100" -> nights.count { isNight(it) }
        "sg5" -> nights.indices.count { isNight(nights[it]) && scoreAt(it) >= 80 }
        "sg8" -> nights.count { isNight(it) && slpMs(it) >= 8 * 3_600_000L }
        "sg3", "sg7" -> sleepBest()
        "d1", "d5" -> chal.count { it.st == "won" }
        "se1" -> seasonN
        "se3" -> if (seasonBest in 1..3) 1 else 0
        "sew" -> if (seasonBest == 1) 1 else 0
        "m240", "m480" -> focusDays.values.maxOrNull() ?: 0
        else -> 0
    }

    /** Выдаёт заслуженные достижения (награда не умножается ускорителем). Возвращает, сколько выдано. */
    private fun checkAch(quiet: Boolean = false): Int {
        var n = 0
        var again = true
        while (again) {
            again = false
            for (a in ACH) {
                if (a.id in ach || achValue(a.id) < a.goal) continue
                ach = ach + (a.id to System.currentTimeMillis())
                if (a.reward > 0) { sparks += a.reward; earned += a.reward }
                n++
                again = true
                if (!quiet) say("🏆 " + a.name + (if (a.reward > 0) ", +" + a.reward + " ✨" else ""))
            }
        }
        if (quiet && n > 0) say("🏆 Получено достижений: $n")
        return n
    }

    // ---- коллекция ----
    fun owns(id: String): Int =
        if (id.startsWith("b:")) (if (id.substring(2) in ach) 1 else 0) else (col[id] ?: 0)

    fun showcase(): List<String> = colShow.filter { owns(it) > 0 }.take(3)

    fun toggleShow(id: String) {
        if (owns(id) == 0) {
            say(if (id.startsWith("b:")) "Этот значок выдаётся за достижение" else "Выпадает за таймер фокуса от 10 минут")
            return
        }
        if (id in colShow) {
            colShow = colShow - id
        } else {
            if (colShow.size >= 3) { say("В витрине максимум 3 предмета"); return }
            colShow = colShow + id
        }
        save()
    }

    /** Предмет за таймер от 10 минут: до 3 в день, шанс 75% (от 20 минут 100%), редкость зависит от длины таймера. */
    private fun colDrop(minutes: Int) {
        if (minutes < 10) return
        val k = dayKey()
        if (colDay != k) { colDay = k; colN = 0 }
        if (colN >= 3) return
        if (Random.nextDouble() > (if (minutes >= 20) 1.0 else 0.75)) return
        val w = when {
            minutes >= 90 -> listOf(5.0, 15.0, 30.0, 50.0)
            minutes >= 45 -> listOf(2.0, 10.0, 26.0, 62.0)
            else -> listOf(0.5, 6.5, 21.0, 72.0)
        }
        val kinds = listOf('l', 'e', 'r', 'c')
        var x = Random.nextDouble() * 100.0
        var rarity = 'c'
        for (i in 0 until 4) {
            if (x < w[i]) { rarity = kinds[i]; break }
            x -= w[i]
        }
        val pool = ITEMS.filter { it.rarity == rarity && it.id.startsWith("d:") }
        if (pool.isEmpty()) return
        val item = pool[Random.nextInt(pool.size)]
        col = col + (item.id to ((col[item.id] ?: 0) + 1))
        colN++
        say("🎴 Выпал предмет: " + item.emoji + " " + item.name + " (" + (RARITY_NAME[rarity] ?: "").lowercase() + ")")
    }

    fun reset() {
        prefs.edit().clear().apply()
        habits = emptyList(); checks = emptyMap(); lessonsDone = emptySet()
        sparks = 0; notes = emptyMap(); marks = emptySet(); passed = emptySet(); focusMinutes = 0; weak = emptySet(); finals = emptySet()
        earned = 0; okDays = emptySet(); frozen = emptySet(); freezes = 0; boostUntil = 0L
        titles = emptySet(); title = ""; shopN = 0; ach = emptyMap(); col = emptyMap(); colShow = emptyList()
        colDay = ""; colN = 0; focusDays = emptyMap(); toastMsg = null; friendsN = 0; premiumUntil = 0L; themeAccent = 0L; themeAmoled = false; themeFont = ""
        mpChecks = emptyMap(); mpDone = emptySet(); nights = emptyList(); sleepNow = 0L; sleepBonus = emptySet()
        chal = emptyList(); seasonN = 0; seasonBest = 0
        load()
        Reminders.rescheduleAll(app)
    }
}
