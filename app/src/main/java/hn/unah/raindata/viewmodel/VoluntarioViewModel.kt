package hn.unah.raindata.viewmodel

import android.app.Application
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import hn.unah.raindata.data.database.AppDatabase
import hn.unah.raindata.data.database.entities.Pluviometro
import hn.unah.raindata.data.database.entities.Voluntario
import hn.unah.raindata.data.repository.PluviometroRepository
import hn.unah.raindata.data.repository.VoluntarioRepository
import hn.unah.raindata.data.utils.DepartamentosHonduras
import hn.unah.raindata.data.utils.NetworkMonitor
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import java.text.SimpleDateFormat
import java.util.*

/**
 * ✅ VIEWMODEL DE VOLUNTARIOS - MODO OFFLINE REPOSITORY
 */
class VoluntarioViewModel(application: Application) : AndroidViewModel(application) {

    private val db = AppDatabase.getDatabase(application)
    private val voluntarioRepository = VoluntarioRepository(db.voluntarioDao())
    private val pluviometroRepository = PluviometroRepository(db.pluviometroDao())

    private val _voluntarios = MutableStateFlow<List<Voluntario>>(emptyList())
    val voluntarios: StateFlow<List<Voluntario>> = _voluntarios.asStateFlow()

    private val _pluviometros = MutableStateFlow<List<Pluviometro>>(emptyList())
    val pluviometros: StateFlow<List<Pluviometro>> = _pluviometros.asStateFlow()

    private val _voluntarioSeleccionado = MutableStateFlow<Voluntario?>(null)
    val voluntarioSeleccionado: StateFlow<Voluntario?> = _voluntarioSeleccionado.asStateFlow()

    private val _isLoading = MutableStateFlow(false)
    val isLoading: StateFlow<Boolean> = _isLoading.asStateFlow()

    private val _errorMessage = MutableStateFlow<String?>(null)
    val errorMessage: StateFlow<String?> = _errorMessage.asStateFlow()

    // ===== ESTADO DEL FORMULARIO (PERSISTENCIA AL NAVEGAR) =====
    private val _tipoDocumentoDraft = MutableStateFlow("DNI")
    val tipoDocumentoDraft = _tipoDocumentoDraft.asStateFlow()
    fun setTipoDocumentoDraft(value: String) { _tipoDocumentoDraft.value = value }

    private val _nombreDraft = MutableStateFlow("")
    val nombreDraft = _nombreDraft.asStateFlow()
    fun setNombreDraft(value: String) { _nombreDraft.value = value }

    private val _dniDraft = MutableStateFlow("")
    val dniDraft = _dniDraft.asStateFlow()
    fun setDniDraft(value: String) { _dniDraft.value = value }

    private val _pasaporteDraft = MutableStateFlow("")
    val pasaporteDraft = _pasaporteDraft.asStateFlow()
    fun setPasaporteDraft(value: String) { _pasaporteDraft.value = value }

    private val _telefonoDraft = MutableStateFlow("")
    val telefonoDraft = _telefonoDraft.asStateFlow()
    fun setTelefonoDraft(value: String) { _telefonoDraft.value = value }

    private val _correoDraft = MutableStateFlow("")
    val correoDraft = _correoDraft.asStateFlow()
    fun setCorreoDraft(value: String) { _correoDraft.value = value }

    private val _direccionDraft = MutableStateFlow("")
    val direccionDraft = _direccionDraft.asStateFlow()
    fun setDireccionDraft(value: String) { _direccionDraft.value = value }

    private val _departamentoDraft = MutableStateFlow("")
    val departamentoDraft = _departamentoDraft.asStateFlow()
    fun setDepartamentoDraft(value: String) { _departamentoDraft.value = value }

    private val _municipioDraft = MutableStateFlow("")
    val municipioDraft = _municipioDraft.asStateFlow()
    fun setMunicipioDraft(value: String) { _municipioDraft.value = value }

    private val _aldeaDraft = MutableStateFlow("")
    val aldeaDraft = _aldeaDraft.asStateFlow()
    fun setAldeaDraft(value: String) { _aldeaDraft.value = value }

    private val _caserioDraft = MutableStateFlow("")
    val caserioDraft = _caserioDraft.asStateFlow()
    fun setCaserioDraft(value: String) { _caserioDraft.value = value }

    private val _tipoUsuarioDraft = MutableStateFlow("")
    val tipoUsuarioDraft = _tipoUsuarioDraft.asStateFlow()
    fun setTipoUsuarioDraft(value: String) { _tipoUsuarioDraft.value = value }

