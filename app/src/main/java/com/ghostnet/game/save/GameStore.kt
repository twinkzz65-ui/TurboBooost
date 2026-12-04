package com.ghostnet.game.save

import android.content.Context
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.stringPreferencesKey
import androidx.datastore.preferences.preferencesDataStore
import kotlinx.coroutines.flow.first

private val Context.gameDataStore by preferencesDataStore(name = "ghostnet")

/** Офлайн-хранилище одного слота сохранения (DataStore Preferences). */
class GameStore(private val context: Context) {
    private val key = stringPreferencesKey("save_v1")

    suspend fun load(): String? = context.gameDataStore.data.first()[key]

    suspend fun save(text: String) {
        context.gameDataStore.edit { it[key] = text }
    }

    suspend fun clear() {
        context.gameDataStore.edit { it.remove(key) }
    }
}
