package com.yuneko.app

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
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
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp

@Composable
private fun Swatch(color: Long, selected: Boolean, locked: Boolean, onClick: () -> Unit) {
    Box(
        modifier = Modifier
            .size(44.dp)
            .background(Color(color), CircleShape)
            .border(if (selected) 3.dp else 1.dp, if (selected) Color.White else Color(0x55FFFFFF), CircleShape)
            .clickable { onClick() },
        contentAlignment = Alignment.Center,
    ) {
        if (locked) Text("⭐", fontSize = 14.sp)
    }
}

/** Цвета, шрифт и чёрный фон. Часть настроек только для премиума. */
@Composable
fun ThemeScreen(store: Store, modifier: Modifier = Modifier, onBack: () -> Unit) {
    val prem = store.isPremium()
    val cur = store.accentNow()
    var hex by remember { mutableStateOf("") }
    var hexErr by remember { mutableStateOf("") }
    Column(
        modifier = modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(16.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        TextButton(onClick = onBack) { Text("← Назад") }
        Text("🎨 Тема и стиль", fontSize = 24.sp, fontWeight = FontWeight.ExtraBold)
        Text(
            if (prem) "Премиум активен: доступны все цвета, свой цвет и шрифты."
            else "Значком ⭐ отмечено то, что открывает премиум (Профиль).",
            color = MaterialTheme.colorScheme.onSurfaceVariant, fontSize = 13.sp,
        )

        Card(colors = CardDefaults.cardColors(containerColor = Surf), shape = RoundedCornerShape(16.dp), modifier = Modifier.fillMaxWidth()) {
            Column(Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                Text("Цвет акцента", fontWeight = FontWeight.Bold)
                Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                    FREE_ACCENTS.forEach { (_, c) -> Swatch(c, cur == c, false) { store.setAccent(c) } }
                }
                Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                    PREM_ACCENTS.forEach { (_, c) -> Swatch(c, cur == c, !prem) { store.setAccent(c) } }
                }
                Text("Свой цвет ⭐", fontSize = 13.sp, color = MaterialTheme.colorScheme.onSurfaceVariant)
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
                    OutlinedTextField(
                        value = hex, onValueChange = { hex = it; hexErr = "" }, singleLine = true,
                        modifier = Modifier.weight(1f), placeholder = { Text("#RRGGBB") }, enabled = prem,
                    )
                    Button(enabled = prem, onClick = {
                        val h = hex.trim().removePrefix("#")
                        val v = if (Regex("^[0-9a-fA-F]{6}$").matches(h)) h.toLong(16) else -1L
                        if (v < 0L) hexErr = "Нужен цвет вроде #7CC4FF" else store.setAccent(0xFF000000L or v)
                    }) { Text("Применить") }
                }
                if (hexErr.isNotEmpty()) Text(hexErr, color = Bad, fontSize = 12.sp)
            }
        }

        Card(colors = CardDefaults.cardColors(containerColor = Surf), shape = RoundedCornerShape(16.dp), modifier = Modifier.fillMaxWidth()) {
            Row(Modifier.padding(14.dp), verticalAlignment = Alignment.CenterVertically) {
                Column(Modifier.weight(1f)) {
                    Text("Чёрный фон", fontWeight = FontWeight.Bold)
                    Text("Чисто чёрный для AMOLED-экранов.", fontSize = 12.sp, color = MaterialTheme.colorScheme.onSurfaceVariant)
                }
                Switch(checked = store.themeAmoled, onCheckedChange = { store.setAmoled(it) })
            }
        }

        Card(colors = CardDefaults.cardColors(containerColor = Surf), shape = RoundedCornerShape(16.dp), modifier = Modifier.fillMaxWidth()) {
            Column(Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Text("Шрифт интерфейса", fontWeight = FontWeight.Bold)
                FONT_CHOICES.forEach { (id, label) ->
                    val on = store.fontNow() == id
                    val text = label + if (id.isNotEmpty() && !prem) " ⭐" else ""
                    if (on) Button(onClick = { store.setFont(id) }, modifier = Modifier.fillMaxWidth()) { Text(text) }
                    else OutlinedButton(onClick = { store.setFont(id) }, modifier = Modifier.fillMaxWidth()) { Text(text) }
                }
            }
        }

        OutlinedButton(onClick = { store.setAccent(ACCENT_DEFAULT); store.setAmoled(false); store.setFont("") }) {
            Text("Сбросить тему")
        }
        Spacer(Modifier.padding(8.dp))
    }
}
