package com.monitorelectrico.app.settings

import android.content.Context
import android.util.Base64
import org.json.JSONArray
import org.json.JSONObject

data class CircuitoSeleccionado(
    val nombre: String,
    val etiqueta: String = ""
)

class PreferenciasAlertas(context: Context) {

    private val preferencias = context.getSharedPreferences(
        "preferencias_alertas",
        Context.MODE_PRIVATE
    )

    private val intervalosPermitidos = setOf(5, 10, 15, 20, 30, 60)


    fun obtenerCircuitosSeleccionados(): List<CircuitoSeleccionado> {
        if (!preferencias.contains("circuitos_seleccionados")) {
            return emptyList()
        }

        return try {
            val json = JSONArray(
                preferencias.getString("circuitos_seleccionados", "[]")
            )

            val resultado = mutableListOf<CircuitoSeleccionado>()

            for (i in 0 until json.length()) {
                val elemento = json.optJSONObject(i) ?: continue
                val nombre = elemento.optString("nombre", "").trim()

                if (nombre.isNotEmpty() &&
                    resultado.none { it.nombre == nombre }
                ) {
                    resultado.add(
                        CircuitoSeleccionado(
                            nombre = nombre,
                            etiqueta = elemento.optString("etiqueta", "")
                        )
                    )
                }
            }

            resultado

        } catch (e: Exception) {
            emptyList()
        }
    }

    fun guardarCircuitosSeleccionados(
        circuitos: List<CircuitoSeleccionado>
    ) {
        val json = JSONArray()

        circuitos
            .filter { it.nombre.isNotBlank() }
            .distinctBy { it.nombre }
            .forEach { circuito ->
                json.put(
                    JSONObject().apply {
                        put("nombre", circuito.nombre)
                        put("etiqueta", circuito.etiqueta)
                    }
                )
            }

        preferencias.edit()
            .putString("circuitos_seleccionados", json.toString())
            .apply()
    }

    fun agregarCircuito(
        nombre: String,
        etiqueta: String = ""
    ) {
        if (nombre.isBlank()) return

        val actuales = obtenerCircuitosSeleccionados().toMutableList()

        if (actuales.none { it.nombre == nombre }) {
            actuales.add(CircuitoSeleccionado(nombre, etiqueta))
            guardarCircuitosSeleccionados(actuales)
        }
    }

    fun quitarCircuito(nombre: String) {
        guardarCircuitosSeleccionados(
            obtenerCircuitosSeleccionados().filterNot {
                it.nombre == nombre
            }
        )
    }

    fun actualizarEtiqueta(
        nombre: String,
        etiqueta: String
    ) {
        val actualizados = obtenerCircuitosSeleccionados().map {
            if (it.nombre == nombre) {
                it.copy(etiqueta = etiqueta)
            } else {
                it
            }
        }

        guardarCircuitosSeleccionados(actualizados)
    }

    fun estaSeleccionado(nombre: String): Boolean {
        return obtenerCircuitosSeleccionados().any {
            it.nombre == nombre
        }
    }

    fun obtenerEtiqueta(nombre: String): String {
        return obtenerCircuitosSeleccionados()
            .firstOrNull { it.nombre == nombre }
            ?.etiqueta ?: ""
    }

    fun guardarMinutos(nombre: String, minutos: Int) {
        val valor = if (minutos in intervalosPermitidos) {
            minutos
        } else {
            10
        }

        preferencias.edit()
            .putInt(claveIntervalo(nombre), valor)
            .apply()
    }

    fun obtenerMinutos(nombre: String): Int {
        val clave = claveIntervalo(nombre)

        if (preferencias.contains(clave)) {
            return preferencias.getInt(clave, 10)
                .takeIf { it in intervalosPermitidos } ?: 10
        }

        // Conserva las preferencias de la versión anterior.
        val antiguo = when (nombre) {
            "Cto 3" -> "minutos_cto3"
            "Piedra Blanca" -> "minutos_piedra"
            else -> null
        }

        return if (antiguo != null) {
            preferencias.getInt(antiguo, 10)
                .takeIf { it in intervalosPermitidos } ?: 10
        } else {
            10
        }
    }

    fun guardarMinutosCto3(minutos: Int) {
        guardarMinutos("Cto 3", minutos)
        preferencias.edit().putInt("minutos_cto3", minutos).apply()
    }

    fun guardarMinutosPiedra(minutos: Int) {
        guardarMinutos("Piedra Blanca", minutos)
        preferencias.edit().putInt("minutos_piedra", minutos).apply()
    }

    fun obtenerMinutosCto3(): Int =
        obtenerMinutos("Cto 3")

    fun obtenerMinutosPiedra(): Int =
        obtenerMinutos("Piedra Blanca")

    private fun claveIntervalo(nombre: String): String {
        val codificado = Base64.encodeToString(
            nombre.toByteArray(Charsets.UTF_8),
            Base64.URL_SAFE or Base64.NO_WRAP or Base64.NO_PADDING
        )

        return "intervalo_$codificado"
    }
}
