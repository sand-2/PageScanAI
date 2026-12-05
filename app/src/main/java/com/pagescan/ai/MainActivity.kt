package com.pagescan.ai

import android.Manifest
import android.content.Intent
import android.content.pm.PackageManager
import android.net.Uri
import android.os.Bundle
import android.os.Build
import android.view.WindowManager
import androidx.activity.ComponentActivity
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.compose.setContent
import androidx.activity.result.contract.ActivityResultContracts
import androidx.camera.core.CameraSelector
import androidx.camera.core.ImageCapture
import androidx.camera.core.ImageCaptureException
import androidx.camera.core.Preview
import androidx.camera.lifecycle.ProcessCameraProvider
import androidx.camera.view.PreviewView
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.core.content.ContextCompat
import androidx.core.content.FileProvider
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.viewmodel.compose.viewModel
import com.pagescan.ai.storage.ScanEntity
import com.pagescan.ai.ui.theme.PageScanAITheme
import java.io.File

class MainActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        window.addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
        setContent { PageScanAITheme { PageScanApp() } }
    }
}

@Composable
private fun PageScanApp(vm: ScannerViewModel = viewModel()) {
    val state by vm.state.collectAsState()
    val context = LocalContext.current
    var showSettings by remember { mutableStateOf(false) }
    var showKey by remember { mutableStateOf(false) }
    var showDevices by remember { mutableStateOf(false) }
    var apiConfigured by remember { mutableStateOf(vm.hasApiKey()) }
    var imageCapture by remember { mutableStateOf<ImageCapture?>(null) }
    val cameraPermission = remember { mutableStateOf(ContextCompat.checkSelfPermission(context, Manifest.permission.CAMERA) == PackageManager.PERMISSION_GRANTED) }
    val requestCamera = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { cameraPermission.value = it }
    val requestBluetooth = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { granted -> if (granted) showDevices = true }

    DisposableEffect(imageCapture) {
        vm.bridge.capture = imageCapture?.let { capture ->
            { file, done ->
                val options = ImageCapture.OutputFileOptions.Builder(file).build()
                capture.takePicture(options, ContextCompat.getMainExecutor(context), object : ImageCapture.OnImageSavedCallback {
                    override fun onImageSaved(output: ImageCapture.OutputFileResults) { done(true) }
                    override fun onError(exception: ImageCaptureException) { done(false) }
                })
            }
        }
        onDispose { vm.bridge.capture = null }
    }

    Row(Modifier.fillMaxSize().background(Color(0xFF080F1C)).padding(10.dp), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
        Surface(Modifier.weight(7f).fillMaxHeight(), shape = RoundedCornerShape(16.dp), color = Color(0xFF111C2D)) {
            Column(Modifier.fillMaxSize().padding(10.dp)) {
                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.SpaceBetween, modifier = Modifier.fillMaxWidth()) {
                    Column {
                        Text("VISTA CONTINUA", color = Color(0xFFB6C5D8), fontSize = 12.sp, fontWeight = FontWeight.Bold, letterSpacing = 1.sp)
                        Text("Libro abierto · encuadre de doble página", color = Color(0xFF71839A), fontSize = 11.sp)
                    }
                    Text(if (cameraPermission.value) "● CÁMARA ACTIVA" else "CÁMARA SIN PERMISO", color = if (cameraPermission.value) Color(0xFF69D5A2) else Color(0xFFFFC66D), fontSize = 11.sp, fontWeight = FontWeight.Bold)
                }
                Spacer(Modifier.height(8.dp))
                Box(Modifier.weight(1f).fillMaxWidth().clip(RoundedCornerShape(12.dp)).background(Color(0xFF050912)), contentAlignment = Alignment.Center) {
                    if (cameraPermission.value) CameraPreview(onReady = { imageCapture = it })
                    else Column(horizontalAlignment = Alignment.CenterHorizontally) {
                        Text("PageScan AI", color = Color.White, fontSize = 22.sp, fontWeight = FontWeight.Bold)
                        Spacer(Modifier.height(8.dp))
                        Button(onClick = { requestCamera.launch(Manifest.permission.CAMERA) }) { Text("Permitir cámara") }
                    }
                    Row(Modifier.fillMaxWidth(0.90f).fillMaxHeight(0.78f).border(2.dp, Color(0xFF60A5FA), RoundedCornerShape(8.dp))) {
                        Box(Modifier.weight(1f).fillMaxHeight(), contentAlignment = Alignment.TopCenter) { Text("PÁGINA IZQUIERDA", Modifier.padding(8.dp), color = Color.White, fontSize = 10.sp, fontWeight = FontWeight.Bold) }
                        Box(Modifier.width(1.dp).fillMaxHeight(0.9f).align(Alignment.CenterVertically).background(Color(0xFF65758B)))
                        Box(Modifier.weight(1f).fillMaxHeight(), contentAlignment = Alignment.TopCenter) { Text("PÁGINA DERECHA", Modifier.padding(8.dp), color = Color.White, fontSize = 10.sp, fontWeight = FontWeight.Bold) }
                    }
                    if (state.fault != null) Surface(Modifier.align(Alignment.BottomCenter).padding(12.dp), color = Color(0xDD7F1D1D), shape = RoundedCornerShape(8.dp)) {
                        Text("ESCÁNER DETENIDO · ${state.fault}", Modifier.padding(10.dp), color = Color.White, fontSize = 12.sp, fontWeight = FontWeight.Bold)
                    }
                }
                Spacer(Modifier.height(8.dp))
                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
                    Button(onClick = { vm.startPageTurn() }, enabled = state.fault == null && !state.isProcessing, modifier = Modifier.weight(1f)) { Text(if (state.isProcessing) "Inspeccionando…" else if (state.simulation) "Simular giro / captura" else "EVT:PAGE_TURNED") }
                    Button(onClick = { vm.sendStop() }, colors = ButtonDefaults.buttonColors(containerColor = Color(0xFFB4232F))) { Text("PARADA") }
                    Text("CAPTURA #${state.captureCount.toString().padStart(3, '0')}  ·  PÁGINAS ${state.expectedPage}–${state.expectedPage + 1}", color = Color(0xFFDDE7F3), fontSize = 11.sp, fontWeight = FontWeight.Bold)
                }
            }
        }

        Surface(Modifier.weight(3f).fillMaxHeight(), shape = RoundedCornerShape(16.dp), color = Color(0xFF111C2D)) {
            Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(12.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.SpaceBetween, modifier = Modifier.fillMaxWidth()) {
                    Column { Text("PageScan AI", color = Color.White, fontSize = 20.sp, fontWeight = FontWeight.Bold); Text("CONTROL DEL ESCÁNER · BETA 0.1", color = Color(0xFF8FA3BC), fontSize = 9.sp, letterSpacing = 1.sp) }
                    TextButton(onClick = { showSettings = true }) { Text("Ajustes") }
                }
                StatusPill(state.status, state.fault != null)
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.fillMaxWidth()) {
                    Metric("CAPTURAS", "${state.captureCount}", Modifier.weight(1f))
                    Metric("SIGUIENTES", "${state.expectedPage}–${state.expectedPage + 1}", Modifier.weight(1f))
                }
                Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.fillMaxWidth()) {
                    Column(Modifier.weight(1f)) { Text("Modo IA · gpt-4o-mini", color = Color(0xFFE6EEF8), fontSize = 12.sp); Text(if (apiConfigured) "Clave guardada cifrada" else "Clave no configurada", color = Color(0xFF91A3B8), fontSize = 10.sp) }
                    Switch(checked = state.modeAi, onCheckedChange = { enabled -> vm.update { copy(modeAi = enabled) }; if (enabled && !apiConfigured) showKey = true })
                }
                Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.fillMaxWidth()) {
                    Column(Modifier.weight(1f)) { Text("Simulación", color = Color(0xFFE6EEF8), fontSize = 12.sp); Text(if (state.simulation) "Escenarios de prueba" else "Modo manual / inspección IA", color = Color(0xFF91A3B8), fontSize = 10.sp) }
                    Switch(checked = state.simulation, onCheckedChange = { vm.update { copy(simulation = it) } })
                }
                ScenarioPicker(state.scenario) { vm.update { copy(scenario = it) } }
                Row(horizontalArrangement = Arrangement.spacedBy(6.dp), modifier = Modifier.fillMaxWidth()) {
                    var left by remember(state.expectedPage) { mutableStateOf(state.expectedPage.toString()) }
                    var right by remember(state.expectedPage) { mutableStateOf((state.expectedPage + 1).toString()) }
                    OutlinedTextField(left, { left = it; vm.setManualPages(left, right) }, Modifier.weight(1f), label = { Text("Pág. izq.") }, singleLine = true, keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number))
                    OutlinedTextField(right, { right = it; vm.setManualPages(left, right) }, Modifier.weight(1f), label = { Text("Pág. der.") }, singleLine = true, keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number))
                }
                if (state.fault != null) {
                    Button(onClick = { vm.acknowledgeAndResume() }, modifier = Modifier.fillMaxWidth()) { Text("Reconocer falla y reanudar") }
                    OutlinedButton(onClick = { openFaultEmail(context, state, state.records.lastOrNull()) }, modifier = Modifier.fillMaxWidth()) { Text("Preparar correo con evidencia") }
                }
                Row(horizontalArrangement = Arrangement.spacedBy(6.dp), modifier = Modifier.fillMaxWidth()) {
                    OutlinedButton(onClick = {
                        if (Build.VERSION.SDK_INT >= 31 && ContextCompat.checkSelfPermission(context, Manifest.permission.BLUETOOTH_CONNECT) != PackageManager.PERMISSION_GRANTED) requestBluetooth.launch(Manifest.permission.BLUETOOTH_CONNECT)
                        else showDevices = true
                    }, modifier = Modifier.weight(1f)) { Text("Bluetooth SPP", fontSize = 10.sp) }
                    OutlinedButton(onClick = { vm.disconnect() }, modifier = Modifier.weight(1f)) { Text("Desconectar", fontSize = 10.sp) }
                }
                Text(state.bluetooth, color = Color(0xFF95A8BD), fontSize = 10.sp)
                HorizontalDivider(color = Color(0xFF26364B))
                Text("BIBLIOTECA LOCAL", color = Color(0xFFCFD9E7), fontSize = 11.sp, fontWeight = FontWeight.Bold)
                var query by remember { mutableStateOf("") }
                Row(verticalAlignment = Alignment.CenterVertically) {
                    OutlinedTextField(query, { query = it }, Modifier.weight(1f), placeholder = { Text("Libro, página o defecto") }, singleLine = true)
                    TextButton(onClick = { vm.searchLibrary(query) }) { Text("Buscar") }
                }
                Text(state.searchAnswer, color = Color(0xFFB1C0D2), fontSize = 10.sp, lineHeight = 14.sp)
                HorizontalDivider(color = Color(0xFF26364B))
                Text("EVENTOS", color = Color(0xFFCFD9E7), fontSize = 11.sp, fontWeight = FontWeight.Bold)
                state.log.takeLast(4).reversed().forEach { Text("• $it", color = Color(0xFF91A3B8), fontSize = 9.sp) }
            }
        }
    }

    if (showSettings) SettingsDialog(state, onSave = { title, author, total, start, supervisor ->
        vm.update { copy(title = title, author = author, totalPages = total, startPage = start, supervisor = supervisor) }; vm.saveBook(); showSettings = false
    }, onDismiss = { showSettings = false })
    if (showKey) ApiKeyDialog(onSave = { key -> vm.saveApiKey(key); apiConfigured = vm.hasApiKey(); showKey = false }, onDismiss = { showKey = false })
    if (showDevices) DeviceDialog(vm.pairedDevices(), onChoose = { vm.connect(it); showDevices = false }, onDismiss = { showDevices = false })
}

