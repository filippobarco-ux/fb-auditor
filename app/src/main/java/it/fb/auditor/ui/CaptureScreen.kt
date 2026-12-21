// FB Auditor (FBAu) - Free Basic Auditor
// Copyright (C) 2026 Filippo Barco
// SPDX-License-Identifier: GPL-3.0-or-later
package it.fb.auditor.ui

import android.Manifest
import android.annotation.SuppressLint
import android.net.Uri
import android.os.Build
import android.speech.SpeechRecognizer
import android.view.HapticFeedbackConstants
import android.view.MotionEvent
import android.view.OrientationEventListener
import android.view.ScaleGestureDetector
import android.view.Surface
import android.view.WindowManager
import androidx.activity.SystemBarStyle
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.enableEdgeToEdge
import androidx.activity.result.PickVisualMediaRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.camera.core.Camera
import androidx.camera.core.CameraSelector
import androidx.camera.core.FocusMeteringAction
import androidx.camera.core.ImageCapture
import androidx.camera.core.ImageCaptureException
import androidx.camera.core.Preview
import androidx.camera.core.TorchState
import androidx.camera.core.ZoomState
import androidx.camera.lifecycle.ProcessCameraProvider
import androidx.camera.video.FallbackStrategy
import androidx.camera.video.FileOutputOptions
import androidx.camera.video.Quality
import androidx.camera.video.QualitySelector
import androidx.camera.video.Recorder
import androidx.camera.video.Recording
import androidx.camera.video.VideoCapture
import androidx.camera.video.VideoRecordEvent
import androidx.camera.view.PreviewView
import kotlin.math.ln
import kotlin.math.exp
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Slider
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.SwitchDefaults
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.rotate
import androidx.compose.ui.graphics.drawscope.rotate
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.platform.LocalSoftwareKeyboardController
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.core.content.ContextCompat
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.Observer
import it.fb.auditor.MainActivity
import it.fb.auditor.R
import it.fb.auditor.data.FileNames
import it.fb.auditor.data.Importer
import it.fb.auditor.data.Item
import it.fb.auditor.data.ItemType
import it.fb.auditor.data.PhotoQuality
import it.fb.auditor.data.Survey
import it.fb.auditor.data.SurveyOps
import it.fb.auditor.device.LevelReading
import it.fb.auditor.device.LevelSensor
import it.fb.auditor.device.toGeo
import it.fb.auditor.report.ImagePrep
import it.fb.auditor.report.Sharing
import it.fb.auditor.ui.theme.BrandNavy
import it.fb.auditor.ui.theme.BrandYellow
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.File
import java.util.Locale
import java.util.UUID
import java.util.concurrent.TimeUnit
import kotlin.math.abs
import kotlin.math.roundToInt

/** Light blue of the NOTE button and of notes in Review. */
val NoteBlue = Color(0xFF4FB3E8)

/** Dark grey of the controls over the white LIGHT frame. */
private val SolidDark = Color(0xFF2A2D33)

/** Room name colour on a white header. */
private val RoomOnLight = Color(0xFFB85F00)

