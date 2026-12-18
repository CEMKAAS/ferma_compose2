package com.zaroslikov.assistant.nlu

import com.google.gson.GsonBuilder
import com.google.gson.JsonParser
import java.time.LocalDate

private val gson = GsonBuilder().serializeNulls().disableHtmlEscaping().create()

fun main() {
    System.`in`.bufferedReader(Charsets.UTF_8).forEachLine { line ->
        val input = JsonParser.parseString(line).asJsonObject
        val text = input["text"].asString
        val intent = input["intent"].asString
        val today = LocalDate.parse(input["today"].asString)
        val start = System.nanoTime()
        val fs = fragments(text, intent, today)
        val extracted = System.nanoTime()
        val roles = rules(text, intent, fs)
        val assigned = System.nanoTime()
        val checked = checkRoles(text, intent, fs, roles.mapIndexed { i, role -> i + 1 to role })
        val end = System.nanoTime()
        val row = linkedMapOf<String, Any>(
            "id" to input["id"].asString, "fs" to fs, "rules" to roles, "checked" to checked,
            "extract_ns" to extracted - start, "rules_ns" to assigned - extracted, "check_ns" to end - assigned
        )
        if (input.has("model")) {
            val links = input["model"].asString.split(" ").filter { it.isNotEmpty() }.map {
                it.substringBefore(':').toInt() to it.substringAfter(':')
            }
            val begin = System.nanoTime()
            row["hybrid"] = checkRoles(text, intent, fs, links)
            row["hybrid_ns"] = System.nanoTime() - begin
        }
        println(gson.toJson(row))
    }
}
