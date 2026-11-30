package com.yuneko.app

import android.os.Bundle
import android.Manifest
import android.app.TimePickerDialog
import android.os.Build
import androidx.activity.ComponentActivity
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contracts.ActivityResultContracts
import androidx.compose.ui.platform.LocalContext
import androidx.activity.compose.BackHandler
import androidx.activity.compose.setContent
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.Checkbox
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.NavigationBar
import androidx.compose.material3.NavigationBarItem
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.darkColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.material3.LocalTextStyle
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.ui.text.TextStyle
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch

// Цвета темы лежат в состоянии: меняются в «Тема и стиль» (см. Theme.kt, ThemeUi.kt)
var Bg by mutableStateOf(Color(0xFF0D1412))
var Accent by mutableStateOf(Color(ACCENT_DEFAULT))
var Surf by mutableStateOf(Color(0xFF16201D))
val Good = Color(0xFF4FE3B5)
val Bad = Color(0xFFFF8FB0)

class MainActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        val store = Store(applicationContext)
        val courses = loadCourses(applicationContext)
        val cloud = Cloud(applicationContext)
        val py = PyRunner(applicationContext)
        val upd = Updater(applicationContext)
        Reminders.ensureChannel(applicationContext)
        Reminders.rescheduleAll(applicationContext)
        setContent {
            val acc = Color(store.accentNow())
            val amo = store.themeAmoled
            SideEffect {
                Accent = acc
                Bg = if (amo) Color.Black else Color(0xFF0D1412)
                Surf = if (amo) Color(0xFF0E0E0E) else Color(0xFF16201D)
            }
            val ff = when (store.fontNow()) {
                "serif" -> FontFamily.Serif
                "mono" -> FontFamily.Monospace
                "cursive" -> FontFamily.Cursive
                else -> FontFamily.Default
            }
            MaterialTheme(colorScheme = schemeOf(acc, amo)) {
                CompositionLocalProvider(LocalTextStyle provides LocalTextStyle.current.merge(TextStyle(fontFamily = ff))) {
                    App(store, courses, cloud, py, upd)
                }
            }
        }
    }
}

sealed interface Dest
data class LessonDest(val lesson: Lesson) : Dest
data class CheckDest(val course: Course, val part: Int) : Dest
data class FinalDest(val course: Course) : Dest
object TrainDest : Dest
object ShopDest : Dest
object AchDest : Dest
object ColDest : Dest
object ProjectsDest : Dest
object GlossDest : Dest
object SleepDest : Dest
object ThemeDest : Dest

