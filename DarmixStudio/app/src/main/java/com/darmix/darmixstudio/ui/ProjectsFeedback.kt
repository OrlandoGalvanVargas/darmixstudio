package com.darmix.darmixstudio.ui

import android.app.Activity
import android.content.Context
import android.content.ContextWrapper
import android.graphics.BitmapFactory
import android.util.LruCache
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.PickVisualMediaRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.MutableTransitionState
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.scaleIn
import androidx.compose.animation.scaleOut
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutVertically
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectHorizontalDragGestures
import androidx.compose.foundation.gestures.detectVerticalDragGestures
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.WindowInsetsSides
import androidx.compose.foundation.layout.asPaddingValues
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.displayCutout
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.ime
import androidx.compose.foundation.layout.navigationBars
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.only
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBars
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.material3.ripple
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.runtime.withFrameMillis
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ColorFilter
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.PathEffect
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.TransformOrigin
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.rotate
import androidx.compose.ui.graphics.drawscope.translate
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.graphics.vector.rememberVectorPainter
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.input.nestedscroll.NestedScrollConnection
import androidx.compose.ui.input.nestedscroll.NestedScrollSource
import androidx.compose.ui.input.nestedscroll.nestedScroll
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.vectorResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.customActions
import androidx.compose.ui.semantics.CustomAccessibilityAction
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.font.Font
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardCapitalization
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.text.withStyle
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.TextUnit
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.em
import androidx.compose.ui.unit.lerp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import androidx.compose.ui.window.Popup
import androidx.compose.ui.window.PopupProperties
import androidx.core.view.WindowCompat
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.darmix.darmixstudio.R
import com.darmix.darmixstudio.data.Project
import com.darmix.darmixstudio.data.ProjectIcon
import com.darmix.darmixstudio.data.ProjectRepository
import com.darmix.darmixstudio.data.paletteIndex
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.File
import java.util.Calendar
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.roundToInt
import kotlin.math.sin
import androidx.compose.animation.EnterExitState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.ui.graphics.lerp as lerpColor
import kotlin.math.cos