@Composable
private fun CameraPreview(onReady: (ImageCapture?) -> Unit) {
    val context = LocalContext.current
    val owner = LocalLifecycleOwner.current
    AndroidView(factory = { ctx ->
        PreviewView(ctx).also { view ->
            view.scaleType = PreviewView.ScaleType.FILL_CENTER
            val future = ProcessCameraProvider.getInstance(ctx)
            future.addListener({
                runCatching {
                    val provider = future.get()
                    val preview = Preview.Builder().build().also { it.setSurfaceProvider(view.surfaceProvider) }
                    val capture = ImageCapture.Builder().setCaptureMode(ImageCapture.CAPTURE_MODE_MINIMIZE_LATENCY).build()
                    provider.unbindAll()
                    provider.bindToLifecycle(owner, CameraSelector.DEFAULT_BACK_CAMERA, preview, capture)
                    onReady(capture)
                }.onFailure { onReady(null) }
            }, ContextCompat.getMainExecutor(ctx))
        }
    }, modifier = Modifier.fillMaxSize(), update = { })
}

@Composable
private fun StatusPill(text: String, fault: Boolean) {
    Surface(color = if (fault) Color(0xFF512027) else Color(0xFF123728), shape = RoundedCornerShape(8.dp)) {
        Text(text, Modifier.fillMaxWidth().padding(horizontal = 10.dp, vertical = 8.dp), color = if (fault) Color(0xFFFFB4AE) else Color(0xFF8FE0B7), fontSize = 11.sp, fontWeight = FontWeight.SemiBold)
    }
}

