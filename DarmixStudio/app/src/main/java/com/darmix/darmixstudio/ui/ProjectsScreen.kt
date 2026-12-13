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
import androidx.compose.foundation.layout.union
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
import androidx.compose.ui.draw.clipToBounds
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

internal object Ds {
    val Fondo = Color(0xFF101519)
    val Tarjeta = Color(0xFF21262C)
    val Secundario = Color(0xFF20252B)
    val Borde = Color(0xFF3B464A)
    val Verde = Color(0xFF30A976)
    val VerdeMarca = Color(0xFF3CAE7B)
    val Texto = Color(0xFFF2F3F5)
    val Tenue = Color(0xFF9DA2A8)
    val Separador = Color(0x1FFFFFFF)
    val Rojo = Color(0xFFE5636A)
    val Dialogo = Color(0xFF1A1F25)
    val Menu = Color(0xFF262B32)
    val IconoMosaico = Color(0xFF0E1316)
    val Mosaicos = listOf(Color(0xFF2CAD75), Color(0xFFA7D74D), Color(0xFF4E9BE3), Color(0xFFED7C80))
    val MosaicosOscuros = listOf(Color(0xFF0D3F2A), Color(0xFF45591B), Color(0xFF0E3A63), Color(0xFF6E2328))
}

internal val DsSans = FontFamily(
    Font(R.font.ds_sans_regular, FontWeight.Normal),
    Font(R.font.ds_sans_medium, FontWeight.Medium),
    Font(R.font.ds_sans_semibold, FontWeight.SemiBold),
    Font(R.font.ds_sans_bold, FontWeight.Bold)
)

internal val DsBrand = FontFamily(Font(R.font.ds_brand, FontWeight.SemiBold))

internal fun ds(size: TextUnit, weight: FontWeight = FontWeight.Normal, color: Color = Ds.Texto) =
    TextStyle(fontFamily = DsSans, fontSize = size, fontWeight = weight, color = color)

private val BarHeights = floatArrayOf(6.8f, 15.6f, 33.8f, 34.8f, 62.4f, 35.3f, 36.4f, 12.5f)
private val BarAlphas = floatArrayOf(0.27f, 0.33f, 0.38f, 0.47f, 0.54f, 0.58f, 0.64f, 0.73f)
private const val LogoRatio = 419f / 425f
private const val EmptyRatio = 865f / 610f

