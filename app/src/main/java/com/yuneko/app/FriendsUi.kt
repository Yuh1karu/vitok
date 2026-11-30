package com.yuneko.app

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import java.time.OffsetDateTime
import org.json.JSONObject

private fun seenText(p: Person): String {
    if (p.hideSeen) return "был(а) недавно"
    if (p.lastSeen.isEmpty()) return ""
    return try {
        val ms = System.currentTimeMillis() - OffsetDateTime.parse(p.lastSeen).toInstant().toEpochMilli()
        when {
            ms < 150_000L -> "в сети"
            ms < 3_600_000L -> "был(а) ${ms / 60_000L} мин назад"
            ms < 86_400_000L -> "был(а) ${ms / 3_600_000L} ч назад"
            else -> "был(а) ${ms / 86_400_000L} дн. назад"
        }
    } catch (e: Exception) {
        ""
    }
}

@Composable
private fun Panel(content: @Composable () -> Unit) {
    Card(colors = CardDefaults.cardColors(containerColor = Surf), shape = RoundedCornerShape(16.dp), modifier = Modifier.fillMaxWidth()) {
        Column(Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) { content() }
    }
}

@Composable
private fun Muted(text: String, size: Int = 12) {
    Text(text, fontSize = size.sp, color = MaterialTheme.colorScheme.onSurfaceVariant)
}

@Composable
private fun PersonRow(p: Person, trailing: @Composable () -> Unit) {
    Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
        Text("👤", fontSize = 26.sp)
        Column(Modifier.weight(1f).padding(horizontal = 10.dp)) {
            Text(p.shown + " @" + p.username, fontWeight = FontWeight.SemiBold, maxLines = 1)
            val line = buildList {
                if (p.title.isNotEmpty()) add(p.title)
                if (p.hasStats) {
                    add("🔥 ${p.streak}"); add("⏱ ${p.weekMin} мин/7 дн.")
                    if (p.spark > 0) add("✨ ${p.spark}")
                }
                val s = seenText(p)
                if (s.isNotEmpty()) add(s)
            }.joinToString(" · ")
            if (line.isNotEmpty()) Muted(line)
        }
        trailing()
    }
}