@OptIn(ExperimentalFoundationApi::class)
@SuppressLint("ClickableViewAccessibility", "MissingPermission")
@Composable
fun CaptureScreen(
    act: MainActivity,
    dir: File,
    survey: Survey,
    getSurvey: () -> Survey,
    autoDictation: Boolean,
    onUpdate: (Survey, Boolean) -> Unit,
    onItems: () -> Unit,
    onClose: () -> Unit
) {
    val ctx = LocalContext.current
    val view = LocalView.current
    val density = LocalDensity.current
    val scope = rememberCoroutineScope()
    val keyboard = LocalSoftwareKeyboardController.current
    val focusManager = LocalFocusManager.current
    val surveyNow by rememberUpdatedState(getSurvey)
    val update by rememberUpdatedState(onUpdate)
    val autoDict by rememberUpdatedState(autoDictation)

    var camera by remember { mutableStateOf<Camera?>(null) }
    var flashMode by remember { mutableIntStateOf(act.settings.flashMode) }   // 0 off, 1 auto, 2 on
    var torchOn by remember { mutableStateOf(false) }
    var hasFlash by remember { mutableStateOf(false) }
    var hqNext by remember { mutableStateOf(false) }
    var front by remember { mutableStateOf(act.settings.frontCamera) }
    var hasFront by remember { mutableStateOf(true) }
    var frontFlash by remember { mutableStateOf(act.settings.frontFlash) }
    var lightOn by remember { mutableStateOf(false) }
    var levelOn by remember { mutableStateOf(false) }
    var reading by remember { mutableStateOf<LevelReading?>(null) }
    var resumed by remember { mutableStateOf(true) }
    var timerLeft by remember { mutableStateOf<Int?>(null) }
    var timerJob by remember { mutableStateOf<Job?>(null) }
    val gridOn = remember { act.settings.grid }
    val levelHaptic = remember { act.settings.levelHaptic }
    val level = remember { LevelSensor(ctx, act.settings.levelBiasX, act.settings.levelBiasY) }
    var focusPoint by remember { mutableStateOf<Offset?>(null) }
    var focusTick by remember { mutableIntStateOf(0) }

    fun flashOf(m: Int) = when (m) {
        0 -> ImageCapture.FLASH_MODE_OFF
        2 -> ImageCapture.FLASH_MODE_ON
        else -> ImageCapture.FLASH_MODE_AUTO
    }

    val imageCapture = remember {
        ImageCapture.Builder()
            .setCaptureMode(ImageCapture.CAPTURE_MODE_MINIMIZE_LATENCY)
            .setFlashMode(flashOf(act.settings.flashMode))
            .build()
    }
    val recorder = remember {
        Recorder.Builder()
            .setQualitySelector(QualitySelector.from(Quality.HD, FallbackStrategy.lowerQualityOrHigherThan(Quality.SD)))
            .build()
    }
    val videoCapture = remember { VideoCapture.withOutput(recorder) }
    var videoAvailable by remember { mutableStateOf(false) }
    var recording by remember { mutableStateOf<Recording?>(null) }
    var recStart by remember { mutableLongStateOf(0L) }
    var recElapsed by remember { mutableLongStateOf(0L) }
    var zoom by remember { mutableFloatStateOf(1f) }    // zoom ratio (1 = main lens)
    var zMin by remember { mutableFloatStateOf(1f) }
    var zMax by remember { mutableFloatStateOf(1f) }
    var busy by remember { mutableStateOf(false) }
    var currentId by rememberSaveable { mutableStateOf<String?>(null) }
    var panelOpen by rememberSaveable { mutableStateOf(false) }
    var listening by remember { mutableStateOf(false) }
    var dictBase by remember { mutableStateOf("") }
    var partial by remember { mutableStateOf("") }
    var message by remember { mutableStateOf<String?>(null) }
    var posBusy by remember { mutableStateOf(false) }
    var showRoom by remember { mutableStateOf(false) }
    val captionFocus = remember { FocusRequester() }

    // Camera preview: pinch to zoom, tap to focus and meter on that point
    val previewView = remember {
        PreviewView(ctx).apply {
            scaleType = PreviewView.ScaleType.FILL_CENTER
            implementationMode = PreviewView.ImplementationMode.COMPATIBLE   // allows scaleX = -1 (front camera not mirrored)
            setScreenFlashWindow(act.window)
            val pinch = ScaleGestureDetector(ctx, object : ScaleGestureDetector.SimpleOnScaleGestureListener() {
                override fun onScale(detector: ScaleGestureDetector): Boolean {
                    val cam = camera ?: return true
                    val ratio = cam.cameraInfo.zoomState.value?.zoomRatio ?: 1f
                    cam.cameraControl.setZoomRatio(ratio * detector.scaleFactor)
                    return true
                }
            })
            var downX = 0f
            var downY = 0f
            var multi = false
            setOnTouchListener { v, e ->
                pinch.onTouchEvent(e)
                when (e.actionMasked) {
                    MotionEvent.ACTION_DOWN -> {
                        downX = e.x; downY = e.y; multi = false
                    }
                    MotionEvent.ACTION_POINTER_DOWN -> multi = true
                    MotionEvent.ACTION_UP -> {
                        val cam = camera
                        if (!multi && cam != null && abs(e.x - downX) < 40 && abs(e.y - downY) < 40) {
                            val point = meteringPointFactory.createPoint(e.x, e.y)
                            val action = FocusMeteringAction.Builder(
                                point, FocusMeteringAction.FLAG_AF or FocusMeteringAction.FLAG_AE
                            ).setAutoCancelDuration(5, TimeUnit.SECONDS).build()
                            try {
                                cam.cameraControl.startFocusAndMetering(action)
                                // the view is flipped for the front camera: the ring is drawn where the finger is
                                focusPoint = Offset(if (scaleX < 0f) width - e.x else e.x, e.y)
                                focusTick++
                            } catch (ex: Exception) {
                            }
                        }
                        v.performClick()
                    }
                }
                true
            }
        }
    }

    /** Rear: OFF / AUTO / ON. Front: screen flash ON or OFF. */
    fun applyFlash(ic: ImageCapture) {
        if (!front) {
            ic.flashMode = flashOf(flashMode)
            return
        }
        try {
            if (frontFlash) {
                ic.setScreenFlash(previewView.screenFlash)
                ic.flashMode = ImageCapture.FLASH_MODE_SCREEN
            } else {
                ic.flashMode = ImageCapture.FLASH_MODE_OFF
            }
        } catch (e: Exception) {
            ic.flashMode = ImageCapture.FLASH_MODE_OFF
        }
    }

    fun haptic() = view.performHapticFeedback(
        if (Build.VERSION.SDK_INT >= 30) HapticFeedbackConstants.CONFIRM else HapticFeedbackConstants.VIRTUAL_KEY
    )

    fun setCaption(id: String, text: String, now: Boolean) {
        val s = surveyNow()
        update(
            s.copy(items = s.items.map { if (it.id == id) it.copy(caption = text) else it }, updatedMs = System.currentTimeMillis()),
            now
        )
    }

    /** Stops an ongoing dictation and keeps whatever was recognised so far. */
    fun commitDictation() {
        if (!listening) return
        val id = currentId
        val keep = partial
        act.dictation.cancel()
        listening = false
        partial = ""
        if (id != null && keep.isNotBlank()) setCaption(id, (dictBase + keep).trim(), true)
    }

    /** A note left empty is not kept. */
    fun dropEmptyNote() {
        val id = currentId ?: return
        val s = surveyNow()
        val it0 = s.items.firstOrNull { it.id == id } ?: return
        if (it0.isNote && it0.caption.isBlank()) {
            update(SurveyOps.removeItem(s, id), true)
            currentId = null
            panelOpen = false
        }
    }

    /** Before any other action: keep the dictated text, discard an empty note. */
    fun settle() {
        commitDictation()
        dropEmptyNote()
    }

    fun dictationMessage(code: Int): String? = when (code) {
        SpeechRecognizer.ERROR_NO_MATCH, SpeechRecognizer.ERROR_SPEECH_TIMEOUT -> null
        SpeechRecognizer.ERROR_NETWORK, SpeechRecognizer.ERROR_NETWORK_TIMEOUT, SpeechRecognizer.ERROR_SERVER,
        12 /* LANGUAGE_NOT_SUPPORTED */, 13 /* LANGUAGE_UNAVAILABLE */ -> ctx.getString(R.string.dict_network)
        SpeechRecognizer.ERROR_INSUFFICIENT_PERMISSIONS -> ctx.getString(R.string.perm_audio)
        else -> ctx.getString(R.string.dict_error, code)
    }

    fun startDictation() {
        val id = currentId ?: return
        if (listening) return
        if (!act.hasPermission(Manifest.permission.RECORD_AUDIO)) {
            message = ctx.getString(R.string.perm_audio); return
        }
        if (!act.dictation.available()) {
            message = ctx.getString(R.string.dictation_unavailable); return
        }
        val existing = surveyNow().items.firstOrNull { it.id == id }?.caption.orEmpty()
        dictBase = if (existing.isBlank()) "" else existing.trimEnd() + " "
        partial = ""
        message = null
        listening = true
        act.dictation.start(
            languageTag = Locale.getDefault().toLanguageTag(),
            onPartialText = { partial = it },
            onFinalText = { text ->
                listening = false
                partial = ""
                if (text.isNotBlank()) setCaption(id, (dictBase + text).trim(), true)
            },
            onFailure = { code ->
                val keep = partial
                listening = false
                partial = ""
                if (keep.isNotBlank()) setCaption(id, (dictBase + keep).trim(), true)
                message = dictationMessage(code)
            }
        )
    }

    fun takePhoto() {
        if (busy || recording != null) return
        if (camera == null) {
            message = ctx.getString(R.string.camera_not_ready); return
        }
        settle()
        busy = true
        // spirit level value at the moment of the shot (only with the level on)
        val lvl = if (levelOn) reading?.toLevel() else null
        val ts = System.currentTimeMillis()
        val n = surveyNow().nextPhoto
        val name = FileNames.photo(ts, n)
        val media = act.repo.mediaDir(dir)
        val tmp = File(media, ".tmp_$name")
        // HQ is valid for this shot only
        val quality = if (hqNext) PhotoQuality.MAX else act.settings.photoQuality
        hqNext = false
        // the front camera photo is saved as seen in the preview: not mirrored
        val meta = ImageCapture.Metadata().apply { isReversedHorizontal = false }
        val opts = ImageCapture.OutputFileOptions.Builder(tmp).setMetadata(meta).build()
        imageCapture.takePicture(opts, ContextCompat.getMainExecutor(ctx), object : ImageCapture.OnImageSavedCallback {
            override fun onImageSaved(outputFileResults: ImageCapture.OutputFileResults) {
                val target = File(media, name)
                if (!tmp.renameTo(target)) {
                    tmp.copyTo(target, overwrite = true)
                    tmp.delete()
                }
                val s = surveyNow()
                val item = Item(
                    id = UUID.randomUUID().toString(),
                    type = ItemType.PHOTO,
                    number = n,
                    file = "media/$name",
                    room = s.currentRoom,
                    timeMs = ts,
                    gps = act.location.fresh(120_000)?.toGeo(),
                    order = (s.items.maxOfOrNull { it.order } ?: 0) + 1,
                    level = lvl
                )
                // record saved to disk before the confirmation on screen
                update(s.copy(items = s.items + item, nextPhoto = maxOf(s.nextPhoto, n + 1), updatedMs = System.currentTimeMillis()), true)
                currentId = item.id
                panelOpen = true
                busy = false
                message = ctx.getString(R.string.saved_photo, item.label())
                haptic()
                if (autoDict) startDictation()
                // reduce to the chosen quality in the background, while the caption is dictated
                if (quality != PhotoQuality.MAX) scope.launch(Dispatchers.IO) {
                    val t = quality.targetLongSide(ImagePrep.longSide(target))
                    if (t != null) ImagePrep.resizeInPlace(target, t)
                }
            }

            override fun onError(exception: ImageCaptureException) {
                busy = false
                tmp.delete()
                message = ctx.getString(R.string.err_photo, exception.message ?: "")
            }
        })
    }

    fun cancelTimer() {
        timerJob?.cancel()
        timerJob = null
        timerLeft = null
    }

    /** Long press on SHOOT: vibration, 5-second countdown, then the photo. */
    fun startTimer() {
        if (busy || recording != null || timerJob != null) return
        if (camera == null) {
            message = ctx.getString(R.string.camera_not_ready); return
        }
        settle()
        view.performHapticFeedback(HapticFeedbackConstants.LONG_PRESS)
        timerJob = scope.launch {
            for (i in 5 downTo 1) {
                timerLeft = i
                delay(1000)
            }
            timerLeft = null
            timerJob = null
            takePhoto()
        }
    }

    /** SHOOT button and volume keys: during the countdown they stop it and shoot at once. */
    fun shutterPress() {
        if (timerJob != null) cancelTimer()
        takePhoto()
    }

    /** Starts or stops a video. The file is saved even if the recording is interrupted (call, other app). */
    fun toggleVideo() {
        val rec = recording
        if (rec != null) {
            rec.stop()
            return
        }
        if (!videoAvailable) {
            message = ctx.getString(R.string.video_unavailable); return
        }
        if (busy) return
        settle()
        val ts = System.currentTimeMillis()
        val n = surveyNow().nextVideo
        val name = FileNames.video(ts, n)
        val media = act.repo.mediaDir(dir)
        val tmp = File(media, ".tmp_$name")
        var pending = videoCapture.output.prepareRecording(ctx, FileOutputOptions.Builder(tmp).build())
        if (act.hasPermission(Manifest.permission.RECORD_AUDIO)) pending = pending.withAudioEnabled()
        recStart = System.currentTimeMillis()
        recElapsed = 0L
        message = null
        recording = pending.start(ContextCompat.getMainExecutor(ctx)) { event ->
            if (event is VideoRecordEvent.Finalize) {
                recording = null
                if (tmp.exists() && tmp.length() > 0) {
                    val target = File(media, name)
                    if (!tmp.renameTo(target)) {
                        tmp.copyTo(target, overwrite = true)
                        tmp.delete()
                    }
                    val s = surveyNow()
                    val item = Item(
                        id = UUID.randomUUID().toString(),
                        type = ItemType.VIDEO,
                        number = n,
                        file = "media/$name",
                        room = s.currentRoom,
                        timeMs = ts,
                        gps = act.location.fresh(120_000)?.toGeo(),
                        order = (s.items.maxOfOrNull { it.order } ?: 0) + 1
                    )
                    update(s.copy(items = s.items + item, nextVideo = maxOf(s.nextVideo, n + 1), updatedMs = System.currentTimeMillis()), true)
                    currentId = item.id
                    panelOpen = true
                    message = ctx.getString(R.string.saved_video, item.label())
                    haptic()
                } else {
                    tmp.delete()
                    message = ctx.getString(R.string.err_video, event.error)
                }
            }
        }
    }

    /** New free note in the current room; the caption panel opens to dictate or type it. */
    fun addNote() {
        if (busy || recording != null) return
        settle()
        val s = surveyNow()
        // with the level on, the note keeps the reading (e.g. phone laid on a beam: "beam B3" in the text)
        val lvl = if (levelOn) reading?.toLevel() else null
        val (s1, item0) = SurveyOps.addNote(s, s.currentRoom)
        val item = item0.copy(level = lvl)
        val s2 = if (lvl == null) s1 else s1.copy(items = s1.items.map { if (it.id == item.id) item else it })
        update(s2, true)
        currentId = item.id
        panelOpen = true
        message = null
        haptic()
        if (autoDict) startDictation()
    }

    /** Copies the chosen photos/videos into the current room. One item: the caption panel opens. */
    fun importUris(uris: List<Uri>) {
        if (uris.isEmpty()) return
        busy = true
        message = ctx.getString(R.string.working)
        scope.launch {
            val imported = withContext(Dispatchers.IO) { Importer.copy(ctx, act.repo.mediaDir(dir), surveyNow(), uris) }
            busy = false
            if (imported.isEmpty()) {
                message = ctx.getString(R.string.import_none); return@launch
            }
            val s = surveyNow()
            val s2 = SurveyOps.addImported(s, imported, s.currentRoom)
            update(s2, true)
            val room = SurveyOps.roomName(s2, s2.currentRoom) ?: ctx.getString(R.string.room_none)
            message = ctx.getString(R.string.import_done, imported.size, room)
            if (imported.size == 1) {
                currentId = s2.items.firstOrNull { it.file == imported[0].relPath }?.id
                panelOpen = currentId != null
            }
        }
    }

    val picker = rememberLauncherForActivityResult(ActivityResultContracts.PickMultipleVisualMedia()) { uris ->
        importUris(uris)
    }

    fun addPosition() {
        if (!act.location.hasPermission()) {
            message = ctx.getString(R.string.perm_location); return
        }
        posBusy = true
        message = ctx.getString(R.string.pos_searching)
        act.location.acquire(20_000) { loc, fresh ->
            posBusy = false
            val s = surveyNow()
            val updated = if (loc == null) {
                if (s.position != null) s else s.copy(positionStatus = "non_disponibile")  // keep a previous position
            } else {
                s.copy(position = loc.toGeo(), positionStatus = if (fresh) "gps" else "ultima_nota")
            }
            update(updated.copy(updatedMs = System.currentTimeMillis()), true)
            message = positionText(ctx, updated)
        }
    }

    // Bind the camera (again when permissions change)
    LaunchedEffect(act.permTick, front) {
        if (!act.hasPermission(Manifest.permission.CAMERA)) {
            message = ctx.getString(R.string.perm_camera)
            return@LaunchedEffect
        }
        val future = ProcessCameraProvider.getInstance(ctx)
        future.addListener({
            try {
                val provider = future.get()
                hasFront = try {
                    provider.hasCamera(CameraSelector.DEFAULT_FRONT_CAMERA)
                } catch (e: Exception) {
                    false
                }
                if (front && !hasFront) {
                    front = false
                    act.settings.frontCamera = false
                }
                val selector = if (front) CameraSelector.DEFAULT_FRONT_CAMERA else CameraSelector.DEFAULT_BACK_CAMERA
                previewView.scaleX = if (front) -1f else 1f
                val preview = Preview.Builder().build()
                preview.setSurfaceProvider(previewView.surfaceProvider)
                provider.unbindAll()
                val cam = try {
                    provider.bindToLifecycle(act, selector, preview, imageCapture, videoCapture)
                        .also { videoAvailable = true }
                } catch (e: Exception) {
                    // some older phones cannot run photo + video together: photos keep working
                    provider.unbindAll()
                    videoAvailable = false
                    provider.bindToLifecycle(act, selector, preview, imageCapture)
                }
                camera = cam
                cam.cameraControl.setZoomRatio(1f)   // always starts at 1×; then it stays as set between shots
                hasFlash = cam.cameraInfo.hasFlashUnit()
                if (!front && torchOn && hasFlash) cam.cameraControl.enableTorch(true)
                applyFlash(imageCapture)
                if (message == ctx.getString(R.string.perm_camera)) message = null
            } catch (e: Exception) {
                message = ctx.getString(R.string.err_camera, e.message ?: "")
            }
        }, ContextCompat.getMainExecutor(ctx))
        act.location.start()
    }

    // Keep the zoom slider and the torch button in sync with the camera
    DisposableEffect(camera) {
        val zs = camera?.cameraInfo?.zoomState
        val zObs = Observer<ZoomState> {
            zoom = it.zoomRatio
            zMin = it.minZoomRatio
            zMax = it.maxZoomRatio
        }
        zs?.observe(act, zObs)
        val ts = camera?.cameraInfo?.torchState
        val tObs = Observer<Int> { torchOn = it == TorchState.ON }
        ts?.observe(act, tObs)
        onDispose {
            zs?.removeObserver(zObs)
            ts?.removeObserver(tObs)
        }
    }

    // Tap-to-focus ring disappears after a moment
    LaunchedEffect(focusTick) {
        if (focusTick > 0) {
            delay(1500)
            focusPoint = null
        }
    }

    // Spirit level: sensor on only while the level is shown and the app is in front
    DisposableEffect(levelOn, resumed) {
        if (levelOn && resumed) level.start { reading = it }
        onDispose { level.stop() }
    }

    // A short vibration when the level enters the tolerance; again only after leaving it clearly
    var levelArmed by remember { mutableStateOf(true) }
    LaunchedEffect(reading?.deviation, levelOn) {
        val d = reading?.deviation ?: return@LaunchedEffect
        if (!levelOn) return@LaunchedEffect
        if (d <= LEVEL_OK && levelArmed) {
            levelArmed = false
            if (levelHaptic) haptic()
        } else if (d > LEVEL_OK + 0.3) {
            levelArmed = true
        }
    }

    // LIGHT (front camera): full brightness and dark status bar icons on the white header
    val lightActive = front && lightOn
    DisposableEffect(lightActive) {
        val t = android.graphics.Color.TRANSPARENT
        if (lightActive) {
            act.window.attributes = act.window.attributes.apply { screenBrightness = 1f }
            act.enableEdgeToEdge(statusBarStyle = SystemBarStyle.light(t, t), navigationBarStyle = SystemBarStyle.light(t, t))
        }
        onDispose {
            if (lightActive) {
                act.window.attributes = act.window.attributes.apply {
                    screenBrightness = WindowManager.LayoutParams.BRIGHTNESS_OVERRIDE_NONE
                }
                act.enableEdgeToEdge(statusBarStyle = SystemBarStyle.dark(t), navigationBarStyle = SystemBarStyle.dark(t))
            }
        }
    }

    // Screen on, volume-key shutter, photo orientation, pause handling
    DisposableEffect(Unit) {
        act.window.addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
        act.onShutter = { shutterPress() }
        val orientation = object : OrientationEventListener(ctx) {
            override fun onOrientationChanged(o: Int) {
                if (o == ORIENTATION_UNKNOWN) return
                imageCapture.targetRotation = when (o) {
                    in 45..134 -> Surface.ROTATION_270
                    in 135..224 -> Surface.ROTATION_180
                    in 225..314 -> Surface.ROTATION_90
                    else -> Surface.ROTATION_0
                }
            }
        }
        orientation.enable()
        val lifecycleObs = LifecycleEventObserver { _, event ->
            if (event == Lifecycle.Event.ON_RESUME) resumed = true
            if (event == Lifecycle.Event.ON_PAUSE) {
                resumed = false
                cancelTimer()       // call or another app during the countdown: no photo
                recording?.stop()   // a call or another app: the video recorded so far is kept
                commitDictation()   // ... and so is the partial text
                act.repo.flush()
            }
        }
        act.lifecycle.addObserver(lifecycleObs)
        onDispose {
            act.window.clearFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
            act.onShutter = null
            cancelTimer()
            recording?.stop()
            orientation.disable()
            act.lifecycle.removeObserver(lifecycleObs)
            commitDictation()
            act.location.stop()
            try {
                ProcessCameraProvider.getInstance(ctx).get().unbindAll()
            } catch (e: Exception) {
            }
        }
    }

    LaunchedEffect(recording) {
        while (recording != null) {
            recElapsed = System.currentTimeMillis() - recStart
            delay(500)
        }
    }

    val shown = currentId?.let { id -> survey.items.firstOrNull { it.id == id } }
    val overlay = Color.Black.copy(alpha = 0.55f)
    val prefHand = act.settings.hand
    val hand = survey.hand ?: prefHand
    val left = hand == "L"
    val light = lightActive   // white frame: dark, opaque controls
    val headerText = if (light) BrandNavy else Color.White
    val handColor = when {
        hand != prefHand -> if (light) RoomOnLight else BrandYellow   // exception for this survey
        else -> headerText
    }
    val pillBg = if (light) SolidDark else overlay
    val countingDown = timerLeft != null

    fun switchCamera() {
        if (busy || recording != null || countingDown) return
        settle()
        if (torchOn) camera?.cameraControl?.enableTorch(false)
        torchOn = false
        val f = !front
        front = f
        act.settings.frontCamera = f
        if (!f) lightOn = false
        camera = null
    }

    Box(Modifier.fillMaxSize().background(Color.Black)) {
        AndroidView(factory = { previewView }, modifier = Modifier.fillMaxSize())

        // rule-of-thirds grid (Settings)
        if (gridOn) Canvas(Modifier.fillMaxSize()) {
            val c = Color.White.copy(alpha = 0.35f)
            val w = 1.dp.toPx()
            for (i in 1..2) {
                drawLine(c, Offset(size.width * i / 3f, 0f), Offset(size.width * i / 3f, size.height), w)
                drawLine(c, Offset(0f, size.height * i / 3f), Offset(size.width, size.height * i / 3f), w)
            }
        }

        // spirit level
        val r = reading
        if (levelOn && r != null) LevelOverlay(r, Modifier.fillMaxSize())

        // focus ring where the user tapped
        focusPoint?.let { p ->
            val rr = with(density) { 38.dp.toPx() }
            Canvas(
                Modifier
                    .offset { IntOffset((p.x - rr).roundToInt(), (p.y - rr).roundToInt()) }
                    .size(76.dp)
            ) {
                drawCircle(BrandYellow, radius = size.minDimension / 2 - 2.dp.toPx(), style = Stroke(2.dp.toPx()))
            }
        }

        // self-timer countdown
        timerLeft?.let { t ->
            Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                Surface(shape = CircleShape, color = Color.Black.copy(alpha = 0.6f), modifier = Modifier.size(150.dp)) {
                    Box(contentAlignment = Alignment.Center) {
                        Text(t.toString(), color = BrandYellow, fontSize = 88.sp, fontWeight = FontWeight.Bold)
                    }
                }
            }
        }

        Column(Modifier.fillMaxSize()) {
            // Header (white with dark text when LIGHT is on)
            Surface(color = if (light) Color.White else overlay, contentColor = headerText) {
                Column(Modifier.fillMaxWidth().statusBarsPadding().padding(horizontal = 12.dp, vertical = 6.dp)) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Text(
                            survey.title, style = MaterialTheme.typography.titleMedium, maxLines = 1,
                            overflow = TextOverflow.Ellipsis, modifier = Modifier.weight(1f)
                        )
                        // hand: mirrors the controls; white = as in Settings, yellow = changed for this survey
                        Row(
                            Modifier
                                .height(40.dp)
                                .border(2.dp, handColor, RoundedCornerShape(20.dp))
                                .clickable {
                                    update(surveyNow().copy(hand = if (left) "R" else "L", updatedMs = System.currentTimeMillis()), true)
                                }
                                .padding(horizontal = 12.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(6.dp)
                        ) {
                            Text("⇄", color = handColor, fontSize = 16.sp)
                            Text(if (left) "L" else "R", color = handColor, fontWeight = FontWeight.Bold, fontSize = 18.sp)
                        }
                    }
                    Text(
                        ctx.resources.getQuantityString(R.plurals.photos_count, survey.photoCount(), survey.photoCount()) +
                            (survey.items.count { it.type == ItemType.VIDEO }.let { if (it > 0) " · " + ctx.resources.getQuantityString(R.plurals.videos_count, it, it) else "" }) +
                            (survey.noteCount().let { if (it > 0) " · " + ctx.resources.getQuantityString(R.plurals.notes_count, it, it) else "" }) +
                            " · " + positionText(ctx, survey),
                        style = MaterialTheme.typography.bodySmall
                    )
                    Text(
                        stringResource(R.string.room_current, SurveyOps.roomName(survey, survey.currentRoom) ?: stringResource(R.string.room_none)),
                        style = MaterialTheme.typography.bodyMedium,
                        color = if (light) RoomOnLight else BrandYellow,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                    Row(Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                        val tc = ButtonDefaults.textButtonColors(contentColor = headerText)
                        TextButton(onClick = { settle(); showRoom = true }, colors = tc) { Text(stringResource(R.string.new_room)) }
                        TextButton(onClick = { addPosition() }, enabled = !posBusy, colors = tc) { Text(stringResource(R.string.position)) }
                        TextButton(onClick = { settle(); act.repo.flush(); onItems() }, colors = tc) { Text(stringResource(R.string.items)) }
                        TextButton(onClick = { settle(); onClose() }, colors = tc) { Text(stringResource(R.string.close)) }
                    }
                }
            }

            // Middle: white frame with LIGHT; flash, camera and level on the far side, torch / light under the thumb
            Box(Modifier.fillMaxWidth().weight(1f)) {
                if (light) Canvas(Modifier.fillMaxSize()) {
                    val side = size.width / 6f
                    val top = 40.dp.toPx()
                    drawRect(Color.White, Offset.Zero, androidx.compose.ui.geometry.Size(size.width, top))
                    drawRect(Color.White, Offset(0f, top), androidx.compose.ui.geometry.Size(side, size.height - top))
                    drawRect(Color.White, Offset(size.width - side, top), androidx.compose.ui.geometry.Size(side, size.height - top))
                }
                Column(
                    Modifier.align(if (left) Alignment.TopEnd else Alignment.TopStart).padding(12.dp),
                    verticalArrangement = Arrangement.spacedBy(14.dp),
                    horizontalAlignment = Alignment.CenterHorizontally
                ) {
                    if (front) {
                        RoundTool(
                            size = 52, on = frontFlash, accent = false, solid = light,
                            label = if (frontFlash) "ON" else "OFF",
                            contentDescription = stringResource(R.string.flash),
                            modifier = Modifier,
                            onClick = {
                                frontFlash = !frontFlash
                                act.settings.frontFlash = frontFlash
                                applyFlash(imageCapture)
                            }
                        ) { color -> BoltIcon(color, crossed = !frontFlash) }
                    } else if (hasFlash) {
                        RoundTool(
                            size = 52, on = flashMode == 2, accent = flashMode == 1, solid = light,
                            label = when (flashMode) { 0 -> "OFF"; 2 -> "ON"; else -> "AUTO" },
                            contentDescription = stringResource(R.string.flash),
                            modifier = Modifier,
                            onClick = {
                                val m = (flashMode + 1) % 3
                                flashMode = m
                                act.settings.flashMode = m
                                applyFlash(imageCapture)
                            }
                        ) { color -> BoltIcon(color, crossed = flashMode == 0) }
                    }
                    if (hasFront) RoundTool(
                        size = 52, on = front, accent = false, solid = light,
                        label = stringResource(if (front) R.string.front else R.string.rear),
                        contentDescription = stringResource(R.string.camera_switch),
                        modifier = Modifier,
                        onClick = { switchCamera() }
                    ) { color -> FlipIcon(color) }
                    RoundTool(
                        size = 52, on = levelOn, accent = false, solid = light,
                        label = stringResource(R.string.level),
                        contentDescription = stringResource(R.string.level),
                        modifier = Modifier,
                        onClick = {
                            if (!level.available) {
                                message = ctx.getString(R.string.level_unavailable)
                            } else {
                                levelOn = !levelOn
                                if (!levelOn) reading = null
                            }
                        }
                    ) { color -> LevelIcon(color) }
                }
                if (front) {
                    RoundTool(
                        size = 58, on = lightOn, accent = false, solid = light,
                        label = stringResource(R.string.light),
                        contentDescription = stringResource(R.string.light),
                        modifier = Modifier.align(if (left) Alignment.TopStart else Alignment.TopEnd).padding(12.dp),
                        onClick = { lightOn = !lightOn }
                    ) { color -> PhoneLightIcon(color) }
                } else if (hasFlash) {
                    RoundTool(
                        size = 58, on = torchOn, accent = false, solid = light,
                        label = stringResource(R.string.torch),
                        contentDescription = stringResource(R.string.torch),
                        modifier = Modifier.align(if (left) Alignment.TopStart else Alignment.TopEnd).padding(12.dp),
                        onClick = {
                            val on = !torchOn
                            torchOn = on
                            camera?.cameraControl?.enableTorch(on)
                        }
                    ) { color -> TorchIcon(color) }
                }
            }

            Column(
                Modifier
                    .fillMaxWidth()
                    .background(if (light) Color.White else Color.Transparent)
                    .navigationBarsPadding()
                    .imePadding()
                    .padding(12.dp),
                verticalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                message?.let {
                    Surface(color = pillBg, contentColor = Color.White, shape = RoundedCornerShape(8.dp)) {
                        Text(it, Modifier.padding(8.dp), style = MaterialTheme.typography.bodyMedium)
                    }
                }

                // Caption panel: Dictate / Type / Next (photos, videos and notes)
                if (panelOpen && shown != null) {
                    Surface(
                        shape = RoundedCornerShape(16.dp),
                        color = MaterialTheme.colorScheme.surface,
                        contentColor = MaterialTheme.colorScheme.onSurface,
                        border = if (light) androidx.compose.foundation.BorderStroke(1.dp, Color(0xFFBBBBBB)) else null
                    ) {
                        Column(Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                            Row(verticalAlignment = Alignment.CenterVertically) {
                                Text(
                                    stringResource(
                                        when {
                                            shown.isNote -> R.string.note_for
                                            shown.isVideo -> R.string.video_title_for
                                            else -> R.string.caption_for
                                        },
                                        shown.label() + (if (shown.imported) " imp" else "")
                                    ),
                                    style = MaterialTheme.typography.labelLarge,
                                    modifier = Modifier.weight(1f)
                                )
                                if (!shown.isNote) TextButton(onClick = {
                                    commitDictation()
                                    act.repo.flush()
                                    val it0 = surveyNow().items.firstOrNull { it.id == shown.id } ?: shown
                                    val text = it0.label() + (if (it0.caption.isNotBlank()) " – " + it0.caption else "") + "\n" + survey.title
                                    val f = ImagePrep.source(dir, it0)
                                    Sharing.share(ctx, listOf(f), Importer.mimeOf(f), text, survey.title, ctx.getString(R.string.share))
                                }) { Text(stringResource(R.string.share)) }
                            }
                            OutlinedTextField(
                                value = if (listening) dictBase + partial else shown.caption,
                                onValueChange = { if (!listening) setCaption(shown.id, it, false) },
                                readOnly = listening,
                                placeholder = {
                                    Text(
                                        stringResource(
                                            when {
                                                shown.isNote -> R.string.note_hint
                                                shown.isVideo -> R.string.video_title_hint
                                                else -> R.string.caption_hint
                                            }
                                        )
                                    )
                                },
                                minLines = 2,
                                maxLines = 4,
                                modifier = Modifier.fillMaxWidth().focusRequester(captionFocus)
                            )
                            shown.level?.let { lv ->
                                Row(verticalAlignment = Alignment.CenterVertically) {
                                    Text(
                                        stringResource(R.string.level_line, lv.text()),
                                        style = MaterialTheme.typography.bodyMedium,
                                        modifier = Modifier.weight(1f)
                                    )
                                    TextButton(onClick = {
                                        val s = surveyNow()
                                        update(s.copy(items = s.items.map { if (it.id == shown.id) it.copy(level = null) else it }, updatedMs = System.currentTimeMillis()), true)
                                    }) { Text("×", fontSize = 20.sp) }
                                }
                            }
                            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                val btn = Modifier.weight(1f).height(64.dp)
                                DictateButton(
                                    listening = listening,
                                    onClick = { if (listening) act.dictation.stop() else startDictation() },
                                    modifier = btn
                                )
                                OutlinedButton(onClick = {
                                    commitDictation()
                                    captionFocus.requestFocus()
                                    keyboard?.show()
                                }, modifier = btn) { Text(stringResource(R.string.write)) }
                                OutlinedButton(onClick = {
                                    settle()
                                    focusManager.clearFocus()
                                    keyboard?.hide()
                                    panelOpen = false
                                    message = null
                                }, modifier = btn) { Text(stringResource(R.string.proceed)) }
                            }
                        }
                    }
                }

                // Zoom: quick keys for the known zooms of this phone (wide, 1×, 2×, 3×) + slider
                // on a non-linear scale: min … 3× on the first 65%, digital zoom on the rest
                val presets = zoomPresets(zMin, zMax)
                fun setZoom(r: Float) {
                    val v = r.coerceIn(zMin, zMax)
                    zoom = v
                    camera?.cameraControl?.setZoomRatio(v)
                }
                if (presets.size >= 2) Row(
                    Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(10.dp, Alignment.CenterHorizontally)
                ) {
                    presets.forEach { z ->
                        val on = abs(zoom - z) < 0.05f
                        Surface(
                            onClick = { setZoom(z) },
                            shape = RoundedCornerShape(16.dp),
                            color = if (on) BrandYellow else pillBg,
                            contentColor = if (on) BrandNavy else Color.White,
                            border = if (on) null else androidx.compose.foundation.BorderStroke(1.dp, Color.White.copy(alpha = 0.5f)),
                            modifier = Modifier.height(32.dp).widthIn(min = 48.dp)
                        ) {
                            Box(contentAlignment = Alignment.Center, modifier = Modifier.padding(horizontal = 8.dp)) {
                                Text(zoomText(z), fontWeight = FontWeight.Bold, fontSize = 13.sp)
                            }
                        }
                    }
                }
                Row(
                    Modifier
                        .fillMaxWidth()
                        .background(if (light) SolidDark else Color.Transparent, RoundedCornerShape(24.dp))
                        .padding(horizontal = if (light) 12.dp else 0.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text(stringResource(R.string.zoom), color = Color.White, modifier = Modifier.padding(end = 8.dp))
                    Slider(
                        value = zoomToBar(zoom, zMin, zMax),
                        onValueChange = { setZoom(barToZoom(it, zMin, zMax)) },
                        onValueChangeFinished = {
                            // released close to a quick key: snaps to it
                            val p = zoomToBar(zoom, zMin, zMax)
                            presets.firstOrNull { abs(zoomToBar(it, zMin, zMax) - p) < 0.025f }?.let { setZoom(it) }
                        },
                        modifier = Modifier.weight(1f)
                    )
                    Text(zoomText(zoom), color = Color.White, modifier = Modifier.padding(start = 8.dp).widthIn(min = 40.dp))
                }

                if (recording != null) {
                    val sec = recElapsed / 1000
                    Text(
                        "● REC " + String.format(Locale.US, "%02d:%02d", sec / 60, sec % 60),
                        color = Color(0xFFFF5252), fontWeight = FontWeight.Bold,
                        modifier = Modifier.align(Alignment.CenterHorizontally)
                    )
                }

                // Import (calm) on the far side, HQ (in a hurry) under the thumb
                val importPill: @Composable () -> Unit = {
                    Pill(
                        bg = pillBg,
                        border = Color.White.copy(alpha = 0.6f),
                        onClick = {
                            if (!busy && recording == null && !countingDown) {
                                settle()
                                picker.launch(PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageAndVideo))
                            }
                        }
                    ) { Text(stringResource(R.string.import_gallery), color = Color.White) }
                }
                val hqPill: @Composable () -> Unit = {
                    Pill(
                        bg = pillBg,
                        border = if (hqNext) BrandYellow else Color.White.copy(alpha = 0.6f),
                        onClick = { hqNext = !hqNext }
                    ) {
                        Switch(
                            checked = hqNext,
                            onCheckedChange = { hqNext = it },
                            colors = SwitchDefaults.colors(checkedTrackColor = BrandYellow, checkedThumbColor = BrandNavy),
                            modifier = Modifier.padding(end = 6.dp)
                        )
                        Text("HQ", color = if (hqNext) BrandYellow else Color.White, fontWeight = FontWeight.Bold, fontSize = 16.sp)
                    }
                }
                Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                    if (left) hqPill() else importPill()
                    Spacer(Modifier.weight(1f))
                    if (left) importPill() else hqPill()
                }

                // VIDEO – SHOOT – NOTE (mirrored for the left hand); both volume keys shoot, long press on SHOOT = self-timer
                val videoBtn: @Composable () -> Unit = {
                    Button(
                        onClick = { toggleVideo() },
                        enabled = !busy && !countingDown,
                        shape = CircleShape,
                        contentPadding = PaddingValues(0.dp),
                        colors = ButtonDefaults.buttonColors(
                            containerColor = if (recording != null) Color(0xFFD32F2F) else Color.White,
                            contentColor = if (recording != null) Color.White else Color(0xFFD32F2F)
                        ),
                        modifier = Modifier
                            .size(74.dp)
                            .border(if (light) 2.dp else 0.dp, if (light) Color(0xFF8A8F96) else Color.Transparent, CircleShape)
                    ) { Text(stringResource(if (recording != null) R.string.stop else R.string.video), fontWeight = FontWeight.Bold) }
                }
                val noteBtn: @Composable () -> Unit = {
                    Button(
                        onClick = { addNote() },
                        enabled = !busy && recording == null && !countingDown,
                        shape = CircleShape,
                        contentPadding = PaddingValues(0.dp),
                        colors = ButtonDefaults.buttonColors(containerColor = NoteBlue, contentColor = BrandNavy),
                        modifier = Modifier.size(74.dp)
                    ) { Text(stringResource(R.string.note), fontWeight = FontWeight.Bold) }
                }
                Row(
                    Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceEvenly,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    if (left) noteBtn() else videoBtn()
                    val shootEnabled = !busy && recording == null
                    Surface(
                        shape = CircleShape,
                        color = BrandYellow,
                        contentColor = BrandNavy,
                        modifier = Modifier
                            .size(100.dp)
                            .alpha(if (shootEnabled) 1f else 0.5f)
                            .border(4.dp, if (light) Color(0xFF8A8F96) else Color.White, CircleShape)
                            .combinedClickable(
                                enabled = shootEnabled,
                                onClick = { shutterPress() },
                                onLongClick = { startTimer() }
                            )
                    ) {
                        Box(contentAlignment = Alignment.Center) {
                            Text(stringResource(R.string.shoot), fontWeight = FontWeight.Bold, fontSize = 16.sp)
                        }
                    }
                    if (left) videoBtn() else noteBtn()
                }
            }
        }
    }

    if (showRoom) {
        RoomDialog(
            act = act,
            survey = survey,
            title = stringResource(R.string.room),
            currentId = survey.currentRoom,
            onPick = { id ->
                update(SurveyOps.setCurrentRoom(surveyNow(), id), true)
                showRoom = false
            },
            onCreate = { name ->
                update(SurveyOps.addRoom(surveyNow(), name), true)
                showRoom = false
            },
            onDismiss = { showRoom = false }
        )
    }
}