@Composable
fun ProjectsScreen(viewModel: ProjectsViewModel, onOpen: (String) -> Unit) {
    val projects by viewModel.projects.collectAsStateWithLifecycle()
    val status by viewModel.status.collectAsStateWithLifecycle()
    var creating by rememberSaveable { mutableStateOf(false) }
    var deleting by rememberSaveable { mutableStateOf<String?>(null) }
    var editing by rememberSaveable { mutableStateOf<String?>(null) }
    var backingUp by rememberSaveable { mutableStateOf<String?>(null) }
    val backupLauncher = rememberLauncherForActivityResult(ActivityResultContracts.CreateDocument("application/zip")) { uri ->
        val id = backingUp
        backingUp = null
        if (uri != null && id != null) viewModel.backup(id, uri)
    }
    val restoreLauncher = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
        if (uri != null) viewModel.restore(uri)
    }
    val busy = status.busy != null
    val onCreate = { creating = true }
    val onRestore = {
        runCatching { restoreLauncher.launch(arrayOf("application/zip", "application/x-zip-compressed", "application/x-zip", "application/octet-stream")) }
            .onFailure { viewModel.pickerUnavailable() }
        Unit
    }
    val listState = rememberLazyListState()
    val headerOffset = remember { mutableFloatStateOf(0f) }
    val now by produceState(System.currentTimeMillis()) {
        while (true) {
            delay(30_000)
            value = System.currentTimeMillis()
        }
    }
    val firstId = projects.firstOrNull()?.id
    var lastFirstId by remember { mutableStateOf(firstId) }
    LaunchedEffect(firstId) {
        if (firstId != null && firstId != lastFirstId) {
            headerOffset.floatValue = 0f
            if (listState.firstVisibleItemIndex > 0 || listState.firstVisibleItemScrollOffset > 0) listState.animateScrollToItem(0)
        }
        lastFirstId = firstId
    }

    LightSystemBarIcons()
    BackHandler(enabled = busy) { viewModel.cancel() }

    BoxWithConstraints(
        Modifier
            .fillMaxSize()
            .background(Ds.Fondo)
    ) {
        val statusTop = WindowInsets.statusBars.asPaddingValues().calculateTopPadding()
        val navBottom = WindowInsets.navigationBars.asPaddingValues().calculateBottomPadding()
        val wide = maxWidth > maxHeight && maxWidth >= 600.dp
        val tablet = maxWidth >= 600.dp
        val available = maxHeight - statusTop
        val waveHeight = minOf(70.dp * (maxWidth / 393.dp).coerceIn(0.9f, 1.6f), maxHeight * 0.1f)
        val listBottom = waveHeight * 0.55f + navBottom + 16.dp
        val sideScale = if (wide) ((available - waveHeight - 150.dp) / 170.dp).coerceIn(0.55f, 1.1f) else 1f
        val portraitScale = if (tablet) (available / 760.dp).coerceIn(0.9f, 1.2f) else (available / 675.dp).coerceIn(0.72f, 1f)
        val collapsible = !wide && !tablet && available < 700.dp && projects.isNotEmpty()

        Waves(
            Modifier
                .align(Alignment.BottomCenter)
                .fillMaxWidth()
                .height(waveHeight)
        )

        val list: @Composable (Modifier) -> Unit = { modifier ->
            ProjectsList(
                projects = projects,
                state = listState,
                now = now,
                busy = busy,
                bottomPadding = listBottom,
                modifier = modifier,
                coverOf = viewModel::coverOf,
                onOpen = { id -> viewModel.open(id, onOpen) },
                onEdit = { editing = it },
                onDuplicate = { viewModel.duplicate(it) },
                onBackup = { project ->
                    backingUp = project.id
                    runCatching { backupLauncher.launch("${backupName(project.name)}.darmix.zip") }
                        .onFailure {
                            backingUp = null
                            viewModel.pickerUnavailable()
                        }
                },
                onDelete = { deleting = it }
            )
        }

        if (wide) {
            Row(
                Modifier
                    .fillMaxSize()
                    .windowInsetsPadding(WindowInsets.displayCutout.union(WindowInsets.navigationBars).only(WindowInsetsSides.Horizontal))
            ) {
                Column(
                    modifier = Modifier
                        .weight(0.44f)
                        .fillMaxHeight()
                        .padding(top = statusTop, bottom = navBottom + waveHeight * 0.6f)
                        .padding(horizontal = 24.dp),
                    horizontalAlignment = Alignment.CenterHorizontally,
                    verticalArrangement = Arrangement.Center
                ) {
                    Brand(logo = 86.dp * sideScale, word = 39.dp * sideScale, gap = 9.dp * sideScale)
                    Spacer(Modifier.height(25.dp * sideScale))
                    Actions(
                        height = if (sideScale < 0.8f) 46.dp else 51.dp,
                        busy = busy,
                        onCreate = onCreate,
                        onRestore = onRestore,
                        modifier = Modifier.widthIn(max = 380.dp)
                    )
                }
                Column(
                    Modifier
                        .weight(0.56f)
                        .fillMaxHeight()
                        .padding(top = statusTop + 20.dp, end = 24.dp)
                ) {
                    SectionTitle(Modifier.padding(bottom = 14.dp))
                    list(Modifier.weight(1f).fillMaxWidth())
                }
            }
        } else {
            val density = LocalDensity.current
            val logo = 86.dp * portraitScale
            val word = 39.dp * portraitScale
            val top = (28.dp * portraitScale).coerceAtLeast(12.dp)
            val rangePx = with(density) { (logo * 0.45f + (top - 8.dp) + word * 0.3f).toPx() }
            LaunchedEffect(collapsible) { if (!collapsible) headerOffset.floatValue = 0f }
            val connection = remember(collapsible, rangePx) {
                object : NestedScrollConnection {
                    override fun onPreScroll(available: Offset, source: NestedScrollSource): Offset {
                        if (!collapsible || available.y >= 0f) return Offset.Zero
                        return consume(available.y)
                    }

                    override fun onPostScroll(consumed: Offset, available: Offset, source: NestedScrollSource): Offset {
                        if (!collapsible || available.y <= 0f) return Offset.Zero
                        return consume(available.y)
                    }

                    private fun consume(delta: Float): Offset {
                        val next = (headerOffset.floatValue + delta).coerceIn(-rangePx, 0f)
                        val used = next - headerOffset.floatValue
                        headerOffset.floatValue = next
                        return Offset(0f, used)
                    }
                }
            }
            val fraction = if (collapsible && rangePx > 0f) (-headerOffset.floatValue / rangePx).coerceIn(0f, 1f) else 0f

            Column(
                modifier = Modifier
                    .fillMaxSize()
                    .padding(top = statusTop)
                    .nestedScroll(connection),
                horizontalAlignment = Alignment.CenterHorizontally
            ) {
                Column(
                    modifier = Modifier
                        .widthIn(max = 560.dp)
                        .fillMaxWidth()
                        .padding(horizontal = 18.dp),
                    horizontalAlignment = Alignment.CenterHorizontally
                ) {
                    Spacer(Modifier.height(lerp(top, 8.dp, fraction)))
                    Brand(
                        logo = lerp(logo, logo * 0.55f, fraction),
                        word = lerp(word, word * 0.7f, fraction),
                        gap = lerp(9.dp * portraitScale, 4.dp, fraction)
                    )
                    Spacer(Modifier.height((25.dp * portraitScale).coerceAtLeast(16.dp)))
                    Actions(
                        height = if (portraitScale < 0.8f) 47.dp else 51.dp,
                        busy = busy,
                        onCreate = onCreate,
                        onRestore = onRestore,
                        modifier = Modifier.fillMaxWidth()
                    )
                    SectionTitle(
                        Modifier
                            .fillMaxWidth()
                            .padding(top = (21.dp * portraitScale).coerceAtLeast(14.dp), bottom = 14.dp)
                    )
                }
                list(
                    Modifier
                        .weight(1f)
                        .fillMaxWidth()
                        .padding(horizontal = 18.dp)
                )
            }
        }

        BusyOverlay(text = status.busy, cancellable = status.cancellable, onCancel = viewModel::cancel)

        NoticeBanner(
            notice = status.notice,
            onDismiss = viewModel::dismissNotice,
            modifier = Modifier
                .align(Alignment.TopCenter)
                .padding(top = statusTop + 10.dp, start = 16.dp, end = 16.dp)
        )
    }

    if (creating) {
        ProjectEditorDialog(
            project = null,
            viewModel = viewModel,
            onDismiss = { creating = false },
            onConfirm = { name, icon, cover ->
                creating = false
                viewModel.create(name, icon, cover) { id -> onOpen(id) }
            }
        )
    }

    editing?.let { id ->
        val project = projects.firstOrNull { it.id == id }
        if (project == null) {
            LaunchedEffect(id) { editing = null }
        } else {
            ProjectEditorDialog(
                project = project,
                viewModel = viewModel,
                onDismiss = { editing = null },
                onConfirm = { name, icon, cover ->
                    editing = null
                    viewModel.update(id, name, icon, cover)
                }
            )
        }
    }

    deleting?.let { id ->
        val project = projects.firstOrNull { it.id == id }
        if (project == null) {
            LaunchedEffect(id) { deleting = null }
        } else {
            DeleteProjectDialog(
                project = project,
                onDismiss = { deleting = null },
                onConfirm = {
                    deleting = null
                    viewModel.delete(id)
                }
            )
        }
    }
}