@Composable
fun FriendsScreen(store: Store, cloud: Cloud, modifier: Modifier = Modifier) {
    val scope = rememberCoroutineScope()
    var email by remember { mutableStateOf(cloud.pending.ifEmpty { cloud.email }) }
    var pw by remember { mutableStateOf("") }
    var nick by remember { mutableStateOf("") }
    var shownName by remember { mutableStateOf("") }
    var query by remember { mutableStateOf("") }
    var lbMode by remember { mutableStateOf(0) }
    var askPull by remember { mutableStateOf(false) }
    var askRemove by remember { mutableStateOf("") }
    var askDelete by remember { mutableStateOf(false) }
    var deleteWord by remember { mutableStateOf("") }
    var duelFor by remember { mutableStateOf<Person?>(null) }
    var duelErr by remember { mutableStateOf("") }

    LaunchedEffect(cloud.loggedIn, cloud.username) {
        if (cloud.loggedIn) {
            cloud.loadMe(store)
            if (cloud.username.isNotEmpty()) {
                cloud.loadFriends(store)
                cloud.loadSeason()
                cloud.checkCloud()
                // новый аккаунт: в облаке пусто, выгружаем текущий прогресс (как в оригинале)
                if (cloud.cloudInfo.startsWith("В облаке пока ничего") && cloud.push(store)) cloud.checkCloud()
            }
        }
    }
    LaunchedEffect(query) {
        delay(400)
        if (cloud.loggedIn) cloud.search(query)
    }

    Column(
        modifier = modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(16.dp),
        verticalArrangement = Arrangement.spacedBy(10.dp),
    ) {
        Text("👥 Друзья", fontSize = 24.sp, fontWeight = FontWeight.ExtraBold)
        if (cloud.note.isNotEmpty()) Text(cloud.note, color = Accent, fontSize = 13.sp)

        if (!cloud.loggedIn) {
            Panel {
                Text("Аккаунт", fontWeight = FontWeight.Bold)
                Muted("Нужен, чтобы сохранять прогресс в облаке, добавлять друзей и видеть рейтинг. Аккаунт общий с веб-версией Витка.")
                OutlinedTextField(
                    value = email, onValueChange = { email = it }, singleLine = true,
                    modifier = Modifier.fillMaxWidth(), label = { Text("Почта") },
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Email),
                )
                OutlinedTextField(
                    value = pw, onValueChange = { pw = it }, singleLine = true,
                    modifier = Modifier.fillMaxWidth(), label = { Text("Пароль (от 10 знаков)") },
                    visualTransformation = PasswordVisualTransformation(),
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Password),
                )
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    Button(enabled = !cloud.busy, onClick = { scope.launch { cloud.signIn(email.trim(), pw); pw = "" } }) { Text("Войти") }
                    OutlinedButton(enabled = !cloud.busy, onClick = { scope.launch { cloud.signUp(email.trim(), pw); pw = "" } }) { Text("Регистрация") }
                }
                if (cloud.pending.isNotEmpty()) {
                    TextButton(enabled = !cloud.busy, onClick = { scope.launch { cloud.resend() } }) { Text("Отправить письмо ещё раз") }
                }
            }
            return@Column
        }

        if (cloud.username.isEmpty()) {
            Panel {
                Text("Придумай ник", fontWeight = FontWeight.Bold)
                Muted("По нику тебя найдут друзья. Латиница, цифры и _, от 3 до 16 знаков, хотя бы одна буква.")
                OutlinedTextField(
                    value = nick, onValueChange = { nick = it }, singleLine = true,
                    modifier = Modifier.fillMaxWidth(), label = { Text("Ник") },
                )
                OutlinedTextField(
                    value = shownName, onValueChange = { shownName = it }, singleLine = true,
                    modifier = Modifier.fillMaxWidth(), label = { Text("Имя (необязательно)") },
                )
                Button(enabled = !cloud.busy, onClick = { scope.launch { cloud.saveProfile(nick, shownName, store.isPremium()) } }) { Text("Сохранить") }
                TextButton(onClick = { cloud.signOut(); store.setPremium(0L) }) { Text("Выйти") }
            }
            return@Column
        }

        // ---- облако ----
        Panel {
            Text("☁️ @${cloud.username}", fontWeight = FontWeight.Bold)
            Muted(cloud.email)
            if (cloud.cloudInfo.isNotEmpty()) Muted(cloud.cloudInfo)
            Muted(
                if (cloud.autoSync) "Автосохранение включено: прогресс уходит в облако раз в минуту."
                else "Автосохранение выключено. Нажми «Сохранить» или «Загрузить», чтобы выбрать, чьи данные главные.",
            )
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                Button(enabled = !cloud.busy, onClick = {
                    scope.launch {
                        cloud.note = if (cloud.push(store)) "Сохранено в облако" else "Не удалось сохранить"
                        cloud.checkCloud()
                    }
                }) { Text("⬆ Сохранить") }
                OutlinedButton(enabled = !cloud.busy, onClick = { askPull = true }) { Text("⬇ Загрузить") }
            }
            if (askPull) {
                Text("Загрузка заменит весь прогресс на этом устройстве данными из облака.", color = Bad, fontSize = 13.sp)
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    Button(onClick = {
                        askPull = false
                        scope.launch { if (cloud.pull(store)) cloud.note = "Прогресс загружен из облака" }
                    }) { Text("Заменить") }
                    OutlinedButton(onClick = { askPull = false }) { Text("Отмена") }
                }
            }
            Row(verticalAlignment = Alignment.CenterVertically) {
                Column(Modifier.weight(1f)) {
                    Text("Показывать прогресс друзьям")
                    Muted("Серия, минуты за 7 дней, уроки, титул. Искры не показываются.")
                }
                Switch(checked = cloud.share, onCheckedChange = { cloud.updateShare(it) })
            }
        }

        // ---- рейтинг ----
        val myMin = store.weekMinutes().sum()
        val board = buildList {
            add(Triple("Ты", listOf(myMin, store.streak(), store.lessonsDone.size), true))
            cloud.friends.filter { it.hasStats }.forEach { add(Triple(it.shown, listOf(it.weekMin, it.streak, it.lessons), false)) }
        }.sortedByDescending { it.second[lbMode] }
        Panel {
            Text("🏆 Рейтинг друзей", fontWeight = FontWeight.Bold)
            Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                listOf("Минуты 7 дн.", "Серия", "Уроки").forEachIndexed { i, label ->
                    if (i == lbMode) Button(onClick = { lbMode = i }) { Text(label, fontSize = 12.sp) }
                    else OutlinedButton(onClick = { lbMode = i }) { Text(label, fontSize = 12.sp) }
                }
            }
            val medals = listOf("🥇", "🥈", "🥉")
            board.forEachIndexed { i, r ->
                Row(Modifier.fillMaxWidth()) {
                    Text(medals.getOrElse(i) { "${i + 1}" }, Modifier.padding(end = 10.dp))
                    Text(r.first, Modifier.weight(1f), fontWeight = if (r.third) FontWeight.Bold else FontWeight.Normal, color = if (r.third) Accent else MaterialTheme.colorScheme.onSurface)
                    Text("${r.second[lbMode]}", fontWeight = FontWeight.Bold)
                }
            }
            if (board.size == 1) Muted("Добавь друзей, и они появятся здесь.")
        }

        // ---- поиск ----
        Panel {
            Text("Найти друга", fontWeight = FontWeight.Bold)
            OutlinedTextField(
                value = query, onValueChange = { query = it }, singleLine = true,
                modifier = Modifier.fillMaxWidth(), placeholder = { Text("Ник или имя, минимум 2 знака") },
            )
            val res = cloud.results
            if (res != null) {
                if (res.isEmpty()) Muted("Никого не найдено")
                res.forEach { p ->
                    PersonRow(p) {
                        when {
                            cloud.friends.any { it.id == p.id } -> Muted("друг")
                            cloud.outgoing.any { it.id == p.id } -> Muted("отправлено")
                            cloud.incoming.any { it.id == p.id } ->
                                Button(onClick = { scope.launch { cloud.accept(p.id, store) } }) { Text("Принять") }
                            else -> Button(onClick = { scope.launch { cloud.addFriend(p.id, store) } }) { Text("Добавить") }
                        }
                    }
                }
            }
        }

        // ---- сезон ----
        Panel {
            Text("🏁 Сезон" + (cloud.season?.optString("season", "")?.let { if (it.isEmpty()) "" else " $it" } ?: ""), fontWeight = FontWeight.Bold)
            val se: JSONObject? = cloud.season
            if (se == null) {
                Muted(cloud.seasonErr.ifEmpty { "Загружаю…" })
            } else {
                Muted("Сезон идёт месяц. Очки: искры, заработанные за месяц. Подарки и награды очков не дают.")
                val me = se.optJSONObject("me")
                Text(
                    if (me == null) "У тебя пока нет очков" else "Ты на ${me.optInt("place")} месте, ${me.optDouble("score", 0.0).toLong()} очков из ${se.optInt("total")} участников",
                    fontWeight = FontWeight.SemiBold,
                )
                val top = se.optJSONArray("top")
                if (top != null) for (i in 0 until top.length()) {
                    val t = top.getJSONObject(i)
                    val id = t.optString("uid", "")
                    Row(Modifier.fillMaxWidth()) {
                        Text("${t.optInt("place")}", Modifier.padding(end = 10.dp))
                        Text(if (id == cloud.uid) "Ты" else (cloud.seasonNames[id] ?: "…"), Modifier.weight(1f), fontWeight = if (id == cloud.uid) FontWeight.Bold else FontWeight.Normal)
                        Text("${t.optDouble("score", 0.0).toLong()}")
                    }
                }
                val prev = se.optJSONObject("prev")
                val rw = prev?.optJSONObject("reward")
                if (prev != null && rw != null && !prev.optBoolean("claimed", false)) {
                    Text("Прошлый сезон: место ${prev.optInt("place")}. Награда: ${rw.optInt("amount")} ✨" + if (rw.optInt("days") > 0) " и ${rw.optInt("days")} дн. премиума в веб-версии" else "")
                    Button(enabled = !cloud.busy, onClick = { scope.launch { cloud.claimSeason(store) } }) { Text("Забрать награду") }
                }
            }
        }

        // ---- дуэли ----
        val dp = duelFor
        if (dp != null) Panel {
            Text("⚔️ Дуэль с ${dp.shown}", fontWeight = FontWeight.Bold)
            Muted("Кто больше наберёт минут на таймере фокуса. Победа: +40 искр за 3 дня и +80 за 7. Ничья +15. Для награды нужно набрать минимум 30 минут. Итог считается по сводке друга, он должен показывать свой прогресс.")
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                Button(onClick = { val e = store.duelStart(dp, 3); duelErr = e ?: ""; if (e == null) duelFor = null }) { Text("3 дня") }
                Button(onClick = { val e = store.duelStart(dp, 7); duelErr = e ?: ""; if (e == null) duelFor = null }) { Text("7 дней") }
                OutlinedButton(onClick = { duelFor = null }) { Text("Отмена") }
            }
            if (duelErr.isNotEmpty()) Text(duelErr, color = Bad, fontSize = 13.sp)
        }
        if (store.chal.isNotEmpty()) Panel {
            Text("⚔️ Дуэли", fontWeight = FontWeight.Bold)
            store.chal.forEach { c ->
                val f = cloud.friends.firstOrNull { it.id == c.uid }
                Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                    Column(Modifier.weight(1f)) {
                        Text(c.name, fontWeight = FontWeight.SemiBold)
                        if (c.st == "on") {
                            val ks = store.duelDays(c)
                            val i = ks.indexOf(dayKey())
                            Muted(if (i < 0) "Идёт подсчёт итогов" else "День ${i + 1} из ${ks.size}")
                        } else {
                            val t = when (c.st) { "won" -> "Победа"; "lost" -> "Поражение"; "draw" -> "Ничья"; else -> "Не засчитана" }
                            Muted(t + (if (c.st != "void") " · ${c.my} против ${c.th} мин" else "") + (if (c.rw > 0) " · +${c.rw} ✨" else ""))
                        }
                    }
                    if (c.st == "on") {
                        val ks = store.duelDays(c)
                        val my = ks.sumOf { store.myMinOn(it) }
                        val th = if (f != null) ks.sumOf { store.frMinOn(f, it) } else 0
                        Text("$my : $th", fontWeight = FontWeight.Bold)
                    } else {
                        TextButton(onClick = { store.duelRemove(c.id) }) { Text("✕", color = Bad) }
                    }
                }
            }
        }

        // ---- заявки и друзья ----
        if (cloud.friendsError.isNotEmpty()) Text(cloud.friendsError, color = Bad, fontSize = 13.sp)
        if (cloud.incoming.isNotEmpty()) Panel {
            Text("Входящие заявки · ${cloud.incoming.size}", fontWeight = FontWeight.Bold)
            cloud.incoming.forEach { p ->
                PersonRow(p) {
                    Row {
                        Button(onClick = { scope.launch { cloud.accept(p.id, store) } }) { Text("✓") }
                        TextButton(onClick = { scope.launch { cloud.removeFriend(p.id, store) } }) { Text("✕", color = Bad) }
                    }
                }
            }
        }
        Panel {
            Text("Друзья" + if (cloud.friends.isNotEmpty()) " · ${cloud.friends.size}" else "", fontWeight = FontWeight.Bold)
            if (cloud.friends.isEmpty()) Muted("Пока никого. Найди друга по нику выше и отправь заявку.")
            cloud.friends.forEach { p ->
                PersonRow(p) {
                    Row {
                        TextButton(onClick = { duelFor = p; duelErr = "" }) { Text("⚔️") }
                        TextButton(onClick = {
                            if (askRemove == p.id) { askRemove = ""; scope.launch { cloud.removeFriend(p.id, store) } } else askRemove = p.id
                        }) { Text(if (askRemove == p.id) "Точно?" else "Убрать", color = Bad) }
                    }
                }
            }
        }
        if (cloud.outgoing.isNotEmpty()) Panel {
            Text("Отправленные заявки", fontWeight = FontWeight.Bold)
            cloud.outgoing.forEach { p ->
                PersonRow(p) { TextButton(onClick = { scope.launch { cloud.removeFriend(p.id, store) } }) { Text("Отменить") } }
            }
        }

        // ---- аккаунт ----
        Panel {
            OutlinedButton(onClick = { cloud.signOut(); store.setPremium(0L) }) { Text("Выйти из аккаунта") }
            if (!askDelete) {
                TextButton(onClick = { askDelete = true }) { Text("Удалить аккаунт", color = Bad) }
            } else {
                Text("Аккаунт и данные в облаке удалятся навсегда. Прогресс на устройстве останется. Напиши слово УДАЛИТЬ.", color = Bad, fontSize = 13.sp)
                OutlinedTextField(value = deleteWord, onValueChange = { deleteWord = it }, singleLine = true, modifier = Modifier.fillMaxWidth())
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    Button(enabled = deleteWord.trim().uppercase() == "УДАЛИТЬ", onClick = {
                        scope.launch { if (cloud.deleteAccount()) store.setPremium(0L); askDelete = false; deleteWord = "" }
                    }) { Text("Удалить") }
                    OutlinedButton(onClick = { askDelete = false; deleteWord = "" }) { Text("Отмена") }
                }
            }
        }
        Spacer(Modifier.padding(8.dp))
    }
}