    private val _fechaNacimientoDraft = MutableStateFlow("")
    val fechaNacimientoDraft = _fechaNacimientoDraft.asStateFlow()
    fun setFechaNacimientoDraft(value: String) { _fechaNacimientoDraft.value = value }

    private val _generoDraft = MutableStateFlow("")
    val generoDraft = _generoDraft.asStateFlow()
    fun setGeneroDraft(value: String) { _generoDraft.value = value }

    private val _observacionesDraft = MutableStateFlow("")
    val observacionesDraft = _observacionesDraft.asStateFlow()
    fun setObservacionesDraft(value: String) { _observacionesDraft.value = value }

    // ===== ESTADO DE NAVEGACIÓN =====
    private val _subPantalla = MutableStateFlow("LISTA")
    val subPantalla: StateFlow<String> = _subPantalla.asStateFlow()

    fun setSubPantalla(valor: String) { _subPantalla.value = valor }
    fun resetSubPantalla() { _subPantalla.value = "LISTA" }

    init {
        cargarVoluntarios()
        cargarPluviometros()
        observarConectividad()
    }

    /**
     * Observa el estado de conectividad y dispara sincronización automática
     * cuando el dispositivo recupera la conexión a internet.
     */
    private fun observarConectividad() {
        viewModelScope.launch {
            NetworkMonitor.isOnline.collect { online ->
                if (online) {
                    android.util.Log.d("VoluntarioViewModel", "🌐 Online detectado – sincronizando pendientes")
                    launch { voluntarioRepository.sincronizarPendientesLocal() }
                }
            }
        }
    }

    fun cargarVoluntarios() {
        viewModelScope.launch {
            _isLoading.value = true
            // Sync de fondo
            launch { voluntarioRepository.sincronizarDesdeNube() }
            voluntarioRepository.obtenerVoluntarios().collect { lista ->
                _voluntarios.value = lista
                _isLoading.value = false
            }
        }
    }

    fun cargarPluviometros() {
        viewModelScope.launch {
            pluviometroRepository.obtenerPluviometros().collect { list ->
                _pluviometros.value = list
            }
        }
    }

    // ===== VERIFICACION PRIMER USUARIO EN FIRESTORE =====
    enum class PrimerUsuarioEstado { CARGANDO, ES_PRIMERO, NO_ES_PRIMERO, ERROR_RED }

    suspend fun verificarPrimerUsuario(): PrimerUsuarioEstado {
        val result = voluntarioRepository.hayUsuariosEnFirestore()
        return when {
            result.isFailure -> PrimerUsuarioEstado.ERROR_RED
            result.getOrDefault(false) -> PrimerUsuarioEstado.NO_ES_PRIMERO
            else -> PrimerUsuarioEstado.ES_PRIMERO
        }
    }


    fun guardarVoluntario(
        voluntario: Voluntario,
        onSuccess: () -> Unit,
        onError: (String) -> Unit
    ) {
        val error = validarFormularioVoluntario(voluntario)
        if (error != null) {
            onError(error)
            return
        }
        persistirVoluntario(voluntario, onSuccess, onError)
    }

    // La aprobación/rechazo de usuarios existentes conserva su flujo original.
    private fun persistirVoluntario(
        voluntario: Voluntario,
        onSuccess: () -> Unit,
        onError: (String) -> Unit
    ) {
        viewModelScope.launch {
            try {
                _isLoading.value = true
                voluntarioRepository.guardarVoluntario(voluntario)
                _isLoading.value = false
                onSuccess()
            } catch (e: Exception) {
                _isLoading.value = false
                onError(e.message ?: "Error al guardar voluntario")
            }
        }
    }

    suspend fun buscarPorFirebaseUid(uid: String): Voluntario? {
        return voluntarioRepository.obtenerPorUid(uid)
    }

    fun obtenerPorUid(uid: String) {
        viewModelScope.launch {
            _voluntarioSeleccionado.value = voluntarioRepository.obtenerPorUid(uid)
        }
    }

    suspend fun buscarYDescargarUsuario(uid: String): Voluntario? {
        // 1. Intentar local
        val local = voluntarioRepository.obtenerPorUid(uid)
        if (local != null) return local

        // 2. Intentar nube
        return voluntarioRepository.buscarEnNube(uid)
    }