@Composable
private fun Brand(logo: Dp, word: Dp, gap: Dp) {
    val k = logo / 86.dp
    val wordSize = with(LocalDensity.current) { word.toSp() }
    Column(horizontalAlignment = Alignment.CenterHorizontally) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            SoundBars(k, mirrored = false)
            Spacer(Modifier.width(10.dp * k))
            Image(
                painter = painterResource(R.drawable.ds_logo),
                contentDescription = "DarmixStudio",
                modifier = Modifier
                    .height(logo)
                    .aspectRatio(LogoRatio)
            )
            Spacer(Modifier.width(10.dp * k))
            SoundBars(k, mirrored = true)
        }
        Spacer(Modifier.height(gap))
        Text(
            buildAnnotatedString {
                withStyle(SpanStyle(color = Color.White)) { append("Darmix") }
                withStyle(SpanStyle(color = Ds.VerdeMarca)) { append("Studio") }
            },
            style = TextStyle(
                fontFamily = DsBrand,
                fontWeight = FontWeight.SemiBold,
                fontSize = wordSize,
                lineHeight = wordSize * 1.12f,
                letterSpacing = (-0.008).em
            ),
            maxLines = 1,
            softWrap = false
        )
    }
}

@Composable
private fun SoundBars(k: Float, mirrored: Boolean) {
    Canvas(
        Modifier
            .width(64.8.dp * k)
            .height(86.dp * k)
    ) {
        val unit = size.height / 86f
        val barWidth = 4.6f * unit
        val pitch = 8.6f * unit
        val center = size.height / 2f + 1.5f * unit
        for (i in BarHeights.indices) {
            val slot = if (mirrored) BarHeights.size - 1 - i else i
            val h = BarHeights[i] * unit
            drawRoundRect(
                color = Ds.VerdeMarca.copy(alpha = BarAlphas[i]),
                topLeft = Offset(slot * pitch, center - h / 2f),
                size = Size(barWidth, h),
                cornerRadius = CornerRadius(barWidth / 2f)
            )
        }
    }
}

