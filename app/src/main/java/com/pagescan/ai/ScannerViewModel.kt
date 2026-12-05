package com.pagescan.ai

import android.app.Application
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import com.pagescan.ai.hardware.BluetoothSpp
import com.pagescan.ai.security.SecureSettings
import com.pagescan.ai.storage.BookEntity
import com.pagescan.ai.storage.PageScanDatabase
import com.pagescan.ai.storage.ScanEntity
import com.pagescan.ai.vision.VisionInspector
import com.pagescan.ai.vision.LibraryAssistant
import com.pagescan.ai.vision.InspectionResult
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.collect
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.File

data class ScanUiState(
    val title: String = "Libro de prueba",
    val author: String = "",
    val totalPages: String = "300",
    val supervisor: String = "",
    val startPage: String = "1",
    val expectedPage: Int = 1,
    val captureCount: Int = 0,
    val isProcessing: Boolean = false,
    val status: String = "Sistema listo · cámara continua",
    val fault: String? = null,
    val modeAi: Boolean = false,
    val simulation: Boolean = true,
    val scenario: String = "Correcto",
    val log: List<String> = listOf("Listo para iniciar el escaneo"),
    val search: String = "",
    val searchAnswer: String = "Busca un libro, página o defecto en la biblioteca local.",
    val records: List<ScanEntity> = emptyList(),
    val bluetooth: String = "Simulación activa"
)

class CaptureBridge {
    @Volatile var capture: ((File, (Boolean) -> Unit) -> Unit)? = null
}

class ScannerViewModel(application: Application) : AndroidViewModel(application) {
    private val dao = PageScanDatabase.get(application).scannerDao()
    private val secureSettings = SecureSettings(application)
    private val inspector = VisionInspector()
    private val libraryAssistant = LibraryAssistant()
    private val bluetooth = BluetoothSpp()
    val bridge = CaptureBridge()
    private val _state = MutableStateFlow(ScanUiState())
    val state: StateFlow<ScanUiState> = _state.asStateFlow()
    @Volatile private var bookId = "active-book"
    private var recordsJob: Job? = null
    private var manualLeft = "1"
    private var manualRight = "2"

    init {
        viewModelScope.launch {
            val savedBook = dao.books().first().firstOrNull()
            if (savedBook != null) bookId = savedBook.id
            if (savedBook == null) dao.saveBook(BookEntity(bookId, _state.value.title, "", 300, 1))
            else {
                val history = dao.scansNow(bookId)
                val lastOk = history.firstOrNull { it.status == "OK" }
                val initial = savedBook.startPage
                _state.value = _state.value.copy(title = savedBook.title, author = savedBook.author, totalPages = savedBook.totalPages.toString(), startPage = initial.toString(), expectedPage = lastOk?.secondPage?.plus(1) ?: initial, captureCount = history.maxOfOrNull { it.captureNumber } ?: 0)
            }
            watchBook(bookId)
        }
    }

    fun update(transform: ScanUiState.() -> ScanUiState) { _state.value = _state.value.transform() }
    fun setManualPages(left: String, right: String) { manualLeft = left; manualRight = right }
    fun saveApiKey(value: String) = secureSettings.saveApiKey(value)
    fun hasApiKey(): Boolean = !secureSettings.apiKey().isNullOrBlank()

    fun saveBook() = viewModelScope.launch {
        val s = _state.value
        val title = s.title.ifBlank { "Libro sin título" }
        val nextBookId = title.trim().lowercase().hashCode().toUInt().toString()
        bookId = nextBookId
        dao.saveBook(BookEntity(nextBookId, title, s.author, s.totalPages.toIntOrNull() ?: 0, s.startPage.toIntOrNull() ?: 1))
        val page = s.startPage.toIntOrNull()?.coerceAtLeast(1) ?: 1
        val history = dao.scansNow(nextBookId)
        val nextPage = history.firstOrNull { it.status == "OK" }?.secondPage?.plus(1) ?: page
        _state.value = s.copy(expectedPage = nextPage, captureCount = history.maxOfOrNull { it.captureNumber } ?: 0, status = "Libro y página inicial guardados")
        watchBook(nextBookId)
        addLog("Libro actualizado · inicio en página $page")
    }

    fun startPageTurn() {
        if (_state.value.fault != null || _state.value.isProcessing) return
        val scenario = _state.value.scenario
        _state.value = _state.value.copy(isProcessing = true, status = "Giro detectado · estabilizando 600 ms")
        addLog("EVT:PAGE_TURNED · espera 600 ms")
        viewModelScope.launch {
            delay(600)
            val image = File(getApplication<Application>().cacheDir, "capture_${System.currentTimeMillis()}.jpg")
            val capture = bridge.capture
            if (capture == null) inspectCapture(image, scenario, false)
            else capture(image) { ok -> viewModelScope.launch { inspectCapture(image, scenario, ok) } }
        }
    }