/** Round camera tool: dark when off, yellow text when "auto", all yellow when on. */
@Composable
private fun RoundTool(
    size: Int,
    on: Boolean,
    accent: Boolean,
    solid: Boolean = false,
    label: String,
    contentDescription: String,
    modifier: Modifier,
    onClick: () -> Unit,
    icon: @Composable (Color) -> Unit
) {
    val bg = when {
        on -> BrandYellow
        solid -> SolidDark
        else -> Color.Black.copy(alpha = 0.55f)
    }
    val fg = when {
        on -> BrandNavy
        accent -> BrandYellow
        else -> Color.White
    }
    Surface(
        onClick = onClick,
        shape = CircleShape,
        color = bg,
        contentColor = fg,
        modifier = modifier.size(size.dp).semanticsLabel(contentDescription + " " + label)
    ) {
        Column(horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.Center) {
            icon(fg)
            Text(label, color = fg, fontSize = if (label.length > 6) 8.sp else 10.sp, fontWeight = FontWeight.Bold, maxLines = 1)
        }
    }
}

@Composable
private fun Pill(bg: Color, border: Color, onClick: () -> Unit, content: @Composable () -> Unit) {
    Row(
        Modifier
            .height(48.dp)
            .background(bg, RoundedCornerShape(24.dp))
            .border(1.dp, border, RoundedCornerShape(24.dp))
            .clickable(onClick = onClick)
            .padding(horizontal = 14.dp),
        verticalAlignment = Alignment.CenterVertically
    ) { content() }
}

