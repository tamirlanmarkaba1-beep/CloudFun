package com.cloudfun.app.data

import android.content.Context
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.longPreferencesKey
import androidx.datastore.preferences.core.stringPreferencesKey
import androidx.datastore.preferences.preferencesDataStore
import kotlinx.coroutines.flow.first
import org.json.JSONArray
import org.json.JSONObject

private val Context.dataStore by preferencesDataStore(name = "cloudfun")

data class WorldSave(
    val id: String,
    val settings: WorldSettings,
    val day: Int = 1,
    val time: Float = 24f,
    val hp: Float = 20f,
    val hunger: Float = 20f,
    val x: Float? = null,
    val y: Float? = null,
    val inventory: Map<String, Int> = emptyMap(),
    val changes: Map<Int, String> = emptyMap(),
    val updated: Long = 0L
)

class Storage(private val context: Context) {
    private val profileKey = stringPreferencesKey("profile")
    private val worldsKey = stringPreferencesKey("worlds")

    private val updatedKey = longPreferencesKey("profile_updated")
    private val refreshKey = stringPreferencesKey("refresh_token")
    private val emailKey = stringPreferencesKey("email")
    private val databaseKey = stringPreferencesKey("database_url")

    data class Account(val refreshToken: String?, val email: String, val databaseUrl: String?, val updated: Long)

    suspend fun loadAccount(): Account {
        val data = context.dataStore.data.first()
        return Account(data[refreshKey], data[emailKey].orEmpty(), data[databaseKey], data[updatedKey] ?: 0L)
    }

    suspend fun saveToken(refreshToken: String, email: String) {
        context.dataStore.edit {
            it[refreshKey] = refreshToken
            it[emailKey] = email
        }
    }

    suspend fun saveDatabaseUrl(url: String) {
        context.dataStore.edit { it[databaseKey] = url }
    }

    suspend fun loadProfile(): Profile {
        val raw = context.dataStore.data.first()[profileKey] ?: return Profile()
        return runCatching { profileFrom(JSONObject(raw)) }.getOrDefault(Profile())
    }

    suspend fun saveProfile(profile: Profile, updated: Long) {
        context.dataStore.edit {
            it[profileKey] = profileTo(profile).toString()
            it[updatedKey] = updated
        }
    }

    suspend fun loadWorlds(): List<WorldSave> {
        val raw = context.dataStore.data.first()[worldsKey] ?: return emptyList()
        return runCatching {
            val array = JSONArray(raw)
            List(array.length()) { worldFrom(array.getJSONObject(it)) }
        }.getOrDefault(emptyList())
    }

    suspend fun saveWorlds(worlds: List<WorldSave>) {
        val array = JSONArray()
        worlds.forEach { array.put(worldTo(it)) }
        context.dataStore.edit { it[worldsKey] = array.toString() }
    }

    private fun profileTo(p: Profile) = JSONObject()
        .put("nick", p.nick)
        .put("status", p.status)
        .put("avatar", JSONArray(p.avatar))
        .put("elo", p.elo)
        .put("duelWins", p.duelWins)
        .put("duelLosses", p.duelLosses)
        .put("buildWins", p.buildWins)
        .put("emeralds", p.emeralds)
        .put("xp", p.xp)
        .put("owned", JSONArray(p.owned.toList()))
        .put("frame", p.frame ?: "")
        .put("nickColor", p.nickColor ?: "")
        .put("sound", p.sound)

    private fun profileFrom(j: JSONObject): Profile {
        val d = Profile()
        val avatar = j.optJSONArray("avatar")
        val owned = j.optJSONArray("owned")
        return Profile(
            nick = j.optString("nick", d.nick),
            status = j.optString("status", d.status),
            avatar = if (avatar != null && avatar.length() == 64) List(64) { avatar.getInt(it) } else d.avatar,
            elo = j.optInt("elo", d.elo),
            duelWins = j.optInt("duelWins"),
            duelLosses = j.optInt("duelLosses"),
            buildWins = j.optInt("buildWins"),
            emeralds = j.optInt("emeralds", d.emeralds),
            xp = j.optInt("xp"),
            owned = if (owned == null) emptySet() else List(owned.length()) { owned.getString(it) }.toSet(),
            frame = j.optString("frame").ifEmpty { null },
            nickColor = j.optString("nickColor").ifEmpty { null },
            sound = j.optBoolean("sound", true)
        )
    }

    private fun worldTo(w: WorldSave): JSONObject {
        val s = w.settings
        val inventory = JSONObject()
        w.inventory.forEach { inventory.put(it.key, it.value) }
        val changes = JSONObject()
        w.changes.forEach { changes.put(it.key.toString(), it.value) }
        val json = JSONObject()
            .put("id", w.id)
            .put("name", s.name)
            .put("seed", s.seed)
            .put("size", s.size.name)
            .put("biomes", JSONArray(s.biomes.map { it.name }))
            .put("caves", s.caves)
            .put("difficulty", s.difficulty.name)
            .put("day", w.day)
            .put("time", w.time.toDouble())
            .put("hp", w.hp.toDouble())
            .put("hunger", w.hunger.toDouble())
            .put("inventory", inventory)
            .put("changes", changes)
            .put("updated", w.updated)
        if (w.x != null && w.y != null) json.put("x", w.x.toDouble()).put("y", w.y.toDouble())
        return json
    }

    private fun worldFrom(j: JSONObject): WorldSave {
        val biomes = j.getJSONArray("biomes")
        val inventory = j.getJSONObject("inventory")
        val changes = j.getJSONObject("changes")
        return WorldSave(
            id = j.getString("id"),
            settings = WorldSettings(
                name = j.getString("name"),
                seed = j.getLong("seed"),
                size = WorldSize.valueOf(j.getString("size")),
                biomes = List(biomes.length()) { Biome.valueOf(biomes.getString(it)) }.toSet(),
                caves = j.getBoolean("caves"),
                difficulty = Difficulty.valueOf(j.getString("difficulty"))
            ),
            day = j.getInt("day"),
            time = j.getDouble("time").toFloat(),
            hp = j.getDouble("hp").toFloat(),
            hunger = j.getDouble("hunger").toFloat(),
            x = if (j.has("x")) j.getDouble("x").toFloat() else null,
            y = if (j.has("y")) j.getDouble("y").toFloat() else null,
            inventory = inventory.keys().asSequence().associateWith { inventory.getInt(it) },
            changes = changes.keys().asSequence().associate { it.toInt() to changes.getString(it) },
            updated = j.optLong("updated")
        )
    }
}