    /**
     * Consulta el estado más reciente directamente desde el servidor de Firestore (Source.SERVER).
     * Si se obtiene respuesta, actualiza la base local Room para mantener coherencia.
     */
    suspend fun verificarEstadoAprobacionServidor(uid: String): Voluntario? {
        val remoto = voluntarioRepository.buscarEnNube(uid, forzarServidor = true)
        if (remoto != null) {
            return remoto
        }
        return voluntarioRepository.obtenerPorUid(uid)
    }

    suspend fun buscarPorEmail(email: String): Voluntario? {
        return voluntarioRepository.obtenerPorEmail(email)
    }

    fun eliminarVoluntario(
        uid: String,
        onSuccess: () -> Unit,
        onError: (String) -> Unit
    ) {
        viewModelScope.launch {
            try {
                _isLoading.value = true
                voluntarioRepository.eliminarVoluntario(uid)
                _isLoading.value = false
                onSuccess()
            } catch (e: Exception) {
                _isLoading.value = false
                onError(e.message ?: "Error al eliminar voluntario")
            }
        }
    }

    fun actualizarVoluntario(
        voluntario: Voluntario,
        onSuccess: () -> Unit,
        onError: (String) -> Unit
    ) {
        persistirVoluntario(voluntario, onSuccess, onError)
    }

    // Comprueba los valores reales antes de insertar el formulario en Room/Firestore.
    private fun validarFormularioVoluntario(voluntario: Voluntario): String? {
        validarNombre(voluntario.nombre)?.let { return it }
        when (voluntario.tipo_documento) {
            "DNI" -> validarDNI(voluntario.cedula.orEmpty())?.let { return it }
            "Pasaporte" -> validarPasaporte(voluntario.pasaporte.orEmpty())?.let { return it }
            else -> return "Seleccione un tipo de documento"
        }
        validarTelefono(voluntario.telefono.orEmpty())?.let { return it }
        validarCorreo(voluntario.email)?.let { return it }
        validarDireccion(voluntario.direccion)?.let { return it }
        validarDepartamento(voluntario.departamento)?.let { return it }
        validarMunicipio(voluntario.municipio)?.let { return it }
        validarAldea(voluntario.aldea)?.let { return it }
        validarCaserioBarrioColonia(voluntario.caserio_barrio_colonia)?.let { return it }
        validarObservaciones(voluntario.observaciones.orEmpty())?.let { return it }
        validarFechaNacimiento(voluntario.fecha_nacimiento.orEmpty())?.let { return it }
        validarGenero(voluntario.genero.orEmpty())?.let { return it }
        return validarTipoUsuario(voluntario.tipo_usuario, false)
    }

    // ===== VALIDACIONES (RESTORED) =====
    fun validarNombre(valor: String): String? {
        if (valor.isBlank()) return "El nombre es obligatorio"
        if (valor.length < 3) return "Mínimo 3 caracteres"
        if (!valor.all { it.isLetter() || it.isWhitespace() }) return "Solo letras y espacios"
        return null
    }

    fun validarDNI(valor: String): String? {
        if (valor.isBlank()) return "El DNI es obligatorio"
        val cleanDni = limpiarDNI(valor)
        if (cleanDni.length != 13) return "Debe tener 13 dígitos"
        if (!cleanDni.all { it in '0'..'9' }) return "Solo números"

        val codigo = cleanDni.substring(0, 4)
        val codigoDepto = codigo.substring(0, 2).toInt()
        val codigoMunicipio = codigo.substring(2, 4)
        // Códigos especiales reconocidos por el RNP (La Gaceta 36,876).
        val especial = codigo in setOf("0880", "0890", "1292")
        if (!especial) {
            // Las reinscripciones históricas pueden sumar 20 al código departamental.
            val deptoBase = if (codigoDepto in 21..38) codigoDepto - 20 else codigoDepto
            val departamento = DepartamentosHonduras.codigosDepartamentos.entries
                .firstOrNull { it.value.toInt() == deptoBase }?.key
                ?: return "Código de departamento no válido"
            if (DepartamentosHonduras.codigosMunicipios[departamento]
                    ?.containsValue(codigoMunicipio) != true) {
                return "Código de municipio no válido para el departamento"
            }
        }

        val anio = cleanDni.substring(4, 8).toInt()
        if (anio !in 1..Calendar.getInstance().get(Calendar.YEAR)) {
            return "Año de inscripción no válido"
        }
        if (cleanDni.substring(8) == "00000") return "Correlativo no válido"
        return null
    }