@Composable
private fun Actions(height: Dp, busy: Boolean, onCreate: () -> Unit, onRestore: () -> Unit, modifier: Modifier) {
    Column(modifier, verticalArrangement = Arrangement.spacedBy(8.dp)) {
        ActionButton("Nuevo proyecto", R.drawable.ds_note, 34.dp, primary = true, height = height, enabled = !busy, onClick = onCreate)
        ActionButton("Restaurar respaldo", R.drawable.ds_cloud_up, 36.dp, primary = false, height = height, enabled = !busy, onClick = onRestore)
    }
}

@Composable
internal fun Modifier.pressScale(source: MutableInteractionSource, scale: Float): Modifier {
    val pressed by source.collectIsPressedAsState()
    val value by animateFloatAsState(
        targetValue = if (pressed) scale else 1f,
        animationSpec = spring(dampingRatio = 0.55f, stiffness = 700f),
        label = "press"
    )
    return graphicsLayer {
        scaleX = value
        scaleY = value
    }
}

@Composable
private fun ActionButton(
    text: String,
    icon: Int,
    iconSize: Dp,
    primary: Boolean,
    height: Dp,
    enabled: Boolean,
    onClick: () -> Unit
) {
    val source = remember { MutableInteractionSource() }
    val shape = RoundedCornerShape(12.dp)
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .pressScale(source, 0.97f)
            .height(height)
            .graphicsLayer { alpha = if (enabled) 1f else 0.55f }
            .clip(shape)
            .background(if (primary) Ds.Verde else Ds.Secundario)
            .then(if (primary) Modifier else Modifier.border(1.dp, Ds.Borde, shape))
            .clickable(
                interactionSource = source,
                indication = ripple(color = Color.White),
                enabled = enabled,
                role = Role.Button,
                onClick = onClick
            ),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Box(
            modifier = Modifier
                .width(113.dp)
                .fillMaxHeight()
                .padding(start = 14.dp),
            contentAlignment = Alignment.Center
        ) {
            Icon(painterResource(icon), contentDescription = null, tint = Color.White, modifier = Modifier.size(iconSize))
        }
        Box(
            Modifier
                .width(1.dp)
                .height(27.dp)
                .background(Color(0x59FFFFFF))
        )
        Text(
            text,
            style = ds(16.5.sp, FontWeight.Medium, Color.White),
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
            modifier = Modifier.padding(start = 27.dp, end = 12.dp)
        )
    }
}

@Composable
private fun SectionTitle(modifier: Modifier) {
    Text(
        "Mis proyectos",
        style = ds(23.sp, FontWeight.Bold, Color.White),
        modifier = modifier.padding(start = 4.dp)
    )
}

