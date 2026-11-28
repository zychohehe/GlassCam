package com.glasscam.app

import android.Manifest
import android.annotation.SuppressLint
import android.content.ContentValues
import android.content.pm.PackageManager
import android.os.Build
import android.provider.MediaStore
import android.widget.Toast
import androidx.camera.core.Camera
import androidx.camera.core.CameraSelector
import androidx.camera.core.FocusMeteringAction
import androidx.camera.core.ImageCapture
import androidx.camera.core.ImageCaptureException
import androidx.camera.core.Preview
import androidx.camera.lifecycle.ProcessCameraProvider
import androidx.camera.video.FallbackStrategy
import androidx.camera.video.MediaStoreOutputOptions
import androidx.camera.video.Quality
import androidx.camera.video.QualitySelector
import androidx.camera.video.Recorder
import androidx.camera.video.Recording
import androidx.camera.video.VideoCapture
import androidx.camera.video.VideoRecordEvent
import androidx.camera.view.PreviewView
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.animateDpAsState
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutVertically
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.gestures.detectTransformGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Slider
import androidx.compose.material3.SliderDefaults
import androidx.compose.material3.Switch
import androidx.compose.material3.SwitchDefaults
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.core.content.ContextCompat
import androidx.lifecycle.LifecycleOwner
import kotlinx.coroutines.delay
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import kotlin.math.abs
import kotlin.math.roundToInt

private val ZOOM_STEPS = listOf(0.6f, 1f, 2f, 3f, 5f)

private fun zoomLabel(z: Float, selected: Boolean): String {
    val base = if (z < 1f) "0.6" else z.roundToInt().toString()
    return if (selected) base + "x" else base
}