@Composable
private fun BoltIcon(color: Color, crossed: Boolean) {
    Canvas(Modifier.size(22.dp)) {
        val u = size.width / 24f
        val p = Path().apply {
            moveTo(13 * u, 2 * u); lineTo(4 * u, 14 * u); lineTo(11 * u, 14 * u)
            lineTo(10 * u, 22 * u); lineTo(19 * u, 10 * u); lineTo(12 * u, 10 * u); close()
        }
        drawPath(p, color, style = Stroke(2 * u, join = StrokeJoin.Round))
        if (crossed) drawLine(color, Offset(3 * u, 3 * u), Offset(21 * u, 21 * u), 2.2f * u, StrokeCap.Round)
    }
}

@Composable
private fun TorchIcon(color: Color) {
    Canvas(Modifier.size(24.dp)) {
        val u = size.width / 24f
        val p = Path().apply {
            moveTo(7 * u, 2 * u); lineTo(17 * u, 2 * u); lineTo(17 * u, 7 * u); lineTo(15 * u, 10 * u)
            lineTo(15 * u, 22 * u); lineTo(9 * u, 22 * u); lineTo(9 * u, 10 * u); lineTo(7 * u, 7 * u); close()
        }
        drawPath(p, color, style = Stroke(2 * u, join = StrokeJoin.Round))
        drawLine(color, Offset(12 * u, 13 * u), Offset(12 * u, 16 * u), 2 * u, StrokeCap.Round)
    }
}

