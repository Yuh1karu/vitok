package com.yuneko.app

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp

private fun rarityColor(r: Char): Color = Color(RARITY_COLOR[r] ?: 0xFF9AA4ADL)

// ───────────────────────── Магазин ─────────────────────────

@Composable
private fun ShopRow(icon: String, name: String, desc: String, action: @Composable () -> Unit) {
    Card(colors = CardDefaults.cardColors(containerColor = Surf), shape = RoundedCornerShape(16.dp)) {
        Row(Modifier.fillMaxWidth().padding(12.dp), verticalAlignment = Alignment.CenterVertically) {
            Text(icon, fontSize = 28.sp)
            Column(Modifier.weight(1f).padding(horizontal = 10.dp)) {
                Text(name, fontWeight = FontWeight.Bold)
                Text(desc, fontSize = 12.sp, color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
            action()
        }
    }
}

@Composable
private fun BuyButton(store: Store, id: String, label: String = "✨ " + priceOf(id)) {
    Button(
        onClick = { store.buy(id) },
        enabled = store.sparks >= priceOf(id),
        contentPadding = PaddingValues(horizontal = 12.dp),
    ) { Text(label) }
}

@Composable
fun ShopScreen(store: Store, modifier: Modifier = Modifier, onBack: () -> Unit) {
    val left = (store.boostUntil - System.currentTimeMillis()).coerceAtLeast(0L)
    Column(
        modifier = modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(16.dp),
        verticalArrangement = Arrangement.spacedBy(10.dp),
    ) {
        TextButton(onClick = onBack) { Text("← Назад") }
        Text("🛍 Магазин", fontSize = 24.sp, fontWeight = FontWeight.ExtraBold)
        Text(
            "У тебя ${store.sparks} ✨. Всё покупается за заработанные искры.",
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
        ShopRow(
            "❄️", "Заморозка серии",
            "Пропустил один день, а серия не сгорит. Применяется сама. Сейчас: ${store.freezes} из 3.",
        ) {
            if (store.freezes >= 3) Text("Макс.") else BuyButton(store, "frz")
        }
        ShopRow(
            "⚡", "Ускоритель искр",
            "+1 к множителю искр на сутки (до 3 суток запаса). С премиумом x3. " +
                if (left > 0) "Осталось ${left / 3_600_000L} ч ${left % 3_600_000L / 60_000L} м." else "Сейчас выключен.",
        ) {
            if (left >= 3 * DAY_MS - 60_000L) Text("Макс.")
            else BuyButton(store, "boost", "✨ $PRICE_BOOST" + if (left > 0) " +24 ч" else "")
        }
        Text(
            "Титулы: подпись под питомцем и в профиле. Носить можно один.",
            color = MaterialTheme.colorScheme.onSurfaceVariant, fontSize = 13.sp,
        )
        TITLES.forEach { t ->
            val own = t.id in store.titles
            val wearing = store.title == t.id
            ShopRow(
                t.emoji, t.name,
                t.desc + if (own) (if (wearing) " Сейчас надет." else " Куплено, можно надеть.") else "",
            ) {
                if (own) {
                    OutlinedButton(onClick = { store.wearTitle(if (wearing) "" else t.id) }) {
                        Text(if (wearing) "Снять" else "Надеть")
                    }
                } else {
                    BuyButton(store, "t_" + t.id)
                }
            }
        }
        Spacer(Modifier.padding(8.dp))
    }
}

// ───────────────────────── Достижения ─────────────────────────

@Composable
fun AchievementsScreen(store: Store, modifier: Modifier = Modifier, onBack: () -> Unit) {
    LazyColumn(
        modifier = modifier.fillMaxSize(),
        contentPadding = PaddingValues(16.dp),
        verticalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        item {
            Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                TextButton(onClick = onBack) { Text("← Назад") }
                Text("🏆 Достижения", fontSize = 24.sp, fontWeight = FontWeight.ExtraBold)
                Text(
                    "Получено ${store.ach.size} из ${ACH.size}. Награда выдаётся сама, как только цель выполнена.",
                    color = MaterialTheme.colorScheme.onSurfaceVariant, fontSize = 13.sp,
                )
            }
        }
        items(ACH.size) { i ->
            val a = ACH[i]
            val ok = a.id in store.ach
            val v = minOf(a.goal, store.achValue(a.id))
            Card(colors = CardDefaults.cardColors(containerColor = Surf), shape = RoundedCornerShape(16.dp)) {
                Row(Modifier.fillMaxWidth().padding(12.dp), verticalAlignment = Alignment.CenterVertically) {
                    Text(a.emoji, fontSize = 28.sp, modifier = Modifier.alpha(if (ok) 1f else 0.35f))
                    Column(Modifier.weight(1f).padding(horizontal = 10.dp), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                        Text(a.name, fontWeight = FontWeight.Bold, color = if (ok) Accent else MaterialTheme.colorScheme.onSurface)
                        Text(a.desc, fontSize = 12.sp, color = MaterialTheme.colorScheme.onSurfaceVariant)
                        if (!ok) {
                            LinearProgressIndicator(progress = { v / a.goal.toFloat() }, modifier = Modifier.fillMaxWidth())
                            Text("$v / ${a.goal} ${a.unit}", fontSize = 11.sp, color = MaterialTheme.colorScheme.onSurfaceVariant)
                        }
                    }
                    if (ok) Text("✅", fontSize = 20.sp)
                    else if (a.reward > 0) Text("+${a.reward} ✨", fontSize = 12.sp, color = Accent)
                }
            }
        }
    }
}

// ───────────────────────── Коллекция ─────────────────────────

/** Витрина профиля: до 3 выбранных предметов. */
@Composable
fun Showcase(store: Store) {
    val ids = store.showcase()
    if (ids.isEmpty()) return
    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        ids.forEach { id ->
            val item = ITEMS.firstOrNull { it.id == id }
            if (item != null) {
                Card(
                    colors = CardDefaults.cardColors(containerColor = Surf),
                    shape = RoundedCornerShape(14.dp),
                    border = BorderStroke(1.dp, rarityColor(item.rarity)),
                    modifier = Modifier.weight(1f),
                ) {
                    Column(Modifier.fillMaxWidth().padding(8.dp), horizontalAlignment = Alignment.CenterHorizontally) {
                        Text(item.emoji, fontSize = 28.sp)
                        Text(item.name, fontSize = 10.sp, maxLines = 2, textAlign = TextAlign.Center, lineHeight = 12.sp)
                    }
                }
            }
        }
    }
}

@Composable
private fun ItemCell(store: Store, item: Item, modifier: Modifier) {
    val n = store.owns(item.id)
    val c = rarityColor(item.rarity)
    val sel = item.id in store.colShow
    Card(
        colors = CardDefaults.cardColors(containerColor = Surf),
        shape = RoundedCornerShape(14.dp),
        border = BorderStroke(if (sel) 2.dp else 1.dp, if (sel) Accent else c.copy(alpha = if (n > 0) 0.9f else 0.3f)),
        modifier = modifier.clickable { store.toggleShow(item.id) },
    ) {
        Column(
            Modifier.fillMaxWidth().padding(vertical = 8.dp, horizontal = 2.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
        ) {
            Text(if (n > 0) item.emoji else "❔", fontSize = 26.sp)
            Text(
                if (n > 0) item.name else "???",
                fontSize = 10.sp, maxLines = 2, textAlign = TextAlign.Center, lineHeight = 12.sp,
            )
            if (n > 1) Text("×$n", fontSize = 10.sp, color = c)
        }
    }
}

@Composable
fun CollectionScreen(store: Store, modifier: Modifier = Modifier, onBack: () -> Unit) {
    val owned = ITEMS.count { store.owns(it.id) > 0 }
    Column(
        modifier = modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(16.dp),
        verticalArrangement = Arrangement.spacedBy(10.dp),
    ) {
        TextButton(onClick = onBack) { Text("← Назад") }
        Text("🎴 Коллекция: $owned из ${ITEMS.size}", fontSize = 22.sp, fontWeight = FontWeight.ExtraBold)
        Text(
            "Предметы выпадают за таймер фокуса от 10 минут, до 3 в день: шанс 75% от 10 минут и 100% от 20. " +
                "Чем дольше таймер, тем реже предмет. Значки выдаются за большие достижения. " +
                "Нажми на предмет, чтобы поставить его в витрину профиля (до 3).",
            color = MaterialTheme.colorScheme.onSurfaceVariant, fontSize = 12.sp,
        )
        Showcase(store)
        listOf('l', 'e', 'r', 'c').forEach { r ->
            val list = ITEMS.filter { it.rarity == r }.sortedByDescending { store.owns(it.id) }
            Text(RARITY_NAME[r] ?: "", color = rarityColor(r), fontWeight = FontWeight.Bold, fontSize = 13.sp)
            list.chunked(4).forEach { rowItems ->
                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    rowItems.forEach { item -> ItemCell(store, item, Modifier.weight(1f)) }
                    repeat(4 - rowItems.size) { Spacer(Modifier.weight(1f)) }
                }
            }
        }
        Spacer(Modifier.padding(8.dp))
    }
}
