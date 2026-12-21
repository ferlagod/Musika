package com.ferlagod.musika.data.local.db

import kotlinx.serialization.json.Json
import kotlinx.serialization.json.int
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File

/**
 * La migración manual 5 → 6 debe crear exactamente la tabla que Room espera (si no, la base de datos
 * no abriría tras actualizar). Se compara con el esquema exportado en `app/schemas`.
 */
class MigrationSchemaTest {
    private val schemaDir = File("schemas/com.ferlagod.musika.data.local.db.MusikaDatabase")

    private fun schema(version: Int) =
        Json.parseToJsonElement(File(schemaDir, "$version.json").readText()).jsonObject.getValue("database").jsonObject

    @Test
    fun `la tabla de la migracion coincide con el esquema 6`() {
        val db = schema(6)
        assertEquals(6, db.getValue("version").jsonPrimitive.int)
        val entity = db.getValue("entities").jsonArray.map { it.jsonObject }
            .single { it.getValue("tableName").jsonPrimitive.content == "lyrics_cache" }
        val expected = entity.getValue("createSql").jsonPrimitive.content.replace("\${TABLE_NAME}", "lyrics_cache")
        assertEquals(expected, Migrations.CREATE_LYRICS_CACHE_6)
    }

    @Test
    fun `la migracion solo anade tablas, no toca las existentes`() {
        fun tables(v: Int) = schema(v).getValue("entities").jsonArray.associate {
            val o = it.jsonObject
            o.getValue("tableName").jsonPrimitive.content to o.getValue("createSql").jsonPrimitive.content
        }
        val v5 = tables(5)
        val v6 = tables(6)
        assertEquals(setOf("lyrics_cache"), v6.keys - v5.keys)
        v5.forEach { (name, sql) -> assertEquals("La tabla $name cambió", sql, v6[name]) }
        assertTrue(Migrations.ALL.any { it.startVersion == 5 && it.endVersion == 6 })
    }

    @Test
    fun `la migracion 6 a 7 crea exactamente las tablas e indices del esquema 7`() {
        val db = schema(7)
        assertEquals(7, db.getValue("version").jsonPrimitive.int)
        val entities = db.getValue("entities").jsonArray.map { it.jsonObject }
        val expected = entities.filter {
            it.getValue("tableName").jsonPrimitive.content in setOf("discover_feedback", "skip_events", "discover_impressions")
        }.flatMap { e ->
            val table = e.getValue("tableName").jsonPrimitive.content
            val indices = e["indices"]?.jsonArray.orEmpty().map { it.jsonObject.getValue("createSql").jsonPrimitive.content }
            (listOf(e.getValue("createSql").jsonPrimitive.content) + indices).map { it.replace("\${TABLE_NAME}", table) }
        }
        assertEquals(expected.sorted(), Migrations.CREATE_7.sorted())

        fun tables(v: Int) = schema(v).getValue("entities").jsonArray.associate {
            val o = it.jsonObject
            o.getValue("tableName").jsonPrimitive.content to o.getValue("createSql").jsonPrimitive.content
        }
        val v6 = tables(6)
        val v7 = tables(7)
        assertEquals(setOf("discover_feedback", "skip_events", "discover_impressions"), v7.keys - v6.keys)
        v6.forEach { (name, sql) -> assertEquals("La tabla $name cambió", sql, v7[name]) }
        assertTrue(Migrations.ALL.any { it.startVersion == 6 && it.endVersion == 7 })
    }
}
