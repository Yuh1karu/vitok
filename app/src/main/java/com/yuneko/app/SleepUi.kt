package com.yuneko.app

import android.app.TimePickerDialog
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
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

private fun two(n: Int) = n.toString().padStart(2, '0')

@Composable
fun SleepScreen(store: Store, modifier: Modifier = Modifier, onBack: () -> Unit) {
    val ctx = LocalContext.current
    val tf = remember { SimpleDateFormat("HH:mm", Locale.getDefault()) }
    val df = remember { SimpleDateFormat("d MMM", Locale.getDefault()) }
    var bedH by remember { mutableStateOf(23) }
    var bedM by remember { mutableStateOf(0) }
    var wakeH by remember { mutableStateOf(7) }
    var wakeM by remember { mutableStateOf(0) }
    var err by remember { mutableStateOf("") }

    val recent = store.nights.takeLast(7)
    val avgMs = if (recent.isEmpty()) 0L else recent.sumOf { store.slpMs(it) } / recent.size
    val startIdx = maxOf(0, store.nights.size - 7)
    val scores = (startIdx until store.nights.size).map { store.scoreAt(it) }
    val avgScore = if (scores.isEmpty()) 0 else scores.sum() / scores.size

    Column(
        modifier = modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(16.dp),
        verticalArrangement = Arrangement.spacedBy(10.dp),
    ) {
        TextButton(onClick = onBack) { Text("← Назад") }
        Text("😴 Сон", fontSize = 24.sp, fontWeight = FontWeight.ExtraBold)
        Text(
            "Цель: 8 часов. Оценка ночи: длительность (до 70) и ровное время отхода ко сну (до 30). За хороший сон дают искры, раз в день.",
            color = MaterialTheme.colorScheme.onSurfaceVariant, fontSize = 13.sp,
        )

        Card(colors = CardDefaults.cardColors(containerColor = Surf), shape = RoundedCornerShape(16.dp), modifier = Modifier.fillMaxWidth()) {
            Column(Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                if (store.sleepNow != 0L) {
                    Text("Спишь с ${tf.format(Date(store.sleepNow))}", fontWeight = FontWeight.Bold)
                    Button(onClick = { store.sleepToggle() }) { Text("☀️ Проснулся") }
                } else {
                    Text("Ложишься спать?", fontWeight = FontWeight.Bold)
                    Button(onClick = { store.sleepToggle() }) { Text("🌙 Лёг спать") }
                }
            }
        }

        Card(colors = CardDefaults.cardColors(containerColor = Surf), shape = RoundedCornerShape(16.dp), modifier = Modifier.fillMaxWidth()) {
            Column(Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Text("Записать ночь вручную", fontWeight = FontWeight.Bold)
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
                    OutlinedButton(onClick = {
                        TimePickerDialog(ctx, { _, h, m -> bedH = h; bedM = m }, bedH, bedM, true).show()
                    }) { Text("Лёг ${two(bedH)}:${two(bedM)}") }
                    OutlinedButton(onClick = {
                        TimePickerDialog(ctx, { _, h, m -> wakeH = h; wakeM = m }, wakeH, wakeM, true).show()
                    }) { Text("Встал ${two(wakeH)}:${two(wakeM)}") }
                }
                Button(onClick = { err = store.sleepAdd(bedH, bedM, wakeH, wakeM) ?: "" }) { Text("Записать") }
                if (err.isNotEmpty()) Text(err, color = Bad, fontSize = 13.sp)
            }
        }

        Card(colors = CardDefaults.cardColors(containerColor = Surf), shape = RoundedCornerShape(16.dp), modifier = Modifier.fillMaxWidth()) {
            Column(Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                Text("Статистика за последние 7 ночей", fontWeight = FontWeight.Bold)
                Text("Средний сон: " + if (recent.isEmpty()) "нет данных" else store.hm(avgMs))
                Text("Средняя оценка: " + if (scores.isEmpty()) "нет данных" else "$avgScore%")
                Text("Лучшая серия по 7,5 ч и больше: ${store.sleepBest()}")
                Text("Ночей записано: ${store.nights.size}")
            }
        }

        if (store.nights.isNotEmpty()) Text("Последние ночи", fontWeight = FontWeight.Bold)
        for (i in store.nights.indices.reversed().take(14)) {
            val n = store.nights[i]
            val v = store.scoreAt(i)
            val label = if (v >= 80) "Хороший" else if (v >= 60) "Так себе" else "Плохой"
            val col = if (v >= 80) Color(0xFF4CC76A) else if (v >= 60) Color(0xFFF2C744) else Color(0xFFEF5B4F)
            Card(colors = CardDefaults.cardColors(containerColor = Surf), shape = RoundedCornerShape(14.dp), modifier = Modifier.fillMaxWidth()) {
                Row(Modifier.padding(12.dp), verticalAlignment = Alignment.CenterVertically) {
                    Column(Modifier.weight(1f)) {
                        Text(df.format(Date(n.e)) + ": " + store.hm(store.slpMs(n)), fontWeight = FontWeight.SemiBold)
                        Text(
                            tf.format(Date(n.s)) + " – " + tf.format(Date(n.e)) + if (!store.isNight(n)) " (дневной сон)" else "",
                            fontSize = 12.sp, color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                    Text("$v% $label", color = col, fontWeight = FontWeight.Bold, fontSize = 13.sp)
                    TextButton(onClick = { store.sleepRemove(n.e) }) { Text("✕", color = Bad) }
                }
            }
        }
        Spacer(Modifier.padding(8.dp))
    }
}