@Composable
private fun ProjectsList(
    projects: List<Project>,
    state: androidx.compose.foundation.lazy.LazyListState,
    now: Long,
    busy: Boolean,
    bottomPadding: Dp,
    modifier: Modifier,
    coverOf: (Project) -> File?,
    onOpen: (String) -> Unit,
    onEdit: (String) -> Unit,
    onDuplicate: (String) -> Unit,
    onBackup: (Project) -> Unit,
    onDelete: (String) -> Unit
) {
    if (projects.isEmpty()) {
        EmptyProjects(modifier.padding(bottom = bottomPadding))
        return
    }
    BoxWithConstraints(modifier) {
    val metrics = cardMetrics(minOf(maxWidth, 560.dp))
    LazyColumn(
        state = state,
        modifier = Modifier.fillMaxSize(),
        contentPadding = PaddingValues(bottom = bottomPadding),
        verticalArrangement = Arrangement.spacedBy(8.dp),
        horizontalAlignment = Alignment.CenterHorizontally
    ) {
        items(projects, key = { it.id }) { project ->
            ProjectCard(
                project = project,
                cover = coverOf(project),
                now = now,
                busy = busy,
                metrics = metrics,
                modifier = Modifier
                    .animateItem()
                    .widthIn(max = 560.dp)
                    .fillMaxWidth(),
                onOpen = { onOpen(project.id) },
                onEdit = { onEdit(project.id) },
                onDuplicate = { onDuplicate(project.id) },
                onBackup = { onBackup(project) },
                onDelete = { onDelete(project.id) }
            )
        }
    }
    }
}

internal class CardMetrics(
    val tileWidth: Dp,
    val tileHeight: Dp,
    val waveIcon: Dp,
    val symbolIcon: Dp,
    val gap: Dp,
    val title: TextUnit,
    val meta: TextUnit,
    val metaGap: Dp
)

private fun cardMetrics(width: Dp): CardMetrics = when {
    width < 300.dp -> CardMetrics(46.dp, 52.dp, 36.dp, 32.dp, 9.dp, 13.5.sp, 11.5.sp, 6.dp)
    width < 340.dp -> CardMetrics(54.dp, 58.dp, 42.dp, 38.dp, 10.dp, 14.sp, 12.sp, 8.dp)
    else -> CardMetrics(64.dp, 62.dp, 48.dp, 44.dp, 12.dp, 14.5.sp, 12.5.sp, 10.dp)
}