/** Accessibility label for the round tools (icon + short word). */
private fun Modifier.semanticsLabel(text: String): Modifier = this.semantics { contentDescription = text }

/** Front / rear camera. */
@Composable
private fun FlipIcon(color: Color) {
    Canvas(Modifier.size(22.dp)) {
        val u = size.width / 24f
        val body = Path().apply {
            moveTo(4 * u, 8 * u); lineTo(7 * u, 8 * u); lineTo(9 * u, 5 * u); lineTo(15 * u, 5 * u)
            lineTo(17 * u, 8 * u); lineTo(20 * u, 8 * u); lineTo(20 * u, 19 * u); lineTo(4 * u, 19 * u); close()
        }
        drawPath(body, color, style = Stroke(2 * u, join = StrokeJoin.Round))
        drawArc(color, 200f, 120f, false, Offset(9 * u, 10 * u), androidx.compose.ui.geometry.Size(6 * u, 6 * u), style = Stroke(1.8f * u, cap = StrokeCap.Round))
        drawArc(color, 20f, 120f, false, Offset(9 * u, 10 * u), androidx.compose.ui.geometry.Size(6 * u, 6 * u), style = Stroke(1.8f * u, cap = StrokeCap.Round))
    }
}

/** Spirit level. */
@Composable
private fun LevelIcon(color: Color) {
    Canvas(Modifier.size(22.dp)) {
        val u = size.width / 24f
        drawRoundRect(
            color, Offset(2 * u, 8 * u), androidx.compose.ui.geometry.Size(20 * u, 8 * u),
            androidx.compose.ui.geometry.CornerRadius(2 * u), style = Stroke(2 * u)
        )
        drawCircle(color, 2 * u, Offset(12 * u, 12 * u), style = Stroke(2 * u))
        drawLine(color, Offset(8 * u, 8 * u), Offset(8 * u, 16 * u), 2 * u)
        drawLine(color, Offset(16 * u, 8 * u), Offset(16 * u, 16 * u), 2 * u)
    }
}