@SuppressLint("MissingPermission")
@Composable
fun CameraScreen(lifecycleOwner: LifecycleOwner) {
    val ctx = LocalContext.current
    val mainExecutor = remember { ContextCompat.getMainExecutor(ctx) }
    val glass = remember { GlassState.load(ctx) }
    val accent = glass.accentColor

    val previewView = remember {
        PreviewView(ctx).apply { scaleType = PreviewView.ScaleType.FILL_CENTER }
    }
    val preview = remember { Preview.Builder().build() }
    val imageCapture = remember {
        ImageCapture.Builder()
            .setCaptureMode(ImageCapture.CAPTURE_MODE_MINIMIZE_LATENCY)
            .build()
    }
    val videoCapture = remember {
        VideoCapture.withOutput(
            Recorder.Builder()
                .setQualitySelector(
                    QualitySelector.from(
                        Quality.FHD,
                        FallbackStrategy.lowerQualityOrHigherThan(Quality.SD)
                    )
                )
                .build()
        )
    }

    var facing by remember { mutableIntStateOf(CameraSelector.LENS_FACING_BACK) }
    var videoMode by remember { mutableStateOf(false) }
    var flash by remember { mutableIntStateOf(ImageCapture.FLASH_MODE_OFF) }
    var zoom by remember { mutableFloatStateOf(1f) }
    var minZ by remember { mutableFloatStateOf(1f) }
    var maxZ by remember { mutableFloatStateOf(1f) }
    var camera by remember { mutableStateOf<Camera?>(null) }
    var recording by remember { mutableStateOf<Recording?>(null) }
    var recSeconds by remember { mutableIntStateOf(0) }
    var showSettings by remember { mutableStateOf(false) }
    var focusPos by remember { mutableStateOf<Offset?>(null) }

    fun toast(msg: String) = Toast.makeText(ctx, msg, Toast.LENGTH_SHORT).show()
    fun stamp() = SimpleDateFormat("yyyyMMdd_HHmmss", Locale.US).format(Date())

    // Simpan pengaturan glass setiap berubah.
    LaunchedEffect(glass.style, glass.tint, glass.accent, glass.grid) { glass.save() }

    // Bind kamera setiap ganti lensa depan/belakang.
    DisposableEffect(facing) {
        val future = ProcessCameraProvider.getInstance(ctx)
        future.addListener({
            try {
                val provider = future.get()
                preview.setSurfaceProvider(previewView.surfaceProvider)
                provider.unbindAll()
                val cam = provider.bindToLifecycle(
                    lifecycleOwner,
                    CameraSelector.Builder().requireLensFacing(facing).build(),
                    preview, imageCapture, videoCapture
                )
                camera = cam
                cam.cameraInfo.zoomState.value?.let {
                    minZ = it.minZoomRatio
                    maxZ = it.maxZoomRatio
                }
                zoom = 1f.coerceIn(minZ, maxZ)
                cam.cameraControl.setZoomRatio(zoom)
            } catch (e: Exception) {
                toast("Kamera gagal dibuka: ${e.message}")
            }
        }, mainExecutor)
        onDispose { }
    }

    LaunchedEffect(flash) { imageCapture.flashMode = flash }

    LaunchedEffect(recording != null) {
        if (recording != null) {
            recSeconds = 0
            while (true) {
                delay(1000)
                recSeconds++
            }
        }
    }

    LaunchedEffect(focusPos) {
        if (focusPos != null) {
            delay(900)
            focusPos = null
        }
    }

    fun setZoom(z: Float) {
        val nz = z.coerceIn(minZ, maxZ)
        zoom = nz
        camera?.cameraControl?.setZoomRatio(nz)
    }

    fun takePhoto() {
        val values = ContentValues().apply {
            put(MediaStore.MediaColumns.DISPLAY_NAME, "GlassCam_${stamp()}")
            put(MediaStore.MediaColumns.MIME_TYPE, "image/jpeg")
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
                put(MediaStore.MediaColumns.RELATIVE_PATH, "Pictures/GlassCam")
            }
        }
        val meta = ImageCapture.Metadata().apply {
            isReversedHorizontal = facing == CameraSelector.LENS_FACING_FRONT
        }
        val opts = ImageCapture.OutputFileOptions.Builder(
            ctx.contentResolver, MediaStore.Images.Media.EXTERNAL_CONTENT_URI, values
        ).setMetadata(meta).build()
        imageCapture.takePicture(opts, mainExecutor, object : ImageCapture.OnImageSavedCallback {
            override fun onImageSaved(output: ImageCapture.OutputFileResults) {
                toast("Foto tersimpan di Pictures/GlassCam")
            }

            override fun onError(e: ImageCaptureException) {
                toast("Gagal menyimpan foto: ${e.message}")
            }
        })
    }

    fun toggleVideo() {
        val active = recording
        if (active != null) {
            active.stop()
            return
        }
        val values = ContentValues().apply {
            put(MediaStore.MediaColumns.DISPLAY_NAME, "GlassCam_${stamp()}")
            put(MediaStore.MediaColumns.MIME_TYPE, "video/mp4")
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
                put(MediaStore.MediaColumns.RELATIVE_PATH, "Movies/GlassCam")
            }
        }
        val opts = MediaStoreOutputOptions.Builder(
            ctx.contentResolver, MediaStore.Video.Media.EXTERNAL_CONTENT_URI
        ).setContentValues(values).build()
        val hasAudio = ContextCompat.checkSelfPermission(
            ctx, Manifest.permission.RECORD_AUDIO
        ) == PackageManager.PERMISSION_GRANTED
        var pending = videoCapture.output.prepareRecording(ctx, opts)
        if (hasAudio) pending = pending.withAudioEnabled()
        recording = pending.start(mainExecutor) { ev ->
            if (ev is VideoRecordEvent.Finalize) {
                recording = null
                if (ev.hasError()) toast("Gagal merekam video")
                else toast("Video tersimpan di Movies/GlassCam")
            }
        }
    }

    Box(Modifier.fillMaxSize().background(Color.Black)) {
        AndroidView({ previewView }, Modifier.fillMaxSize())

        // Lapisan gestur: cubit untuk zoom, ketuk untuk fokus.
        Box(
            Modifier
                .fillMaxSize()
                .pointerInput(camera, minZ, maxZ) {
                    detectTransformGestures { _, _, z, _ -> setZoom(zoom * z) }
                }
                .pointerInput(camera) {
                    detectTapGestures { off ->
                        val p = previewView.meteringPointFactory.createPoint(off.x, off.y)
                        camera?.cameraControl?.startFocusAndMetering(
                            FocusMeteringAction.Builder(p).build()
                        )
                        focusPos = off
                    }
                }
        )

        if (glass.grid) {
            Canvas(Modifier.fillMaxSize()) {
                val c = Color.White.copy(alpha = 0.28f)
                for (i in 1..2) {
                    val x = size.width * i / 3f
                    val y = size.height * i / 3f
                    drawLine(c, Offset(x, 0f), Offset(x, size.height), 1.dp.toPx())
                    drawLine(c, Offset(0f, y), Offset(size.width, y), 1.dp.toPx())
                }
            }
        }

        focusPos?.let { pos ->
            Box(
                Modifier
                    .offset { IntOffset((pos.x - 36.dp.toPx()).roundToInt(), (pos.y - 36.dp.toPx()).roundToInt()) }
                    .size(72.dp)
                    .border(1.5.dp, accent, CircleShape)
            )
        }

        // Bar atas: flash, timer rekam, grid.
        Row(
            Modifier
                .align(Alignment.TopCenter)
                .fillMaxWidth()
                .statusBarsPadding()
                .padding(horizontal = 16.dp, vertical = 10.dp),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically,
        ) {
            GlassSurface(
                glass,
                Modifier.height(40.dp).tap {
                    flash = when (flash) {
                        ImageCapture.FLASH_MODE_OFF -> ImageCapture.FLASH_MODE_AUTO
                        ImageCapture.FLASH_MODE_AUTO -> ImageCapture.FLASH_MODE_ON
                        else -> ImageCapture.FLASH_MODE_OFF
                    }
                },
                CircleShape,
            ) {
                val txt = when (flash) {
                    ImageCapture.FLASH_MODE_ON -> "⚡ On"
                    ImageCapture.FLASH_MODE_AUTO -> "⚡ Auto"
                    else -> "⚡ Off"
                }
                Label(txt, Modifier.align(Alignment.Center).padding(horizontal = 16.dp))
            }

            if (recording != null) {
                GlassSurface(glass, Modifier.height(40.dp), CircleShape) {
                    Row(
                        Modifier.align(Alignment.Center).padding(horizontal = 16.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Box(Modifier.size(8.dp).clip(CircleShape).background(Color(0xFFFF3B30)))
                        Spacer(Modifier.width(8.dp))
                        Label("%02d:%02d".format(recSeconds / 60, recSeconds % 60))
                    }
                }
            }

            GlassSurface(glass, Modifier.height(40.dp).tap { glass.grid = !glass.grid }, CircleShape) {
                Label(
                    if (glass.grid) "# Grid" else "# –",
                    Modifier.align(Alignment.Center).padding(horizontal = 16.dp),
                    color = if (glass.grid) accent else Color.White,
                )
            }
        }

        // Panel kaca bawah: zoom, mode, shutter.
        GlassSurface(
            glass,
            Modifier
                .align(Alignment.BottomCenter)
                .fillMaxWidth()
                .padding(10.dp)
                .navigationBarsPadding(),
            RoundedCornerShape(36.dp),
        ) {
            Column(
                Modifier.fillMaxWidth().padding(vertical = 14.dp, horizontal = 16.dp),
                horizontalAlignment = Alignment.CenterHorizontally,
            ) {
                // Chip zoom
                val steps = ZOOM_STEPS.filter { it >= minZ - 0.01f && it <= maxZ + 0.01f }
                if (steps.size > 1) {
                    GlassSurface(glass, shape = CircleShape) {
                        Row(
                            Modifier.padding(horizontal = 6.dp, vertical = 4.dp),
                            horizontalArrangement = Arrangement.spacedBy(2.dp),
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            val nearest = steps.minByOrNull { abs(it - zoom) }
                            steps.forEach { z ->
                                val sel = z == nearest && abs(z - zoom) < 0.2f
                                Box(
                                    Modifier
                                        .size(42.dp)
                                        .clip(CircleShape)
                                        .background(if (sel) Color.White.copy(alpha = 0.18f) else Color.Transparent)
                                        .tap { setZoom(z) },
                                    contentAlignment = Alignment.Center,
                                ) {
                                    Label(zoomLabel(z, sel), color = if (sel) accent else Color.White)
                                }
                            }
                        }
                    }
                    Spacer(Modifier.height(12.dp))
                }

                // Pill mode
                Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    listOf(true to "VIDEO", false to "PHOTO").forEach { (isVideo, name) ->
                        val sel = videoMode == isVideo
                        Box(
                            Modifier
                                .clip(CircleShape)
                                .background(if (sel) Color.White.copy(alpha = 0.18f) else Color.Transparent)
                                .tap { if (recording == null) videoMode = isVideo }
                                .padding(horizontal = 18.dp, vertical = 8.dp)
                        ) {
                            Label(name, color = if (sel) accent else Color.White.copy(alpha = 0.8f), spacing = 1.sp)
                        }
                    }
                }
                Spacer(Modifier.height(14.dp))

                // Baris kontrol
                Row(
                    Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    GlassCircle(glass, "⚙") { showSettings = true }
                    Shutter(videoMode, recording != null) {
                        if (videoMode) toggleVideo() else takePhoto()
                    }
                    GlassCircle(glass, "⟲") {
                        if (recording == null) {
                            facing = if (facing == CameraSelector.LENS_FACING_BACK)
                                CameraSelector.LENS_FACING_FRONT else CameraSelector.LENS_FACING_BACK
                        }
                    }
                }
            }
        }

        // Sheet pengaturan
        AnimatedVisibility(showSettings, enter = fadeIn(), exit = fadeOut()) {
            Box(Modifier.fillMaxSize().background(Color.Black.copy(alpha = 0.25f)).tap { showSettings = false })
        }
        AnimatedVisibility(
            showSettings,
            Modifier.align(Alignment.BottomCenter),
            enter = slideInVertically { it } + fadeIn(),
            exit = slideOutVertically { it } + fadeOut(),
        ) {
            SettingsSheet(glass) { showSettings = false }
        }
    }
}