@Composable
private fun ProjectCard(
    project: Project,
    cover: File?,
    now: Long,
    busy: Boolean,
    metrics: CardMetrics,
    modifier: Modifier,
    onOpen: () -> Unit,
    onEdit: () -> Unit,
    onDuplicate: () -> Unit,
    onBackup: () -> Unit,
    onDelete: () -> Unit
) {
    val source = remember { MutableInteractionSource() }
    val shape = RoundedCornerShape(12.dp)
    val menu = remember { MutableTransitionState(false) }
    val open = menu.targetState
    var cardWidth by remember { mutableIntStateOf(0) }
    val contentAlpha by animateFloatAsState(if (open) 0.3f else 1f, tween(150), label = "dim")
    LaunchedEffect(busy) { if (busy) menu.targetState = false }
    Box(modifier.onSizeChanged { cardWidth = it.width }) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .pressScale(source, 0.98f)
                .clip(shape)
                .background(Ds.Tarjeta)
                .clickable(
                    interactionSource = source,
                    indication = ripple(color = Color.White),
                    enabled = !open,
                    role = Role.Button,
                    onClickLabel = "Abrir ${project.name}",
                    onClick = onOpen
                )
                .heightIn(min = 78.dp)
                .padding(start = 10.dp, top = 9.dp, bottom = 9.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Row(
                modifier = Modifier
                    .weight(1f)
                    .graphicsLayer { alpha = contentAlpha },
                verticalAlignment = Alignment.CenterVertically
            ) {
                ProjectTile(
                    project,
                    cover,
                    Modifier.size(width = metrics.tileWidth, height = metrics.tileHeight),
                    metrics.waveIcon,
                    metrics.symbolIcon
                )
                Box(
                    Modifier
                        .padding(horizontal = metrics.gap)
                        .width(1.dp)
                        .height(44.dp)
                        .background(Ds.Separador)
                )
                Column(Modifier.weight(1f)) {
                    Text(
                        project.name,
                        style = ds(metrics.title, FontWeight.SemiBold),
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                    Spacer(Modifier.height(5.dp))
                    ProjectMeta(project, metrics)
                    Spacer(Modifier.height(5.dp))
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Icon(painterResource(R.drawable.ds_clock), contentDescription = null, tint = Ds.Tenue.copy(alpha = 0.8f), modifier = Modifier.size(13.dp))
                        Text(
                            relativeTime(project.updatedAt, now),
                            style = ds(12.sp, FontWeight.Normal, Ds.Tenue.copy(alpha = 0.85f)),
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                            modifier = Modifier.padding(start = 6.dp)
                        )
                    }
                }
            }
            Kebab(
                open = open,
                enabled = !busy,
                label = "Opciones de ${project.name}",
                onClick = { menu.targetState = !menu.targetState }
            )
        }
        if (menu.currentState || menu.targetState) {
            ProjectOptionsPopup(
                state = menu,
                cardWidthPx = cardWidth,
                onDismiss = { menu.targetState = false },
                onEdit = {
                    menu.targetState = false
                    onEdit()
                },
                onDuplicate = {
                    menu.targetState = false
                    onDuplicate()
                },
                onBackup = {
                    menu.targetState = false
                    onBackup()
                },
                onDelete = {
                    menu.targetState = false
                    onDelete()
                }
            )
        }
    }
}

@Composable
private fun Kebab(open: Boolean, enabled: Boolean, label: String, onClick: () -> Unit) {
    val ring by animateFloatAsState(if (open) 1f else 0f, tween(120), label = "ring")
    Box(
        modifier = Modifier
            .padding(end = 4.dp)
            .size(40.dp)
            .clip(CircleShape)
            .background(Color(0xFF2A3037).copy(alpha = ring))
            .border(1.dp, Color(0x40FFFFFF).copy(alpha = 0.25f * ring), CircleShape)
            .clickable(enabled = enabled, role = Role.Button, onClickLabel = label, onClick = onClick),
        contentAlignment = Alignment.Center
    ) {
        Icon(painterResource(R.drawable.ds_more), contentDescription = "Opciones", tint = Ds.Texto, modifier = Modifier.size(22.dp))
    }
}

@Composable
internal fun ProjectTile(project: Project, cover: File?, modifier: Modifier, waveSize: Dp, symbolSize: Dp) {
    val image = rememberCoverBitmap(cover)
    val shape = RoundedCornerShape(10.dp)
    Box(
        modifier = modifier
            .clip(shape)
            .background(tileColor(project)),
        contentAlignment = Alignment.Center
    ) {
        if (image != null) {
            Image(image, contentDescription = null, contentScale = ContentScale.Crop, modifier = Modifier.fillMaxSize())
        } else {
            Icon(
                painterResource(iconRes(project.icon)),
                contentDescription = null,
                tint = Ds.MosaicosOscuros[project.paletteIndex() % Ds.MosaicosOscuros.size],
                modifier = Modifier.size(if (ProjectIcon.normalize(project.icon) == ProjectIcon.WAVE) waveSize else symbolSize)
            )
        }
    }
}

internal fun iconRes(icon: String): Int = when (ProjectIcon.normalize(icon)) {
    ProjectIcon.GUITAR -> R.drawable.ds_guitar
    ProjectIcon.HEADPHONES -> R.drawable.ds_headphones
    ProjectIcon.MIC -> R.drawable.ds_mic
    else -> R.drawable.ds_wave
}

internal fun tileColor(project: Project): Color = Ds.Mosaicos[project.paletteIndex() % Ds.Mosaicos.size]

private object CoverCache {
    val bitmaps = LruCache<String, ImageBitmap>(32)
}