/** Screen light (front camera). */
@Composable
private fun PhoneLightIcon(color: Color) {
    Canvas(Modifier.size(24.dp)) {
        val u = size.width / 24f
        drawRoundRect(
            color, Offset(6 * u, 2 * u), androidx.compose.ui.geometry.Size(12 * u, 20 * u),
            androidx.compose.ui.geometry.CornerRadius(2 * u), style = Stroke(2 * u)
        )
        drawRoundRect(
            color, Offset(8.5f * u, 5 * u), androidx.compose.ui.geometry.Size(7 * u, 12 * u),
            androidx.compose.ui.geometry.CornerRadius(1 * u), style = Stroke(2 * u)
        )
    }
}

/** Spirit level tolerances: green up to 0.5°, orange up to 2°, red beyond. */
const val LEVEL_OK = 0.5
const val LEVEL_NEAR = 2.0

fun levelColor(deviation: Double): Color = when {
    deviation <= LEVEL_OK -> Color(0xFF34C759)
    deviation <= LEVEL_NEAR -> Color(0xFFFF8A00)
    else -> Color(0xFFFF3B30)
}

/**
 * Spirit level over the preview (never in the photo).
 * Upright / long side: horizon line kept level with the real horizon, fixed reference ticks, angle.
 * Flat: circle with crosshair, tolerance ring and bubble (full scale 5°).
 */
