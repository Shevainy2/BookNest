package com.booknest.app.data

import com.booknest.app.data.local.BookEntity
import com.booknest.app.domain.model.SmartRules
import com.booknest.formats.ContentBlock
import com.google.gson.Gson
import com.google.gson.GsonBuilder
import com.google.gson.reflect.TypeToken

object JsonCodec {
    val gson: Gson = GsonBuilder().serializeNulls().create()
    private val blocksType = object : TypeToken<List<ContentBlock>>() {}.type

    fun encodeBlocks(blocks: List<ContentBlock>): String = gson.toJson(blocks)

    fun decodeBlocks(json: String): List<ContentBlock> = try {
        gson.fromJson<List<ContentBlock>>(json, blocksType) ?: emptyList()
    } catch (_: Exception) {
        emptyList()
    }

    fun encodeRules(rules: SmartRules): String = gson.toJson(rules)

    fun decodeRules(json: String?): SmartRules = try {
        if (json.isNullOrBlank()) SmartRules() else gson.fromJson(json, SmartRules::class.java) ?: SmartRules()
    } catch (_: Exception) {
        SmartRules()
    }
}

fun BookEntity.genreList(): List<String> = genres.split(',', ';')
    .map { it.trim() }
    .filter { it.isNotEmpty() }

fun BookEntity.authorList(): List<String> = author.split(',', ';')
    .map { it.trim() }
    .filter { it.isNotEmpty() }

fun sanitizeGenre(raw: String): String = raw.trim().lowercase()
