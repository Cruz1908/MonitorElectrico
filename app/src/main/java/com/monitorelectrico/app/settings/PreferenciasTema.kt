package com.monitorelectrico.app.settings

import android.content.Context
import androidx.appcompat.app.AppCompatDelegate

class PreferenciasTema(context: Context) {

    private val preferencias = context.getSharedPreferences(
        "preferencias_tema",
        Context.MODE_PRIVATE
    )

    fun obtenerTema(): String {
        return preferencias.getString("tema", "AUTO") ?: "AUTO"
    }

    fun guardarTema(tema: String) {
        preferencias.edit().putString("tema", tema).apply()

        val modo = when (tema) {
            "CLARO" -> AppCompatDelegate.MODE_NIGHT_NO
            "OSCURO" -> AppCompatDelegate.MODE_NIGHT_YES
            else -> AppCompatDelegate.MODE_NIGHT_FOLLOW_SYSTEM
        }

        AppCompatDelegate.setDefaultNightMode(modo)
    }

    fun aplicarTemaGuardado() {
        val modo = when (obtenerTema()) {
            "CLARO" -> AppCompatDelegate.MODE_NIGHT_NO
            "OSCURO" -> AppCompatDelegate.MODE_NIGHT_YES
            else -> AppCompatDelegate.MODE_NIGHT_FOLLOW_SYSTEM
        }

        AppCompatDelegate.setDefaultNightMode(modo)
    }
}