@Composable
private fun LevelOverlay(r: LevelReading, modifier: Modifier) {
    val col = levelColor(r.deviation)
    val ok = r.deviation <= LEVEL_OK
    val label = r.toLevel().text() + if (ok) " · " + stringResource(if (r.isFlat) R.string.level_in_bubble else R.string.level_straight) else ""
    Box(modifier) {
        if (r.isFlat) {
            Canvas(Modifier.align(Alignment.Center).size(200.dp)) {
                val rad = size.minDimension / 2f
                val c = center
                val sw = 2.dp.toPx()
                drawCircle(Color.Black.copy(alpha = 0.25f), rad, c)
                drawCircle(Color.White, rad - sw / 2, c, style = Stroke(sw))
                drawLine(Color.White.copy(alpha = 0.8f), Offset(c.x - rad, c.y), Offset(c.x + rad, c.y), 1.dp.toPx())
                drawLine(Color.White.copy(alpha = 0.8f), Offset(c.x, c.y - rad), Offset(c.x, c.y + rad), 1.dp.toPx())
                // tolerance ring (0.5° on a 5° scale)
                drawCircle(
                    Color.White, rad * (LEVEL_OK / 5.0).toFloat() + 14.dp.toPx(), c,
                    style = Stroke(1.5f.dp.toPx(), pathEffect = androidx.compose.ui.graphics.PathEffect.dashPathEffect(floatArrayOf(8f, 6f)))
                )
                val bubble = 14.dp.toPx()
                var dx = (r.x / 5.0).toFloat() * rad
                var dy = (-r.y / 5.0).toFloat() * rad   // top side higher: bubble goes up
                val len = kotlin.math.sqrt(dx * dx + dy * dy)
                val max = rad - bubble - sw
                if (len > max) {
                    dx = dx / len * max; dy = dy / len * max
                }
                drawCircle(col.copy(alpha = 0.85f), bubble, Offset(c.x + dx, c.y + dy))
                drawCircle(Color.White, bubble, Offset(c.x + dx, c.y + dy), style = Stroke(sw))
            }
            Surface(
                color = Color.Black.copy(alpha = 0.6f), shape = RoundedCornerShape(8.dp),
                modifier = Modifier.align(Alignment.Center).offset(y = 126.dp)
            ) {
                Text(label, color = col, fontWeight = FontWeight.Bold, fontSize = 18.sp, modifier = Modifier.padding(horizontal = 10.dp, vertical = 4.dp))
            }
        } else {
            val quarterDeg = r.quarter * 90f
            Canvas(Modifier.fillMaxSize()) {
                val c = center
                val long = size.width + size.height
                val sw = 3.dp.toPx()
                // fixed reference ticks: where the horizon is when the phone is straight
                rotate(-quarterDeg, c) {
                    val tick = 28.dp.toPx()
                    val half = if (r.quarter % 2 == 0) size.width / 2f else size.height / 2f
                    drawLine(Color.White, Offset(c.x - half, c.y), Offset(c.x - half + tick, c.y), sw, StrokeCap.Round)
                    drawLine(Color.White, Offset(c.x + half - tick, c.y), Offset(c.x + half, c.y), sw, StrokeCap.Round)
                }
                // horizon line: turns opposite to the phone, so it stays level with the real horizon
                rotate(-(quarterDeg + r.angle.toFloat()), c) {
                    drawLine(Color.Black.copy(alpha = 0.35f), Offset(c.x - long, c.y), Offset(c.x + long, c.y), sw + 2.dp.toPx())
                    drawLine(col, Offset(c.x - long, c.y), Offset(c.x + long, c.y), sw)
                }
            }
            // the angle is written upright for the way the phone is held
            Surface(
                color = Color.Black.copy(alpha = 0.6f), shape = RoundedCornerShape(8.dp),
                modifier = Modifier.align(Alignment.Center).rotate(-quarterDeg).offset(y = (-56).dp)
            ) {
                Text(label, color = col, fontWeight = FontWeight.Bold, fontSize = 22.sp, modifier = Modifier.padding(horizontal = 10.dp, vertical = 4.dp))
            }
        }
    }
}