@Composable
internal fun rememberCoverBitmap(file: File?, maxSide: Int = 256): ImageBitmap? {
    val key = file?.let { "${it.path}:$maxSide" }
    val cached = key?.let { CoverCache.bitmaps.get(it) }
    val state = produceState(cached, key) {
        if (key == null || file == null) {
            value = null
            return@produceState
        }
        val hit = CoverCache.bitmaps.get(key)
        if (hit != null) {
            value = hit
            return@produceState
        }
        value = null
        value = withContext(Dispatchers.IO) {
            runCatching {
                val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
                BitmapFactory.decodeFile(file.path, bounds)
                var sample = 1
                while (minOf(bounds.outWidth, bounds.outHeight) / (sample * 2) >= maxSide) sample *= 2
                BitmapFactory.decodeFile(file.path, BitmapFactory.Options().apply { inSampleSize = sample })?.asImageBitmap()
            }.getOrNull()?.also { CoverCache.bitmaps.put(key, it) }
        }
    }
    return state.value
}

@Composable
private fun ProjectMeta(project: Project, metrics: CardMetrics) {
    val count = project.tracks.size
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clipToBounds(),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Icon(painterResource(R.drawable.ds_layers), contentDescription = null, tint = Ds.Tenue, modifier = Modifier.size(15.dp))
        MetaText("$count ${if (count == 1) "Pista" else "Pistas"}", metrics.meta, Modifier.padding(start = 5.dp))
        MetaDivider(metrics.metaGap)
        Icon(painterResource(R.drawable.ds_note), contentDescription = null, tint = Ds.Tenue, modifier = Modifier.size(15.dp))
        MetaText("${project.bpm.roundToInt()} BPM", metrics.meta, Modifier.padding(start = 5.dp))
        MetaDivider(metrics.metaGap)
        MetaText("${project.beatsPerBar}/4", metrics.meta, Modifier)
    }
}

@Composable
private fun MetaText(text: String, size: TextUnit, modifier: Modifier) {
    Text(text, style = ds(size, FontWeight.Normal, Ds.Tenue), maxLines = 1, softWrap = false, modifier = modifier)
}

@Composable
private fun MetaDivider(gap: Dp) {
    Box(
        Modifier
            .padding(horizontal = gap)
            .width(1.dp)
            .height(14.dp)
            .background(Color(0x2EFFFFFF))
    )
}

private val Months = arrayOf("ene", "feb", "mar", "abr", "may", "jun", "jul", "ago", "sep", "oct", "nov", "dic")

private fun relativeTime(time: Long, now: Long): String {
    val diff = now - time
    if (diff < 60_000L) return "Hace un momento"
    if (diff < 3_600_000L) return "Hace ${diff / 60_000L} min"
    val then = Calendar.getInstance().apply { timeInMillis = time }
    val today = Calendar.getInstance().apply { timeInMillis = now }
    val clock = "%d:%02d".format(then.get(Calendar.HOUR_OF_DAY), then.get(Calendar.MINUTE))
    val sameYear = then.get(Calendar.YEAR) == today.get(Calendar.YEAR)
    if (sameYear && then.get(Calendar.DAY_OF_YEAR) == today.get(Calendar.DAY_OF_YEAR)) {
        val hours = diff / 3_600_000L
        return if (hours < 6) "Hace $hours ${if (hours == 1L) "hora" else "horas"}" else "Hoy, $clock"
    }
    val yesterday = Calendar.getInstance().apply {
        timeInMillis = now
        add(Calendar.DAY_OF_YEAR, -1)
    }
    if (then.get(Calendar.YEAR) == yesterday.get(Calendar.YEAR) && then.get(Calendar.DAY_OF_YEAR) == yesterday.get(Calendar.DAY_OF_YEAR)) {
        return "Ayer, $clock"
    }
    val day = then.get(Calendar.DAY_OF_MONTH)
    val month = Months[then.get(Calendar.MONTH)]
    return if (sameYear) "$day $month, $clock" else "$day $month ${then.get(Calendar.YEAR)}"
}

