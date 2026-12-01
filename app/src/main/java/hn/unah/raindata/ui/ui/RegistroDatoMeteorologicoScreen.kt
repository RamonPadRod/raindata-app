package hn.unah.raindata.ui.ui

import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.AccessTime
import androidx.compose.material.icons.filled.CalendarToday
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.input.OffsetMapping
import androidx.compose.ui.text.input.TransformedText
import androidx.compose.ui.text.input.VisualTransformation
import androidx.compose.ui.platform.LocalContext
import android.app.DatePickerDialog
import android.app.TimePickerDialog
import java.time.LocalDate
import java.time.LocalTime
import java.time.YearMonth
import java.time.ZoneId
import androidx.compose.ui.unit.dp
import hn.unah.raindata.data.database.entities.DatoMeteorologico
import hn.unah.raindata.data.database.entities.Pluviometro
import hn.unah.raindata.data.database.entities.Voluntario
import hn.unah.raindata.data.session.UserSession
import hn.unah.raindata.viewmodel.DatoMeteorologicoViewModel
import hn.unah.raindata.viewmodel.PluviometroViewModel
import hn.unah.raindata.viewmodel.VoluntarioViewModel
import kotlinx.coroutines.launch
import java.text.SimpleDateFormat
import java.util.*

// Funciones compartidas por los formularios de registro y edición.
internal fun digitosLectura(texto: String): String = texto.filter { it in '0'..'9' }

internal fun fechaLecturaFormateada(raw: String): String = buildString {
    raw.forEachIndexed { i, c ->
        if (i == 4 || i == 6) append('-')
        append(c)
    }
}

internal fun ajustarFechaLectura(anterior: String, entrada: String): String {
    if (entrada.any { it !in '0'..'9' && it != '-' }) return anterior
    var raw = digitosLectura(entrada)
    if (raw.length > 8) return anterior
    val agregaAlFinal = raw.length == anterior.length + 1 && raw.startsWith(anterior)
    if (agregaAlFinal && raw.length == 5 && raw.last() in '2'..'9') {
        raw = raw.dropLast(1) + "0" + raw.last()
    }
    if (raw.length >= 6 && raw.substring(4, 6).toInt() !in 1..12) return anterior
    if (raw.length >= 6) {
        val dias = runCatching { YearMonth.of(raw.substring(0, 4).toInt(), raw.substring(4, 6).toInt()).lengthOfMonth() }.getOrDefault(31)
        if (agregaAlFinal && raw.length == 7 && raw.last().digitToInt() > dias / 10) {
            raw = raw.dropLast(1) + "0" + raw.last()
        }
        if (raw.length == 8 && raw.substring(6, 8).toInt() !in 1..dias) return anterior
    }
    return raw
}

internal fun ajustarHoraLectura(anterior: String, entrada: String): String {
    if (entrada.any { it !in '0'..'9' && it != ':' }) return anterior
    var raw = digitosLectura(entrada)
    if (raw.length > 4) return anterior
    if (anterior.isEmpty() && raw.length == 1 && raw[0] in '2'..'9') raw = "0$raw"
    if (raw.length == 1 && raw[0] !in '0'..'1') return anterior
    if (raw.length >= 2 && raw.substring(0, 2).toInt() !in 1..12) return anterior
    if (raw.length >= 3 && raw[2] !in '0'..'5') return anterior
    return raw
}

internal fun horaManualDesde24(hora: String): String {
    val t = runCatching { LocalTime.parse(hora) }.getOrNull() ?: return ""
    val h = if (t.hour % 12 == 0) 12 else t.hour % 12
    return h.toString().padStart(2, '0') + t.minute.toString().padStart(2, '0')
}

internal fun esPmLectura(hora: String): Boolean =
    (runCatching { LocalTime.parse(hora).hour }.getOrNull() ?: 0) >= 12

internal fun hora24DesdeLectura(raw: String, pm: Boolean): String {
    if (!Regex("[0-9]{4}").matches(raw)) return ""
    val h = raw.substring(0, 2).toInt()
    val m = raw.substring(2, 4).toInt()
    if (h !in 1..12 || m !in 0..59) return ""
    val hora24 = h % 12 + if (pm) 12 else 0
    return hora24.toString().padStart(2, '0') + ":" + m.toString().padStart(2, '0')
}

