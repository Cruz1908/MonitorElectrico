package com.monitorelectrico.app

import android.app.AlertDialog
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.graphics.Color
import android.graphics.Typeface
import android.graphics.drawable.GradientDrawable
import android.view.Gravity
import android.view.View
import android.view.ViewGroup
import android.widget.*
import androidx.appcompat.app.AppCompatActivity
import androidx.appcompat.widget.Toolbar
import androidx.core.content.ContextCompat
import androidx.core.view.ViewCompat
import androidx.core.view.WindowInsetsCompat
import com.google.android.material.bottomnavigation.BottomNavigationView
import com.google.android.material.card.MaterialCardView
import com.monitorelectrico.app.network.MonitorApi
import com.monitorelectrico.app.network.AlmacenEstadoLocal
import com.monitorelectrico.app.network.CircuitoCatalogo
import com.monitorelectrico.app.network.EstadoCircuito
import com.monitorelectrico.app.settings.CircuitoSeleccionado
import com.monitorelectrico.app.settings.PreferenciasAlertas
import com.monitorelectrico.app.settings.PreferenciasTema

class MainActivity : AppCompatActivity() {

    private val apiUrl = "http://209.38.244.140:25574"
    private lateinit var api: MonitorApi
    private lateinit var preferencias: PreferenciasAlertas
    private lateinit var almacenLocal: AlmacenEstadoLocal
    private lateinit var preferenciasTema: PreferenciasTema
    private lateinit var actualizador: ActualizadorApp
    private var comprobacionActualizacionIniciada = false

    private lateinit var raiz: View
    private lateinit var toolbar: Toolbar
    private lateinit var contenido: FrameLayout
    private lateinit var navegacion: BottomNavigationView

    private val catalogo = mutableListOf<CircuitoCatalogo>()
    private val estados = linkedMapOf<String, EstadoCircuito>()
    private var pantallaActual = PANTALLA_INICIO
    private var filtroCircuitos = ""
    private var consultandoEstados = false
    private val manejadorActualizacion = Handler(Looper.getMainLooper())
    private val tareaActualizacion = object : Runnable {
        override fun run() {
            if (::preferencias.isInitialized && catalogoCargado) {
                consultarEstadosSeleccionados()
            }
            manejadorActualizacion.postDelayed(this, 60_000L)
        }
    }
    private var catalogoCargado = false

    private val azul by lazy { color(R.color.brand_primary) }
    private val fondo by lazy { color(R.color.screen_background) }
    private val tarjeta by lazy { color(R.color.card_background) }
    private val textoPrincipal by lazy { color(R.color.heading_text) }
    private val textoSecundario by lazy { color(R.color.muted_text) }
    private val verde by lazy { color(R.color.success_text) }
    private val rojo by lazy { color(R.color.danger_text) }
    private val naranja by lazy { color(R.color.warning_text) }

    companion object {
        private const val PANTALLA_INICIO = 1
        private const val PANTALLA_CIRCUITOS = 2
        private const val PANTALLA_ALERTAS = 3
        private const val PANTALLA_HISTORIAL = 4
        private const val PANTALLA_AJUSTES = 5

        private const val MENU_INICIO = 101
        private const val MENU_CIRCUITOS = 102
        private const val MENU_ALERTAS = 103
        private const val MENU_HISTORIAL = 104
        private const val MENU_AJUSTES = 105
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        preferenciasTema = PreferenciasTema(this)
        preferenciasTema.aplicarTemaGuardado()
        super.onCreate(savedInstanceState)

        setContentView(R.layout.activity_main)

        raiz = findViewById(R.id.raizPrincipal)
        toolbar = findViewById(R.id.toolbar)
        contenido = findViewById(R.id.contenido)
        navegacion = findViewById(R.id.navegacion)

        preferencias = PreferenciasAlertas(this)
        api = MonitorApi(apiUrl)
        almacenLocal = AlmacenEstadoLocal(this)
        cargarEstadosLocales()
        actualizador = ActualizadorApp(this)

        configurarVentanas()
        configurarBarraSuperior()
        configurarNavegacion()

        mostrarPantalla(PANTALLA_INICIO)
        cargarCatalogo()
    }