@Composable
private fun EmptyProjects(modifier: Modifier) {
    BoxWithConstraints(modifier.fillMaxWidth(), contentAlignment = Alignment.Center) {
        val textBlock = 76.dp
        val width = minOf(maxWidth * 0.86f, 340.dp)
        val height = minOf(width / EmptyRatio, maxHeight - textBlock - 20.dp)
        Column(horizontalAlignment = Alignment.CenterHorizontally) {
            if (height >= 90.dp) {
                Image(
                    painter = painterResource(R.drawable.ds_empty),
                    contentDescription = null,
                    contentScale = ContentScale.Fit,
                    modifier = Modifier
                        .height(height)
                        .aspectRatio(EmptyRatio)
                )
                Spacer(Modifier.height(20.dp))
            }
            Text("No hay proyectos", style = ds(20.sp, FontWeight.Bold, Color.White), textAlign = TextAlign.Center)
            Spacer(Modifier.height(6.dp))
            Text(
                "Toma tu guitarra y crea tu primer tema",
                style = ds(15.sp, FontWeight.Normal, Ds.Tenue),
                textAlign = TextAlign.Center
            )
        }
    }
}

@Composable
private fun Waves(modifier: Modifier) {
    Canvas(modifier) {
        val sx = size.width / 393f
        val sy = size.height / 70f
        fun o(x: Float, y: Float) = Offset(x * sx, y * sy)
        val left = Path().apply {
            moveTo(0f, 37f * sy)
            cubicTo(30f * sx, 30f * sy, 70f * sx, 28f * sy, 100f * sx, 36f * sy)
            cubicTo(125f * sx, 43f * sy, 145f * sx, 58f * sy, 158f * sx, 70f * sy)
            lineTo(0f, 70f * sy)
            close()
        }
        drawPath(left, Brush.linearGradient(listOf(Color(0xFF1E4A3B), Color(0xFF2A7656)), start = o(0f, 28f), end = o(158f, 70f)))
        val right = Path().apply {
            moveTo(244f * sx, 70f * sy)
            cubicTo(285f * sx, 45f * sy, 335f * sx, 31f * sy, 393f * sx, 27f * sy)
            lineTo(393f * sx, 70f * sy)
            close()
        }
        drawPath(right, Brush.linearGradient(listOf(Color(0xFF1F5440), Color(0xFF2F8A62)), start = o(244f, 70f), end = o(393f, 27f)))
        val line = Path().apply {
            moveTo(229f * sx, 70f * sy)
            cubicTo(275f * sx, 38f * sy, 330f * sx, 22f * sy, 393f * sx, 18f * sy)
        }
        drawPath(line, Color(0xFF2C7D5A), style = Stroke(width = 1.2.dp.toPx()))
    }
}

@Composable
internal fun LightSystemBarIcons() {
    val view = LocalView.current
    val context = LocalContext.current
    if (view.isInEditMode) return
    DisposableEffect(context) {
        val window = context.findActivity()?.window
        val controller = window?.let { WindowCompat.getInsetsController(it, view) }
        val previousStatus = controller?.isAppearanceLightStatusBars
        val previousNavigation = controller?.isAppearanceLightNavigationBars
        controller?.isAppearanceLightStatusBars = false
        controller?.isAppearanceLightNavigationBars = false
        onDispose {
            if (controller != null && previousStatus != null) controller.isAppearanceLightStatusBars = previousStatus
            if (controller != null && previousNavigation != null) controller.isAppearanceLightNavigationBars = previousNavigation
        }
    }
}

private fun Context.findActivity(): Activity? {
    var current: Context? = this
    while (current is ContextWrapper) {
        if (current is Activity) return current
        current = current.baseContext
    }
    return null
}

private fun backupName(name: String): String =
    name.map { if (it.isLetterOrDigit() || it == ' ' || it == '-' || it == '_') it else '_' }.joinToString("").trim().ifEmpty { "proyecto" }

fun formatTime(frames: Long, sampleRate: Int): String {
    val negative = frames < 0
    val totalMs = kotlin.math.abs(frames) * 1000L / sampleRate.coerceAtLeast(1)
    val minutes = totalMs / 60000
    val seconds = (totalMs / 1000) % 60
    val millis = totalMs % 1000
    return (if (negative) "-" else "") + "%d:%02d.%03d".format(minutes, seconds, millis)
}