@Composable
fun App(store: Store, courses: List<Course>, cloud: Cloud, py: PyRunner, upd: Updater) {
    var tab by remember { mutableStateOf(0) }
    var open by remember { mutableStateOf<Dest?>(null) }
    var courseIdx by remember { mutableStateOf(0) }

    val snack = remember { SnackbarHostState() }
    LaunchedEffect(store.toastMsg) {
        val m = store.toastMsg
        if (m != null) {
            snack.showSnackbar(m)
            if (store.toastMsg == m) store.toastMsg = null
        }
    }

    // при запуске проверяем, не вышла ли новая сборка
    LaunchedEffect(Unit) {
        upd.check()
        if (upd.available) store.say("🔄 Вышла сборка ${upd.latest}, обнови её в Профиле")
    }

    // раз в минуту: «в сети», сводка для друзей, выгрузка прогресса, подарки
    LaunchedEffect(cloud.token, cloud.username) {
        while (cloud.loggedIn && cloud.username.isNotEmpty()) {
            cloud.sync(store)
            delay(60_000)
        }
    }

    val cur = open
    if (cur != null) {
        BackHandler { open = null }
        Scaffold(
            containerColor = MaterialTheme.colorScheme.background,
            snackbarHost = { SnackbarHost(snack) },
        ) { pad ->
            val m = Modifier.padding(pad)
            when (cur) {
                is LessonDest -> LessonScreen(store, cur.lesson, py, m) { open = null }
                is CheckDest -> QuizScreen(
                    store, "📝 ${cur.course.name}: проверка, часть ${cur.part + 1}",
                    partLessons(cur.course, cur.part), PART_SIZE, 0, PASS_PERCENT, m,
                    onFinished = { sc, t -> if (sc * 100 / t >= PASS_PERCENT) store.passCheck(cur.course.id, cur.part, 20) },
                    onBack = { open = null },
                )
                is FinalDest -> QuizScreen(
                    store, "🎓 ${cur.course.name}: итоговая аттестация",
                    cur.course.lessons, FINAL_QUESTIONS, FINAL_SECONDS, PASS_PERCENT, m,
                    onFinished = { sc, t -> if (sc * 100 / t >= PASS_PERCENT) store.passFinal(cur.course.id, 100) },
                    onBack = { open = null },
                )
                is ShopDest -> ShopScreen(store, m) { open = null }
                is AchDest -> AchievementsScreen(store, m) { open = null }
                is ColDest -> CollectionScreen(store, m) { open = null }
                is ProjectsDest -> ProjectsScreen(store, m) { open = null }
                is GlossDest -> GlossaryScreen(m) { open = null }
                is SleepDest -> SleepScreen(store, m) { open = null }
                is ThemeDest -> ThemeScreen(store, m) { open = null }
                is TrainDest -> {
                    val pool = courses.flatMap { it.lessons }.filter { it.id in store.weak }
                    QuizScreen(
                        store, "🔁 Повторение ошибок", pool, minOf(TRAIN_QUESTIONS, pool.size), 0, 0, m,
                        onFinished = { _, _ -> },
                        onBack = { open = null },
                    )
                }
            }
        }
        return
    }

    Scaffold(
        containerColor = MaterialTheme.colorScheme.background,
        snackbarHost = { SnackbarHost(snack) },
        bottomBar = {
            NavigationBar(containerColor = Surf) {
                listOf("🏠 Сегодня", "📚 Уроки", "⏱ Фокус", "👥 Друзья", "👤 Профиль").forEachIndexed { i, label ->
                    NavigationBarItem(
                        selected = tab == i,
                        onClick = { tab = i },
                        icon = { Text(label.substringBefore(' '), fontSize = 20.sp) },
                        label = { Text(label.substringAfter(' '), maxLines = 1) },
                    )
                }
            }
        },
    ) { pad ->
        val m = Modifier.padding(pad)
        when (tab) {
            0 -> TodayScreen(store, m, onShop = { open = ShopDest }, onSleep = { open = SleepDest })
            1 -> LessonsScreen(
                store, courses, courseIdx, { courseIdx = it }, m,
                onOpen = { open = LessonDest(it) },
                onCheck = { c, p -> open = CheckDest(c, p) },
                onFinal = { open = FinalDest(it) },
                onTrain = { open = TrainDest },
            )
            2 -> FocusScreen(store, m)
            3 -> FriendsScreen(store, cloud, m)
            else -> ProfileScreen(
                store, courses, m,
                onShop = { open = ShopDest },
                onAch = { open = AchDest },
                onCol = { open = ColDest },
                onProj = { open = ProjectsDest },
                onGloss = { open = GlossDest },
                onSleep = { open = SleepDest },
                upd = upd,
                cloud = cloud,
                py = py,
                onTheme = { open = ThemeDest },
            )
        }
    }
}

// ───────────────────────── Сегодня ─────────────────────────