@Composable
private fun Metric(label: String, value: String, modifier: Modifier = Modifier) {
    Surface(modifier, color = Color(0xFF172438), shape = RoundedCornerShape(8.dp)) {
        Column(Modifier.padding(9.dp)) { Text(label, color = Color(0xFF8FA3BC), fontSize = 9.sp); Text(value, color = Color.White, fontSize = 15.sp, fontWeight = FontWeight.Bold) }
    }
}

@Composable
private fun ScenarioPicker(value: String, onSelect: (String) -> Unit) {
    var expanded by remember { mutableStateOf(false) }
    val options = listOf("Correcto", "Salto de páginas", "Página duplicada", "Página dañada", "Al revés", "Imagen borrosa")
    Box {
        OutlinedButton(onClick = { expanded = true }, modifier = Modifier.fillMaxWidth()) { Text("Prueba: $value") }
        DropdownMenu(expanded = expanded, onDismissRequest = { expanded = false }) {
            options.forEach { DropdownMenuItem(text = { Text(it) }, onClick = { onSelect(it); expanded = false }) }
        }
    }
}

@Composable
private fun SettingsDialog(state: ScanUiState, onSave: (String, String, String, String, String) -> Unit, onDismiss: () -> Unit) {
    var title by remember { mutableStateOf(state.title) }; var author by remember { mutableStateOf(state.author) }
    var total by remember { mutableStateOf(state.totalPages) }; var start by remember { mutableStateOf(state.startPage) }; var supervisor by remember { mutableStateOf(state.supervisor) }
    AlertDialog(onDismissRequest = onDismiss, title = { Text("Libro y supervisor") }, text = {
        Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
            OutlinedTextField(title, { title = it }, label = { Text("Título del libro") }, singleLine = true)
            OutlinedTextField(author, { author = it }, label = { Text("Autor") }, singleLine = true)
            Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                OutlinedTextField(total, { total = it }, Modifier.weight(1f), label = { Text("Total páginas") }, keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number), singleLine = true)
                OutlinedTextField(start, { start = it }, Modifier.weight(1f), label = { Text("Página inicial") }, keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number), singleLine = true)
            }
            OutlinedTextField(supervisor, { supervisor = it }, label = { Text("Correo del supervisor") }, singleLine = true)
        }
    }, confirmButton = { TextButton(onClick = { onSave(title, author, total, start, supervisor) }) { Text("Guardar") } }, dismissButton = { TextButton(onClick = onDismiss) { Text("Cancelar") } })
}