    fun validarPasaporte(valor: String): String? {
        if (valor.isBlank()) return "El pasaporte es obligatorio"
        if (valor.length < 6) return "Mínimo 6 caracteres"
        return null
    }

    fun validarTelefono(valor: String): String? {
        if (valor.isBlank()) return "El teléfono es obligatorio"
        val clean = limpiarTelefono(valor)
        if (clean.length != 8) return "Debe tener 8 dígitos"
        if (!clean.all { it in '0'..'9' }) return "Solo números"
        if (clean.first() !in "2389") return "Debe empezar con 2, 3, 8 o 9"
        return null
    }

    fun validarCorreo(valor: String): String? {
        if (valor.isBlank()) return "El correo es obligatorio"
        if (!android.util.Patterns.EMAIL_ADDRESS.matcher(valor).matches()) return "Correo inválido"
        return null
    }

    fun validarDireccion(valor: String): String? {
        if (valor.isBlank()) return "La dirección es obligatoria"
        return null
    }

    fun validarDepartamento(valor: String): String? {
        if (valor.isBlank()) return "Seleccione un departamento"
        return null
    }

    fun validarMunicipio(valor: String): String? {
        if (valor.isBlank()) return "Seleccione un municipio"
        return null
    }

    fun validarAldea(valor: String): String? {
        if (valor.isBlank()) return "La aldea es obligatoria"
        return null
    }

    fun validarCaserioBarrioColonia(valor: String): String? {
        if (valor.length > 50) return "Máximo 50 caracteres"
        return null
    }

    fun validarObservaciones(valor: String): String? {
        if (valor.length > 200) return "Máximo 200 caracteres"
        return null
    }

    fun validarTipoUsuario(tipo: String, soloAdmin: Boolean): String? {
        if (tipo.isBlank()) return "Seleccione un tipo de usuario"
        if (soloAdmin && tipo != "Administrador") return "Debe ser Administrador"
        return null
    }

    fun validarFechaNacimiento(fecha: String): String? {
        if (fecha.isBlank()) return "La fecha es obligatoria"
        return try {
            val edad = calcularEdad(fecha)
            if (edad < 18) "Debe ser mayor de 18 años" else null
        } catch (e: Exception) {
            "Formato inválido"
        }
    }

    fun validarGenero(valor: String): String? {
        if (valor.isBlank()) return "Seleccione un género"
        return null
    }

    fun calcularEdad(fechaNacimiento: String): Int {
        val sdf = SimpleDateFormat("yyyy-MM-dd", Locale.getDefault())
        val nacimiento = sdf.parse(fechaNacimiento) ?: return 0
        val hoy = Calendar.getInstance()
        val cumple = Calendar.getInstance().apply { time = nacimiento }

        var edad = hoy.get(Calendar.YEAR) - cumple.get(Calendar.YEAR)
        if (hoy.get(Calendar.DAY_OF_YEAR) < cumple.get(Calendar.DAY_OF_YEAR)) {
            edad--
        }
        return edad
    }

    fun limpiarDNI(dni: String): String {
        return dni.replace("-", "").replace(" ", "").trim()
    }

    fun limpiarTelefono(telefono: String): String {
        return telefono.replace("-", "").replace(" ", "").trim()
    }

    suspend fun existeDNI(dni: String): Boolean {
        return voluntarioRepository.obtenerVoluntarios().first().any { it.cedula == dni }
    }

    suspend fun existePasaporte(pasaporte: String): Boolean {
        return voluntarioRepository.obtenerVoluntarios().first().any { it.pasaporte == pasaporte }
    }

    fun formatearPasaporte(input: String): String {
        return input.uppercase().filter { it.isLetterOrDigit() }.take(20)
    }

    fun seleccionarVoluntario(voluntario: Voluntario) {
        _voluntarioSeleccionado.value = voluntario
    }

    fun limpiarSeleccion() {
        _voluntarioSeleccionado.value = null
    }

    fun limpiarDraft() {
        _nombreDraft.value = ""
        _dniDraft.value = ""
        _pasaporteDraft.value = ""
        _telefonoDraft.value = ""
        _correoDraft.value = ""
        _direccionDraft.value = ""
        _departamentoDraft.value = ""
        _municipioDraft.value = ""
        _aldeaDraft.value = ""
        _caserioDraft.value = ""
        _tipoUsuarioDraft.value = ""
        _fechaNacimientoDraft.value = ""
        _generoDraft.value = ""
        _tipoDocumentoDraft.value = "DNI"
        _observacionesDraft.value = ""
    }
}
