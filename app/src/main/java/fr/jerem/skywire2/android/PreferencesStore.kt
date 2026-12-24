package fr.jerem.skywire2.android

import android.content.Context
import androidx.core.content.edit
import fr.jerem.skywire2.game.Store

private const val KEY = "save"

class PreferencesStore(context: Context) : Store {
    private val preferences = context.getSharedPreferences("skywire2", Context.MODE_PRIVATE)

    override fun read() = preferences.getString(KEY, null)
    override fun write(document: String) = preferences.edit { putString(KEY, document) }
}