@Composable
fun TodayScreen(store: Store, modifier: Modifier = Modifier, onShop: () -> Unit, onSleep: () -> Unit) {
    val ctx = LocalContext.current
    val notifPerm = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { }
    LaunchedEffect(Unit) { store.applyFreeze() }
    val streak = store.streak()
    val pet = petFor(streak)
    val next = PET_STAGES.firstOrNull { it.minStreak > streak }
    var newHabit by remember { mutableStateOf("") }

    LazyColumn(
        modifier = modifier.fillMaxSize(),
        contentPadding = PaddingValues(16.dp),
        verticalArrangement = Arrangement.spacedBy(10.dp),
    ) {
        item {
            Card(colors = CardDefaults.cardColors(containerColor = Surf), shape = RoundedCornerShape(24.dp)) {
                Column(Modifier.fillMaxWidth().padding(20.dp), horizontalAlignment = Alignment.CenterHorizontally) {
                    Text(pet.emoji, fontSize = 64.sp)
                    Text(pet.name, fontSize = 20.sp, fontWeight = FontWeight.Bold)
                    Text("Серия: $streak дн.", color = Accent, fontWeight = FontWeight.SemiBold)
                    if (store.title.isNotEmpty()) Text(titleText(store.title), fontSize = 13.sp)
                    Text(
                        "✨ ${store.sparks}   ❄️ ${store.freezes}" + if (store.mult() > 1) "   ⚡ ×" + store.mult() else "",
                        fontSize = 13.sp,
                    )
                    Text(
                        if (next != null) "До «${next.name}»: ещё ${next.minStreak - streak} дн."
                        else "Юнеко вырос до максимума!",
                        color = MaterialTheme.colorScheme.onSurfaceVariant, fontSize = 13.sp,
                    )
                    Row {
                        TextButton(onClick = onShop) { Text("🛍 Магазин") }
                        TextButton(onClick = onSleep) { Text("😴 Сон") }
                    }
                }
            }
        }
        item {
            val done = store.habits.count { store.isChecked(it.id) }
            Text("Привычки на сегодня: $done / ${store.habits.size}", fontWeight = FontWeight.Bold, fontSize = 16.sp)
        }
        items(store.habits.size) { i ->
            val h = store.habits[i]
            Card(colors = CardDefaults.cardColors(containerColor = Surf), shape = RoundedCornerShape(16.dp)) {
                Row(Modifier.fillMaxWidth().padding(horizontal = 8.dp, vertical = 4.dp), verticalAlignment = Alignment.CenterVertically) {
                    Checkbox(checked = store.isChecked(h.id), onCheckedChange = { store.toggle(h.id) })
                    Text(h.name, Modifier.weight(1f))
                    TextButton(onClick = {
                        if (h.remind.isEmpty() && Build.VERSION.SDK_INT >= 33) notifPerm.launch(Manifest.permission.POST_NOTIFICATIONS)
                        val p = h.remind.split(":")
                        val hh = p.getOrNull(0)?.toIntOrNull() ?: 8
                        val mm = p.getOrNull(1)?.toIntOrNull() ?: 0
                        TimePickerDialog(ctx, { _, a, b -> store.setRemind(h.id, "%02d:%02d".format(a, b)) }, hh, mm, true).show()
                    }) { Text(if (h.remind.isEmpty()) "🔔" else "🔔 " + h.remind, fontSize = 13.sp) }
                    if (h.remind.isNotEmpty()) TextButton(onClick = { store.setRemind(h.id, "") }) { Text("🔕") }
                    TextButton(onClick = { store.removeHabit(h.id) }) { Text("✕", color = Bad) }
                }
            }
        }
        item {
            Row(verticalAlignment = Alignment.CenterVertically) {
                OutlinedTextField(
                    value = newHabit, onValueChange = { newHabit = it },
                    modifier = Modifier.weight(1f), singleLine = true,
                    placeholder = { Text("Новая привычка") },
                )
                Spacer(Modifier.padding(4.dp))
                Button(onClick = { store.addHabit(newHabit); newHabit = "" }) { Text("Добавить") }
            }
        }
    }
}

// ───────────────────────── Уроки ─────────────────────────

fun unlocked(store: Store, c: Course, i: Int): Boolean {
    val l = c.lessons[i]
    if (i == 0 || l.id in store.lessonsDone) return true
    if (c.lessons[i - 1].id !in store.lessonsDone) return false
    // первый урок новой части закрыт, пока не сдана проверка предыдущей
    return !(i % PART_SIZE == 0 && !store.isPassed(c.id, i / PART_SIZE - 1))
}

private data class CheckItem(val part: Int)

