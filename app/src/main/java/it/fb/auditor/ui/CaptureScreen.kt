// FB Auditor (FBAu) - Free Basic Auditor
// Copyright (C) 2026 Filippo Barco
// SPDX-License-Identifier: GPL-3.0-or-later
package it.fb.auditor.ui

import android.Manifest
import android.annotation.SuppressLint
import android.os.Build
import android.speech.SpeechRecognizer
import android.view.HapticFeedbackConstants
import android.view.MotionEvent
import android.view.OrientationEventListener
import android.view.ScaleGestureDetector
import android.view.Surface
import android.view.WindowManager
import androidx.camera.core.Camera
import androidx.camera.core.CameraSelector
import androidx.camera.core.ImageCapture
import androidx.camera.core.ImageCaptureException
import androidx.camera.core.Preview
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
import androidx.compose.foundation.background
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.rememberScrollState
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
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Slider
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.platform.LocalSoftwareKeyboardController
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.core.content.ContextCompat
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.Observer
import it.fb.auditor.MainActivity
import it.fb.auditor.R
import it.fb.auditor.data.FileNames
import it.fb.auditor.data.Item
import it.fb.auditor.data.Survey
import it.fb.auditor.data.SurveyOps
import it.fb.auditor.device.toGeo
import it.fb.auditor.report.ImagePrep
import it.fb.auditor.report.Sharing
import it.fb.auditor.ui.theme.BrandNavy
import it.fb.auditor.ui.theme.BrandYellow
import java.io.File
import java.util.Locale
import java.util.UUID
import kotlinx.coroutines.delay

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
    val keyboard = LocalSoftwareKeyboardController.current
    val focusManager = LocalFocusManager.current
    val surveyNow by rememberUpdatedState(getSurvey)
    val update by rememberUpdatedState(onUpdate)
    val autoDict by rememberUpdatedState(autoDictation)

    var camera by remember { mutableStateOf<Camera?>(null) }
    val imageCapture = remember {
        ImageCapture.Builder().setCaptureMode(ImageCapture.CAPTURE_MODE_MINIMIZE_LATENCY).build()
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
    var zoom by remember { mutableFloatStateOf(0f) }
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

    // Camera preview with pinch-to-zoom
    val previewView = remember {
        PreviewView(ctx).apply {
            scaleType = PreviewView.ScaleType.FILL_CENTER
            val pinch = ScaleGestureDetector(ctx, object : ScaleGestureDetector.SimpleOnScaleGestureListener() {
                override fun onScale(detector: ScaleGestureDetector): Boolean {
                    val cam = camera ?: return true
                    val ratio = cam.cameraInfo.zoomState.value?.zoomRatio ?: 1f
                    cam.cameraControl.setZoomRatio(ratio * detector.scaleFactor)
                    return true
                }
            })
            setOnTouchListener { v, e ->
                pinch.onTouchEvent(e)
                if (e.action == MotionEvent.ACTION_UP) v.performClick()
                true
            }
        }
    }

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
        commitDictation()
        busy = true
        val ts = System.currentTimeMillis()
        val n = surveyNow().nextPhoto
        val name = FileNames.photo(ts, n)
        val media = act.repo.mediaDir(dir)
        val tmp = File(media, ".tmp_$name")
        val opts = ImageCapture.OutputFileOptions.Builder(tmp).build()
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
                    type = "foto",
                    number = n,
                    file = "media/$name",
                    room = s.currentRoom,
                    timeMs = ts,
                    gps = act.location.fresh(120_000)?.toGeo(),
                    order = (s.items.maxOfOrNull { it.order } ?: 0) + 1
                )
                // record saved to disk before the confirmation on screen
                update(s.copy(items = s.items + item, nextPhoto = maxOf(s.nextPhoto, n + 1), updatedMs = System.currentTimeMillis()), true)
                currentId = item.id
                panelOpen = true
                busy = false
                message = ctx.getString(R.string.saved_photo, item.label())
                view.performHapticFeedback(
                    if (Build.VERSION.SDK_INT >= 30) HapticFeedbackConstants.CONFIRM else HapticFeedbackConstants.VIRTUAL_KEY
                )
                if (autoDict) startDictation()
            }

            override fun onError(exception: ImageCaptureException) {
                busy = false
                tmp.delete()
                message = ctx.getString(R.string.err_photo, exception.message ?: "")
            }
        })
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
        commitDictation()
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
                        type = "video",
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
                    view.performHapticFeedback(
                        if (Build.VERSION.SDK_INT >= 30) HapticFeedbackConstants.CONFIRM else HapticFeedbackConstants.VIRTUAL_KEY
                    )
                } else {
                    tmp.delete()
                    message = ctx.getString(R.string.err_video, event.error)
                }
            }
        }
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
    LaunchedEffect(act.permTick) {
        if (!act.hasPermission(Manifest.permission.CAMERA)) {
            message = ctx.getString(R.string.perm_camera)
            return@LaunchedEffect
        }
        val future = ProcessCameraProvider.getInstance(ctx)
        future.addListener({
            try {
                val provider = future.get()
                val preview = Preview.Builder().build()
                preview.setSurfaceProvider(previewView.surfaceProvider)
                provider.unbindAll()
                camera = try {
                    provider.bindToLifecycle(act, CameraSelector.DEFAULT_BACK_CAMERA, preview, imageCapture, videoCapture)
                        .also { videoAvailable = true }
                } catch (e: Exception) {
                    // some older phones cannot run photo + video together: photos keep working
                    provider.unbindAll()
                    videoAvailable = false
                    provider.bindToLifecycle(act, CameraSelector.DEFAULT_BACK_CAMERA, preview, imageCapture)
                }
                if (message == ctx.getString(R.string.perm_camera)) message = null
            } catch (e: Exception) {
                message = ctx.getString(R.string.err_camera, e.message ?: "")
            }
        }, ContextCompat.getMainExecutor(ctx))
        act.location.start()
    }

    // Keep the zoom slider in sync with pinch gestures
    DisposableEffect(camera) {
        val live = camera?.cameraInfo?.zoomState
        val obs = Observer<ZoomState> { zoom = it.linearZoom }
        live?.observe(act, obs)
        onDispose { live?.removeObserver(obs) }
    }

    // Screen on, volume-key shutter, photo orientation, pause handling
    DisposableEffect(Unit) {
        act.window.addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
        act.onShutter = { takePhoto() }
        act.onVideoKey = { toggleVideo() }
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
            if (event == Lifecycle.Event.ON_PAUSE) {
                recording?.stop()   // a call or another app: the video recorded so far is kept
                commitDictation()   // ... and so is the partial text
                act.repo.flush()
            }
        }
        act.lifecycle.addObserver(lifecycleObs)
        onDispose {
            act.window.clearFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
            act.onShutter = null
            act.onVideoKey = null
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

    Box(Modifier.fillMaxSize().background(Color.Black)) {
        AndroidView(factory = { previewView }, modifier = Modifier.fillMaxSize())

        Column(Modifier.fillMaxSize()) {
            // Header
            Surface(color = overlay, contentColor = Color.White) {
                Column(Modifier.fillMaxWidth().statusBarsPadding().padding(horizontal = 12.dp, vertical = 6.dp)) {
                    Text(survey.title, style = MaterialTheme.typography.titleMedium, maxLines = 1, overflow = TextOverflow.Ellipsis)
                    Text(
                        stringResource(R.string.photos_count, survey.photoCount()) +
                            (survey.items.count { it.type == "video" }.let { if (it > 0) " · " + ctx.getString(R.string.videos_count, it) else "" }) +
                            " · " + positionText(ctx, survey),
                        style = MaterialTheme.typography.bodySmall
                    )
                    Text(
                        stringResource(R.string.room_current, SurveyOps.roomName(survey, survey.currentRoom) ?: stringResource(R.string.room_none)),
                        style = MaterialTheme.typography.bodyMedium,
                        color = BrandYellow,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                    Row(Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                        val white = ButtonDefaults.textButtonColors(contentColor = Color.White)
                        TextButton(onClick = { commitDictation(); showRoom = true }, colors = white) { Text(stringResource(R.string.new_room)) }
                        TextButton(onClick = { addPosition() }, enabled = !posBusy, colors = white) { Text(stringResource(R.string.position)) }
                        TextButton(onClick = { commitDictation(); act.repo.flush(); onItems() }, colors = white) { Text(stringResource(R.string.items)) }
                        TextButton(onClick = { commitDictation(); onClose() }, colors = white) { Text(stringResource(R.string.close)) }
                    }
                }
            }

            Spacer(Modifier.weight(1f))

            Column(
                Modifier.fillMaxWidth().navigationBarsPadding().imePadding().padding(12.dp),
                verticalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                message?.let {
                    Surface(color = overlay, contentColor = Color.White, shape = RoundedCornerShape(8.dp)) {
                        Text(it, Modifier.padding(8.dp), style = MaterialTheme.typography.bodyMedium)
                    }
                }

                // Caption panel: Dictate / Type / Next
                if (panelOpen && shown != null) {
                    Surface(
                        shape = RoundedCornerShape(16.dp),
                        color = MaterialTheme.colorScheme.surface,
                        contentColor = MaterialTheme.colorScheme.onSurface
                    ) {
                        Column(Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                            Row(verticalAlignment = Alignment.CenterVertically) {
                                Text(
                                    stringResource(if (shown.type == "video") R.string.video_title_for else R.string.caption_for, shown.label()),
                                    style = MaterialTheme.typography.labelLarge,
                                    modifier = Modifier.weight(1f)
                                )
                                TextButton(onClick = {
                                    commitDictation()
                                    act.repo.flush()
                                    val it0 = surveyNow().items.firstOrNull { it.id == shown.id } ?: shown
                                    val text = it0.label() + (if (it0.caption.isNotBlank()) " – " + it0.caption else "") + "\n" + survey.title
                                    val mime = if (it0.type == "video") "video/mp4" else "image/jpeg"
                                    Sharing.share(ctx, listOf(ImagePrep.source(dir, it0)), mime, text, survey.title, ctx.getString(R.string.share))
                                }) { Text(stringResource(R.string.share)) }
                            }
                            OutlinedTextField(
                                value = if (listening) dictBase + partial else shown.caption,
                                onValueChange = { if (!listening) setCaption(shown.id, it, false) },
                                readOnly = listening,
                                placeholder = { Text(stringResource(if (shown.type == "video") R.string.video_title_hint else R.string.caption_hint)) },
                                minLines = 2,
                                maxLines = 4,
                                modifier = Modifier.fillMaxWidth().focusRequester(captionFocus)
                            )
                            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                val btn = Modifier.weight(1f).height(64.dp)
                                Button(
                                    onClick = { if (listening) act.dictation.stop() else startDictation() },
                                    modifier = btn
                                ) { Text(stringResource(if (listening) R.string.stop else R.string.dictate)) }
                                OutlinedButton(onClick = {
                                    commitDictation()
                                    captionFocus.requestFocus()
                                    keyboard?.show()
                                }, modifier = btn) { Text(stringResource(R.string.write)) }
                                OutlinedButton(onClick = {
                                    commitDictation()
                                    focusManager.clearFocus()
                                    keyboard?.hide()
                                    panelOpen = false
                                    message = null
                                }, modifier = btn) { Text(stringResource(R.string.proceed)) }
                            }
                        }
                    }
                }

                // Zoom
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text(stringResource(R.string.zoom), color = Color.White, modifier = Modifier.padding(end = 8.dp))
                    Slider(
                        value = zoom,
                        onValueChange = {
                            zoom = it
                            camera?.cameraControl?.setLinearZoom(it)
                        },
                        modifier = Modifier.weight(1f)
                    )
                }

                if (recording != null) {
                    val sec = recElapsed / 1000
                    Text(
                        "● REC " + String.format(Locale.US, "%02d:%02d", sec / 60, sec % 60),
                        color = Color(0xFFFF5252), fontWeight = FontWeight.Bold,
                        modifier = Modifier.align(Alignment.CenterHorizontally)
                    )
                }

                // Shutter (volume up / Bluetooth remote) and video (volume down)
                Row(
                    Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceEvenly,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Button(
                        onClick = { toggleVideo() },
                        enabled = !busy,
                        shape = CircleShape,
                        contentPadding = PaddingValues(0.dp),
                        colors = ButtonDefaults.buttonColors(
                            containerColor = if (recording != null) Color(0xFFD32F2F) else Color.White,
                            contentColor = if (recording != null) Color.White else Color(0xFFD32F2F)
                        ),
                        modifier = Modifier.size(64.dp)
                    ) { Text(stringResource(if (recording != null) R.string.stop else R.string.video), fontWeight = FontWeight.Bold) }
                    Button(
                        onClick = { takePhoto() },
                        enabled = !busy && recording == null,
                        shape = CircleShape,
                        contentPadding = PaddingValues(0.dp),
                        colors = ButtonDefaults.buttonColors(containerColor = BrandYellow, contentColor = BrandNavy),
                        modifier = Modifier.size(84.dp)
                    ) { Text(stringResource(R.string.shoot), fontWeight = FontWeight.Bold) }
                    Spacer(Modifier.size(64.dp))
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
