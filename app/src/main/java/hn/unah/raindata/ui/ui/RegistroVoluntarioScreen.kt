package hn.unah.raindata.ui.ui

import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.ui.unit.sp
import androidx.compose.material.icons.filled.CalendarToday
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.OffsetMapping
import androidx.compose.ui.text.input.TransformedText
import androidx.compose.ui.text.input.VisualTransformation
import androidx.compose.ui.unit.dp
import androidx.lifecycle.viewmodel.compose.viewModel
import hn.unah.raindata.data.database.entities.Voluntario
import hn.unah.raindata.viewmodel.VoluntarioViewModel
import kotlinx.coroutines.launch
import java.time.LocalDate
import java.time.ZoneOffset
import java.time.Instant
import java.time.format.DateTimeParseException
import androidx.compose.ui.text.font.FontWeight
import java.util.*
import hn.unah.raindata.data.email.EmailService
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeoutOrNull

// ✅ VISUAL TRANSFORMATION PARA DNI
class DniVisualTransformation : VisualTransformation {
    override fun filter(text: AnnotatedString): TransformedText {
        val trimmed = text.text.take(13)
        var out = ""

        for (i in trimmed.indices) {
            out += trimmed[i]
            if (i == 3 || i == 7) out += "-"
        }

        val offsetMapping = object : OffsetMapping {
            override fun originalToTransformed(offset: Int): Int {
                return when {
                    offset <= 3 -> offset
                    offset <= 7 -> offset + 1
                    offset <= 13 -> offset + 2
                    else -> 15
                }
            }

            override fun transformedToOriginal(offset: Int): Int {
                return when {
                    offset <= 4 -> offset
                    offset <= 9 -> offset - 1
                    offset <= 15 -> offset - 2
                    else -> 13
                }
            }
        }

        return TransformedText(AnnotatedString(out), offsetMapping)
    }
}

// ✅ VISUAL TRANSFORMATION PARA TELÉFONO
class TelefonoVisualTransformation : VisualTransformation {
    override fun filter(text: AnnotatedString): TransformedText {
        val trimmed = text.text.take(8)
        var out = ""

        for (i in trimmed.indices) {
            out += trimmed[i]
            if (i == 3) out += "-"
        }

        val offsetMapping = object : OffsetMapping {
            override fun originalToTransformed(offset: Int): Int {
                return if (offset <= 3) offset else offset + 1
            }

            override fun transformedToOriginal(offset: Int): Int {
                return if (offset <= 4) offset else offset - 1
            }
        }

        return TransformedText(AnnotatedString(out), offsetMapping)
    }
}

// La fecha se muestra con guiones, pero la edición trabaja con hasta ocho dígitos.
private fun formatearFechaNacimiento(digitos: String): String = buildString {
    digitos.forEachIndexed { index, char ->
        append(char)
        if (index == 3 || index == 5) append('-')
    }
}

private class FechaNacimientoVisualTransformation : VisualTransformation {
    override fun filter(text: AnnotatedString): TransformedText {
        val raw = text.text
        val formatted = formatearFechaNacimiento(raw)
        val mapping = object : OffsetMapping {
            override fun originalToTransformed(offset: Int): Int =
                offset + (if (offset >= 4) 1 else 0) + (if (offset >= 6) 1 else 0)

            override fun transformedToOriginal(offset: Int): Int =
                formatted.take(offset).count { it != '-' }.coerceIn(0, raw.length)
        }
        return TransformedText(AnnotatedString(formatted), mapping)
    }
}

// Si se escribe un mes o día de un solo dígito inequívoco, anteponer cero.
private fun ajustarFechaNacimientoManual(anterior: String, entrada: String): String {
    val raw = entrada.filter { it in '0'..'9' }.take(8)
    return when {
        raw.length == 5 && anterior.length == 4 && raw.startsWith(anterior) && raw.last() in '2'..'9' ->
            raw.dropLast(1) + "0" + raw.last()
        raw.length == 7 && anterior.length == 6 && raw.startsWith(anterior) && raw.last() in '4'..'9' ->
            raw.dropLast(1) + "0" + raw.last()
        else -> raw
    }
}