    private suspend fun inspectCapture(image: File, scenario: String, captured: Boolean) {
        val s = _state.value
        val count = s.captureCount + 1
        val expected = s.expectedPage
        val result = if (s.modeAi && captured && !s.simulation) {
            val key = secureSettings.apiKey()
            if (key.isNullOrBlank()) InspectionResult(false, "Falta configurar la clave OpenAI")
            else withContext(Dispatchers.IO) { runCatching { inspector.inspect(key, image, expected) }.getOrElse { InspectionResult(false, "Error de inspección: ${it.message}") } }
        } else if (s.modeAi && !s.simulation) InspectionResult(false, "Activa la cámara y configura OpenAI para inspección visual")
        else if (!s.simulation) {
            val left = manualLeft.toIntOrNull()
            val right = manualRight.toIntOrNull()
            if (left == null || right == null) InspectionResult(false, "Introduce ambos números de página")
            else if (scenario != "Correcto") simulatedResult(scenario, expected)
            else InspectionResult(left == expected && right == expected + 1, if (left == expected && right == expected + 1) "Confirmación manual correcta · páginas legibles y sin defectos" else "Orden incorrecto: esperado $expected–${expected + 1}, recibido $left–$right", left, right)
        } else simulatedResult(scenario, expected)

        val first = result.firstPage ?: if (s.modeAi && !s.simulation) expected else expected
        val second = result.secondPage ?: if (s.modeAi && !s.simulation) expected + 1 else expected + 1
        val path = if (captured && image.exists()) {
            val destination = File(getApplication<Application>().filesDir, "scans").apply { mkdirs() }
                .resolve("capture_${System.currentTimeMillis()}.jpg")
            runCatching { image.copyTo(destination, overwrite = true); destination.absolutePath }.getOrDefault("")
        } else ""
        val fault = if (!result.passed) result.details else null
        val status = if (fault == null) "OK · páginas $first–$second" else "DETENIDO · $fault"
        dao.addScan(ScanEntity(bookId = bookId, captureNumber = count, firstPage = first, secondPage = second,
            status = if (fault == null) "OK" else "FALLO", details = result.details, imagePath = path))
        _state.value = _state.value.copy(captureCount = count, isProcessing = false, expectedPage = if (fault == null) second + 1 else expected,
            status = status, fault = fault, log = (_state.value.log + status).takeLast(8))
        if (fault != null) bluetooth.send("CMD:STOP") else bluetooth.send("CMD:CONTINUE")
    }

    private fun simulatedResult(scenario: String, expected: Int): InspectionResult = when (scenario) {
        "Salto de páginas" -> InspectionResult(false, "Salto detectado: faltan las páginas ${expected}–${expected + 1}; se vieron ${expected + 2}–${expected + 3}", expected + 2, expected + 3)
        "Página duplicada" -> InspectionResult(false, "Página duplicada o fuera de orden", (expected - 2).coerceAtLeast(1), (expected - 1).coerceAtLeast(2))
        "Página dañada" -> InspectionResult(false, "Daño simulado: hoja rasgada/doblada u obstruida", expected, expected + 1)
        "Al revés" -> InspectionResult(false, "Orientación incorrecta: doble página invertida", expected, expected + 1)
        "Imagen borrosa" -> InspectionResult(false, "Legibilidad insuficiente: imagen borrosa", expected, expected + 1)
        else -> InspectionResult(true, "Secuencia correcta · orientación y legibilidad correctas", expected, expected + 1)
    }

    fun acknowledgeAndResume() {
        val left = manualLeft.toIntOrNull()
        val right = manualRight.toIntOrNull()
        if (left == null || right != left + 1) {
            update { copy(status = "Confirma páginas consecutivas para recuperar el escaneo") }
            return
        }
        _state.value = _state.value.copy(expectedPage = right + 1, fault = null, status = "Operador confirmó páginas $left–$right · listo para continuar")
        bluetooth.send("CMD:RESUME")
        addLog("Falla reconocida por operador · reanudar desde página ${right + 1}")
    }

    fun searchLibrary(query: String) = viewModelScope.launch {
        val q = query.trim()
        if (q.isBlank()) { update { copy(searchAnswer = "Escribe una consulta para buscar en la biblioteca local.") }; return@launch }
        val page = Regex("\\d+").find(q)?.value?.toIntOrNull() ?: -1
        val books = dao.searchBooks(q)
        val scans = dao.searchScans(bookId, q, page)
        val lines = buildList {
            books.forEach { add("Libro: ${it.title}${it.author.takeIf(String::isNotBlank)?.let { a -> " · $a" } ?: ""} · inicio ${it.startPage}") }
            scans.forEach { add("Captura #${it.captureNumber}: págs. ${it.firstPage}–${it.secondPage} · ${it.status} · ${it.details}") }
        }
        val context = if (lines.isEmpty()) "Sin coincidencias locales." else lines.joinToString("\n")
        val answer = if (_state.value.modeAi && lines.isNotEmpty()) {
            val key = secureSettings.apiKey()
            if (key.isNullOrBlank()) context else withContext(Dispatchers.IO) {
                runCatching { libraryAssistant.answer(key, q, context) }.getOrElse { "No se pudo completar la consulta IA.\n$context" }
            }
        } else if (lines.isEmpty()) "No se encontraron coincidencias locales para ‘$q’." else context
        update { copy(searchAnswer = answer) }
    }

    fun connect(device: android.bluetooth.BluetoothDevice) {
        bluetooth.connect(device, { message -> update { copy(bluetooth = message) } }, { line ->
            if (line == "EVT:PAGE_TURNED") startPageTurn() else addLog("SPP: $line")
        })
        update { copy(bluetooth = "Conectando…") }
    }

    fun pairedDevices() = bluetooth.pairedDevices()
    fun sendStop() { bluetooth.send("CMD:STOP"); update { copy(status = "Parada solicitada") } }
    fun disconnect() { bluetooth.close(); update { copy(bluetooth = "Desconectado") } }
    private fun addLog(message: String) { _state.value = _state.value.copy(log = (_state.value.log + message).takeLast(8)) }

    private fun watchBook(id: String) {
        recordsJob?.cancel()
        recordsJob = viewModelScope.launch { dao.scans(id).collect { rows -> _state.value = _state.value.copy(records = rows) } }
    }

    override fun onCleared() { bluetooth.close(); super.onCleared() }
}
