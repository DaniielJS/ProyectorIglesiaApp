package com.proyectorbiblico.app

import MyAppTheme
import android.Manifest
import android.content.ContentValues
import android.content.Intent
import android.net.Uri
import android.os.Build
import android.os.Bundle
import android.os.Environment
import android.provider.MediaStore
import android.content.pm.PackageManager
import android.widget.Toast
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.unit.dp
import androidx.documentfile.provider.DocumentFile
import com.proyectorbiblico.app.components.*
import com.proyectorbiblico.app.model.ArchivoMultimedia
import com.proyectorbiblico.app.model.ImagenBusqueda
import com.proyectorbiblico.app.model.TipoArchivo
import com.proyectorbiblico.app.presentation.getExternalDisplay
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.File
import java.io.FileOutputStream
import java.net.HttpURLConnection
import java.net.URL

data class DownloadState(
    val id: String,
    var fileName: String,
    var progress: Float = 0f,
    var status: String = "Descargando...",
    var isCompleted: Boolean = false,
    var hasContentLength: Boolean = false
)

class MainActivity : ComponentActivity() {

    private var selectedFolderUri by mutableStateOf<Uri?>(null)
    private var onArchivosLeidos: ((List<ArchivoMultimedia>) -> Unit)? = null

    private val folderPickerLauncher =
        registerForActivityResult(ActivityResultContracts.OpenDocumentTree()) { uri ->

            if (uri != null) {

                contentResolver.takePersistableUriPermission(
                    uri,
                    Intent.FLAG_GRANT_READ_URI_PERMISSION
                )

                selectedFolderUri = uri

                Toast.makeText(
                    this,
                    "Carpeta seleccionada correctamente",
                    Toast.LENGTH_SHORT
                ).show()

                val archivos = listarArchivosEnCarpeta(uri)

                onArchivosLeidos?.invoke(archivos)
            }
        }