    private fun configurarVentanas() {
        ViewCompat.setOnApplyWindowInsetsListener(raiz) { vista, insets ->
            val barras = insets.getInsets(WindowInsetsCompat.Type.systemBars())
            vista.setPadding(
                vista.paddingLeft,
                barras.top,
                vista.paddingRight,
                barras.bottom
            )
            insets
        }
    }

    private fun configurarBarraSuperior() {
        toolbar.title = "⚡ Monitor Eléctrico"
        toolbar.setTitleTextColor(Color.WHITE)
        toolbar.setSubtitle("Seguimiento estadístico de circuitos")
        toolbar.setSubtitleTextColor(Color.WHITE)
    }

    private fun configurarNavegacion() {
        navegacion.menu.clear()

        navegacion.menu.add(0, MENU_INICIO, 0, "Inicio")
            .setIcon(android.R.drawable.ic_menu_view)

        navegacion.menu.add(0, MENU_CIRCUITOS, 1, "Circuitos")
            .setIcon(android.R.drawable.ic_menu_search)

        navegacion.menu.add(0, MENU_ALERTAS, 2, "Alertas")
            .setIcon(android.R.drawable.ic_lock_idle_alarm)

        navegacion.menu.add(0, MENU_HISTORIAL, 3, "Historial")
            .setIcon(android.R.drawable.ic_menu_recent_history)

        navegacion.menu.add(0, MENU_AJUSTES, 4, "Ajustes")
            .setIcon(android.R.drawable.ic_menu_preferences)

        navegacion.setOnItemSelectedListener { item ->
            when (item.itemId) {
                MENU_INICIO -> mostrarPantalla(PANTALLA_INICIO)
                MENU_CIRCUITOS -> mostrarPantalla(PANTALLA_CIRCUITOS)
                MENU_ALERTAS -> mostrarPantalla(PANTALLA_ALERTAS)
                MENU_HISTORIAL -> mostrarPantalla(PANTALLA_HISTORIAL)
                MENU_AJUSTES -> mostrarPantalla(PANTALLA_AJUSTES)
            }
            true
        }
    }

    private fun cargarCatalogo() {
        api.obtenerCatalogo { lista, error ->
            runOnUiThread {
                if (lista == null) {
                    mostrarMensaje("No se pudo descargar el catálogo: ${error ?: "Error de conexión"}")
                    return@runOnUiThread
                }

                catalogo.clear()
                catalogo.addAll(lista.sortedBy { it.nombre.lowercase() })
                catalogoCargado = true

                if (pantallaActual == PANTALLA_CIRCUITOS) {
                    mostrarCircuitos()
                } else if (pantallaActual == PANTALLA_INICIO) {
                    mostrarInicio()
                }

                consultarEstadosSeleccionados()
            }
        }
    }

    private fun mostrarPantalla(pantalla: Int) {
        pantallaActual = pantalla

        when (pantalla) {
            PANTALLA_INICIO -> mostrarInicio()
            PANTALLA_CIRCUITOS -> mostrarCircuitos()
            PANTALLA_ALERTAS -> mostrarAlertas()
            PANTALLA_HISTORIAL -> mostrarHistorial()
            PANTALLA_AJUSTES -> mostrarAjustes()
        }
    }

    private fun prepararContenido(): LinearLayout {
        contenido.removeAllViews()

        val scroll = android.widget.ScrollView(this).apply {
            isFillViewport = true
            isVerticalScrollBarEnabled = true
            overScrollMode = View.OVER_SCROLL_IF_CONTENT_SCROLLS
            clipToPadding = false
        }

        val columna = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(dp(16), dp(14), dp(16), dp(24))
            setBackgroundColor(fondo)
        }

