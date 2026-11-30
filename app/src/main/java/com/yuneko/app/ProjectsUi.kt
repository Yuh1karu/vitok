package com.yuneko.app

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp

@Composable
fun ProjectsScreen(store: Store, modifier: Modifier = Modifier, onBack: () -> Unit) {
    var sel by remember { mutableStateOf(-1) }
    BackHandler(enabled = sel >= 0) { sel = -1 }
    Column(
        modifier = modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(16.dp),
        verticalArrangement = Arrangement.spacedBy(10.dp),
    ) {
        if (sel < 0) {
            TextButton(onClick = onBack) { Text("← Назад") }
            Text("🛠 Мини-проекты", fontSize = 24.sp, fontWeight = FontWeight.ExtraBold)
            Text(
                "${store.mpDone.size} из ${MINI.size} готово. Небольшие проекты по шагам, после уроков бэкенда.",
                color = MaterialTheme.colorScheme.onSurfaceVariant, fontSize = 13.sp,
            )
            MINI.forEachIndexed { i, p ->
                val done = p.id in store.mpDone
                val n = p.lessons.count { it in store.lessonsDone }
                Card(
                    colors = CardDefaults.cardColors(containerColor = Surf),
                    shape = RoundedCornerShape(16.dp),
                    modifier = Modifier.fillMaxWidth().clickable { sel = i },
                ) {
                    Column(Modifier.padding(14.dp)) {
                        Text((if (done) "✅ " else p.icon + " ") + p.title, fontWeight = FontWeight.Bold)
                        Text(
                            if (done) "Готово" else if (n == p.lessons.size) "Можно начинать" else "Пройдено уроков: $n из ${p.lessons.size}",
                            fontSize = 12.sp, color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                }
            }
        } else {
            val p = MINI[sel]
            val c = store.mpChecks[p.id] ?: emptySet()
            val n = p.lessons.count { it in store.lessonsDone }
            val all = p.checks.indices.all { it in c }
            TextButton(onClick = { sel = -1 }) { Text("← К списку проектов") }
            Text(p.icon + " " + p.title, fontSize = 22.sp, fontWeight = FontWeight.ExtraBold)
            Text(p.goal)
            if (n < p.lessons.size) {
                Text("Лучше сначала пройти уроки по теме: $n из ${p.lessons.size}.", fontSize = 12.sp, color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
            p.steps.forEachIndexed { j, st ->
                Text("Шаг ${j + 1}. " + st.first, fontWeight = FontWeight.SemiBold)
                if (st.second.isNotEmpty()) {
                    Card(colors = CardDefaults.cardColors(containerColor = Surf), shape = RoundedCornerShape(12.dp), modifier = Modifier.fillMaxWidth()) {
                        Text(st.second, Modifier.padding(12.dp), fontFamily = FontFamily.Monospace, fontSize = 12.sp)
                    }
                }
            }
            Text("Проверь себя", fontWeight = FontWeight.Bold)
            p.checks.forEachIndexed { j, x ->
                Card(
                    colors = CardDefaults.cardColors(containerColor = Surf),
                    shape = RoundedCornerShape(12.dp),
                    modifier = Modifier.fillMaxWidth().clickable { store.mpToggle(p.id, j) },
                ) {
                    Text((if (j in c) "✅ " else "⬜ ") + x, Modifier.padding(12.dp))
                }
            }
            if (p.id in store.mpDone) {
                Text("Проект готов. Молодец!", color = Good, fontWeight = FontWeight.Bold)
            } else {
                Button(onClick = { store.mpFinish(p) }, enabled = all) {
                    Text(if (all) "Проект готов" else "Отметь все пункты проверки")
                }
            }
        }
        Spacer(Modifier.padding(8.dp))
    }
}

@Composable
fun GlossaryScreen(modifier: Modifier = Modifier, onBack: () -> Unit) {
    var q by remember { mutableStateOf("") }
    val list = GLOSS.filter { q.isBlank() || it.first.contains(q.trim(), true) || it.second.contains(q.trim(), true) }
    Column(
        modifier = modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(16.dp),
        verticalArrangement = Arrangement.spacedBy(10.dp),
    ) {
        TextButton(onClick = onBack) { Text("← Назад") }
        Text("📖 Словарь", fontSize = 24.sp, fontWeight = FontWeight.ExtraBold)
        OutlinedTextField(
            value = q, onValueChange = { q = it }, singleLine = true,
            modifier = Modifier.fillMaxWidth(), placeholder = { Text("Поиск по терминам") },
        )
        if (list.isEmpty()) Text("Ничего не найдено", color = MaterialTheme.colorScheme.onSurfaceVariant)
        list.forEach { g ->
            Card(colors = CardDefaults.cardColors(containerColor = Surf), shape = RoundedCornerShape(14.dp), modifier = Modifier.fillMaxWidth()) {
                Column(Modifier.padding(12.dp)) {
                    Text(g.first, fontWeight = FontWeight.Bold, color = Accent)
                    Text(g.second, fontSize = 14.sp)
                }
            }
        }
        Spacer(Modifier.padding(8.dp))
    }
}