@Composable
internal fun NoticeBanner(notice: Notice?, onDismiss: (Long) -> Unit, modifier: Modifier) {
    var shown by remember { mutableStateOf(notice) }
    if (notice != null) shown = notice
    val dismiss by rememberUpdatedState(onDismiss)
    LaunchedEffect(notice?.id) {
        val current = notice ?: return@LaunchedEffect
        delay(if (current.kind == NoticeKind.ERROR) 5200L else 4200L)
        dismiss(current.id)
    }
    val drag = remember { Animatable(0f) }
    val scope = rememberCoroutineScope()
    LaunchedEffect(notice?.id) { drag.snapTo(0f) }
    AnimatedVisibility(
        visible = notice != null,
        enter = slideInVertically(spring(dampingRatio = 0.78f, stiffness = 420f)) { -it - 40 } + fadeIn(tween(160)),
        exit = slideOutVertically(tween(220)) { -it - 40 } + fadeOut(tween(180)),
        modifier = modifier
    ) {
        val item = shown ?: return@AnimatedVisibility
        val accent = noticeAccent(item.kind)
        val shape = RoundedCornerShape(18.dp)
        Row(
            modifier = Modifier
                .widthIn(max = 520.dp)
                .fillMaxWidth()
                .offset { IntOffset(0, drag.value.roundToInt()) }
                .pointerInput(item.id) {
                    detectVerticalDragGestures(
                        onDragEnd = {
                            scope.launch {
                                if (drag.value < -40f) dismiss(item.id) else drag.animateTo(0f, spring())
                            }
                        }
                    ) { change, amount ->
                        change.consume()
                        scope.launch { drag.snapTo((drag.value + amount).coerceAtMost(0f)) }
                    }
                }
                .shadow(20.dp, shape, ambientColor = Color.Black, spotColor = Color.Black)
                .clip(shape)
                .background(Brush.verticalGradient(listOf(Color(0xF7202830), Color(0xF7181E24))))
                .border(1.dp, accent.copy(alpha = 0.38f), shape)
                .clickable(interactionSource = remember { MutableInteractionSource() }, indication = null) { dismiss(item.id) }
                .padding(horizontal = 16.dp, vertical = 13.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Box(Modifier.size(38.dp)) {
                Icon(
                    painterResource(noticeIcon(item.kind)),
                    contentDescription = null,
                    tint = accent,
                    modifier = Modifier
                        .align(Alignment.Center)
                        .size(28.dp)
                )
                if (item.kind in SuccessKinds) {
                    Box(
                        modifier = Modifier
                            .align(Alignment.BottomEnd)
                            .size(16.dp)
                            .clip(CircleShape)
                            .background(Ds.Verde)
                            .border(1.5.dp, Color(0xFF1B2127), CircleShape),
                        contentAlignment = Alignment.Center
                    ) {
                        Icon(painterResource(R.drawable.ds_check), contentDescription = null, tint = Color.White, modifier = Modifier.size(10.dp))
                    }
                }
            }
            Spacer(Modifier.width(14.dp))
            Column(Modifier.weight(1f)) {
                Text(item.title, style = ds(15.5.sp, FontWeight.SemiBold, Color.White), maxLines = 1, overflow = TextOverflow.Ellipsis)
                Spacer(Modifier.height(2.dp))
                Text(
                    highlightedText(item.detail, item.highlight),
                    style = ds(13.5.sp, FontWeight.Normal, Ds.Tenue),
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis
                )
            }
        }
    }
}

private val SuccessKinds = setOf(NoticeKind.DUPLICATED, NoticeKind.BACKUP, NoticeKind.RESTORED, NoticeKind.UPDATED)

private fun noticeAccent(kind: NoticeKind): Color = when (kind) {
    NoticeKind.ERROR, NoticeKind.DELETED -> Color(0xFFF26B72)
    NoticeKind.CANCELLED -> Color(0xFF5FA8EE)
    else -> Color(0xFF52C994)
}

private fun noticeIcon(kind: NoticeKind): Int = when (kind) {
    NoticeKind.DUPLICATED -> R.drawable.ds_copy_add
    NoticeKind.BACKUP -> R.drawable.ds_cloud_up
    NoticeKind.RESTORED -> R.drawable.ds_cloud_down
    NoticeKind.DELETED -> R.drawable.ds_trash
    NoticeKind.UPDATED -> R.drawable.ds_edit
    NoticeKind.CANCELLED, NoticeKind.ERROR -> R.drawable.ds_alert
}

private fun highlightedText(text: String, highlight: String?): AnnotatedString = buildAnnotatedString {
    val index = if (highlight.isNullOrEmpty()) -1 else text.indexOf(highlight)
    if (index < 0 || highlight == null) {
        append(text)
    } else {
        append(text.substring(0, index))
        withStyle(SpanStyle(fontWeight = FontWeight.SemiBold, color = Color.White)) { append(highlight) }
        append(text.substring(index + highlight.length))
    }
}

private const val GuitarRatio = 540f / 900f
private const val HeadX = 0.80f
private const val HeadY = 0.03f

@Composable
internal fun BusyOverlay(text: String?, cancellable: Boolean, onCancel: () -> Unit) {
    var last by remember { mutableStateOf("") }
    var lastCancellable by remember { mutableStateOf(false) }
    if (text != null) {
        last = text
        lastCancellable = cancellable
    }
    var revealed by remember { mutableStateOf(false) }
    LaunchedEffect(text != null) {
        revealed = false
        if (text != null) {
            delay(220)
            revealed = true
        }
    }
    if (text != null) {
        Box(
            Modifier
                .fillMaxSize()
                .clickable(interactionSource = remember { MutableInteractionSource() }, indication = null) { }
        )
    }
    AnimatedVisibility(
        visible = text != null && revealed,
        enter = fadeIn(tween(260)),
        exit = fadeOut(tween(220))
    ) {
        BoxWithConstraints(
            modifier = Modifier
                .fillMaxSize()
                .background(Color(0xF0070A0C))
                .clickable(interactionSource = remember { MutableInteractionSource() }, indication = null) { },
            contentAlignment = Alignment.Center
        ) {
            val guitarHeight = minOf(maxHeight * 0.34f, 300.dp, (maxWidth * 0.6f) / GuitarRatio)
            val guitarWidth = guitarHeight * GuitarRatio
            val headroom = guitarHeight * 0.55f
            val artWidth = guitarWidth + 120.dp
            Column(horizontalAlignment = Alignment.CenterHorizontally) {
                Box(Modifier.size(width = artWidth, height = guitarHeight + headroom)) {
                    SwayingGuitar(
                        Modifier
                            .align(Alignment.BottomCenter)
                            .size(width = guitarWidth, height = guitarHeight)
                    )
                    val density = LocalDensity.current
                    val emitter = with(density) {
                        Offset(
                            ((artWidth - guitarWidth) / 2 + guitarWidth * HeadX).toPx(),
                            (headroom + guitarHeight * HeadY).toPx()
                        )
                    }
                    RisingNotes(
                        emitter = emitter,
                        rise = with(density) { (headroom + guitarHeight * 0.05f).toPx() },
                        modifier = Modifier.fillMaxSize()
                    )
                }
                Spacer(Modifier.height(26.dp))
                Text(last, style = ds(18.sp, FontWeight.SemiBold, Color.White), textAlign = TextAlign.Center)
                Spacer(Modifier.height(6.dp))
                Text("Espera un momento", style = ds(14.sp, FontWeight.Normal, Ds.Tenue), textAlign = TextAlign.Center)
                if (lastCancellable) {
                    Spacer(Modifier.height(28.dp))
                    DialogButton(
                        text = "Cancelar",
                        background = Color(0x14FFFFFF),
                        border = Color(0x33FFFFFF),
                        textColor = Ds.Texto,
                        enabled = text != null,
                        onClick = onCancel,
                        modifier = Modifier.width(200.dp)
                    )
                }
            }
        }
    }
}

@Composable
private fun SwayingGuitar(modifier: Modifier) {
    val transition = rememberInfiniteTransition(label = "sway")
    val angle by transition.animateFloat(
        initialValue = -2.2f,
        targetValue = 2.2f,
        animationSpec = infiniteRepeatable(tween(1400, easing = FastOutSlowInEasing), RepeatMode.Reverse),
        label = "angle"
    )
    Image(
        painter = painterResource(R.drawable.ds_busy_guitar),
        contentDescription = null,
        contentScale = ContentScale.Fit,
        modifier = modifier.graphicsLayer {
            transformOrigin = TransformOrigin(0.5f, 1f)
            rotationZ = angle
        }
    )
}

@Composable
private fun RisingNotes(emitter: Offset, rise: Float, modifier: Modifier) {
    val single = rememberVectorPainter(ImageVector.vectorResource(R.drawable.ds_note1))
    val double = rememberVectorPainter(ImageVector.vectorResource(R.drawable.ds_note))
    val density = LocalDensity.current
    val noteSize = with(density) { 22.dp.toPx() }
    val sway = with(density) { 16.dp.toPx() }
    val jitter = with(density) { 10.dp.toPx() }
    val filters = remember {
        listOf(
            ColorFilter.tint(Color(0xFF52C994)),
            ColorFilter.tint(Color(0xFF9BE6C2)),
            ColorFilter.tint(Color(0xFF3CAE7B))
        )
    }
    var time by remember { mutableLongStateOf(0L) }
    LaunchedEffect(Unit) {
        val start = withFrameMillis { it }
        while (isActive) {
            withFrameMillis { frame -> time = frame - start }
        }
    }
    Canvas(modifier) {
        val now = time
        val last = now / NotePeriod
        val first = ((now - NoteLife) / NotePeriod).coerceAtLeast(0L)
        for (k in first..last) {
            val age = now - k * NotePeriod
            if (age < 0L || age > NoteLife) continue
            val p = age.toFloat() / NoteLife
            val a = noise(k, 1)
            val b = noise(k, 2)
            val phase = (p * 2.2f + a) * 2f * PI.toFloat()
            val x = emitter.x + (a - 0.5f) * jitter + sin(phase) * sway * (0.35f + p)
            val y = emitter.y - p * rise
            val alpha = when {
                p < 0.14f -> p / 0.14f
                p > 0.6f -> (1f - p) / 0.4f
                else -> 1f
            }.coerceIn(0f, 1f)
            val s = noteSize * (0.62f + 0.5f * p) * (0.85f + 0.3f * b)
            val tilt = cos(phase) * 16f
            val painter = if (k % 3L == 1L) double else single
            val filter = filters[(k % filters.size).toInt()]
            translate(left = x - s / 2f, top = y - s / 2f) {
                rotate(degrees = tilt, pivot = Offset(s / 2f, s / 2f)) {
                    with(painter) { draw(size = Size(s, s), alpha = alpha, colorFilter = filter) }
                }
            }
        }
    }
}

private const val NotePeriod = 360L
private const val NoteLife = 2500L

private fun noise(k: Long, salt: Int): Float {
    var x = k * 6364136223846793005L + salt * 1442695040888963407L
    x = x xor (x ushr 29)
    x *= -0x4b47d5b1b2d24a27L
    x = x xor (x ushr 32)
    return ((x ushr 40) and 0xFFFFL).toFloat() / 65535f
}