        scroll.addView(
            columna,
            FrameLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT,
                ViewGroup.LayoutParams.WRAP_CONTENT
            )
        )

        contenido.addView(
            scroll,
            FrameLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT,
                ViewGroup.LayoutParams.MATCH_PARENT
            )
        )

        return columna
    }
    private fun titulo(
        contenedor: LinearLayout,
        texto: String,
        descripcion: String? = null
    ) {
        agregarTexto(
            contenedor,
            texto,
            23f,
            textoPrincipal,
            true,
            0,
            4
        )

        if (!descripcion.isNullOrBlank()) {
            agregarTexto(
                contenedor,
                descripcion,
                13f,
                textoSecundario,
                false,
                0,
                14
            )
        }
    }

    private fun mostrarInicio() {
        val columna = prepararContenido()

        titulo(
            columna,
            "Estado eléctrico",
            "Resumen de los circuitos que tienes seleccionados"
        )

        val seleccionados = preferencias.obtenerCircuitosSeleccionados()

        if (seleccionados.isEmpty()) {
            tarjetaMensaje(
                columna,
                "Bienvenido a Monitor Eléctrico",
                "Esta aplicación te permite vigilar los circuitos eléctricos que tú elijas.\n\nPRIMEROS PASOS\n1. Entra en Circuitos.\n2. Busca y marca los circuitos que deseas vigilar.\n3. Regresa a Inicio para consultar sus estados."
            )
            boton(columna, "ESCOGER MIS CIRCUITOS", azul) {
                navegacion.selectedItemId = MENU_CIRCUITOS
            }
            return
        } else {
            val ancho = resources.configuration.screenWidthDp
            val columnas = if (ancho >= 650) 2 else 1

            if (columnas == 1) {
                seleccionados.forEach { seleccionado ->
                    val estado = estados[seleccionado.nombre]
                    tarjetaCircuito(columna, seleccionado, estado)
                }
            } else {
                var fila: LinearLayout? = null

                seleccionados.forEachIndexed { indice, seleccionado ->
                    if (indice % 2 == 0) {
                        fila = LinearLayout(this).apply {
                            orientation = LinearLayout.HORIZONTAL
                            gravity = Gravity.TOP
                        }
                        columna.addView(
                            fila,
                            LinearLayout.LayoutParams(
                                ViewGroup.LayoutParams.MATCH_PARENT,
                                ViewGroup.LayoutParams.WRAP_CONTENT
                            ).apply { bottomMargin = dp(10) }
                        )
                    }

                    val envoltorio = LinearLayout(this).apply {
                        orientation = LinearLayout.VERTICAL
                    }

                    tarjetaCircuito(
                        envoltorio,
                        seleccionado,
                        estados[seleccionado.nombre]
                    )

                    fila?.addView(
                        envoltorio,
                        LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f)
                            .apply {
                                if (indice % 2 == 0) rightMargin = dp(6)
                                else leftMargin = dp(6)
                            }
                    )
                }
            }
        }

        agregarEspacio(columna, 8)

        boton(
            columna,
            "ACTUALIZAR ESTADOS",
            azul
        ) {
            consultarEstadosSeleccionados()
        }

        agregarTexto(
            columna,
            "Las horas se muestran según la zona horaria configurada en tu teléfono.",
            12f,
            textoSecundario,
            false,
            12,
            4
        )

        agregarTexto(
            columna,
            "Predicción estadística, no confirmación oficial.",
            12f,
            naranja,
            true,
            4,
            4
        )

        agregarTexto(
            columna,
            if (catalogoCargado) "Catálogo disponible: ${catalogo.size} circuitos"
            else "Descargando catálogo del servidor…",
            11f,
            textoSecundario,
            false,
            12,
            4
        )
    }

    private fun tarjetaCircuito(
        contenedor: LinearLayout,
        seleccionado: CircuitoSeleccionado,
        estado: EstadoCircuito?
    ) {
        val card = MaterialCardView(this).apply {
            radius = dp(16).toFloat()
            cardElevation = dp(3).toFloat()
            setCardBackgroundColor(tarjeta)
            strokeWidth = dp(1)
            strokeColor = color(R.color.card_stroke)
            useCompatPadding = true
        }

        val interior = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(dp(15), dp(14), dp(15), dp(15))
        }

        card.addView(interior)

        val nombre = if (seleccionado.etiqueta.isNotBlank()) {
            "${seleccionado.nombre}\n${seleccionado.etiqueta}"
        } else {
            seleccionado.nombre
        }

        agregarTexto(interior, nombre, 17f, textoPrincipal, true, 0, 8)

        if (estado == null) {
            agregarTexto(
                interior,
                "Consultando información…",
                13f,
                textoSecundario,
                false,
                0,
                4
            )
        } else {
            val estadoTexto = when (estado.estado) {
                "SIN_CORRIENTE" -> "SIN CORRIENTE"
                "CON_CORRIENTE" -> "CON CORRIENTE"
                "SIN_DATOS" -> "SIN DATOS SUFICIENTES"
                else -> estado.estado
            }

            val colorEstado = when (estado.estado) {
                "SIN_CORRIENTE" -> rojo
                "CON_CORRIENTE" -> verde
                else -> naranja
            }

            agregarTexto(
                interior,
                estadoTexto,
                15f,
                colorEstado,
                true,
                0,
                12
            )

            if (estado.estado == "SIN_DATOS") {
                agregarTexto(
                    interior,
                    "Todavía no hay suficientes observaciones para calcular horarios fiables.",
                    13f,
                    textoSecundario,
                    false,
                    0,
                    8
                )
            } else {
                val horarioPrincipal = if (estado.estado == "SIN_CORRIENTE") {
                    estado.regresoEstimado
                } else {
                    estado.proximoCorte
                }

                val etiquetaPrincipal = if (estado.estado == "SIN_CORRIENTE") {
                    "REGRESO ESTIMADO"
                } else {
                    "PRÓXIMO CORTE ESTIMADO"
                }

                agregarTexto(
                    interior,
                    etiquetaPrincipal,
                    11f,
                    textoSecundario,
                    true,
                    0,
                    2
                )

                agregarTexto(
                    interior,
                    horarioPrincipal.ifBlank { "No disponible" },
                    21f,
                    textoPrincipal,
                    true,
                    0,
                    10
                )

                val horarioSecundario = if (estado.estado == "SIN_CORRIENTE") {
                    estado.proximoCorte
                } else {
                    estado.regresoEstimado
                }

                val etiquetaSecundaria = if (estado.estado == "SIN_CORRIENTE") {
                    "Próximo corte estimado"
                } else {
                    "Regreso estimado"
                }

                agregarTexto(
                    interior,
                    "$etiquetaSecundaria: ${horarioSecundario.ifBlank { "No disponible" }}",
                    12f,
                    textoSecundario,
                    false,
                    0,
                    8
                )
            }

            agregarTexto(
                interior,
                "Observaciones: ${estado.observaciones}",
                11f,
                textoSecundario,
                false,
                0,
                2
            )

            if (estado.periodoMinutos != null) {
                agregarTexto(
                    interior,
                    "Periodo histórico: ${estado.periodoMinutos.toInt()} minutos",
                    11f,
                    textoSecundario,
                    false,
                    0,
                    2
                )
            }
        }

        contenedor.addView(
            card,
            LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT,
                ViewGroup.LayoutParams.WRAP_CONTENT
            ).apply {
                bottomMargin = dp(10)
            }
        )
    }

    private fun mostrarCircuitos() {
        val columna = prepararContenido()

        titulo(
            columna,
            "Circuitos",
            "Busca en el catálogo y selecciona todos los que quieras vigilar."
        )

        if (!catalogoCargado) {
            tarjetaMensaje(
                columna,
                "Descargando catálogo",
                "Se está solicitando la lista de circuitos al servidor."
            )
            return
        }

        val buscador = EditText(this).apply {
            hint = "Buscar circuito…"
            textSize = 15f
            setSingleLine(true)
            setText(filtroCircuitos)
            setPadding(dp(14), dp(10), dp(14), dp(10))
            setBackground(fondoRedondeado(color(R.color.info_background), 12))
        }

        columna.addView(
            buscador,
            LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT,
                dp(50)
            ).apply { bottomMargin = dp(10) }
        )

        val contador = agregarTexto(
            columna,
            "Seleccionados: ${preferencias.obtenerCircuitosSeleccionados().size}",
            13f,
            azul,
            true,
            0,
            10
        )

        val lista = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
        }

        columna.addView(
            lista,
            LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT,
                ViewGroup.LayoutParams.WRAP_CONTENT
            )
        )

        fun actualizarLista(termino: String) {
            filtroCircuitos = termino
            lista.removeAllViews()

            val encontrados = catalogo.filter {
                it.nombre.contains(termino, ignoreCase = true)
            }

            encontrados.forEach { circuito ->
                val fila = LinearLayout(this).apply {
                    orientation = LinearLayout.HORIZONTAL
                    gravity = Gravity.CENTER_VERTICAL
                    setPadding(dp(8), dp(5), dp(8), dp(5))
                }

                val check = CheckBox(this).apply {
                    text = circuito.nombre
                    textSize = 14f
                    setTextColor(textoPrincipal)
                    isChecked = preferencias.estaSeleccionado(circuito.nombre)
                    layoutParams = LinearLayout.LayoutParams(
                        0,
                        ViewGroup.LayoutParams.WRAP_CONTENT,
                        1f
                    )

                    setOnCheckedChangeListener { _, marcado ->
                        if (marcado) {
                            preferencias.agregarCircuito(circuito.nombre)
                        } else {
                            preferencias.quitarCircuito(circuito.nombre)
                        }

                        contador.text =
                            "Seleccionados: ${preferencias.obtenerCircuitosSeleccionados().size}"

                        consultarEstadosSeleccionados()
                    }
                }

                val estadoColor = when (circuito.estado) {
                    "SIN_CORRIENTE" -> rojo
                    "CON_CORRIENTE" -> verde
                    else -> textoSecundario
                }

                val estado = TextView(this).apply {
                    text = when (circuito.estado) {
                        "SIN_CORRIENTE" -> "SIN CORRIENTE"
                        "CON_CORRIENTE" -> "CON CORRIENTE"
                        else -> "—"
                    }
                    textSize = 9f
                    setTypeface(null, Typeface.BOLD)
                    setTextColor(estadoColor)
                    gravity = Gravity.CENTER
                }

                fila.addView(check)
                fila.addView(
                    estado,
                    LinearLayout.LayoutParams(
                        dp(95),
                        ViewGroup.LayoutParams.WRAP_CONTENT
                    )
                )

                lista.addView(
                    fila,
                    LinearLayout.LayoutParams(
                        ViewGroup.LayoutParams.MATCH_PARENT,
                        ViewGroup.LayoutParams.WRAP_CONTENT
                    )
                )

                val separador = View(this).apply {
                    setBackgroundColor(color(R.color.divider_color))
                }

                lista.addView(
                    separador,
                    LinearLayout.LayoutParams(
                        ViewGroup.LayoutParams.MATCH_PARENT,
                        dp(1)
                    )
                )
            }

            if (encontrados.isEmpty()) {
                agregarTexto(
                    lista,
                    "No se encontraron circuitos con ese nombre.",
                    13f,
                    textoSecundario,
                    false,
                    8,
                    8
                )
            }
        }

        buscador.addTextChangedListener(SimpleTextWatcher { texto ->
            actualizarLista(texto)
        })

        actualizarLista(filtroCircuitos)

        boton(columna, "ACTUALIZAR CATÁLOGO", azul) {
            cargarCatalogo()
        }
    }

    private fun mostrarAlertas() {
        val columna = prepararContenido()

        titulo(
            columna,
            "Alertas",
            "Configura por separado cada circuito seleccionado."
        )

        val seleccionados = preferencias.obtenerCircuitosSeleccionados()

        if (seleccionados.isEmpty()) {
            tarjetaMensaje(
                columna,
                "No hay circuitos seleccionados",
                "Primero selecciona circuitos en la sección Circuitos."
            )
            return
        }

        seleccionados.forEach { seleccionado ->
            val card = crearTarjeta()
            val interior = LinearLayout(this).apply {
                orientation = LinearLayout.VERTICAL
                setPadding(dp(14), dp(12), dp(14), dp(12))
            }
            card.addView(interior)

            agregarTexto(
                interior,
                seleccionado.nombre,
                16f,
                textoPrincipal,
                true,
                0,
                3
            )

            if (seleccionado.etiqueta.isNotBlank()) {
                agregarTexto(
                    interior,
                    seleccionado.etiqueta,
                    12f,
                    textoSecundario,
                    false,
                    0,
                    8
                )
            }

            agregarTexto(
                interior,
                "Frecuencia de aviso",
                12f,
                textoSecundario,
                false,
                0,
                4
            )

            val opciones = arrayOf(
                "5 minutos",
                "10 minutos",
                "15 minutos",
                "20 minutos",
                "30 minutos",
                "60 minutos"
            )

            val valores = intArrayOf(5, 10, 15, 20, 30, 60)

            val spinner = Spinner(this)
            spinner.adapter = ArrayAdapter(
                this,
                android.R.layout.simple_spinner_dropdown_item,
                opciones
            )

            val minutosActuales = preferencias.obtenerMinutos(seleccionado.nombre)
            spinner.setSelection(valores.indexOf(minutosActuales).coerceAtLeast(0))

            spinner.onItemSelectedListener =
                object : android.widget.AdapterView.OnItemSelectedListener {
                    override fun onNothingSelected(parent: android.widget.AdapterView<*>?) {}

                    override fun onItemSelected(
                        parent: android.widget.AdapterView<*>?,
                        view: View?,
                        position: Int,
                        id: Long
                    ) {
                        preferencias.guardarMinutos(
                            seleccionado.nombre,
                            valores[position]
                        )
                    }
                }

            interior.addView(
                spinner,
                LinearLayout.LayoutParams(
                    ViewGroup.LayoutParams.MATCH_PARENT,
                    dp(48)
                )
            )

            boton(interior, "EDITAR ETIQUETA PERSONAL", color(R.color.info_background), textoPrincipal) {
                dialogoEtiqueta(seleccionado.nombre)
            }

            columna.addView(
                card,
                LinearLayout.LayoutParams(
                    ViewGroup.LayoutParams.MATCH_PARENT,
                    ViewGroup.LayoutParams.WRAP_CONTENT
                ).apply { bottomMargin = dp(10) }
            )
        }

        tarjetaMensaje(
            columna,
            "Avisos en segundo plano",
            "Aquí se guardan las frecuencias elegidas para cada circuito. La programación de notificaciones Android se integrará en el siguiente paso."
        )
    }

    private fun dialogoEtiqueta(nombre: String) {
        val entrada = EditText(this).apply {
            hint = "Ej.: Mi casa, trabajo, familia…"
            setText(preferencias.obtenerEtiqueta(nombre))
            setPadding(dp(12), dp(8), dp(12), dp(8))
        }

        AlertDialog.Builder(this)
            .setTitle("Etiqueta personal")
            .setMessage(nombre)
            .setView(entrada)
            .setNegativeButton("Cancelar", null)
            .setPositiveButton("Guardar") { _, _ ->
                preferencias.actualizarEtiqueta(
                    nombre,
                    entrada.text.toString().trim()
                )
                mostrarAlertas()
            }
            .show()
    }

    private fun mostrarHistorial() {
        val columna = prepararContenido()
        titulo(columna, "Historial", "Registro local de las predicciones recibidas.")
        val registros = almacenLocal.obtenerHistorial()
        tarjetaMensaje(columna, "Importante", "Este historial conserva cambios de predicción recibidos. No confirma apagones ni regresos reales.")
        if (registros.isEmpty()) {
            tarjetaMensaje(columna, "Todavía no hay registros", "Los cambios aparecerán aquí cuando la aplicación reciba información.")
            return
        }
        tarjetaMensaje(columna, "Registros guardados: ${registros.size}", "Historial local. Se conservan hasta 200 cambios.")
        registros.forEach { registro ->
            val fecha = java.text.SimpleDateFormat("dd/MM/yyyy · hh:mm a", java.util.Locale.getDefault()).format(java.util.Date(registro.fechaRegistro))
            val estadoTexto = when (registro.estado) {
                "SIN_CORRIENTE" -> "SIN CORRIENTE"
                "CON_CORRIENTE" -> "CON CORRIENTE"
                else -> registro.estado
            }
            tarjetaMensaje(columna, "${registro.circuito} · $fecha", "$estadoTexto\nRegreso estimado: ${registro.regresoEstimado}\nPróximo corte: ${registro.proximoCorte}")
        }
    }

    private fun mostrarAjustes() {
        val columna = prepararContenido()

        titulo(
            columna,
            "Ajustes",
            "Personaliza la apariencia de la aplicación."
        )

        val card = crearTarjeta()
        val interior = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(dp(15), dp(14), dp(15), dp(14))
        }
        card.addView(interior)

        agregarTexto(
            interior,
            "Apariencia",
            17f,
            textoPrincipal,
            true,
            0,
            8
        )

        val nombres = arrayOf("Automático", "Claro", "Oscuro")
        val valores = arrayOf("AUTO", "CLARO", "OSCURO")

        val spinner = Spinner(this)
        spinner.adapter = ArrayAdapter(
            this,
            android.R.layout.simple_spinner_dropdown_item,
            nombres
        )

        val temaActual = preferenciasTema.obtenerTema()
        spinner.setSelection(valores.indexOf(temaActual).coerceAtLeast(0))

        spinner.onItemSelectedListener =
            object : android.widget.AdapterView.OnItemSelectedListener {
                override fun onNothingSelected(parent: android.widget.AdapterView<*>?) {}

                override fun onItemSelected(
                    parent: android.widget.AdapterView<*>?,
                    view: View?,
                    position: Int,
                    id: Long
                ) {
                    if (preferenciasTema.obtenerTema() != valores[position]) {
                        preferenciasTema.guardarTema(valores[position])
                        recreate()
                    }
                }
            }

        interior.addView(
            spinner,
            LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT,
                dp(48)
            )
        )

        columna.addView(
            card,
            LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT,
                ViewGroup.LayoutParams.WRAP_CONTENT
            ).apply { bottomMargin = dp(12) }
        )

        tarjetaMensaje(
            columna,
            "Zona horaria",
            "La aplicación utiliza la zona horaria configurada en el teléfono para presentar las horas."
        )

        tarjetaMensaje(
            columna,
            "Información",
            "Monitor Eléctrico utiliza predicciones estadísticas basadas en los datos disponibles. No representa una confirmación oficial del servicio eléctrico."
        )

        boton(columna, "VOLVER AL INICIO", azul) {
            mostrarPantalla(PANTALLA_INICIO)
            navegacion.selectedItemId = MENU_INICIO
        }
    }

    private fun cargarEstadosLocales() { preferencias.obtenerCircuitosSeleccionados().forEach { seleccionado -> almacenLocal.cargar(seleccionado.nombre)?.let { estados[seleccionado.nombre] = it } } }

    private fun consultarEstadosSeleccionados() {
        if (consultandoEstados) return

        val nombres = preferencias.obtenerCircuitosSeleccionados()
            .map { it.nombre }
            .distinct()

        if (nombres.isEmpty()) {
            if (pantallaActual == PANTALLA_INICIO) mostrarInicio()
            return
        }

        consultandoEstados = true
        consultarSiguiente(nombres, 0)
    }

    private fun consultarSiguiente(nombres: List<String>, indice: Int) {
        if (indice >= nombres.size) {
            consultandoEstados = false

            runOnUiThread {
                if (pantallaActual == PANTALLA_INICIO) {
                    mostrarInicio()
                } else if (pantallaActual == PANTALLA_CIRCUITOS) {
                    mostrarCircuitos()
                }
            }
            return
        }

        val nombre = nombres[indice]

        api.obtenerEstado(nombre) { estado, error ->
            runOnUiThread {
                if (estado != null) {
                    estados[nombre] = estado
                    almacenLocal.guardar(estado)
                } else {
                    almacenLocal.cargar(nombre)?.let { estados[nombre] = it }
                }

                // Una sola consulta activa a la vez para no saturar el servidor.
                consultarSiguiente(nombres, indice + 1)
            }
        }
    }

    private fun tarjetaMensaje(
        contenedor: LinearLayout,
        encabezado: String,
        mensaje: String
    ) {
        val card = crearTarjeta()
        val interior = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(dp(15), dp(14), dp(15), dp(14))
        }

        agregarTexto(interior, encabezado, 16f, textoPrincipal, true, 0, 6)
        agregarTexto(interior, mensaje, 13f, textoSecundario, false, 0, 2)

        card.addView(interior)

        contenedor.addView(
            card,
            LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT,
                ViewGroup.LayoutParams.WRAP_CONTENT
            ).apply { bottomMargin = dp(10) }
        )
    }

    private fun crearTarjeta(): MaterialCardView {
        return MaterialCardView(this).apply {
            radius = dp(15).toFloat()
            cardElevation = dp(2).toFloat()
            setCardBackgroundColor(tarjeta)
            strokeWidth = dp(1)
            strokeColor = color(R.color.card_stroke)
            useCompatPadding = true
        }
    }

    private fun agregarTexto(
        contenedor: LinearLayout,
        contenidoTexto: String,
        tamano: Float,
        colorTexto: Int,
        negrita: Boolean,
        margenSuperior: Int,
        margenInferior: Int
    ): TextView {
        val vista = TextView(this).apply {
            text = contenidoTexto
            textSize = tamano
            setTextColor(colorTexto)
            if (negrita) setTypeface(null, Typeface.BOLD)
            setLineSpacing(dp(2).toFloat(), 1f)
        }

        contenedor.addView(
            vista,
            LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT,
                ViewGroup.LayoutParams.WRAP_CONTENT
            ).apply {
                topMargin = dp(margenSuperior)
                bottomMargin = dp(margenInferior)
            }
        )

        return vista
    }

    private fun boton(
        contenedor: LinearLayout,
        texto: String,
        colorFondo: Int,
        colorTexto: Int = Color.WHITE,
        accion: () -> Unit
    ) {
        val boton = android.widget.Button(this).apply {
            text = texto
            textSize = 12f
            setTextColor(colorTexto)
            isAllCaps = false
            background = fondoRedondeado(colorFondo, 12)
            setPadding(dp(12), dp(8), dp(12), dp(8))
            setOnClickListener { accion() }
        }

        contenedor.addView(
            boton,
            LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT,
                dp(48)
            ).apply {
                topMargin = dp(5)
                bottomMargin = dp(8)
            }
        )
    }

    private fun agregarEspacio(contenedor: LinearLayout, alto: Int) {
        contenedor.addView(
            View(this),
            LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT,
                dp(alto)
            )
        )
    }

    private fun fondoRedondeado(colorFondo: Int, radio: Int): GradientDrawable {
        return GradientDrawable().apply {
            setColor(colorFondo)
            cornerRadius = dp(radio).toFloat()
        }
    }

    private fun color(id: Int): Int {
        return ContextCompat.getColor(this, id)
    }

    private fun dp(valor: Int): Int {
        return (valor * resources.displayMetrics.density).toInt()
    }

    private fun mostrarDialogoActualizacion(actualizacion: Actualizacion) {
        AlertDialog.Builder(this)
            .setTitle("Nueva versión ${actualizacion.versionName}")
            .setMessage("Hay una actualización disponible.\n\n${actualizacion.notas}\n\n¿Deseas descargarla e instalarla?")
            .setNegativeButton("MÁS TARDE", null)
            .setPositiveButton("ACTUALIZAR") { _, _ ->
                actualizador.descargarEInstalar(actualizacion) { estado ->
                    mostrarMensaje(estado)
                }
            }
            .show()
    }

    private fun mostrarMensaje(mensaje: String) {
        Toast.makeText(this, mensaje, Toast.LENGTH_LONG).show()
    }

    override fun onResume() {
        super.onResume()
        manejadorActualizacion.removeCallbacks(tareaActualizacion)
        manejadorActualizacion.postDelayed(tareaActualizacion, 60_000L)

        if (::actualizador.isInitialized) {
            actualizador.reanudarInstalacionPendiente()
            if (!comprobacionActualizacionIniciada) {
                comprobacionActualizacionIniciada = true
                actualizador.comprobar { actualizacion ->
                    mostrarDialogoActualizacion(actualizacion)
                }
            }
        }
        if (::preferencias.isInitialized && catalogoCargado) {
            consultarEstadosSeleccionados()
        }
    }

    override fun onPause() {
        manejadorActualizacion.removeCallbacks(tareaActualizacion)
        super.onPause()
    }

    private class SimpleTextWatcher(
        private val despues: (String) -> Unit
    ) : android.text.TextWatcher {
        override fun beforeTextChanged(
            s: CharSequence?,
            start: Int,
            count: Int,
            after: Int
        ) {}

        override fun onTextChanged(
            s: CharSequence?,
            start: Int,
            before: Int,
            count: Int
        ) {
            despues(s?.toString().orEmpty())
        }

        override fun afterTextChanged(s: android.text.Editable?) {}
    }
}
