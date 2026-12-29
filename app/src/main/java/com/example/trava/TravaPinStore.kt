package com.example.trava

import android.content.Context
import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.stringPreferencesKey
import androidx.datastore.preferences.preferencesDataStore
import kotlinx.coroutines.flow.first
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json

private val Context.travaDataStore: DataStore<Preferences> by preferencesDataStore(name = "trava_pin")

/**
 * Arquivo próprio, criado só quando um PIN é definido: sem ele a leitura devolve vazio; se ele
 * existe e não pode ser lido, a leitura lança e o app fica bloqueado. Por isso não há
 * tratador de corrupção nem valor padrão em caso de erro.
 */
class TravaPinStore(private val dataStore: DataStore<Preferences>) {

  constructor(context: Context) : this(context.applicationContext.travaDataStore)

  private val json = Json { ignoreUnknownKeys = true }

  /** null = sem PIN. */
  suspend fun ler(): TravaPinPrefs? = decodificar(dataStore.data.first()[CHAVE])

  suspend fun gravar(prefs: TravaPinPrefs?) {
    dataStore.edit {
      if (prefs == null) it.remove(CHAVE) else it[CHAVE] = json.encodeToString(prefs)
    }
  }

  private fun decodificar(raw: String?): TravaPinPrefs? =
    raw?.let { json.decodeFromString<TravaPinPrefs>(it) }

  private companion object {
    val CHAVE = stringPreferencesKey("trava_pin_json")
  }
}