// La máscara solo afecta a la presentación; conserva una posición de cursor válida.
private class MascaraLectura(private val cortes: Set<Int>, private val separador: Char) : VisualTransformation {
    override fun filter(text: AnnotatedString): TransformedText {
        val raw = text.text
        val salida = buildString {
            raw.forEachIndexed { i, c ->
                append(c)
                if (i + 1 in cortes) append(separador)
            }
        }
        val mapping = object : OffsetMapping {
            override fun originalToTransformed(offset: Int): Int = offset + cortes.count { it <= offset }
            override fun transformedToOriginal(offset: Int): Int =
                salida.take(offset).count { it != separador }.coerceIn(0, raw.length)
        }
        return TransformedText(AnnotatedString(salida), mapping)
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
internal fun CampoFechaLectura(
    fecha: String,
    onFechaChange: (String) -> Unit,
    error: String?
) {
    val context = LocalContext.current
    val raw = digitosLectura(fecha).take(8)
    OutlinedTextField(
        value = raw,
        onValueChange = { onFechaChange(fechaLecturaFormateada(ajustarFechaLectura(raw, it))) },
        visualTransformation = MascaraLectura(setOf(4, 6), '-'),
        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
        singleLine = true,
        label = { Text("Fecha de lectura (AAAA-MM-DD) *") },
        placeholder = { Text("AAAA-MM-DD") },
        trailingIcon = {
            IconButton(onClick = {
                val hoy = LocalDate.now()
                val minima = hoy.minusDays(7)
                val inicial = runCatching { LocalDate.parse(fecha) }.getOrNull()
                    ?.takeIf { !it.isBefore(minima) && !it.isAfter(hoy) } ?: hoy
                val dialogo = DatePickerDialog(context, { _, anio, mes, dia ->
                    onFechaChange(LocalDate.of(anio, mes + 1, dia).toString())
                }, inicial.year, inicial.monthValue - 1, inicial.dayOfMonth)
                val zona = ZoneId.systemDefault()
                dialogo.datePicker.minDate = minima.atStartOfDay(zona).toInstant().toEpochMilli()
                dialogo.datePicker.maxDate = hoy.plusDays(1).atStartOfDay(zona).toInstant().toEpochMilli() - 1
                dialogo.show()
            }) { Icon(Icons.Default.CalendarToday, contentDescription = "Seleccionar fecha") }
        },
        isError = error != null,
        supportingText = { Text(error ?: "Desde hace 7 días hasta hoy") },
        modifier = Modifier.fillMaxWidth()
    )
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
internal fun CampoHoraLectura(
    horaManual: String,
    pm: Boolean,
    onHoraManualChange: (String) -> Unit,
    onPmChange: (Boolean) -> Unit,
    error: String?
) {
    val context = LocalContext.current
    OutlinedTextField(
        value = horaManual,
        onValueChange = { onHoraManualChange(ajustarHoraLectura(horaManual, it)) },
        visualTransformation = MascaraLectura(setOf(2), ':'),
        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
        singleLine = true,
        label = { Text("Hora de lectura (HH:mm) *") },
        placeholder = { Text("07:30") },
        trailingIcon = {
            IconButton(onClick = {
                val inicial = runCatching { LocalTime.parse(hora24DesdeLectura(horaManual, pm)) }.getOrNull()
                    ?: LocalTime.now()
                TimePickerDialog(context, { _, h, m ->
                    val hora24 = h.toString().padStart(2, '0') + ":" + m.toString().padStart(2, '0')
                    onHoraManualChange(horaManualDesde24(hora24))
                    onPmChange(h >= 12)
                }, inicial.hour, inicial.minute, false).show()
            }) { Icon(Icons.Default.AccessTime, contentDescription = "Seleccionar hora") }
        },
        isError = error != null,
        supportingText = { Text(error?.let { "Ingrese una hora válida (01-12 y minutos 00-59)" } ?: "Seleccione AM o PM") },
        modifier = Modifier.fillMaxWidth()
    )
    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        FilterChip(selected = !pm, onClick = { onPmChange(false) }, label = { Text("AM") }, modifier = Modifier.weight(1f))
        FilterChip(selected = pm, onClick = { onPmChange(true) }, label = { Text("PM") }, modifier = Modifier.weight(1f))
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun RegistroDatoMeteorologicoScreen(
    datoMeteorologicoViewModel: DatoMeteorologicoViewModel,
    voluntarioViewModel: VoluntarioViewModel,
    pluviometroViewModel: PluviometroViewModel,
    onDatoGuardado: () -> Unit = {},
    onNavegarARegistroPluviometro: () -> Unit = {}
) {
    val scope = rememberCoroutineScope()
    val snackbarHostState = remember { SnackbarHostState() }

    val todosLosVoluntarios by voluntarioViewModel.voluntarios.collectAsState()
    val todosLosPluviometros by pluviometroViewModel.pluviometros.collectAsState()
    val isLoading by datoMeteorologicoViewModel.isLoading.collectAsState()

    LaunchedEffect(Unit) {
        voluntarioViewModel.cargarVoluntarios()

        if (UserSession.shouldFilterPluviometrosByUser()) {
            val uid = UserSession.getCurrentUserUid()
            uid?.let { pluviometroViewModel.obtenerPluviometrosPorResponsable(it) }
        } else {
            pluviometroViewModel.cargarPluviometros()
        }
    }

    val voluntariosElegibles = remember(todosLosVoluntarios) {
        todosLosVoluntarios.filter {
            it.tipo_usuario == "Voluntario" && it.estado_aprobacion == "Aprobado"
        }
    }

    var voluntarioSeleccionado by remember { mutableStateOf<Voluntario?>(null) }
    var expandedVoluntario by remember { mutableStateOf(false) }

    var pluviometroSeleccionado by remember { mutableStateOf<Pluviometro?>(null) }
    var expandedPluviometro by remember { mutableStateOf(false) }

    var fechaLectura by remember { mutableStateOf(SimpleDateFormat("yyyy-MM-dd", Locale.getDefault()).format(Date())) }
    val horaInicial = remember { SimpleDateFormat("HH:mm", Locale.US).format(Date()) }
    var horaManual by remember { mutableStateOf(horaManualDesde24(horaInicial)) }
    var periodoPm by remember { mutableStateOf(esPmLectura(horaInicial)) }
    val horaLectura = hora24DesdeLectura(horaManual, periodoPm)

    val fechaRegistro = SimpleDateFormat("yyyy-MM-dd", Locale.getDefault()).format(Date())
    val horaRegistro = SimpleDateFormat("HH:mm", Locale.getDefault()).format(Date())

    var unidadPrecipitacion by remember { mutableStateOf("mm") }
    var precipitacion by remember { mutableStateOf("") }
    var humedad by remember { mutableStateOf("") }
    var temperaturaMaxima by remember { mutableStateOf("") }
    var temperaturaMinima by remember { mutableStateOf("") }

    var condicionesSeleccionadas by remember { mutableStateOf(setOf<String>()) }

    var observaciones by remember { mutableStateOf("") }

    val condicionesDia = listOf(
        "Día despejado",
        "Día parcialmente nublado",
        "Día nublado",
        "Día con vientos calmados",
        "Fuertes vientos",
        "Fuertes vientos con lluvia",
        "Día con lluvias",
        "Lluvia con granizo",
        "Tormenta eléctrica",
        "Neblina",
        "Día con bruma (smog)",
        "Calor más de lo normal",
        "Sensación de frío más de lo normal"
    )

    val pluviometrosFiltrados = remember(voluntarioSeleccionado, todosLosPluviometros) {
        when {
            UserSession.isAdmin() -> {
                // Admin: muestra solo los pluviómetros del voluntario seleccionado
                voluntarioSeleccionado?.let { voluntario ->
                    todosLosPluviometros.filter { it.responsable_uid == voluntario.firebase_uid }
                } ?: emptyList()
            }
            UserSession.isVoluntario() -> {
                // Voluntario: muestra SOLO sus propios pluviómetros (filtrado por firebase_uid)
                val uid = UserSession.getCurrentUserUid() ?: ""
                todosLosPluviometros.filter { it.responsable_uid == uid }
            }
            else -> emptyList()
        }
    }

    // Se ejecuta cuando la lista de voluntarios ya cargó (no en Unit que puede estar vacía)
    LaunchedEffect(voluntariosElegibles) {
        if (UserSession.isVoluntario() && voluntariosElegibles.isNotEmpty()) {
            val uid = UserSession.getCurrentUserUid()
            val voluntario = voluntariosElegibles.find { it.firebase_uid == uid }
            if (voluntario != null) {
                voluntarioSeleccionado = voluntario
            }
        }
    }

    // Validación sincrónica: los errores corresponden al contenido actual.
    val errorVoluntario = if (voluntarioSeleccionado == null) "Debe seleccionar un voluntario" else null
    val errorPluviometro = if (pluviometroSeleccionado == null) "Debe seleccionar un pluviómetro" else null
    val errorFechaLectura = datoMeteorologicoViewModel.validarFechaLectura(fechaLectura)
    val errorHoraLectura = datoMeteorologicoViewModel.validarHora(horaLectura)
    val errorPrecipitacion = datoMeteorologicoViewModel.validarPrecipitacion(precipitacion, unidadPrecipitacion)
    val errorTempMax = datoMeteorologicoViewModel.validarTemperaturaMaxima(temperaturaMaxima)
    val errorTempMin = datoMeteorologicoViewModel.validarTemperaturaMinima(temperaturaMinima)
    val errorCoherenciaTemp = datoMeteorologicoViewModel.validarCoherenciaTemperaturas(temperaturaMinima, temperaturaMaxima)
    val errorCondiciones = datoMeteorologicoViewModel.validarCondicionesDia(condicionesSeleccionadas.toList())
    val errorHumedad = datoMeteorologicoViewModel.validarHumedadRelativa(humedad)
    val errorObservaciones = datoMeteorologicoViewModel.validarObservaciones(observaciones)

    val hayErrores = errorVoluntario != null ||
            errorPluviometro != null ||
            errorFechaLectura != null ||
            errorHoraLectura != null ||
            errorPrecipitacion != null ||
            errorTempMax != null ||
            errorTempMin != null ||
            errorCoherenciaTemp != null ||
            errorHumedad != null ||
            errorCondiciones != null ||
            errorObservaciones != null

    Scaffold(
        snackbarHost = { SnackbarHost(snackbarHostState) }
    ) { padding ->
        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(padding)
                .padding(16.dp)
                .verticalScroll(rememberScrollState()),
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            Text(
                text = "Registro de dato meteorológico",
                style = MaterialTheme.typography.headlineMedium
            )

            Card(modifier = Modifier.fillMaxWidth()) {
                Column(
                    modifier = Modifier.padding(16.dp),
                    verticalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    Text(
                        text = "Identificación",
                        style = MaterialTheme.typography.titleMedium
                    )

                    if (UserSession.isAdmin()) {
                        ExposedDropdownMenuBox(
                            expanded = expandedVoluntario,
                            onExpandedChange = { expandedVoluntario = it }
                        ) {
                            OutlinedTextField(
                                value = voluntarioSeleccionado?.nombre ?: "",
                                onValueChange = { },
                                readOnly = true,
                                label = { Text("Voluntario *") },
                                trailingIcon = { ExposedDropdownMenuDefaults.TrailingIcon(expanded = expandedVoluntario) },
                                isError = errorVoluntario != null,
                                supportingText = {
                                    if (errorVoluntario != null) {
                                        Text(
                                            text = errorVoluntario!!,
                                            color = MaterialTheme.colorScheme.error
                                        )
                                    }
                                },
                                modifier = Modifier
                                    .menuAnchor()
                                    .fillMaxWidth()
                            )
                            ExposedDropdownMenu(
                                expanded = expandedVoluntario,
                                onDismissRequest = { expandedVoluntario = false }
                            ) {
                                if (voluntariosElegibles.isEmpty()) {
                                    DropdownMenuItem(
                                        text = { Text("No hay voluntarios disponibles") },
                                        onClick = { }
                                    )
                                } else {
                                    voluntariosElegibles.forEach { voluntario ->
                                        DropdownMenuItem(
                                            text = {
                                                Column {
                                                    Text(voluntario.nombre)
                                                    Text(
                                                        "${voluntario.municipio}, ${voluntario.departamento}",
                                                        style = MaterialTheme.typography.bodySmall,
                                                        color = MaterialTheme.colorScheme.onSurfaceVariant
                                                    )
                                                }
                                            },
                                            onClick = {
                                                voluntarioSeleccionado = voluntario
                                                pluviometroSeleccionado = null
                                                expandedVoluntario = false
                                            }
                                        )
                                    }
                                }
                            }
                        }
                    } else {
                        OutlinedTextField(
                            value = voluntarioSeleccionado?.nombre ?: UserSession.getCurrentUserName(),
                            onValueChange = { },
                            readOnly = true,
                            label = { Text("Voluntario") },
                            enabled = false,
                            modifier = Modifier.fillMaxWidth()
                        )
                    }

                    ExposedDropdownMenuBox(
                        expanded = expandedPluviometro,
                        onExpandedChange = {
                            if (voluntarioSeleccionado != null || UserSession.isVoluntario()) {
                                expandedPluviometro = it
                            }
                        }
                    ) {
                        OutlinedTextField(
                            value = pluviometroSeleccionado?.let { "${it.numero_registro} - ${it.municipio}" } ?: "",
                            onValueChange = { },
                            readOnly = true,
                            label = { Text("Pluviómetro *") },
                            trailingIcon = { ExposedDropdownMenuDefaults.TrailingIcon(expanded = expandedPluviometro) },
                            enabled = voluntarioSeleccionado != null || UserSession.isVoluntario(),
                            isError = errorPluviometro != null,
                            supportingText = {
                                when {
                                    errorPluviometro != null -> Text(
                                        text = errorPluviometro!!,
                                        color = MaterialTheme.colorScheme.error
                                    )
                                    voluntarioSeleccionado == null && UserSession.isAdmin() -> Text("Primero seleccione un voluntario")
                                    pluviometrosFiltrados.isEmpty() -> Text(
                                        "No hay pluviómetros disponibles",
                                        color = MaterialTheme.colorScheme.error
                                    )
                                }
                            },
                            modifier = Modifier
                                .menuAnchor()
                                .fillMaxWidth()
                        )
                        ExposedDropdownMenu(
                            expanded = expandedPluviometro,
                            onDismissRequest = { expandedPluviometro = false }
                        ) {
                            if (pluviometrosFiltrados.isEmpty()) {
                                DropdownMenuItem(
                                    text = {
                                        Column {
                                            Text("No hay pluviómetros registrados")
                                            if (UserSession.isAdmin()) {
                                                Text(
                                                    "Toque para registrar uno",
                                                    style = MaterialTheme.typography.bodySmall,
                                                    color = MaterialTheme.colorScheme.primary
                                                )
                                            }
                                        }
                                    },
                                    onClick = {
                                        expandedPluviometro = false
                                        if (UserSession.isAdmin()) {
                                            onNavegarARegistroPluviometro()
                                        }
                                    }
                                )
                            } else {
                                pluviometrosFiltrados.forEach { pluviometro ->
                                    DropdownMenuItem(
                                        text = {
                                            Column {
                                                Text(pluviometro.numero_registro)
                                                Text(
                                                    "${pluviometro.municipio}, ${pluviometro.departamento}",
                                                    style = MaterialTheme.typography.bodySmall,
                                                    color = MaterialTheme.colorScheme.onSurfaceVariant
                                                )
                                            }
                                        },
                                        onClick = {
                                            pluviometroSeleccionado = pluviometro
                                            expandedPluviometro = false
                                        }
                                    )
                                }
                            }
                        }
                    }
                }
            }

            Card(modifier = Modifier.fillMaxWidth()) {
                Column(
                    modifier = Modifier.padding(16.dp),
                    verticalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    Text(
                        text = "Fecha y hora de lectura",
                        style = MaterialTheme.typography.titleMedium,
                        color = MaterialTheme.colorScheme.primary
                    )

                    Text(
                        text = "Momento cuando se realizó la lectura del pluviómetro",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )

                    CampoFechaLectura(fechaLectura, { fechaLectura = it }, errorFechaLectura)
                    CampoHoraLectura(horaManual, periodoPm, { horaManual = it }, { periodoPm = it }, errorHoraLectura)
                }
            }

            Card(
                modifier = Modifier.fillMaxWidth(),
                colors = CardDefaults.cardColors(
                    containerColor = MaterialTheme.colorScheme.secondaryContainer
                )
            ) {
                Column(
                    modifier = Modifier.padding(16.dp),
                    verticalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    Text(
                        text = "Fecha y hora de registro",
                        style = MaterialTheme.typography.titleMedium
                    )

                    Text(
                        text = "Registro automático del sistema",
                        style = MaterialTheme.typography.bodySmall
                    )

                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        Column(modifier = Modifier.weight(1f)) {
                            Text(
                                text = "Fecha:",
                                style = MaterialTheme.typography.labelMedium
                            )
                            Text(
                                text = fechaRegistro,
                                style = MaterialTheme.typography.bodyLarge
                            )
                        }

                        Column(modifier = Modifier.weight(1f)) {
                            Text(
                                text = "Hora:",
                                style = MaterialTheme.typography.labelMedium
                            )
                            Text(
                                text = horaRegistro,
                                style = MaterialTheme.typography.bodyLarge
                            )
                        }
                    }
                }
            }

            Card(modifier = Modifier.fillMaxWidth()) {
                Column(
                    modifier = Modifier.padding(16.dp),
                    verticalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    Text(
                        text = "Datos meteorológicos",
                        style = MaterialTheme.typography.titleMedium
                    )

                    // ── Selector de unidad ──────────────────────────────────
                    Card(
                        modifier = Modifier.fillMaxWidth(),
                        colors = CardDefaults.cardColors(
                            containerColor = MaterialTheme.colorScheme.secondaryContainer.copy(alpha = 0.3f)
                        )
                    ) {
                        Column(modifier = Modifier.padding(12.dp)) {
                            Text(
                                text = "Unidad de precipitación",
                                style = MaterialTheme.typography.labelMedium,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                            Spacer(modifier = Modifier.height(8.dp))
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.spacedBy(8.dp)
                            ) {
                                FilterChip(
                                    selected = unidadPrecipitacion == "mm",
                                    onClick = {
                                        unidadPrecipitacion = "mm"
                                        precipitacion = ""
                                    },
                                    label = { Text("mm") },
                                    modifier = Modifier.weight(1f)
                                )
                                FilterChip(
                                    selected = unidadPrecipitacion == "pulgadas",
                                    onClick = {
                                        unidadPrecipitacion = "pulgadas"
                                        precipitacion = ""
                                    },
                                    label = { Text("pulgadas") },
                                    modifier = Modifier.weight(1f)
                                )
                            }
                        }
                    }

                    // ── Campo precipitación ──────────────────────────────────
                    OutlinedTextField(
                        value = precipitacion,
                        onValueChange = {
                            if (it.length <= 6) {
                                precipitacion = it.filter { char -> char.isDigit() || char == '.' }
                            }
                        },
                        label = { Text(if (unidadPrecipitacion == "mm") "Precipitación (mm) *" else "Precipitación (pulgadas) *") },
                        placeholder = { Text("0.0") },
                        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
                        isError = errorPrecipitacion != null,
                        supportingText = {
                            when {
                                errorPrecipitacion != null -> Text(
                                    text = errorPrecipitacion!!,
                                    color = MaterialTheme.colorScheme.error
                                )
                                unidadPrecipitacion == "pulgadas" && precipitacion.toDoubleOrNull()?.isFinite() == true -> {
                                    val enMm = datoMeteorologicoViewModel.pulgadasAMilimetros(precipitacion.toDouble())
                                    Text(String.format(Locale.US, "≈ %.2f mm", enMm))
                                }
                                unidadPrecipitacion == "mm" -> Text("Rango: 0 - 500 mm")
                                else -> Text("Máx. 19.68 pulgadas (500 mm)")
                            }
                        },
                        modifier = Modifier.fillMaxWidth()
                    )

                    // ── Temperatura máxima ───────────────────────────────────
                    OutlinedTextField(
                        value = temperaturaMaxima,
                        onValueChange = {
                            if (it.length <= 5) {
                                temperaturaMaxima = it.filter { char -> char.isDigit() || char == '.' || char == '-' }
                            }
                        },
                        label = { Text("Temperatura máxima (°C) - opcional") },
                        placeholder = { Text("30.5") },
                        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
                        isError = errorTempMax != null,
                        supportingText = {
                            if (errorTempMax != null) {
                                Text(
                                    text = errorTempMax!!,
                                    color = MaterialTheme.colorScheme.error
                                )
                            } else {
                                Text("Rango: 10°C - 50°C")
                            }
                        },
                        modifier = Modifier.fillMaxWidth()
                    )

                    // ── Temperatura mínima ───────────────────────────────────
                    OutlinedTextField(
                        value = temperaturaMinima,
                        onValueChange = {
                            if (it.length <= 5) {
                                temperaturaMinima = it.filter { char -> char.isDigit() || char == '.' || char == '-' }
                            }
                        },
                        label = { Text("Temperatura mínima (°C) - opcional") },
                        placeholder = { Text("18.0") },
                        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
                        isError = errorTempMin != null || errorCoherenciaTemp != null,
                        supportingText = {
                            if (errorCoherenciaTemp != null) {
                                Text(
                                    text = errorCoherenciaTemp!!,
                                    color = MaterialTheme.colorScheme.error
                                )
                            } else if (errorTempMin != null) {
                                Text(
                                    text = errorTempMin!!,
                                    color = MaterialTheme.colorScheme.error
                                )
                            } else {
                                Text("Rango: -5°C - 40°C")
                            }
                        },
                        modifier = Modifier.fillMaxWidth()
                    )

                    // ── Humedad relativa ─────────────────────────────────────
                    OutlinedTextField(
                        value = humedad,
                        onValueChange = {
                            if (it.length <= 5) {
                                humedad = it.filter { char -> char.isDigit() || char == '.' }
                            }
                        },
                        label = { Text("Humedad relativa (%) - opcional") },
                        placeholder = { Text("75.0") },
                        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
                        isError = errorHumedad != null,
                        supportingText = {
                            if (errorHumedad != null) {
                                Text(
                                    text = errorHumedad!!,
                                    color = MaterialTheme.colorScheme.error
                                )
                            } else {
                                Text("Rango: 0 - 100 %")
                            }
                        },
                        modifier = Modifier.fillMaxWidth()
                    )
                }
            }

            Card(modifier = Modifier.fillMaxWidth()) {
                Column(
                    modifier = Modifier.padding(16.dp),
                    verticalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    Text(
                        text = "Condiciones del día",
                        style = MaterialTheme.typography.titleMedium
                    )

                    Text(
                        text = "Seleccione hasta 3 condiciones que mejor describan el día",
                        style = MaterialTheme.typography.bodySmall,
                        color = if (errorCondiciones != null)
                            MaterialTheme.colorScheme.error
                        else
                            MaterialTheme.colorScheme.onSurfaceVariant
                    )

                    if (errorCondiciones != null) {
                        Text(
                            text = errorCondiciones!!,
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.error
                        )
                    }

                    if (condicionesSeleccionadas.isNotEmpty()) {
                        Card(
                            colors = CardDefaults.cardColors(
                                containerColor = MaterialTheme.colorScheme.primaryContainer
                            )
                        ) {
                            Column(modifier = Modifier.padding(12.dp)) {
                                Text(
                                    text = "Seleccionadas (${condicionesSeleccionadas.size}/3):",
                                    style = MaterialTheme.typography.labelMedium
                                )
                                condicionesSeleccionadas.forEach { condicion ->
                                    Text(
                                        text = "• $condicion",
                                        style = MaterialTheme.typography.bodySmall
                                    )
                                }
                            }
                        }
                    }

                    condicionesDia.forEach { condicion ->
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(vertical = 4.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Checkbox(
                                checked = condicionesSeleccionadas.contains(condicion),
                                onCheckedChange = { isChecked ->
                                    if (isChecked) {
                                        if (condicionesSeleccionadas.size < 3) {
                                            condicionesSeleccionadas = condicionesSeleccionadas + condicion
                                        }
                                    } else {
                                        condicionesSeleccionadas = condicionesSeleccionadas - condicion
                                    }
                                },
                                enabled = condicionesSeleccionadas.contains(condicion) || condicionesSeleccionadas.size < 3
                            )
                            Text(
                                text = condicion,
                                style = MaterialTheme.typography.bodyMedium,
                                modifier = Modifier.padding(start = 8.dp)
                            )
                        }
                    }
                }
            }

            Card(modifier = Modifier.fillMaxWidth()) {
                Column(modifier = Modifier.padding(16.dp)) {
                    Text(
                        text = "Observaciones",
                        style = MaterialTheme.typography.titleMedium
                    )
                    Spacer(modifier = Modifier.height(8.dp))

                    OutlinedTextField(
                        value = observaciones,
                        onValueChange = {
                            if (it.length <= 500) {
                                observaciones = it
                            }
                        },
                        label = { Text("Observaciones adicionales (opcional)") },
                        isError = errorObservaciones != null,
                        supportingText = {
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.SpaceBetween
                            ) {
                                if (errorObservaciones != null) {
                                    Text(
                                        text = errorObservaciones!!,
                                        color = MaterialTheme.colorScheme.error
                                    )
                                } else {
                                    Spacer(modifier = Modifier.weight(1f))
                                }
                                Text(
                                    text = "${observaciones.length}/500",
                                    style = MaterialTheme.typography.bodySmall
                                )
                            }
                        },
                        modifier = Modifier.fillMaxWidth(),
                        minLines = 3
                    )
                }
            }

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                Button(
                    onClick = {
                        scope.launch {
                            if (hayErrores || isLoading) {
                                snackbarHostState.showSnackbar("Corrija los errores antes de guardar")
                                return@launch
                            }
                            val precipitacionRaw = precipitacion.toDoubleOrNull() ?: run {
                                snackbarHostState.showSnackbar("Ingrese una precipitación válida")
                                return@launch
                            }
                            val precipitacionDouble = if (unidadPrecipitacion == "pulgadas") {
                                datoMeteorologicoViewModel.pulgadasAMilimetros(precipitacionRaw)
                            } else {
                                precipitacionRaw
                            }
                            val tempMaxDouble = temperaturaMaxima.toDoubleOrNull()
                            val tempMinDouble = temperaturaMinima.toDoubleOrNull()
                            val humedadDouble = humedad.toDoubleOrNull()

                            val dato = DatoMeteorologico(
                                voluntario_uid = voluntarioSeleccionado!!.firebase_uid,
                                voluntario_nombre = voluntarioSeleccionado!!.nombre,
                                pluviometro_id = pluviometroSeleccionado!!.id,
                                pluviometro_registro = pluviometroSeleccionado!!.numero_registro,
                                pluviometro_responsable_uid = pluviometroSeleccionado!!.responsable_uid,
                                fecha_lectura = fechaLectura,
                                hora_lectura = horaLectura,
                                fecha_registro = fechaRegistro,
                                hora_registro = horaRegistro,
                                precipitacion = precipitacionDouble,
                                temperatura_maxima = tempMaxDouble,
                                temperatura_minima = tempMinDouble,
                                humedad_relativa = humedadDouble,
                                condiciones_dia = condicionesSeleccionadas.joinToString("|"),
                                observaciones = observaciones.ifBlank { null }
                            )

                            datoMeteorologicoViewModel.guardarDato(
                                dato,
                                onSuccess = {
                                    scope.launch {
                                        snackbarHostState.showSnackbar("✅ Dato meteorológico guardado")
                                        onDatoGuardado()
                                    }
                                },
                                onError = { error ->
                                    scope.launch {
                                        snackbarHostState.showSnackbar("❌ Error: $error")
                                    }
                                }
                            )
                        }
                    },
                    modifier = Modifier.weight(1f),
                    enabled = !hayErrores && !isLoading
                ) {
                    if (isLoading) {
                        CircularProgressIndicator(
                            modifier = Modifier.size(20.dp),
                            color = MaterialTheme.colorScheme.onPrimary
                        )
                    } else {
                        Text("Guardar")
                    }
                }

                OutlinedButton(
                    onClick = {
                        voluntarioSeleccionado = if (UserSession.isVoluntario()) {
                            voluntariosElegibles.find { it.firebase_uid == UserSession.getCurrentUserUid() }
                        } else null
                        pluviometroSeleccionado = null
                        fechaLectura = SimpleDateFormat("yyyy-MM-dd", Locale.getDefault()).format(Date())
                        val horaActual = SimpleDateFormat("HH:mm", Locale.US).format(Date())
                        horaManual = horaManualDesde24(horaActual)
                        periodoPm = esPmLectura(horaActual)
                        precipitacion = ""
                        unidadPrecipitacion = "mm"
                        humedad = ""
                        temperaturaMaxima = ""
                        temperaturaMinima = ""
                        condicionesSeleccionadas = setOf()
                        observaciones = ""
                    },
                    modifier = Modifier.weight(1f)
                ) {
                    Text("Limpiar")
                }

                OutlinedButton(
                    onClick = onDatoGuardado,
                    modifier = Modifier.weight(1f)
                ) {
                    Text("Cancelar")
                }
            }

            if (hayErrores) {
                Card(
                    modifier = Modifier.fillMaxWidth(),
                    colors = CardDefaults.cardColors(
                        containerColor = MaterialTheme.colorScheme.errorContainer
                    )
                ) {
                    Column(modifier = Modifier.padding(12.dp)) {
                        Text(
                            text = "⚠️ Corrija los siguientes errores:",
                            style = MaterialTheme.typography.titleSmall,
                            color = MaterialTheme.colorScheme.onErrorContainer
                        )
                        Spacer(modifier = Modifier.height(4.dp))
                        listOfNotNull(
                            errorVoluntario,
                            errorPluviometro,
                            errorFechaLectura,
                            errorHoraLectura,
                            errorPrecipitacion,
                            errorTempMax,
                            errorTempMin,
                            errorCoherenciaTemp,
                            errorHumedad,
                            errorCondiciones,
                            errorObservaciones
                        ).forEach { error ->
                            Text(
                                text = "• $error",
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onErrorContainer
                            )
                        }
                    }
                }
            }
        }
    }
}