@Composable
private fun ApiKeyDialog(onSave: (String) -> Unit, onDismiss: () -> Unit) {
    var key by remember { mutableStateOf("") }
    AlertDialog(onDismissRequest = onDismiss, title = { Text("Clave de OpenAI") }, text = {
        Column { Text("Se guarda cifrada en el Keystore de Android. No la incluyas en archivos del proyecto.", fontSize = 12.sp); Spacer(Modifier.height(8.dp)); OutlinedTextField(key, { key = it }, label = { Text("API key") }, visualTransformation = PasswordVisualTransformation(), singleLine = true) }
    }, confirmButton = { TextButton(onClick = { onSave(key) }) { Text("Guardar cifrada") } }, dismissButton = { TextButton(onClick = onDismiss) { Text("Cancelar") } })
}

@Composable
private fun DeviceDialog(devices: List<android.bluetooth.BluetoothDevice>, onChoose: (android.bluetooth.BluetoothDevice) -> Unit, onDismiss: () -> Unit) {
    AlertDialog(onDismissRequest = onDismiss, title = { Text("Dispositivos emparejados") }, text = {
        if (devices.isEmpty()) Text("Empareja el controlador desde Ajustes de Android. Se espera un dispositivo Bluetooth Classic SPP.")
        else LazyColumn { items(devices) { device -> TextButton(onClick = { onChoose(device) }) { Text("${device.name ?: "Dispositivo"} · ${device.address}") } } }
    }, confirmButton = { TextButton(onClick = onDismiss) { Text("Cerrar") } })
}

private fun openFaultEmail(context: android.content.Context, state: ScanUiState, scan: ScanEntity?) {
    val body = "Se detuvo el escáner PageScan AI.\nLibro: ${state.title}\nCaptura: ${state.captureCount}\nPáginas esperadas: ${state.expectedPage}–${state.expectedPage + 1}\nFalla: ${state.fault}\nEstado: ${state.status}\nFecha: ${java.text.DateFormat.getDateTimeInstance().format(java.util.Date())}"
    val intent = Intent(Intent.ACTION_SEND).apply {
        type = if (scan?.imagePath?.isNotBlank() == true) "image/jpeg" else "message/rfc822"
        putExtra(Intent.EXTRA_EMAIL, arrayOf(state.supervisor))
        putExtra(Intent.EXTRA_SUBJECT, "PageScan AI · Falla en ${state.title}")
        putExtra(Intent.EXTRA_TEXT, body)
        if (scan?.imagePath?.isNotBlank() == true) {
            val uri: Uri = FileProvider.getUriForFile(context, "${context.packageName}.files", File(scan.imagePath))
            putExtra(Intent.EXTRA_STREAM, uri); addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
        }
    }
    context.startActivity(Intent.createChooser(intent, "Preparar informe de falla"))
}