@Composable
private fun Shutter(videoMode: Boolean, recording: Boolean, onClick: () -> Unit) {
    val inner by animateDpAsState(if (recording) 28.dp else 62.dp, label = "inner")
    val corner by animateDpAsState(if (recording) 8.dp else 40.dp, label = "corner")
    Box(
        Modifier.size(82.dp).border(3.dp, Color.White, CircleShape).tap(onClick),
        contentAlignment = Alignment.Center,
    ) {
        Box(
            Modifier
                .size(inner)
                .clip(RoundedCornerShape(corner))
                .background(if (videoMode) Color(0xFFFF3B30) else Color.White)
        )
    }
}

@Composable
private fun SettingsSheet(glass: GlassState, onClose: () -> Unit) {
    val accent = glass.accentColor
    GlassSurface(
        glass,
        Modifier.fillMaxWidth().padding(10.dp).navigationBarsPadding().tap { },
        RoundedCornerShape(36.dp),
    ) {
        Column(
            Modifier.fillMaxWidth().padding(18.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(14.dp),
        ) {
            Box(Modifier.width(44.dp).height(4.dp).clip(CircleShape).background(Color.White.copy(alpha = 0.5f)))

            Box(Modifier.fillMaxWidth(), contentAlignment = Alignment.Center) {
                GlassCircle(glass, "‹", Modifier.align(Alignment.CenterStart), 40) { onClose() }
                Label("LIQUID GLASS", size = 13.sp, spacing = 3.sp)
            }

            // Kejernihan
            GlassSurface(glass, Modifier.fillMaxWidth(), RoundedCornerShape(24.dp)) {
                Column(Modifier.padding(horizontal = 16.dp, vertical = 10.dp)) {
                    Slider(
                        value = glass.tint,
                        onValueChange = { glass.tint = it },
                        colors = SliderDefaults.colors(
                            thumbColor = Color.White,
                            activeTrackColor = Color.White.copy(alpha = 0.9f),
                            inactiveTrackColor = Color.White.copy(alpha = 0.25f),
                        ),
                    )
                    val pct = (glass.tint * 100).roundToInt()
                    val name = if (pct < 50) "Clear" else "Tinted"
                    Label(
                        "$name ($pct%) · Clear lebih transparan, Tinted menambah kontras",
                        color = Color.White.copy(alpha = 0.75f), size = 11.sp, bold = false,
                    )
                }
            }

            // Gaya
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                listOf(
                    GlassStyle.LIQUID to "Liquid Glass",
                    GlassStyle.BLUR to "Blur",
                    GlassStyle.OFF to "OFF",
                ).forEach { (style, name) ->
                    val sel = glass.style == style
                    GlassSurface(
                        glass,
                        Modifier.weight(1f).height(44.dp).tap { glass.style = style },
                        CircleShape,
                    ) {
                        Label(name, Modifier.align(Alignment.Center), color = if (sel) accent else Color.White)
                    }
                }
            }

            // Warna aksen
            Row(
                Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Label("Accent")
                Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                    ACCENTS.forEachIndexed { i, c ->
                        Box(
                            Modifier
                                .size(30.dp)
                                .clip(CircleShape)
                                .background(c)
                                .border(if (i == glass.accent) 2.5.dp else 0.dp, Color.White, CircleShape)
                                .tap { glass.accent = i }
                        )
                    }
                }
            }

            // Grid
            Row(
                Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Label("Grid")
                Switch(
                    checked = glass.grid,
                    onCheckedChange = { glass.grid = it },
                    colors = SwitchDefaults.colors(
                        checkedTrackColor = accent,
                        checkedThumbColor = Color.White,
                    ),
                )
            }
        }
    }
}