/** Quick keys: the wide lens if the phone offers it, then 1×, 2×, 3× within its range. */
private fun zoomPresets(zMin: Float, zMax: Float): List<Float> = buildList {
    if (zMin < 0.95f) add(zMin)
    add(1f)
    if (zMax >= 2f) add(2f)
    if (zMax >= 3f) add(3f)
}.filter { it in zMin..zMax }

/** Largest known zoom (3× or less): up to here the first 65% of the bar, beyond it the digital zoom. */
private fun zoomKnownMax(zMin: Float, zMax: Float) = minOf(3f, zMax).coerceAtLeast(zMin)

private fun zoomSplit(zMin: Float, zMax: Float) = if (zMax > zoomKnownMax(zMin, zMax) + 0.01f) 0.65f else 1f

/** Zoom ratio → position on the bar (0..1), logarithmic in each part. */
private fun zoomToBar(r: Float, zMin: Float, zMax: Float): Float {
    if (zMax <= zMin + 0.001f) return 0f
    val km = zoomKnownMax(zMin, zMax)
    val split = zoomSplit(zMin, zMax)
    val z = r.coerceIn(zMin, zMax)
    return if (z <= km) {
        if (km <= zMin + 0.001f) 0f else split * (ln(z / zMin) / ln(km / zMin))
    } else {
        split + (1f - split) * (ln(z / km) / ln(zMax / km))
    }.coerceIn(0f, 1f)
}

/** Position on the bar (0..1) → zoom ratio. */
private fun barToZoom(p: Float, zMin: Float, zMax: Float): Float {
    if (zMax <= zMin + 0.001f) return zMin
    val km = zoomKnownMax(zMin, zMax)
    val split = zoomSplit(zMin, zMax)
    val v = p.coerceIn(0f, 1f)
    return if (v <= split) {
        zMin * exp(ln(km / zMin) * (v / split))
    } else {
        km * exp(ln(zMax / km) * ((v - split) / (1f - split)))
    }
}

/** "0,6×", "1×", "2,4×" (decimal separator of the app language). */
private fun zoomText(z: Float): String {
    val r = Math.round(z * 10f) / 10f
    return if (abs(r - Math.round(r)) < 0.01f) "${Math.round(r)}×" else String.format(Locale.getDefault(), "%.1f×", r)
}
