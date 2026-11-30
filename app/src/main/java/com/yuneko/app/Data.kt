package com.yuneko.app

import android.content.Context
import org.json.JSONArray

data class Lesson(
    val id: String,
    val title: String,
    val reward: Int,
    val summary: String,
    val code: String,
    val question: String,
    val options: List<String>,
    val answer: Int,
    val theory: List<String>,
    val formulas: List<String>,
    val example: String,
    val mistake: String,
)

data class Habit(val id: String, val name: String, val remind: String = "")

data class PetStage(val minStreak: Int, val emoji: String, val name: String)

val PET_STAGES = listOf(
    PetStage(0, "😴", "Спящий котёнок"),
    PetStage(1, "🐱", "Котёнок"),
    PetStage(3, "😺", "Юнеко"),
    PetStage(7, "😸", "Взрослый кот"),
    PetStage(14, "😻", "Кот-герой"),
    PetStage(30, "👑", "Кот-король"),
)

fun petFor(streak: Int): PetStage = PET_STAGES.last { streak >= it.minStreak }

private fun JSONArray.strings(): List<String> = List(length()) { getString(it) }

data class Course(val id: String, val name: String, val icon: String, val desc: String, val lessons: List<Lesson>)

const val PART_SIZE = 10
const val PASS_PERCENT = 80

fun partCount(c: Course) = (c.lessons.size + PART_SIZE - 1) / PART_SIZE
fun hasCheck(c: Course, part: Int) = (part + 1) * PART_SIZE < c.lessons.size
fun partLessons(c: Course, part: Int) = c.lessons.drop(part * PART_SIZE).take(PART_SIZE)

private fun parseLessons(ctx: Context, file: String): List<Lesson> {
    val text = ctx.assets.open(file).bufferedReader(Charsets.UTF_8).use { it.readText() }
    val arr = JSONArray(text)
    return List(arr.length()) { i ->
        val o = arr.getJSONObject(i)
        Lesson(
            id = o.getString("id"),
            title = o.getString("n"),
            reward = o.getInt("c"),
            summary = o.getString("t"),
            code = o.getString("code"),
            question = o.getString("q"),
            options = o.getJSONArray("o").strings(),
            answer = o.getInt("a"),
            theory = o.getJSONArray("x").strings(),
            formulas = o.getJSONArray("f").strings(),
            example = o.optString("r", ""),
            mistake = o.optString("e", ""),
        )
    }
}

fun loadCourses(ctx: Context): List<Course> = listOf(
    Course("py", "Python", "🐍", "От нуля до Senior", parseLessons(ctx, "python.json")),
    Course("en", "Английский", "🇬🇧", "Слова, грамматика, фразы до B2", parseLessons(ctx, "english.json")),
    Course("lu", "Lua", "🎮", "Скрипты для Roblox", parseLessons(ctx, "lua.json")),
    Course("be", "Бэкенд", "🛠️", "Серверы, базы, API", parseLessons(ctx, "backend.json")),
    Course("tg", "Телеграм-боты", "🤖", "Боты на Python", parseLessons(ctx, "tg.json")),
)