@Composable
fun LessonsScreen(
    store: Store,
    courses: List<Course>,
    courseIdx: Int,
    onCourse: (Int) -> Unit,
    modifier: Modifier = Modifier,
    onOpen: (Lesson) -> Unit,
    onCheck: (Course, Int) -> Unit,
    onFinal: (Course) -> Unit,
    onTrain: () -> Unit,
) {
    val course = courses[courseIdx]
    val items = remember(course.id) {
        buildList<Any> {
            course.lessons.forEachIndexed { i, _ ->
                add(i)
                if ((i + 1) % PART_SIZE == 0 && hasCheck(course, i / PART_SIZE)) add(CheckItem(i / PART_SIZE))
            }
        }
    }
    LazyColumn(
        modifier = modifier.fillMaxSize(),
        contentPadding = PaddingValues(16.dp),
        verticalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        item {
            Row(Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                courses.forEachIndexed { i, c ->
                    if (i == courseIdx) Button(onClick = { onCourse(i) }) { Text("${c.icon} ${c.name}") }
                    else OutlinedButton(onClick = { onCourse(i) }) { Text("${c.icon} ${c.name}") }
                }
            }
        }
        item {
            val done = course.lessons.count { it.id in store.lessonsDone }
            Text("${course.icon} ${course.name}", fontSize = 24.sp, fontWeight = FontWeight.ExtraBold)
            Text(
                "${course.desc}. Пройдено $done из ${course.lessons.size}. Новый урок открывается после предыдущего.",
                color = MaterialTheme.colorScheme.onSurfaceVariant, fontSize = 13.sp,
            )
        }
        if (store.weak.isNotEmpty()) item {
            Card(
                colors = CardDefaults.cardColors(containerColor = Color(0xFF2A1F26)),
                shape = RoundedCornerShape(16.dp),
                modifier = Modifier.fillMaxWidth().clickable { onTrain() },
            ) {
                Column(Modifier.padding(14.dp)) {
                    Text("🔁 Повторение ошибок: ${store.weak.size}", fontWeight = FontWeight.Bold, color = Bad)
                    Text(
                        "Тренировка по темам, где были ошибки. Верный ответ убирает тему из списка.",
                        fontSize = 12.sp, color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
            }
        }
        items(items.size, key = { k ->
            val item = items[k]
            if (item is Int) course.lessons[item].id else "check${(item as CheckItem).part}"
        }) { k ->
            val item = items[k]
            if (item is Int) {
                val l = course.lessons[item]
                val ok = unlocked(store, course, item)
                val done = l.id in store.lessonsDone
                Card(
                    colors = CardDefaults.cardColors(containerColor = Surf),
                    shape = RoundedCornerShape(16.dp),
                    modifier = Modifier.fillMaxWidth().clickable(enabled = ok) { onOpen(l) },
                ) {
                    Row(Modifier.padding(14.dp), verticalAlignment = Alignment.CenterVertically) {
                        Text(if (done) "✅" else if (ok) "▶️" else "🔒", fontSize = 20.sp)
                        Spacer(Modifier.padding(6.dp))
                        Column(Modifier.weight(1f)) {
                            Text(
                                l.title, fontWeight = FontWeight.SemiBold,
                                color = if (ok) MaterialTheme.colorScheme.onSurface else MaterialTheme.colorScheme.onSurfaceVariant,
                            )
                            Text(l.summary, fontSize = 12.sp, color = MaterialTheme.colorScheme.onSurfaceVariant)
                        }
                        if (l.id in store.marks) Text("⭐")
                    }
                }
            } else {
                val part = (item as CheckItem).part
                val ready = partLessons(course, part).all { l -> l.id in store.lessonsDone }
                val passed = store.isPassed(course.id, part)
                Card(
                    colors = CardDefaults.cardColors(containerColor = Color(0xFF1F2B27)),
                    shape = RoundedCornerShape(16.dp),
                    modifier = Modifier.fillMaxWidth().clickable(enabled = ready) { onCheck(course, part) },
                ) {
                    Column(Modifier.padding(14.dp)) {
                        Text(
                            "📝 Проверка знаний: часть ${part + 1}" + if (passed) " ✅" else "",
                            fontWeight = FontWeight.Bold, color = if (ready) Accent else MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                        Text(
                            when {
                                passed -> "Сдана. Можно пересдать."
                                ready -> "Нужно от $PASS_PERCENT%, чтобы открыть следующую часть."
                                else -> "Откроется, когда пройдены все ${PART_SIZE} уроков части."
                            },
                            fontSize = 12.sp, color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                }
            }
        }
        item {
            val left = course.lessons.count { it.id !in store.lessonsDone }
            val ready = left == 0
            val passed = course.id in store.finals
            Card(
                colors = CardDefaults.cardColors(containerColor = Color(0xFF1F2B27)),
                shape = RoundedCornerShape(16.dp),
                modifier = Modifier.fillMaxWidth().clickable(enabled = ready) { onFinal(course) },
            ) {
                Column(Modifier.padding(14.dp)) {
                    Text(
                        "🎓 Итоговая аттестация" + if (passed) " ✅" else "",
                        fontWeight = FontWeight.Bold, color = if (ready) Accent else MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                    Text(
                        when {
                            !ready -> "Откроется после всех уроков курса (осталось $left)."
                            passed -> "Сдана. Можно пересдать."
                            else -> "$FINAL_QUESTIONS вопросов, по $FINAL_SECONDS секунд на каждый. Нужно от $PASS_PERCENT%."
                        },
                        fontSize = 12.sp, color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
            }
        }
    }
}

@Composable
fun Section(title: String, color: Color = Accent, content: @Composable () -> Unit) {
    Column(Modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(6.dp)) {
        Text(title, color = color, fontWeight = FontWeight.Bold, fontSize = 13.sp)
        content()
    }
}

@Composable
private fun CodeBox(text: String, color: Color = Color.Unspecified) {
    Text(
        text,
        color = color,
        fontFamily = FontFamily.Monospace, fontSize = 13.sp,
        modifier = Modifier
            .fillMaxWidth()
            .background(Color(0xFF050908), RoundedCornerShape(12.dp))
            .horizontalScroll(rememberScrollState())
            .padding(12.dp),
    )
}

/** Пример кода с запуском: Python-уроки, бэкенд и телеграм-боты. Код можно править и запускать заново. */
@Composable
private fun RunnableCode(py: PyRunner, l: Lesson) {
    var code by remember(l.id) { mutableStateOf(l.code) }
    var edit by remember(l.id) { mutableStateOf(false) }
    var input by remember(l.id) { mutableStateOf("") }
    var result by remember(l.id) { mutableStateOf<PyResult?>(null) }
    var busy by remember(l.id) { mutableStateOf(false) }
    val scope = rememberCoroutineScope()
    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
        if (edit) {
            OutlinedTextField(
                value = code, onValueChange = { code = it }, modifier = Modifier.fillMaxWidth(),
                textStyle = TextStyle(fontFamily = FontFamily.Monospace, fontSize = 13.sp),
            )
        } else {
            CodeBox(code)
        }
        if (code.contains("input(")) {
            OutlinedTextField(
                value = input, onValueChange = { input = it }, modifier = Modifier.fillMaxWidth(),
                label = { Text("Ввод для input(): каждая строка на отдельный вызов") },
            )
        }
        Row(verticalAlignment = Alignment.CenterVertically) {
            Button(
                enabled = !busy,
                onClick = {
                    busy = true
                    result = null
                    scope.launch {
                        result = py.run(code, if (input.isBlank()) emptyList() else input.split("\n"))
                        busy = false
                    }
                },
            ) { Text(if (busy) "Выполняю…" else "▶ Запустить") }
            TextButton(onClick = { edit = !edit }) { Text(if (edit) "Готово" else "✏️ Изменить") }
            if (code != l.code) TextButton(onClick = { code = l.code }) { Text("Сбросить") }
        }
        val r = result
        if (busy) {
            Text(
                "Первый запуск скачивает Python (около 10 МБ), нужен интернет. Дальше быстрее.",
                fontSize = 12.sp, color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        } else if (r != null) {
            CodeBox(if (r.out.isBlank()) "(код выполнился, вывода нет)" else r.out, if (r.isError) Bad else Good)
        }
    }
}

@Composable
fun LessonScreen(store: Store, l: Lesson, py: PyRunner, modifier: Modifier = Modifier, onBack: () -> Unit) {
    var picked by remember(l.id) { mutableStateOf<Int?>(null) }
    val solved = l.id in store.lessonsDone

    Column(
        modifier = modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(16.dp),
        verticalArrangement = Arrangement.spacedBy(16.dp),
    ) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            TextButton(onClick = onBack) { Text("← Назад") }
            Spacer(Modifier.weight(1f))
            TextButton(onClick = { store.toggleMark(l.id) }) {
                Text(if (l.id in store.marks) "⭐ В закладках" else "☆ В закладки")
            }
        }
        Text(l.title, fontSize = 22.sp, fontWeight = FontWeight.ExtraBold)
        Text(l.summary, color = MaterialTheme.colorScheme.onSurfaceVariant)

        if (l.theory.isNotEmpty()) Section("РАЗБОР") {
            l.theory.forEach { Text(it, lineHeight = 22.sp) }
        }
        if (l.formulas.isNotEmpty()) Section("ШАБЛОН") { CodeBox(l.formulas.joinToString("\n")) }
        Section("ПРИМЕР КОДА") {
            if (l.id.startsWith("py") || l.id.startsWith("be") || l.id.startsWith("tg")) RunnableCode(py, l) else CodeBox(l.code)
        }
        if (l.example.isNotBlank()) Section("В ЖИЗНИ", Good) { Text(l.example) }
        if (l.mistake.isNotBlank()) Section("ЧАСТАЯ ОШИБКА", Bad) { Text(l.mistake) }

        Section("ПРОВЕРКА (+${l.reward * store.mult()} ✨)") {
            Text(l.question, fontWeight = FontWeight.SemiBold)
            l.options.forEachIndexed { i, opt ->
                val chosen = picked == i
                val right = i == l.answer
                val good = right && (solved || chosen)
                OutlinedButton(
                    onClick = {
                        if (!solved) {
                            picked = i
                            store.answered(l.id, right)
                            if (right) store.completeLesson(l)
                        }
                    },
                    modifier = Modifier.fillMaxWidth(),
                    colors = ButtonDefaults.outlinedButtonColors(
                        contentColor = when {
                            good -> Good
                            chosen && !right -> Bad
                            else -> MaterialTheme.colorScheme.onSurface
                        },
                    ),
                ) { Text(opt) }
            }
            val p = picked
            when {
                solved && p == null -> Text("Урок уже пройден ✅", color = Good)
                p != null && p == l.answer -> Text("Верно! +${l.reward * store.mult()} ✨", color = Good, fontWeight = FontWeight.Bold)
                p != null -> Text("Не совсем. Перечитай разбор и попробуй ещё раз.", color = Bad)
            }
        }

        Section("МОИ ЗАМЕТКИ") {
            OutlinedTextField(
                value = store.notes[l.id] ?: "",
                onValueChange = { store.setNote(l.id, it) },
                modifier = Modifier.fillMaxWidth(),
                placeholder = { Text("Что запомнить из этого урока?") },
                minLines = 3,
            )
        }
        Spacer(Modifier.height(24.dp))
    }
}

// ───────────────────────── Викторина (проверки, аттестация, повторение) ─────────────────────────

const val FINAL_QUESTIONS = 20
const val FINAL_SECONDS = 45
const val TRAIN_QUESTIONS = 10

private class Q(val lesson: Lesson, val order: List<Int>)

/**
 * seconds > 0 включает таймер на каждый вопрос (не успел = неверно).
 * passPercent > 0 показывает вердикт «сдано / не сдано».
 */
@Composable
fun QuizScreen(
    store: Store,
    title: String,
    pool: List<Lesson>,
    count: Int,
    seconds: Int,
    passPercent: Int,
    modifier: Modifier = Modifier,
    onFinished: (score: Int, total: Int) -> Unit,
    onBack: () -> Unit,
) {
    var attempt by remember { mutableStateOf(0) }
    val qs = remember(attempt) { pool.shuffled().take(count).map { Q(it, it.options.indices.shuffled()) } }
    var idx by remember(attempt) { mutableStateOf(0) }
    var score by remember(attempt) { mutableStateOf(0) }
    var picked by remember(attempt) { mutableStateOf<Int?>(null) }   // -1 = время вышло
    var timeouts by remember(attempt) { mutableStateOf(0) }
    var left by remember(attempt, idx) { mutableStateOf(seconds) }
    val missed = remember(attempt) { mutableStateListOf<String>() }

    LaunchedEffect(attempt, idx) {
        if (seconds <= 0 || idx >= qs.size) return@LaunchedEffect
        while (left > 0 && picked == null) {
            delay(1000)
            if (picked == null) left--
        }
        if (left <= 0 && picked == null) {
            picked = -1
            timeouts++
            missed.add(qs[idx].lesson.title)
            store.answered(qs[idx].lesson.id, false)
        }
    }

    Column(
        modifier = modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(16.dp),
        verticalArrangement = Arrangement.spacedBy(14.dp),
    ) {
        TextButton(onClick = onBack) { Text("← Назад") }
        Text(title, fontSize = 20.sp, fontWeight = FontWeight.ExtraBold)

        if (qs.isEmpty()) {
            Text("Пока нечего повторять 🎉", color = Good)
        } else if (idx >= qs.size) {
            val pct = score * 100 / qs.size
            Text("Результат: $score из ${qs.size} ($pct%)", fontSize = 18.sp, fontWeight = FontWeight.Bold)
            if (timeouts > 0) Text("Не успел ответить: $timeouts", color = Bad)
            if (passPercent > 0) {
                val ok = pct >= passPercent
                Text(
                    if (ok) "Сдано!" else "Нужно от $passPercent%. Пересдача без ограничений.",
                    color = if (ok) Good else Bad, fontWeight = FontWeight.SemiBold,
                )
            }
            if (missed.isNotEmpty()) Section("СТОИТ ПОВТОРИТЬ", Bad) {
                missed.forEach { Text("• $it") }
            }
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                Button(onClick = { attempt++ }) { Text(if (passPercent > 0) "Пересдать" else "Ещё раз") }
                OutlinedButton(onClick = onBack) { Text("Закрыть") }
            }
        } else {
            val q = qs[idx]
            Text("Вопрос ${idx + 1} из ${qs.size}", color = MaterialTheme.colorScheme.onSurfaceVariant)
            LinearProgressIndicator(progress = { idx / qs.size.toFloat() }, modifier = Modifier.fillMaxWidth())
            if (seconds > 0 && picked == null) {
                Text(
                    "⏳ $left с", fontWeight = FontWeight.Bold,
                    color = if (left <= 10) Bad else MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
            Text(q.lesson.question, fontWeight = FontWeight.SemiBold, fontSize = 17.sp)
            q.order.forEachIndexed { pos, optIdx ->
                val right = optIdx == q.lesson.answer
                val p = picked
                OutlinedButton(
                    onClick = {
                        if (picked == null) {
                            picked = pos
                            if (right) score++ else missed.add(q.lesson.title)
                            store.answered(q.lesson.id, right)
                        }
                    },
                    modifier = Modifier.fillMaxWidth(),
                    colors = ButtonDefaults.outlinedButtonColors(
                        contentColor = when {
                            p != null && right -> Good
                            p == pos && !right -> Bad
                            else -> MaterialTheme.colorScheme.onSurface
                        },
                    ),
                ) { Text(q.lesson.options[optIdx]) }
            }
            val p = picked
            if (p == -1) Text("⏰ Время вышло. Правильный ответ подсвечен.", color = Bad)
            if (p != null && p >= 0 && q.order[p] != q.lesson.answer) {
                Text("Повтори урок: ${q.lesson.title}", color = Bad)
            }
            if (p != null) {
                Button(onClick = {
                    picked = null
                    idx++
                    if (idx >= qs.size) onFinished(score, qs.size)
                }) { Text(if (idx + 1 >= qs.size) "Результат" else "Далее →") }
            }
        }
    }
}

// ───────────────────────── Фокус ─────────────────────────

@Composable
fun FocusScreen(store: Store, modifier: Modifier = Modifier) {
    var minutes by remember { mutableStateOf(25) }
    var endAt by remember { mutableStateOf(0L) }      // 0 = таймер не запущен
    var left by remember { mutableStateOf(0L) }       // осталось секунд
    var total by remember { mutableStateOf(0) }
    var finished by remember { mutableStateOf(false) }

    LaunchedEffect(endAt) {
        if (endAt == 0L) return@LaunchedEffect
        while (true) {
            val rem = (endAt - System.currentTimeMillis() + 999) / 1000
            if (rem <= 0) {
                left = 0
                store.addFocus(total)
                finished = true
                endAt = 0L
                break
            }
            left = rem
            delay(500)
        }
    }

    val running = endAt != 0L
    Column(
        modifier = modifier.fillMaxSize().padding(24.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.Center,
    ) {
        Text("⏱ Фокус", fontSize = 24.sp, fontWeight = FontWeight.ExtraBold)
        Spacer(Modifier.height(24.dp))
        val shown = if (running) left else minutes * 60L
        Text("%02d:%02d".format(shown / 60, shown % 60), fontSize = 72.sp, fontWeight = FontWeight.Bold, color = Accent)
        Spacer(Modifier.height(16.dp))
        if (running) {
            OutlinedButton(onClick = { endAt = 0L }) { Text("Остановить (без награды)") }
        } else {
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                listOf(15, 25, 45).forEach { m ->
                    if (m == minutes) Button(onClick = { minutes = m }) { Text("$m мин") }
                    else OutlinedButton(onClick = { minutes = m }) { Text("$m мин") }
                }
            }
            Spacer(Modifier.height(16.dp))
            Button(onClick = {
                total = minutes
                finished = false
                left = minutes * 60L
                endAt = System.currentTimeMillis() + minutes * 60_000L
            }) { Text("Старт") }
        }
        if (finished && !running) {
            Spacer(Modifier.height(16.dp))
            Text("Готово! +${total / 5 * store.mult()} ✨ за $total мин", color = Good, fontWeight = FontWeight.Bold)
        }
        Spacer(Modifier.height(24.dp))
        Text(
            "Всего в фокусе: ${store.focusMinutes} мин. 1 искра за каждые 5 минут. Держи приложение открытым.",
            color = MaterialTheme.colorScheme.onSurfaceVariant, fontSize = 13.sp,
        )
    }
}

// ───────────────────────── Профиль ─────────────────────────

@Composable
fun ProfileScreen(
    store: Store,
    courses: List<Course>,
    modifier: Modifier = Modifier,
    onShop: () -> Unit,
    onAch: () -> Unit,
    onCol: () -> Unit,
    onProj: () -> Unit,
    onGloss: () -> Unit,
    onSleep: () -> Unit,
    upd: Updater,
    cloud: Cloud,
    py: PyRunner,
    onTheme: () -> Unit,
) {
    val scope = rememberCoroutineScope()
    var confirm by remember { mutableStateOf(false) }
    Column(modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(16.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
        Text("Профиль", fontSize = 24.sp, fontWeight = FontWeight.ExtraBold)
        if (store.title.isNotEmpty()) Text(titleText(store.title), color = Accent, fontWeight = FontWeight.SemiBold)
        Showcase(store)
        if (upd.enabled) {
            Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                if (upd.available) {
                    Button(enabled = !upd.busy, onClick = { scope.launch { upd.install() } }) { Text("🔄 Установить сборку ${upd.latest}") }
                } else {
                    OutlinedButton(onClick = { scope.launch { upd.check(true) } }) { Text("🔄 Проверить обновления") }
                }
                Text(
                    "Сборка ${upd.current}" + if (upd.status.isNotEmpty()) ". " + upd.status else "",
                    fontSize = 12.sp, color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
        }
        Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
            Text("📴 Python без интернета", fontWeight = FontWeight.Bold)
            Text(
                if (py.offlineReady) "Python сохранён на телефоне: код в уроках запускается без сети."
                else "Чтобы код запускался без сети, скачай Python один раз (около 12 МБ, лучше по Wi-Fi).",
                fontSize = 12.sp, color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
            if (!py.offlineReady) {
                Button(enabled = !py.offBusy, onClick = { scope.launch { py.downloadOffline() } }) {
                    Text(if (py.offBusy) "Скачиваю…" else "Скачать Python")
                }
            }
            if (py.offStatus.isNotEmpty()) Text(py.offStatus, fontSize = 12.sp, color = Accent)
        }
        Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
            val until = if (store.isPremium()) java.text.SimpleDateFormat("dd.MM.yyyy", java.util.Locale.getDefault()).format(java.util.Date(store.premiumUntil)) else ""
            Text("⭐ Премиум" + if (store.isPremium()) ": активен до $until" else "", fontWeight = FontWeight.Bold)
            Text(
                "Искры ×2 за всё, больше $FREE_HABITS привычек, ник до 20 знаков. $PREM_PRICE ✨ за 30 дней. " +
                    "Шрифты, эффекты ника и баннеры есть только в веб-версии.",
                fontSize = 12.sp, color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
            if (!cloud.loggedIn) {
                Text("Премиум привязан к аккаунту: войди во вкладке «Друзья».", fontSize = 12.sp, color = Accent)
            } else {
                Button(
                    enabled = !cloud.busy && store.sparks >= PREM_PRICE,
                    onClick = { scope.launch { cloud.buyPremium(store) } },
                ) { Text((if (store.isPremium()) "Продлить на 30 дней" else "Купить на 30 дней") + " · ✨ $PREM_PRICE") }
            }
        }
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            listOf("🛍 Магазин" to onShop, "🏆 Награды" to onAch, "🎴 Коллекция" to onCol).forEach { (label, act) ->
                OutlinedButton(onClick = act, modifier = Modifier.weight(1f), contentPadding = PaddingValues(horizontal = 4.dp)) {
                    Text(label, maxLines = 1, fontSize = 13.sp)
                }
            }
        }
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            listOf("🛠 Проекты" to onProj, "📖 Словарь" to onGloss, "😴 Сон" to onSleep).forEach { (label, act) ->
                OutlinedButton(onClick = act, modifier = Modifier.weight(1f), contentPadding = PaddingValues(horizontal = 4.dp)) {
                    Text(label, maxLines = 1, fontSize = 13.sp)
                }
            }
        }
        OutlinedButton(onClick = onTheme, modifier = Modifier.fillMaxWidth()) { Text("🎨 Тема и стиль") }
        val rows = buildList {
            add("✨ Искры (баланс)" to "${store.sparks}")
            add("🛠 Проектов готово" to "${store.mpDone.size} из ${MINI.size}")
            add("😴 Ночей записано" to "${store.nights.size}")
            add("💰 Заработано всего" to "${store.earned}")
            add("🏆 Достижений" to "${store.ach.size} из ${ACH.size}")
            add("🎴 Коллекция" to "${ITEMS.count { store.owns(it.id) > 0 }} из ${ITEMS.size}")
            add("❄️ Заморозок серии" to "${store.freezes}")
            add("🏅 Лучшая серия" to "${store.bestStreak()}")
            add("🔥 Серия дней" to "${store.streak()}")
            add("⏱ Минут в фокусе" to "${store.focusMinutes}")
            courses.forEach { c ->
                add("${c.icon} ${c.name}" to "${c.lessons.count { it.id in store.lessonsDone }} / ${c.lessons.size}")
            }
            add("📝 Проверок сдано" to "${store.passed.size}")
            add("🎓 Аттестаций сдано" to "${store.finals.size}")
            add("🔁 Тем на повторении" to "${store.weak.size}")
            add("⭐ Закладок" to "${store.marks.size}")
            add("🗒 Заметок" to "${store.notes.count { it.value.isNotBlank() }}")
        }
        rows.forEach { (k, v) ->
            Card(colors = CardDefaults.cardColors(containerColor = Surf), shape = RoundedCornerShape(16.dp)) {
                Row(Modifier.fillMaxWidth().padding(16.dp)) {
                    Text(k, Modifier.weight(1f))
                    Text(v, fontWeight = FontWeight.Bold, color = Accent)
                }
            }
        }
        Spacer(Modifier.height(12.dp))
        if (!confirm) {
            OutlinedButton(onClick = { confirm = true }) { Text("Сбросить прогресс") }
        } else {
            Text("Удалить все привычки, прогресс и заметки?", color = Bad)
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                Button(onClick = { store.reset(); confirm = false }, colors = ButtonDefaults.buttonColors(containerColor = Bad)) { Text("Да, сбросить") }
                OutlinedButton(onClick = { confirm = false }) { Text("Отмена") }
            }
        }
    }
}