private fun validarFechaNacimientoCompleta(fecha: String, viewModel: VoluntarioViewModel): String? {
    if (fecha.isBlank()) return "La fecha es obligatoria"
    if (!Regex("[0-9]{4}-[0-9]{2}-[0-9]{2}").matches(fecha)) return "Formato: AAAA-MM-DD"
    return try {
        val nacimiento = LocalDate.parse(fecha)
        if (nacimiento.year < 1 || nacimiento.isAfter(LocalDate.now())) "Fecha no válida"
        else viewModel.validarFechaNacimiento(fecha)
    } catch (_: DateTimeParseException) {
        "Fecha no válida"
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun RegistroVoluntarioScreen(
    viewModel: VoluntarioViewModel = viewModel(),
    emailPrecargado: String = "",
    firebaseUid: String = "",
    onVoluntarioGuardado: (Voluntario?) -> Unit = {},
    soloAdministrador: Boolean = false
) {
    val scope = rememberCoroutineScope()
    val snackbarHostState = remember { SnackbarHostState() }
    val context = androidx.compose.ui.platform.LocalContext.current
    var isGuardando by remember { mutableStateOf(false) }

    // ✅ PERSISTENCIA: Usar estados del ViewModel en lugar de locales
    val tipoDocumento by viewModel.tipoDocumentoDraft.collectAsState()
    val nombre by viewModel.nombreDraft.collectAsState()
    val dni by viewModel.dniDraft.collectAsState()
    val pasaporte by viewModel.pasaporteDraft.collectAsState()
    val telefono by viewModel.telefonoDraft.collectAsState()
    val correo by viewModel.correoDraft.collectAsState()
    val direccion by viewModel.direccionDraft.collectAsState()
    val departamento by viewModel.departamentoDraft.collectAsState()
    val municipio by viewModel.municipioDraft.collectAsState()
    val aldea by viewModel.aldeaDraft.collectAsState()
    val caserioBarrioColonia by viewModel.caserioDraft.collectAsState()
    val tipoUsuario by viewModel.tipoUsuarioDraft.collectAsState()
    val fechaNacimiento by viewModel.fechaNacimientoDraft.collectAsState()
    val genero by viewModel.generoDraft.collectAsState()
    val observaciones by viewModel.observacionesDraft.collectAsState()

    var expandedDepartamento by remember { mutableStateOf(false) }
    var expandedMunicipio by remember { mutableStateOf(false) }
    var primerUsuarioEstado by remember { mutableStateOf(VoluntarioViewModel.PrimerUsuarioEstado.CARGANDO) }
    var esPrimerUsuario by remember { mutableStateOf(false) }
    var checkingPrimerUsuario by remember { mutableStateOf(true) }

    // Verificar si es el primer usuario consultando Firestore directamente
    LaunchedEffect(Unit) {
        // Pre-cargar correo si viene de autenticacion y el draft esta vacio
        if (emailPrecargado.isNotEmpty() && correo.isEmpty()) {
            viewModel.setCorreoDraft(emailPrecargado)
        }

        primerUsuarioEstado = viewModel.verificarPrimerUsuario()

        when (primerUsuarioEstado) {
            VoluntarioViewModel.PrimerUsuarioEstado.ES_PRIMERO -> {
                esPrimerUsuario = true
                if (tipoUsuario.isEmpty()) {
                    viewModel.setTipoUsuarioDraft("Administrador")
                }
            }
            VoluntarioViewModel.PrimerUsuarioEstado.NO_ES_PRIMERO -> {
                esPrimerUsuario = false
            }
            VoluntarioViewModel.PrimerUsuarioEstado.ERROR_RED -> {
                snackbarHostState.showSnackbar(
                    "No pudimos verificar los usuarios registrados. Revise su conexión e intente de nuevo."
                )
                // Mantener checkingPrimerUsuario = true para bloquear el formulario
            }
            else -> { /* CARGANDO: no hacer nada */ }
        }

        if (primerUsuarioEstado != VoluntarioViewModel.PrimerUsuarioEstado.ERROR_RED) {
            checkingPrimerUsuario = false
        }
    }

    var expandedTipoUsuario by remember { mutableStateOf(false) }
    var expandedGenero by remember { mutableStateOf(false) }
    var showDatePicker by remember { mutableStateOf(false) }

    // Lista de municipios según departamento seleccionado
    val municipiosDisponibles = remember(departamento) {
        hn.unah.raindata.data.utils.DepartamentosHonduras.obtenerMunicipios(departamento)
    }

    // Validaciones calculadas con los valores actuales del formulario.
    val errorNombre = viewModel.validarNombre(nombre)
    val errorDNI = if (tipoDocumento == "DNI") viewModel.validarDNI(dni) else null
    val errorPasaporte = if (tipoDocumento == "Pasaporte") viewModel.validarPasaporte(pasaporte) else null
    val errorTelefono = if (telefono.isNotEmpty() && telefono.first() !in "2389") {
        "Debe empezar con 2, 3, 8 o 9"
    } else viewModel.validarTelefono(telefono)
    val errorCorreo = viewModel.validarCorreo(correo)
    val errorDireccion = viewModel.validarDireccion(direccion)
    val errorDepartamento = viewModel.validarDepartamento(departamento)
    val errorMunicipio = viewModel.validarMunicipio(municipio)
        ?: if (municipio !in municipiosDisponibles) "Seleccione un municipio del departamento" else null
    val errorAldea = viewModel.validarAldea(aldea)
    val errorCaserio = viewModel.validarCaserioBarrioColonia(caserioBarrioColonia)
    val errorTipoUsuario = viewModel.validarTipoUsuario(tipoUsuario, soloAdministrador)
    val errorObservaciones = viewModel.validarObservaciones(observaciones)
        ?: if (observaciones.isNotBlank() && observaciones.trim().length < 10) "Mínimo 10 caracteres si desea agregar observaciones" else null
    val errorFechaNacimiento = validarFechaNacimientoCompleta(fechaNacimiento, viewModel)
    val errorGenero = viewModel.validarGenero(genero)

    val tiposUsuario = listOf("Observador", "Voluntario", "Administrador")
    val generos = listOf("Masculino", "Femenino", "Otro")

    LaunchedEffect(soloAdministrador) {
        if (soloAdministrador && tipoUsuario != "Administrador") {
            viewModel.setTipoUsuarioDraft("Administrador")
        }
    }

    LaunchedEffect(departamento) {
        if (municipio.isNotEmpty() && !municipiosDisponibles.contains(municipio)) {
            viewModel.setMunicipioDraft("")
        }
    }

    // Verificar si hay errores según tipo de documento
    val hayErrores = errorNombre != null ||
            (tipoDocumento == "DNI" && errorDNI != null) ||
            (tipoDocumento == "Pasaporte" && errorPasaporte != null) ||
            errorTelefono != null ||
            errorCorreo != null ||
            errorDireccion != null ||
            errorDepartamento != null ||
            errorMunicipio != null ||
            errorAldea != null ||
            errorCaserio != null ||
            errorTipoUsuario != null ||
            errorObservaciones != null ||
            errorFechaNacimiento != null ||
            errorGenero != null ||
            fechaNacimiento.isBlank() ||  // ← NUEVO
            genero.isBlank() ||            // ← NUEVO
            nombre.isBlank() ||            // ← NUEVO (asegurar nombre)
            direccion.isBlank() ||         // ← NUEVO (asegurar dirección)
            departamento.isBlank() ||      // ← NUEVO
            municipio.isBlank() ||         // ← NUEVO
            aldea.isBlank() ||                // Bloquear mientras verifica o si hay error de red
            checkingPrimerUsuario ||           // Bloquear mientras se verifica primer usuario
            isGuardando                        // Bloquear mientras se guarda el registro
    Scaffold(
        snackbarHost = { SnackbarHost(snackbarHostState) }
    ) { padding ->
        Box(
            modifier = Modifier
                .fillMaxSize()
                .padding(padding)
        ) {
            Column(
                modifier = Modifier
                    .fillMaxSize()
                    .padding(16.dp)
                    .verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(12.dp)
            ) {

                // Información Personal
                Card(modifier = Modifier.fillMaxWidth()) {
                    Column(
                        modifier = Modifier.padding(16.dp),
                        verticalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        Text(
                            text = "Información personal",
                            style = MaterialTheme.typography.titleMedium
                        )

                        // NOMBRE
                        OutlinedTextField(
                            value = nombre,
                            onValueChange = {
                                if (it.length <= 40) {
                                    val filtered = it.filter { char -> char.isLetter() || char.isWhitespace() || char in "áéíóúÁÉÍÓÚñÑ" }
                                    viewModel.setNombreDraft(filtered)
                                }
                            },
                            label = { Text("Nombre completo *") },
                            isError = errorNombre != null && nombre.isNotBlank(),
                            supportingText = {
                                Row(
                                    modifier = Modifier.fillMaxWidth(),
                                    horizontalArrangement = Arrangement.SpaceBetween
                                ) {
                                    if (errorNombre != null && nombre.isNotBlank()) {
                                        Text(
                                            text = errorNombre!!,
                                            color = MaterialTheme.colorScheme.error
                                        )
                                    } else if (errorNombre == null && nombre.isNotBlank()) {
                                        Text(
                                            text = "✓ Nombre válido",
                                            color = MaterialTheme.colorScheme.primary
                                        )
                                    } else {
                                        Spacer(modifier = Modifier.weight(1f))
                                    }
                                    Text(
                                        text = "${nombre.length}/40",
                                        style = MaterialTheme.typography.bodySmall
                                    )
                                }
                            },
                            colors = OutlinedTextFieldDefaults.colors(
                                focusedBorderColor = when {
                                    errorNombre != null && nombre.isNotBlank() -> MaterialTheme.colorScheme.error
                                    errorNombre == null && nombre.isNotBlank() -> MaterialTheme.colorScheme.primary
                                    else -> MaterialTheme.colorScheme.outline
                                }
                            ),
                            modifier = Modifier.fillMaxWidth()
                        )

                        // ✅ NUEVO: SELECTOR DE TIPO DE DOCUMENTO
                        Card(
                            modifier = Modifier.fillMaxWidth(),
                            colors = CardDefaults.cardColors(
                                containerColor = MaterialTheme.colorScheme.secondaryContainer.copy(alpha = 0.3f)
                            )
                        ) {
                            Column(
                                modifier = Modifier.padding(12.dp)
                            ) {
                                Text(
                                    text = "Tipo de documento *",
                                    style = MaterialTheme.typography.labelMedium,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant
                                )
                                Spacer(modifier = Modifier.height(8.dp))
                                Row(
                                    modifier = Modifier.fillMaxWidth(),
                                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                                ) {
                                    FilterChip(
                                        selected = tipoDocumento == "DNI",
                                        onClick = {
                                            viewModel.setTipoDocumentoDraft("DNI")
                                            // Limpiar el campo contrario
                                            viewModel.setPasaporteDraft("")
                                        },
                                        label = { Text("DNI hondureño") },
                                        modifier = Modifier.weight(1f)
                                    )
                                    FilterChip(
                                        selected = tipoDocumento == "Pasaporte",
                                        onClick = {
                                            viewModel.setTipoDocumentoDraft("Pasaporte")
                                            // Limpiar el campo contrario
                                            viewModel.setDniDraft("")
                                        },
                                        label = { Text("Pasaporte") },
                                        modifier = Modifier.weight(1f)
                                    )
                                }
                            }
                        }

                        // DNI O PASAPORTE (según selección)
                        if (tipoDocumento == "DNI") {
                            // DNI (CON VISUALTRANSFORMATION)
                            OutlinedTextField(
                                value = dni,
                                onValueChange = { input ->
                                    viewModel.setDniDraft(input.filter { it in '0'..'9' }.take(13))
                                },
                                label = { Text("DNI *") },
                                placeholder = { Text("0708-2005-00276") },
                                visualTransformation = DniVisualTransformation(),
                                keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                                isError = errorDNI != null && dni.isNotBlank(),
                                supportingText = {
                                    if (errorDNI != null && dni.isNotBlank()) {
                                        Text(
                                            text = errorDNI!!,
                                            color = MaterialTheme.colorScheme.error
                                        )
                                    } else if (errorDNI == null && dni.length == 13) {
                                        Text(
                                            text = "✓ Formato de DNI válido",
                                            color = MaterialTheme.colorScheme.primary
                                        )
                                    } else {
                                        Text("Formato: XXXX-XXXX-XXXXX")
                                    }
                                },
                                colors = OutlinedTextFieldDefaults.colors(
                                    focusedBorderColor = when {
                                        errorDNI != null && dni.isNotBlank() -> MaterialTheme.colorScheme.error
                                        errorDNI == null && dni.length == 13 -> MaterialTheme.colorScheme.primary
                                        else -> MaterialTheme.colorScheme.outline
                                    }
                                ),
                                modifier = Modifier.fillMaxWidth()
                            )
                        } else {
                            // ✅ NUEVO: CAMPO PASAPORTE
                            OutlinedTextField(
                                value = pasaporte,
                                onValueChange = { input ->
                                    viewModel.setPasaporteDraft(viewModel.formatearPasaporte(input))
                                },
                                label = { Text("Pasaporte *") },
                                placeholder = { Text("AB123456") },
                                keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Text),
                                isError = errorPasaporte != null && pasaporte.isNotBlank(),
                                supportingText = {
                                    Row(
                                        modifier = Modifier.fillMaxWidth(),
                                        horizontalArrangement = Arrangement.SpaceBetween
                                    ) {
                                        if (errorPasaporte != null && pasaporte.isNotBlank()) {
                                            Text(
                                                text = errorPasaporte!!,
                                                color = MaterialTheme.colorScheme.error
                                            )
                                        } else if (errorPasaporte == null && pasaporte.length >= 6) {
                                            Text(
                                                text = "✓ Pasaporte válido",
                                                color = MaterialTheme.colorScheme.primary
                                            )
                                        } else {
                                            Text("6-20 caracteres (letras y números)")
                                        }
                                        Spacer(modifier = Modifier.weight(1f))
                                        Text(
                                            text = "${pasaporte.length}/20",
                                            style = MaterialTheme.typography.bodySmall
                                        )
                                    }
                                },
                                colors = OutlinedTextFieldDefaults.colors(
                                    focusedBorderColor = when {
                                        errorPasaporte != null && pasaporte.isNotBlank() -> MaterialTheme.colorScheme.error
                                        errorPasaporte == null && pasaporte.length >= 6 -> MaterialTheme.colorScheme.primary
                                        else -> MaterialTheme.colorScheme.outline
                                    }
                                ),
                                modifier = Modifier.fillMaxWidth()
                            )
                        }

                        // ✅ NUEVO: FECHA DE NACIMIENTO
                        OutlinedTextField(
                            value = fechaNacimiento.filter { it in '0'..'9' }.take(8),
                            onValueChange = { entrada ->
                                val anterior = fechaNacimiento.filter { it in '0'..'9' }.take(8)
                                val digitos = ajustarFechaNacimientoManual(anterior, entrada)
                                viewModel.setFechaNacimientoDraft(formatearFechaNacimiento(digitos).trimEnd('-'))
                            },
                            visualTransformation = FechaNacimientoVisualTransformation(),
                            keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                            singleLine = true,
                            label = { Text("Fecha de nacimiento *") },
                            placeholder = { Text("AAAA-MM-DD") },
                            trailingIcon = {
                                IconButton(onClick = { showDatePicker = true }) {
                                    Icon(Icons.Default.CalendarToday, contentDescription = "Seleccionar fecha")
                                }
                            },
                            isError = errorFechaNacimiento != null && fechaNacimiento.isNotBlank(),
                            supportingText = {
                                if (errorFechaNacimiento != null && fechaNacimiento.isNotBlank()) {
                                    Text(
                                        text = errorFechaNacimiento!!,
                                        color = MaterialTheme.colorScheme.error
                                    )
                                } else if (errorFechaNacimiento == null && fechaNacimiento.isNotBlank()) {
                                    val edad = viewModel.calcularEdad(fechaNacimiento)
                                    Text(
                                        text = "✓ Válido (edad: $edad años)",
                                        color = MaterialTheme.colorScheme.primary
                                    )
                                } else {
                                    Text("AAAA-MM-DD. Edad mínima: 18 años")
                                }
                            },
                            colors = OutlinedTextFieldDefaults.colors(
                                focusedBorderColor = when {
                                    errorFechaNacimiento != null && fechaNacimiento.isNotBlank() -> MaterialTheme.colorScheme.error
                                    errorFechaNacimiento == null && fechaNacimiento.isNotBlank() -> MaterialTheme.colorScheme.primary
                                    else -> MaterialTheme.colorScheme.outline
                                }
                            ),
                            modifier = Modifier.fillMaxWidth()
                        )

                        // ✅ NUEVO: GÉNERO
                        ExposedDropdownMenuBox(
                            expanded = expandedGenero,
                            onExpandedChange = { expandedGenero = it }
                        ) {
                            OutlinedTextField(
                                value = genero,
                                onValueChange = { },
                                readOnly = true,
                                label = { Text("Género *") },
                                trailingIcon = { ExposedDropdownMenuDefaults.TrailingIcon(expanded = expandedGenero) },
                                isError = errorGenero != null && genero.isBlank(),
                                supportingText = {
                                    if (errorGenero != null && genero.isBlank()) {
                                        Text(
                                            text = errorGenero!!,
                                            color = MaterialTheme.colorScheme.error
                                        )
                                    } else if (errorGenero == null && genero.isNotBlank()) {
                                        Text(
                                            text = "✓ Válido",
                                            color = MaterialTheme.colorScheme.primary
                                        )
                                    }
                                },
                                colors = OutlinedTextFieldDefaults.colors(
                                    focusedBorderColor = when {
                                        errorGenero != null && genero.isBlank() -> MaterialTheme.colorScheme.error
                                        errorGenero == null && genero.isNotBlank() -> MaterialTheme.colorScheme.primary
                                        else -> MaterialTheme.colorScheme.outline
                                    }
                                ),
                                modifier = Modifier
                                    .menuAnchor()
                                    .fillMaxWidth()
                            )
                            ExposedDropdownMenu(
                                expanded = expandedGenero,
                                onDismissRequest = { expandedGenero = false }
                            ) {
                                generos.forEach { gen ->
                                    DropdownMenuItem(
                                        text = { Text(gen) },
                                        onClick = {
                                            viewModel.setGeneroDraft(gen)
                                            expandedGenero = false
                                        }
                                    )
                                }
                            }
                        }

                        // TELÉFONO (CON VISUALTRANSFORMATION)
                        OutlinedTextField(
                            value = telefono,
                            onValueChange = { input ->
                                viewModel.setTelefonoDraft(input.filter { it in '0'..'9' }.take(8))
                            },
                            label = { Text("Teléfono *") },
                            placeholder = { Text("2245-5566") },
                            visualTransformation = TelefonoVisualTransformation(),
                            keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Phone),
                            isError = errorTelefono != null && telefono.isNotBlank(),
                            supportingText = {
                                if (errorTelefono != null && telefono.isNotBlank()) {
                                    Text(
                                        text = errorTelefono!!,
                                        color = MaterialTheme.colorScheme.error
                                    )
                                } else if (errorTelefono == null && telefono.length == 8) {
                                    Text(
                                        text = "✓ Teléfono válido",
                                        color = MaterialTheme.colorScheme.primary
                                    )
                                } else {
                                    Text("8 dígitos, debe empezar con 2, 3, 8 o 9")
                                }
                            },
                            colors = OutlinedTextFieldDefaults.colors(
                                focusedBorderColor = when {
                                    errorTelefono != null && telefono.isNotBlank() -> MaterialTheme.colorScheme.error
                                    errorTelefono == null && telefono.length == 8 -> MaterialTheme.colorScheme.primary
                                    else -> MaterialTheme.colorScheme.outline
                                }
                            ),
                            modifier = Modifier.fillMaxWidth()
                        )

                        // CORREO
                        OutlinedTextField(
                            value = correo,
                            onValueChange = {
                                if (it.length <= 50) viewModel.setCorreoDraft(it)
                            },
                            label = { Text("Correo") },
                            placeholder = { Text("ejemplo@correo.com") },
                            keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Email),
                            isError = errorCorreo != null && correo.isNotBlank(),
                            supportingText = {
                                Row(
                                    modifier = Modifier.fillMaxWidth(),
                                    horizontalArrangement = Arrangement.SpaceBetween
                                ) {
                                    if (errorCorreo != null && correo.isNotBlank()) {
                                        Text(
                                            text = errorCorreo!!,
                                            color = MaterialTheme.colorScheme.error
                                        )
                                    } else if (errorCorreo == null && correo.isNotBlank()) {
                                        Text(
                                            text = "✓ Correo válido",
                                            color = MaterialTheme.colorScheme.primary
                                        )
                                    } else {
                                        Spacer(modifier = Modifier.weight(1f))
                                    }
                                    Text(
                                        text = "${correo.length}/50",
                                        style = MaterialTheme.typography.bodySmall
                                    )
                                }
                            },
                            colors = OutlinedTextFieldDefaults.colors(
                                focusedBorderColor = when {
                                    errorCorreo != null && correo.isNotBlank() -> MaterialTheme.colorScheme.error
                                    errorCorreo == null && correo.isNotBlank() -> MaterialTheme.colorScheme.primary
                                    else -> MaterialTheme.colorScheme.outline
                                }
                            ),
                            modifier = Modifier.fillMaxWidth()
                        )

                        // TIPO DE USUARIO
                        if (esPrimerUsuario) {
                            // ✅ PRIMER USUARIO: Campo deshabilitado mostrando "Administrador"
                            OutlinedTextField(
                                value = "Administrador",
                                onValueChange = { },
                                readOnly = true,
                                label = { Text("Tipo de usuario *") },
                                enabled = false,
                                supportingText = {
                                    Text(
                                        "Será el primer administrador del sistema",
                                        color = MaterialTheme.colorScheme.primary,
                                        fontWeight = FontWeight.Bold
                                    )
                                },
                                colors = OutlinedTextFieldDefaults.colors(
                                    disabledBorderColor = MaterialTheme.colorScheme.primary,
                                    disabledLabelColor = MaterialTheme.colorScheme.primary,
                                    disabledTextColor = MaterialTheme.colorScheme.onSurface
                                ),
                                modifier = Modifier.fillMaxWidth()
                            )
                        } else {
                            // ✅ USUARIOS POSTERIORES: Dropdown normal
                            ExposedDropdownMenuBox(
                                expanded = expandedTipoUsuario,
                                onExpandedChange = { expandedTipoUsuario = it }
                            ) {
                                OutlinedTextField(
                                    value = tipoUsuario,
                                    onValueChange = { },
                                    readOnly = true,
                                    label = { Text("Tipo de usuario *") },
                                    trailingIcon = { ExposedDropdownMenuDefaults.TrailingIcon(expanded = expandedTipoUsuario) },
                                    isError = errorTipoUsuario != null,
                                    supportingText = {
                                        if (errorTipoUsuario != null) {
                                            Text(
                                                text = errorTipoUsuario!!,
                                                color = MaterialTheme.colorScheme.error
                                            )
                                        }
                                    },
                                    modifier = Modifier
                                        .menuAnchor()
                                        .fillMaxWidth()
                                )
                                ExposedDropdownMenu(
                                    expanded = expandedTipoUsuario,
                                    onDismissRequest = { expandedTipoUsuario = false }
                                ) {
                                    tiposUsuario.forEach { tipo ->
                                        DropdownMenuItem(
                                            text = { Text(tipo) },
                                            onClick = {
                                                viewModel.setTipoUsuarioDraft(tipo)
                                                expandedTipoUsuario = false
                                            }
                                        )
                                    }
                                }
                            }
                        }
                    }
                }

                // Información de Ubicación
                Card(modifier = Modifier.fillMaxWidth()) {
                    Column(
                        modifier = Modifier.padding(16.dp),
                        verticalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        Text(
                            text = "Ubicación",
                            style = MaterialTheme.typography.titleMedium
                        )

                        // DIRECCIÓN
                        OutlinedTextField(
                            value = direccion,
                            onValueChange = {
                                if (it.length <= 100) viewModel.setDireccionDraft(it)
                            },
                            label = { Text("Dirección *") },
                            isError = errorDireccion != null && direccion.isNotBlank(),
                            supportingText = {
                                Row(
                                    modifier = Modifier.fillMaxWidth(),
                                    horizontalArrangement = Arrangement.SpaceBetween
                                ) {
                                    if (errorDireccion != null && direccion.isNotBlank()) {
                                        Text(
                                            text = errorDireccion!!,
                                            color = MaterialTheme.colorScheme.error
                                        )
                                    } else if (errorDireccion == null && direccion.isNotBlank()) {
                                        Text(
                                            text = "✓ Válido",
                                            color = MaterialTheme.colorScheme.primary
                                        )
                                    } else {
                                        Spacer(modifier = Modifier.weight(1f))
                                    }
                                    Text(
                                        text = "${direccion.length}/100",
                                        style = MaterialTheme.typography.bodySmall
                                    )
                                }
                            },
                            colors = OutlinedTextFieldDefaults.colors(
                                focusedBorderColor = when {
                                    errorDireccion != null && direccion.isNotBlank() -> MaterialTheme.colorScheme.error
                                    errorDireccion == null && direccion.isNotBlank() -> MaterialTheme.colorScheme.primary
                                    else -> MaterialTheme.colorScheme.outline
                                }
                            ),
                            modifier = Modifier.fillMaxWidth()
                        )

                        // DEPARTAMENTO (DROPDOWN)
                        ExposedDropdownMenuBox(
                            expanded = expandedDepartamento,
                            onExpandedChange = { expandedDepartamento = it }
                        ) {
                            OutlinedTextField(
                                value = departamento,
                                onValueChange = { },
                                readOnly = true,
                                label = { Text("Departamento *") },
                                trailingIcon = { ExposedDropdownMenuDefaults.TrailingIcon(expanded = expandedDepartamento) },
                                isError = errorDepartamento != null && departamento.isBlank(),
                                supportingText = {
                                    if (errorDepartamento != null && departamento.isBlank()) {
                                        Text(
                                            text = errorDepartamento!!,
                                            color = MaterialTheme.colorScheme.error
                                        )
                                    } else if (errorDepartamento == null && departamento.isNotBlank()) {
                                        Text(
                                            text = "✓ Válido",
                                            color = MaterialTheme.colorScheme.primary
                                        )
                                    }
                                },
                                colors = OutlinedTextFieldDefaults.colors(
                                    focusedBorderColor = when {
                                        errorDepartamento != null && departamento.isBlank() -> MaterialTheme.colorScheme.error
                                        errorDepartamento == null && departamento.isNotBlank() -> MaterialTheme.colorScheme.primary
                                        else -> MaterialTheme.colorScheme.outline
                                    }
                                ),
                                modifier = Modifier
                                    .menuAnchor()
                                    .fillMaxWidth()
                            )
                            ExposedDropdownMenu(
                                expanded = expandedDepartamento,
                                onDismissRequest = { expandedDepartamento = false }
                            ) {
                                hn.unah.raindata.data.utils.DepartamentosHonduras.departamentos.forEach { depto ->
                                    DropdownMenuItem(
                                        text = { Text(depto) },
                                        onClick = {
                                            viewModel.setDepartamentoDraft(depto)
                                            expandedDepartamento = false
                                        }
                                    )
                                }
                            }
                        }

                        // MUNICIPIO (DROPDOWN)
                        ExposedDropdownMenuBox(
                            expanded = expandedMunicipio,
                            onExpandedChange = { expandedMunicipio = it }
                        ) {
                            OutlinedTextField(
                                value = municipio,
                                onValueChange = { },
                                readOnly = true,
                                label = { Text("Municipio *") },
                                trailingIcon = { ExposedDropdownMenuDefaults.TrailingIcon(expanded = expandedMunicipio) },
                                enabled = departamento.isNotBlank(),
                                isError = errorMunicipio != null && municipio.isBlank(),
                                supportingText = {
                                    if (errorMunicipio != null && municipio.isBlank()) {
                                        Text(
                                            text = errorMunicipio!!,
                                            color = MaterialTheme.colorScheme.error
                                        )
                                    } else if (errorMunicipio == null && municipio.isNotBlank()) {
                                        Text(
                                            text = "✓ Válido",
                                            color = MaterialTheme.colorScheme.primary
                                        )
                                    } else if (departamento.isBlank()) {
                                        Text("Primero seleccione un departamento")
                                    }
                                },
                                colors = OutlinedTextFieldDefaults.colors(
                                    focusedBorderColor = when {
                                        errorMunicipio != null && municipio.isBlank() -> MaterialTheme.colorScheme.error
                                        errorMunicipio == null && municipio.isNotBlank() -> MaterialTheme.colorScheme.primary
                                        else -> MaterialTheme.colorScheme.outline
                                    }
                                ),
                                modifier = Modifier
                                    .menuAnchor()
                                    .fillMaxWidth()
                            )
                            ExposedDropdownMenu(
                                expanded = expandedMunicipio,
                                onDismissRequest = { expandedMunicipio = false }
                            ) {
                                if (municipiosDisponibles.isEmpty()) {
                                    DropdownMenuItem(
                                        text = { Text("Seleccione primero un departamento") },
                                        onClick = { }
                                    )
                                } else {
                                    municipiosDisponibles.forEach { muni ->
                                        DropdownMenuItem(
                                            text = { Text(muni) },
                                            onClick = {
                                                viewModel.setMunicipioDraft(muni)
                                                expandedMunicipio = false
                                            }
                                        )
                                    }
                                }
                            }
                        }

                        // ALDEA O COLONIA
                        OutlinedTextField(
                            value = aldea,
                            onValueChange = {
                                if (it.length <= 50) viewModel.setAldeaDraft(it)
                            },
                            label = { Text("Aldea o colonia *") },
                            isError = errorAldea != null && aldea.isNotBlank(),
                            supportingText = {
                                Row(
                                    modifier = Modifier.fillMaxWidth(),
                                    horizontalArrangement = Arrangement.SpaceBetween
                                ) {
                                    if (errorAldea != null && aldea.isNotBlank()) {
                                        Text(
                                            text = errorAldea!!,
                                            color = MaterialTheme.colorScheme.error
                                        )
                                    } else if (errorAldea == null && aldea.isNotBlank()) {
                                        Text(
                                            text = "✓ Válido",
                                            color = MaterialTheme.colorScheme.primary
                                        )
                                    } else {
                                        Spacer(modifier = Modifier.weight(1f))
                                    }
                                    Text(
                                        text = "${aldea.length}/50",
                                        style = MaterialTheme.typography.bodySmall
                                    )
                                }
                            },
                            colors = OutlinedTextFieldDefaults.colors(
                                focusedBorderColor = when {
                                    errorAldea != null && aldea.isNotBlank() -> MaterialTheme.colorScheme.error
                                    errorAldea == null && aldea.isNotBlank() -> MaterialTheme.colorScheme.primary
                                    else -> MaterialTheme.colorScheme.outline
                                }
                            ),
                            modifier = Modifier.fillMaxWidth()
                        )

                        // CASERÍO/BARRIO/COLONIA
                        OutlinedTextField(
                            value = caserioBarrioColonia,
                            onValueChange = {
                                if (it.length <= 50) viewModel.setCaserioDraft(it)
                            },
                            label = { Text("Caserío/Barrio/Colonia") },
                            isError = errorCaserio != null && caserioBarrioColonia.isNotBlank(),
                            supportingText = {
                                Row(
                                    modifier = Modifier.fillMaxWidth(),
                                    horizontalArrangement = Arrangement.SpaceBetween
                                ) {
                                    if (errorCaserio != null && caserioBarrioColonia.isNotBlank()) {
                                        Text(
                                            text = errorCaserio!!,
                                            color = MaterialTheme.colorScheme.error
                                        )
                                    } else if (errorCaserio == null && caserioBarrioColonia.isNotBlank()) {
                                        Text(
                                            text = "✓ Válido",
                                            color = MaterialTheme.colorScheme.primary
                                        )
                                    } else {
                                        Spacer(modifier = Modifier.weight(1f))
                                    }
                                    Text(
                                        text = "${caserioBarrioColonia.length}/50",
                                        style = MaterialTheme.typography.bodySmall
                                    )
                                }
                            },
                            colors = OutlinedTextFieldDefaults.colors(
                                focusedBorderColor = when {
                                    errorCaserio != null && caserioBarrioColonia.isNotBlank() -> MaterialTheme.colorScheme.error
                                    errorCaserio == null && caserioBarrioColonia.isNotBlank() -> MaterialTheme.colorScheme.primary
                                    else -> MaterialTheme.colorScheme.outline
                                }
                            ),
                            modifier = Modifier.fillMaxWidth()
                        )
                    }
                }

                // Observaciones
                Card(modifier = Modifier.fillMaxWidth()) {
                    Column(modifier = Modifier.padding(16.dp)) {
                        Text(
                            text = "Observaciones",
                            style = MaterialTheme.typography.titleMedium
                        )
                        Spacer(modifier = Modifier.height(8.dp))

                        OutlinedTextField(
                            value = observaciones,
                            onValueChange = { if (it.length <= 200) viewModel.setObservacionesDraft(it) },
                            label = { Text("Observaciones adicionales (opcional)") },
                            isError = errorObservaciones != null && observaciones.isNotBlank(),
                            supportingText = {
                                if (errorObservaciones != null && observaciones.isNotBlank()) {
                                    Text(
                                        text = errorObservaciones!!,
                                        color = MaterialTheme.colorScheme.error
                                    )
                                } else {
                                    Text("${observaciones.length}/200 caracteres (mínimo 10 si escribe observaciones)")
                                }
                            },
                            modifier = Modifier.fillMaxWidth(),
                            minLines = 3
                        )
                    }
                }

                // Botones
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    Button(
                        onClick = {
                            scope.launch {
                                // Volver a comprobar el formulario antes de intentar guardar.
                                if (hayErrores || isGuardando) {
                                    snackbarHostState.showSnackbar("Corrija los errores antes de guardar")
                                    return@launch
                                }
                                // ✅ VALIDACIONES DOBLES DE SEGURIDAD
                                if (fechaNacimiento.isBlank()) {
                                    snackbarHostState.showSnackbar("⚠️ La fecha de nacimiento es obligatoria")
                                    return@launch
                                }

                                if (genero.isBlank()) {
                                    snackbarHostState.showSnackbar("⚠️ El género es obligatorio")
                                    return@launch
                                }

                                // ... resto del código (validación DNI/Pasaporte, etc)
                                // Validar según tipo de documento
                                if (tipoDocumento == "DNI") {
                                    val dniLimpio = viewModel.limpiarDNI(dni)
                                    val existe = viewModel.existeDNI(dniLimpio)

                                    if (existe) {
                                        snackbarHostState.showSnackbar(
                                            message = "⚠️ Este DNI ya está registrado en el sistema",
                                            duration = SnackbarDuration.Long
                                        )
                                        return@launch
                                    }
                                } else {
                                    val existe = viewModel.existePasaporte(pasaporte)

                                    if (existe) {
                                        snackbarHostState.showSnackbar(
                                            message = "⚠️ Este pasaporte ya está registrado en el sistema",
                                            duration = SnackbarDuration.Long
                                        )
                                        return@launch
                                    }
                                }

                                val voluntario = Voluntario(
                                    firebase_uid = firebaseUid,
                                    nombre = nombre,
                                    direccion = direccion,
                                    departamento = departamento,
                                    municipio = municipio,
                                    aldea = aldea,
                                    caserio_barrio_colonia = caserioBarrioColonia.ifBlank { "" },
                                    telefono = if (telefono.isBlank()) null else viewModel.limpiarTelefono(telefono),
                                    email = correo,
                                    tipo_documento = tipoDocumento,
                                    cedula = if (tipoDocumento == "DNI") viewModel.limpiarDNI(dni) else null,
                                    pasaporte = if (tipoDocumento == "Pasaporte") pasaporte else null,
                                    fecha_nacimiento = fechaNacimiento,
                                    genero = genero,
                                    tipo_usuario = tipoUsuario,
                                    estado_aprobacion = if (tipoUsuario == "Administrador" && !esPrimerUsuario) "Pendiente" else "Aprobado",
                                    observaciones = observaciones.ifBlank { null }
                                )

                                isGuardando = true

                                viewModel.guardarVoluntario(
                                    voluntario = voluntario,
                                    onSuccess = {
                                        val emailDestinatario = correo.trim()
                                        val nombreDestinatario = nombre.trim()
                                        val tipoEmail = when (tipoUsuario) {
                                            "Voluntario" -> EmailService.TipoEmail.BIENVENIDA_VOLUNTARIO
                                            "Observador" -> EmailService.TipoEmail.BIENVENIDA_OBSERVADOR
                                            else -> null
                                        }

                                        if (tipoEmail != null && emailDestinatario.isNotBlank()) {
                                            val appContext = context.applicationContext
                                            kotlinx.coroutines.CoroutineScope(Dispatchers.IO).launch {
                                                var envioExitoso = false
                                                try {
                                                    val resultado = withTimeoutOrNull(5000L) {
                                                        when (tipoEmail) {
                                                            EmailService.TipoEmail.BIENVENIDA_VOLUNTARIO ->
                                                                EmailService.enviarEmailBienvenidaVoluntario(emailDestinatario, nombreDestinatario)
                                                            EmailService.TipoEmail.BIENVENIDA_OBSERVADOR ->
                                                                EmailService.enviarEmailBienvenidaObservador(emailDestinatario, nombreDestinatario)
                                                            else -> Result.success(Unit)
                                                        }
                                                    }
                                                    envioExitoso = resultado?.isSuccess == true
                                                } catch (e: Exception) {
                                                    envioExitoso = false
                                                }
                                                withContext(Dispatchers.Main) {
                                                    if (envioExitoso) {
                                                        android.widget.Toast.makeText(appContext, "Usuario registrado exitosamente. Se ha enviado un correo de bienvenida.", android.widget.Toast.LENGTH_LONG).show()
                                                    } else {
                                                        android.widget.Toast.makeText(appContext, "Su cuenta fue creada correctamente. Sin embargo, no pudimos enviar el correo de confirmación por un problema de conexión.", android.widget.Toast.LENGTH_LONG).show()
                                                    }
                                                }
                                            }
                                        } else {
                                            android.widget.Toast.makeText(context, "Usuario registrado exitosamente.", android.widget.Toast.LENGTH_LONG).show()
                                        }

                                        onVoluntarioGuardado(voluntario)
                                    },
                                    onError = { errorMsg ->
                                        isGuardando = false
                                        scope.launch {
                                            snackbarHostState.showSnackbar("No se pudo crear la cuenta: $errorMsg")
                                        }
                                    }
                                )
                            }
                        },
                        modifier = Modifier.weight(1f),
                        enabled = !hayErrores && !isGuardando
                    ) {
                        Text("Guardar")
                    }

                    OutlinedButton(
                        onClick = { viewModel.limpiarDraft() },
                        modifier = Modifier.weight(1f),
                        enabled = !isGuardando
                    ) {
                        Text("Limpiar")
                    }

                    OutlinedButton(
                        onClick = {
                            viewModel.limpiarDraft()
                            onVoluntarioGuardado(null)
                        },
                        modifier = Modifier.weight(1f),
                        enabled = !isGuardando
                    ) {
                        Text("Cancelar")
                    }

                    // Resumen de errores
                    val erroresVisibles = listOfNotNull(
                        if (errorNombre != null && nombre.isNotBlank()) errorNombre else null,
                        if (tipoDocumento == "DNI" && errorDNI != null && dni.isNotBlank()) errorDNI else null,
                        if (tipoDocumento == "Pasaporte" && errorPasaporte != null && pasaporte.isNotBlank()) errorPasaporte else null,
                        if (errorTelefono != null && telefono.isNotBlank()) errorTelefono else null,
                        if (errorCorreo != null && correo.isNotBlank()) errorCorreo else null,
                        if (errorDireccion != null && direccion.isNotBlank()) errorDireccion else null,
                        if (errorDepartamento != null && departamento.isNotBlank()) errorDepartamento else null,
                        if (errorMunicipio != null && municipio.isNotBlank()) errorMunicipio else null,
                        if (errorAldea != null && aldea.isNotBlank()) errorAldea else null,
                        if (errorCaserio != null && caserioBarrioColonia.isNotBlank()) errorCaserio else null,
                        if (errorTipoUsuario != null && !soloAdministrador) errorTipoUsuario else null,
                        if (errorObservaciones != null && observaciones.isNotBlank()) errorObservaciones else null,
                        if (errorFechaNacimiento != null && fechaNacimiento.isNotBlank()) errorFechaNacimiento else null,
                        if (errorGenero != null && genero.isBlank()) errorGenero else null
                    )

                    if (erroresVisibles.isNotEmpty()) {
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
                                erroresVisibles.forEach { error ->
                                    Text(
                                        text = "• $error",
                                        style = MaterialTheme.typography.bodySmall,
                                        color = MaterialTheme.colorScheme.onErrorContainer
                                    )
                                }
                            }
                        }
                    }

                    if (isGuardando) {
                        Box(
                            modifier = Modifier
                                .fillMaxSize()
                                .background(androidx.compose.ui.graphics.Color.Black.copy(alpha = 0.5f))
                                .clickable(enabled = false) {},
                            contentAlignment = Alignment.Center
                        ) {
                            Card(
                                shape = androidx.compose.foundation.shape.RoundedCornerShape(16.dp),
                                colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
                                elevation = CardDefaults.cardElevation(defaultElevation = 8.dp)
                            ) {
                                Column(
                                    modifier = Modifier.padding(28.dp),
                                    horizontalAlignment = Alignment.CenterHorizontally
                                ) {
                                    CircularProgressIndicator(
                                        color = MaterialTheme.colorScheme.primary
                                    )
                                    Spacer(modifier = Modifier.height(16.dp))
                                    Text(
                                        text = "Guardando registro...",
                                        fontWeight = FontWeight.Bold,
                                        fontSize = 16.sp,
                                        color = MaterialTheme.colorScheme.onSurface
                                    )
                                }
                            }
                        }
                    }
                }
            }
        }

        // ✅ DATE PICKER DIALOG
        // ✅ DATE PICKER DIALOG EN ESPAÑOL
        if (showDatePicker) {
            val fechaMaxima = LocalDate.now().minusYears(18)
            val maximoMillis = fechaMaxima.atStartOfDay(ZoneOffset.UTC).toInstant().toEpochMilli()
            val fechaInicial = runCatching { LocalDate.parse(fechaNacimiento) }.getOrNull()
                ?.takeIf { it.year >= 1900 && !it.isAfter(fechaMaxima) }
                ?: fechaMaxima
            val datePickerState = rememberDatePickerState(
                initialSelectedDateMillis = fechaInicial.atStartOfDay(ZoneOffset.UTC).toInstant().toEpochMilli(),
                selectableDates = object : SelectableDates {
                    override fun isSelectableDate(utcTimeMillis: Long): Boolean = utcTimeMillis <= maximoMillis
                    override fun isSelectableYear(year: Int): Boolean = year <= fechaMaxima.year
                }
            )

            DatePickerDialog(
                onDismissRequest = { showDatePicker = false },
                confirmButton = {
                    TextButton(
                        onClick = {
                            datePickerState.selectedDateMillis?.let { millis ->
                                // DatePicker entrega el inicio del día en UTC, no en hora local.
                                val fecha = Instant.ofEpochMilli(millis).atZone(ZoneOffset.UTC).toLocalDate()
                                viewModel.setFechaNacimientoDraft(fecha.toString())
                            }
                            showDatePicker = false
                        }
                    ) {
                        Text("Aceptar")
                    }
                },
                dismissButton = {
                    TextButton(onClick = { showDatePicker = false }) {
                        Text("Cancelar")
                    }
                }
            ) {
                DatePicker(state = datePickerState)
            }
        }
    }
}