    override fun onCreate(savedInstanceState: Bundle?) {

        super.onCreate(savedInstanceState)

        if (Build.VERSION.SDK_INT <= Build.VERSION_CODES.P &&
            (checkSelfPermission(Manifest.permission.WRITE_EXTERNAL_STORAGE) != PackageManager.PERMISSION_GRANTED)
        ) {
            requestPermissions(
                arrayOf(
                    Manifest.permission.READ_EXTERNAL_STORAGE,
                    Manifest.permission.WRITE_EXTERNAL_STORAGE
                ),
                1001
            )
        }

        setContent {

            MyAppTheme {

                val archivos = remember { mutableStateListOf<ArchivoMultimedia>() }
                val downloadStates = remember { mutableStateListOf<DownloadState>() }
                var trigger by remember { mutableStateOf(0) }
                var selectedTab by remember { mutableStateOf(TabSeccion.VISUALES) }
                var sincronizandoCultos by remember { mutableStateOf(false) }
                val coroutineScope = rememberCoroutineScope()

                Surface(
                    color = MaterialTheme.colorScheme.background
                ) {

                    Column(
                        modifier = Modifier
                            .fillMaxSize()
                            .padding(16.dp)
                    ) {

                        TopTabSelector(
                            selectedTab = selectedTab,
                            onTabSelected = {
                                selectedTab = it
                            },
                            modifier = Modifier.fillMaxWidth()
                        )

                        Spacer(modifier = Modifier.height(16.dp))

                        // Panel de descargas
                        if (downloadStates.isNotEmpty()) {
                            Card(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(bottom = 16.dp),
                                colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceVariant)
                            ) {
                                Column(modifier = Modifier.padding(16.dp)) {
                                    Text("Descargas activas", style = MaterialTheme.typography.titleMedium)
                                    Spacer(modifier = Modifier.height(8.dp))
                                    downloadStates.forEach { state ->
                                        Row(
                                            modifier = Modifier.fillMaxWidth(),
                                            verticalAlignment = Alignment.CenterVertically
                                        ) {
                                            Text(state.fileName, modifier = Modifier.weight(1f))
                                            if (!state.isCompleted) {
                                                if (state.hasContentLength) {
                                                    LinearProgressIndicator(
                                                        progress = state.progress,
                                                        modifier = Modifier
                                                            .weight(1f)
                                                            .padding(horizontal = 8.dp)
                                                    )
                                                } else {
                                                    LinearProgressIndicator(
                                                        modifier = Modifier
                                                            .weight(1f)
                                                            .padding(horizontal = 8.dp)
                                                    )
                                                }
                                            }
                                            Text(state.status, style = MaterialTheme.typography.bodySmall)
                                        }
                                        Spacer(modifier = Modifier.height(4.dp))
                                    }
                                }
                            }
                        }

                        when (selectedTab) {

                            TabSeccion.VERSICULOS -> {
                                BuscadorVersiculo()
                            }

                            TabSeccion.WEB -> {
                                PanelWeb(
                                    onImageClick = { imagen ->
                                        descargarImagen(imagen, downloadStates)
                                    }
                                )
                            }

                            TabSeccion.VISUALES -> {

                                Column(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .wrapContentHeight()
                                        .verticalScroll(
                                            rememberScrollState()
                                        )
                                ) {

                                    Spacer(
                                        modifier = Modifier.height(8.dp)
                                    )

                                    Row(
                                        modifier = Modifier.fillMaxWidth(),
                                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                                    ) {
                                        AppButton(
                                            onClick = {
                                                abrirSelectorDeCarpeta {
                                                    archivos.clear()
                                                    archivos.addAll(it)
                                                }
                                            },
                                            modifier = Modifier.weight(1f)
                                        ) {
                                            Text("Seleccionar Carpeta Multimedia")
                                        }

                                        AppButton(
                                            onClick = {
                                                selectedFolderUri?.let { uri ->
                                                    sincronizandoCultos = true
                                                    coroutineScope.launch {
                                                        try {
                                                            val archivosActualizados = withContext(Dispatchers.IO) {
                                                                listarArchivosEnCarpeta(uri)
                                                            }
                                                            archivos.clear()
                                                            archivos.addAll(archivosActualizados)
                                                            Toast.makeText(
                                                                this@MainActivity,
                                                                "Cultos sincronizados",
                                                                Toast.LENGTH_SHORT
                                                            ).show()
                                                        } catch (e: Exception) {
                                                            Toast.makeText(
                                                                this@MainActivity,
                                                                "No se pudo sincronizar los cultos",
                                                                Toast.LENGTH_SHORT
                                                            ).show()
                                                        } finally {
                                                            sincronizandoCultos = false
                                                        }
                                                    }
                                                }
                                            },
                                            enabled = esCarpetaCultos(selectedFolderUri) && !sincronizandoCultos,
                                            modifier = Modifier.weight(1f)
                                        ) {
                                            if (sincronizandoCultos) {
                                                CircularProgressIndicator(
                                                    modifier = Modifier.size(20.dp),
                                                    strokeWidth = 2.dp,
                                                    color = Color.White
                                                )
                                            } else {
                                                Text("Sincronizar Cultos")
                                            }
                                        }
                                    }

                                    Spacer(
                                        modifier = Modifier
                                            .fillMaxWidth()
                                            .height(1.dp)
                                            .padding(vertical = 12.dp)
                                            .background(
                                                MaterialTheme.colorScheme
                                                    .onSurface
                                                    .copy(alpha = 0.2f)
                                            )
                                    )

                                    // =====================================================
                                    // ELEMENTOS MULTIMEDIA
                                    //
                                    // audio | images
                                    // audio | image
                                    // audio | video
                                    // audio | video
                                    // =====================================================

                                    if (archivos.isNotEmpty()) {

                                        Text(
                                            "Elementos multimedia :",
                                            style = MaterialTheme.typography.titleMedium
                                        )

                                        Spacer(
                                            modifier = Modifier.height(8.dp)
                                        )

                                        Row(
                                            modifier = Modifier
                                                .fillMaxWidth()
                                                .heightIn(max = 500.dp)
                                        ) {

                                            // =====================================
// COLUMNA IZQUIERDA -> AUDIO
// =====================================
                                            Column(
                                                modifier = Modifier
                                                    .weight(0.5f)
                                                    .fillMaxHeight()
                                                    .verticalScroll(rememberScrollState())
                                                    .padding(end = 8.dp)
                                            ) {
                                                ListaArchivosMultimedia(
                                                    archivos = archivos.filter { it.tipo == TipoArchivo.AUDIO },
                                                    tipoVisible = TipoArchivo.AUDIO,
                                                    onArchivoSeleccionado = { archivo ->
                                                        proyectarArchivo(archivo)
                                                        trigger++
                                                    },
                                                    onArchivoEliminar = { archivo ->
                                                        archivos.remove(archivo)
                                                        eliminarArchivo(archivo)
                                                    }
                                                )
                                            }

// =====================================
// SEPARADOR
// =====================================
                                            Box(
                                                modifier = Modifier
                                                    .fillMaxHeight()
                                                    .width(1.dp)
                                                    .background(
                                                        MaterialTheme.colorScheme.onSurface.copy(alpha = 0.2f)
                                                    )
                                            )

// =====================================
// COLUMNA DERECHA -> IMÁGENES + VIDEOS
// =====================================
                                            Column(
                                                modifier = Modifier
                                                    .weight(1.5f)
                                                    .fillMaxHeight()
                                                    .verticalScroll(rememberScrollState())
                                                    .padding(start = 8.dp)
                                            ) {
                                                ListaArchivosMultimedia(
                                                    archivos = archivos.filter { it.tipo == TipoArchivo.IMAGEN },
                                                    tipoVisible = TipoArchivo.IMAGEN,
                                                    onArchivoSeleccionado = { archivo ->
                                                        proyectarArchivo(archivo)
                                                        trigger++
                                                    },
                                                    onArchivoEliminar = { archivo ->
                                                        archivos.remove(archivo)
                                                        eliminarArchivo(archivo)
                                                    }
                                                )

                                                Divider(modifier = Modifier.padding(vertical = 8.dp))

                                                ListaArchivosMultimedia(
                                                    archivos = archivos.filter { it.tipo == TipoArchivo.VIDEO },
                                                    tipoVisible = TipoArchivo.VIDEO,
                                                    onArchivoSeleccionado = { archivo ->
                                                        proyectarArchivo(archivo)
                                                        trigger++
                                                    },
                                                    onArchivoEliminar = { archivo ->
                                                        archivos.remove(archivo)
                                                        eliminarArchivo(archivo)
                                                    }
                                                )
                                            }
                                        }

                                        Divider(
                                            thickness = 1.dp,

                                            color = MaterialTheme
                                                .colorScheme
                                                .onSurface
                                                .copy(alpha = 0.2f),

                                            modifier = Modifier.padding(
                                                vertical = 12.dp
                                            )
                                        )
                                    }

                                    // =====================================================
                                    // ELEMENTOS PROYECTÁNDOSE
                                    // =====================================================

                                    Text(
                                        "🎛 Elementos proyectándose :",
                                        style = MaterialTheme.typography.titleMedium
                                    )

                                    Spacer(
                                        modifier = Modifier.height(8.dp)
                                    )

                                    Row(
                                        modifier = Modifier
                                            .fillMaxWidth()
                                            .height(IntrinsicSize.Min)
                                    ) {

                                        // COLUMNA IZQUIERDA

                                        Column(
                                            modifier = Modifier.weight(1f)
                                        ) {

                                            key(trigger) {

                                                TableElementosActivos(
                                                    audio = MediaController.getActivo(
                                                        TipoArchivo.AUDIO
                                                    ),

                                                    video = MediaController.getActivo(
                                                        TipoArchivo.VIDEO
                                                    ),

                                                    imagen = MediaController.getActivo(
                                                        TipoArchivo.IMAGEN
                                                    )
                                                )
                                            }
                                        }

                                        // SEPARADOR

                                        Box(
                                            modifier = Modifier
                                                .fillMaxHeight()
                                                .width(1.dp)
                                                .background(
                                                    MaterialTheme.colorScheme
                                                        .onSurface
                                                        .copy(alpha = 0.2f)
                                                )
                                        )

                                        // COLUMNA DERECHA

                                        Column(
                                            modifier = Modifier.weight(1f)
                                        ) {

                                            VistaProyeccionActual()
                                        }
                                    }
                                }
                            }

                            TabSeccion.HIMNARIO -> {
                                HimnosVista()
                            }
                        }
                    }
                }
            }
        }
    }

    private fun abrirSelectorDeCarpeta(
        onArchivosLeidos: (List<ArchivoMultimedia>) -> Unit
    ) {

        this.onArchivosLeidos = onArchivosLeidos

        folderPickerLauncher.launch(null)
    }

    private fun esCarpetaCultos(uri: Uri?): Boolean {
        if (uri == null) return false

        val nombreCarpeta = DocumentFile.fromTreeUri(this, uri)?.name
            ?.trim()
            ?.equals("cultos", ignoreCase = true) == true

        val ruta = Uri.decode(uri.toString())
            .replace('\\', '/')
            .trimEnd('/')
            .lowercase()

        val esDcimCultos = ruta.endsWith("/dcim/cultos") ||
            ruta.endsWith("dcim/cultos")

        return nombreCarpeta && esDcimCultos
    }

    private fun listarArchivosEnCarpeta(
        uri: Uri
    ): List<ArchivoMultimedia> {

        val folder = DocumentFile.fromTreeUri(this, uri)

        return folder?.listFiles()?.mapNotNull {

            if (!it.isFile) return@mapNotNull null

            val tipo = when {

                it.name?.endsWith(".jpg", true) == true ||
                        it.name?.endsWith(".png", true) == true ||
                        it.name?.endsWith(".jpeg", true) == true ||
                        it.name?.endsWith(".gif", true) == true ||
                        it.name?.endsWith(".webp", true) == true -> {
                    TipoArchivo.IMAGEN
                }

                it.name?.endsWith(".mp4", true) == true -> {
                    TipoArchivo.VIDEO
                }

                it.name?.endsWith(".mp3", true) == true -> {
                    TipoArchivo.AUDIO
                }

                else -> {
                    TipoArchivo.OTRO
                }
            }

            ArchivoMultimedia(
                nombre = it.name ?: "sin_nombre",
                uri = it.uri,
                tipo = tipo
            )

        } ?: emptyList()
    }

    private fun proyectarArchivo(
        archivo: ArchivoMultimedia
    ) {

        val display = getExternalDisplay()

        Toast.makeText(
            this,
            "Display ID: ${display?.displayId ?: "null"}",
            Toast.LENGTH_SHORT
        ).show()

        if (display != null) {

            MediaController.proyectar(
                this,
                display,
                archivo
            )

        } else {

            Toast.makeText(
                this,
                "No se detectó una pantalla externa",
                Toast.LENGTH_SHORT
            ).show()
        }
    }

    private fun eliminarArchivo(archivo: ArchivoMultimedia) {
        try {
            val file = File(archivo.uri.path ?: return)
            if (file.exists()) {
                file.delete()
                Toast.makeText(
                    this,
                    "Archivo eliminado: ${archivo.nombre}",
                    Toast.LENGTH_SHORT
                ).show()
            }
        } catch (e: Exception) {
            Toast.makeText(
                this,
                "Error al eliminar: ${e.message}",
                Toast.LENGTH_SHORT
            ).show()
        }
    }

    private fun detectarFormatoImagen(cabecera: ByteArray): String? {
        if (cabecera.size >= 3 &&
            cabecera[0] == 0xFF.toByte() &&
            cabecera[1] == 0xD8.toByte() &&
            cabecera[2] == 0xFF.toByte()
        ) return "jpg"

        if (cabecera.size >= 8 &&
            cabecera[0] == 0x89.toByte() && cabecera[1] == 0x50.toByte() &&
            cabecera[2] == 0x4E.toByte() && cabecera[3] == 0x47.toByte()
        ) return "png"

        if (cabecera.size >= 6) {
            val gif = String(cabecera, 0, 6, Charsets.US_ASCII)
            if (gif == "GIF87a" || gif == "GIF89a") return "gif"
        }

        if (cabecera.size >= 12 &&
            cabecera[0] == 0x52.toByte() && cabecera[1] == 0x49.toByte() &&
            cabecera[2] == 0x46.toByte() && cabecera[3] == 0x46.toByte() &&
            cabecera[8] == 0x57.toByte() && cabecera[9] == 0x45.toByte() &&
            cabecera[10] == 0x42.toByte() && cabecera[11] == 0x50.toByte()
        ) return "webp"

        return null
    }

    private fun guardarImagenEnGaleria(temp: File, formato: String): String {
        val nombre = "imagen_${System.currentTimeMillis()}.$formato"
        val mimeType = when (formato) {
            "jpg" -> "image/jpeg"
            "png" -> "image/png"
            "gif" -> "image/gif"
            "webp" -> "image/webp"
            else -> "application/octet-stream"
        }

        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            val valores = ContentValues().apply {
                put(MediaStore.Images.Media.DISPLAY_NAME, nombre)
                put(MediaStore.Images.Media.MIME_TYPE, mimeType)
                put(MediaStore.Images.Media.RELATIVE_PATH, "DCIM/cultos")
                put(MediaStore.Images.Media.IS_PENDING, 1)
            }

            val uri = contentResolver.insert(MediaStore.Images.Media.EXTERNAL_CONTENT_URI, valores)
                ?: throw IllegalStateException("Android no permitió crear la imagen")

            contentResolver.openOutputStream(uri)?.use { output ->
                temp.inputStream().use { input -> input.copyTo(output) }
            } ?: throw IllegalStateException("No se pudo abrir la imagen para escribir")

            valores.clear()
            valores.put(MediaStore.Images.Media.IS_PENDING, 0)
            contentResolver.update(uri, valores, null, null)
        } else {
            val carpeta = File(
                Environment.getExternalStoragePublicDirectory(Environment.DIRECTORY_DCIM),
                "cultos"
            )
            if (!carpeta.exists() && !carpeta.mkdirs()) {
                throw IllegalStateException("No se pudo crear la carpeta de imágenes")
            }

            val destino = File(carpeta, nombre)
            if (!temp.renameTo(destino)) {
                temp.copyTo(destino, overwrite = true)
                temp.delete()
            }
        }

        temp.delete()
        return nombre
    }

    private fun descargarImagen(
        imagen: ImagenBusqueda,
        downloadStates: MutableList<DownloadState>
    ) {

        val coroutineScope =
            kotlinx.coroutines.CoroutineScope(
                Dispatchers.Main
            )

        coroutineScope.launch {

            var file: File? = null

            try {

                file = File(cacheDir, "imagen_descarga_${System.currentTimeMillis()}.tmp")

                val id = imagen.url
                val state = DownloadState(
                    id = id,
                    fileName = file!!.name
                )
                downloadStates.add(state)

                val startTime = System.currentTimeMillis()

                withContext(Dispatchers.IO) {
                    val url = URL(imagen.url)
                    val connection = url.openConnection() as HttpURLConnection
                    connection.instanceFollowRedirects = true
                    connection.requestMethod = "GET"
                    connection.connectTimeout = 15000
                    connection.readTimeout = 30000
                    connection.setRequestProperty("User-Agent", "Mozilla/5.0 (Android) ProyectorIglesiaApp")
                    connection.setRequestProperty("Accept", "image/*")

                    val responseCode = connection.responseCode
                    if (responseCode !in 200..299) {
                        throw IllegalStateException("El servidor respondió HTTP $responseCode")
                    }

                    val contentLength = connection.contentLength
                    state.hasContentLength = contentLength > 0

                    val cabecera = ByteArray(12)
                    var cabeceraLeida = 0

                    connection.inputStream.use { input ->
                        FileOutputStream(file!!).use { output ->
                            val buffer = ByteArray(8192)
                            var bytesRead: Int
                            var totalBytesRead = 0L

                            while (input.read(buffer).also { bytesRead = it } != -1) {
                                output.write(buffer, 0, bytesRead)

                                val pendientes = minOf(bytesRead, cabecera.size - cabeceraLeida)
                                if (pendientes > 0) {
                                    System.arraycopy(buffer, 0, cabecera, cabeceraLeida, pendientes)
                                    cabeceraLeida += pendientes
                                }

                                totalBytesRead += bytesRead

                                val elapsed = System.currentTimeMillis() - startTime
                                if (elapsed > 0) {
                                    val speedKBps = (totalBytesRead / 1024.0) / (elapsed / 1000.0)
                                    state.status = "Descargando... ${speedKBps.toInt()} KB/s"
                                }

                                if (contentLength > 0) {
                                    state.progress = totalBytesRead.toFloat() / contentLength.toFloat()
                                }
                            }

                            if (totalBytesRead == 0L) {
                                throw IllegalStateException("El servidor devolvió una imagen vacía")
                            }
                        }
                    }

                    val formato = detectarFormatoImagen(cabecera.copyOf(cabeceraLeida))
                        ?: throw IllegalStateException("La respuesta no contiene una imagen válida")

                    val nombreGuardado = guardarImagenEnGaleria(file!!, formato)
                    file = null
                    state.fileName = nombreGuardado
                }

                state.isCompleted = true
                state.status = "Completado"

                val fileName = file!!.name

                // Remover después de 5 segundos
                kotlinx.coroutines.delay(5000)
                downloadStates.remove(state)

                Toast.makeText(
                    this@MainActivity,
                    "Imagen descargada: $fileName",
                    Toast.LENGTH_SHORT
                ).show()

            } catch (e: Exception) {

                file?.delete()
                downloadStates.removeAll { it.id == imagen.url }

                Toast.makeText(
                    this@MainActivity,
                    "Error al descargar: ${e.message}",
                    Toast.LENGTH_SHORT
                ).show()
            }
        }
    }
}