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
import androidx.compose.ui.text.TextRange
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.TextFieldValue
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

private val PickerColors = listOf(Color(0xFF2CAD75), Color(0xFFA7D74D), Color(0xFF4E9BE3), Color(0xFFED7C80))

@Composable
internal fun ProjectEditorDialog(
    project: Project?,
    viewModel: ProjectsViewModel,
    onDismiss: () -> Unit,
    onConfirm: (name: String, icon: String, cover: File?) -> Unit
) {
    val editing = project != null
    var field by rememberSaveable(project?.id, stateSaver = TextFieldValue.Saver) {
        val initial = project?.name ?: ""
        mutableStateOf(TextFieldValue(initial, TextRange(initial.length)))
    }
    val name = field.text
    val existingCover = remember(project) { project?.let { viewModel.coverOf(it) } }
    var icon by rememberSaveable(project?.id) {
        mutableStateOf(if (existingCover != null) ProjectIcon.IMAGE else ProjectIcon.normalize(project?.icon).let { if (it == ProjectIcon.IMAGE) ProjectIcon.WAVE else it })
    }
    var pendingPath by rememberSaveable(project?.id) { mutableStateOf<String?>(null) }
    var loading by remember { mutableStateOf(false) }
    var coverError by remember { mutableStateOf(false) }
    val pending = pendingPath?.let { File(it) }?.takeIf { it.isFile }
    val imageFile = pending ?: existingCover
    val placeholder = remember(project?.id) { if (editing) ProjectRepository.DEFAULT_NAME else viewModel.untitledName() }
    val cleaned = ProjectRepository.cleanName(name)
    val taken = cleaned.isNotEmpty() && viewModel.isNameTaken(cleaned, project?.id)
    val canConfirm = !loading && !taken && (!editing || cleaned.isNotEmpty())
    val picker = rememberLauncherForActivityResult(ActivityResultContracts.PickVisualMedia()) { uri ->
        if (uri != null) {
            loading = true
            coverError = false
            viewModel.prepareCover(uri) { file ->
                loading = false
                coverError = file == null
                if (file != null) {
                    viewModel.discardCover(pendingPath?.let { File(it) })
                    pendingPath = file.path
                    icon = ProjectIcon.IMAGE
                }
            }
        }
    }
    val pick = {
        runCatching { picker.launch(PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly)) }
            .onFailure { viewModel.pickerUnavailable() }
        Unit
    }
    val cancel = {
        viewModel.discardCover(pending)
        onDismiss()
    }
    val confirm = {
        if (canConfirm) {
            val finalIcon = if (icon == ProjectIcon.IMAGE && imageFile == null) ProjectIcon.WAVE else icon
            val unchanged = project != null &&
                cleaned == project.name &&
                pending == null &&
                finalIcon == (if (existingCover != null) ProjectIcon.IMAGE else ProjectIcon.normalize(project.icon))
            if (unchanged) {
                onDismiss()
            } else {
                onConfirm(name, finalIcon, if (finalIcon == ProjectIcon.IMAGE) pending else null)
                if (finalIcon != ProjectIcon.IMAGE) viewModel.discardCover(pending)
            }
        }
    }

    DsDialogFrame(onDismiss = cancel, border = Color(0x1FFFFFFF)) {
        Text(if (editing) "Renombrar proyecto" else "Nuevo proyecto", style = ds(23.sp, FontWeight.Bold, Color.White))
        Spacer(Modifier.height(20.dp))
        Row(verticalAlignment = Alignment.CenterVertically) {
            Text("Nombre del proyecto", style = ds(14.sp, FontWeight.Normal, Ds.Tenue), modifier = Modifier.weight(1f))
            Text(
                "${name.length}/${ProjectRepository.NAME_MAX}",
                style = ds(12.sp, FontWeight.Normal, if (name.length >= ProjectRepository.NAME_MAX) Ds.Rojo else Color(0xFF6E747B))
            )
        }
        Spacer(Modifier.height(8.dp))
        ProjectNameField(
            value = field,
            placeholder = placeholder,
            error = taken,
            onValue = { value ->
                val clean = value.text.replace('\n', ' ')
                field = if (clean.length <= ProjectRepository.NAME_MAX) {
                    value.copy(text = clean)
                } else {
                    val cut = clean.take(ProjectRepository.NAME_MAX)
                    value.copy(text = cut, selection = TextRange(minOf(value.selection.end, cut.length)))
                }
            },
            onDone = confirm
        )
        AnimatedVisibility(visible = taken) {
            Text(
                "Ya tienes un proyecto con este nombre",
                style = ds(12.5.sp, FontWeight.Medium, Ds.Rojo),
                modifier = Modifier.padding(top = 6.dp, start = 2.dp)
            )
        }
        Spacer(Modifier.height(20.dp))
        Text("Icono / Portada", style = ds(14.sp, FontWeight.Normal, Ds.Tenue))
        Spacer(Modifier.height(12.dp))
        Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
            ProjectIcon.symbols.forEachIndexed { index, symbol ->
                IconChoice(
                    selected = icon == symbol,
                    color = PickerColors[index],
                    label = symbol,
                    modifier = Modifier.weight(1f),
                    onClick = { icon = symbol }
                ) { selected ->
                    Icon(
                        painterResource(iconRes(symbol)),
                        contentDescription = null,
                        tint = if (selected) Color(0xFF52C994) else Ds.MosaicosOscuros[index],
                        modifier = Modifier.fillMaxSize(if (symbol == ProjectIcon.WAVE) 0.8f else 0.74f)
                    )
                }
            }
            UploadChoice(
                image = rememberCoverBitmap(imageFile),
                selected = icon == ProjectIcon.IMAGE && imageFile != null,
                loading = loading,
                modifier = Modifier.weight(1f),
                onClick = {
                    if (imageFile != null && icon != ProjectIcon.IMAGE) icon = ProjectIcon.IMAGE else pick()
                }
            )
        }
        AnimatedVisibility(visible = coverError) {
            Text(
                "No se pudo usar esa imagen, elige otra",
                style = ds(12.5.sp, FontWeight.Medium, Ds.Rojo),
                modifier = Modifier.padding(top = 10.dp, start = 2.dp)
            )
        }
        Spacer(Modifier.height(26.dp))
        Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
            DialogButton(
                text = "Cancelar",
                background = Color(0x0FFFFFFF),
                border = Color(0x26FFFFFF),
                textColor = Ds.Texto,
                enabled = true,
                onClick = cancel,
                modifier = Modifier.weight(1f)
            )
            DialogButton(
                text = if (editing) "Guardar" else "Crear proyecto",
                background = Ds.Verde,
                border = null,
                textColor = Color.White,
                enabled = canConfirm,
                onClick = confirm,
                modifier = Modifier.weight(1.35f)
            )
        }
    }
}

@Composable
private fun IconChoice(
    selected: Boolean,
    color: Color,
    label: String,
    modifier: Modifier,
    onClick: () -> Unit,
    content: @Composable (Boolean) -> Unit
) {
    val source = remember { MutableInteractionSource() }
    val shape = RoundedCornerShape(12.dp)
    val scale by animateFloatAsState(if (selected) 1f else 0.94f, spring(dampingRatio = 0.6f, stiffness = 500f), label = "choice")
    Box(modifier.aspectRatio(1f)) {
        Box(
            modifier = Modifier
                .fillMaxSize()
                .graphicsLayer {
                    scaleX = scale
                    scaleY = scale
                }
                .pressScale(source, 0.9f)
                .clip(shape)
                .background(if (selected) Color(0xFF14271F) else color)
                .border(if (selected) 2.dp else 0.dp, if (selected) Ds.Verde else Color.Transparent, shape)
                .clickable(interactionSource = source, indication = ripple(color = Color.White), role = Role.RadioButton, onClickLabel = label, onClick = onClick),
            contentAlignment = Alignment.Center
        ) {
            content(selected)
        }
        SelectedBadge(selected, Modifier.align(Alignment.TopEnd))
    }
}

@Composable
private fun UploadChoice(image: ImageBitmap?, selected: Boolean, loading: Boolean, modifier: Modifier, onClick: () -> Unit) {
    val source = remember { MutableInteractionSource() }
    val shape = RoundedCornerShape(12.dp)
    val dash = with(LocalDensity.current) { 4.dp.toPx() }
    Box(modifier.aspectRatio(1f)) {
        Box(
            modifier = Modifier
                .fillMaxSize()
                .pressScale(source, 0.9f)
                .clip(shape)
                .background(Color(0x0AFFFFFF))
                .drawBehind {
                    if (image == null || !selected) {
                        drawRoundRect(
                            color = Color(0x59FFFFFF),
                            cornerRadius = CornerRadius(12.dp.toPx()),
                            style = Stroke(width = 1.3.dp.toPx(), pathEffect = PathEffect.dashPathEffect(floatArrayOf(dash, dash * 0.8f)))
                        )
                    }
                }
                .clickable(interactionSource = source, indication = ripple(color = Color.White), role = Role.Button, onClickLabel = "Subir imagen", onClick = onClick),
            contentAlignment = Alignment.Center
        ) {
            when {
                loading -> CircularProgressIndicator(color = Ds.Verde, strokeWidth = 2.dp, modifier = Modifier.size(22.dp))
                image != null -> {
                    Image(
                        image,
                        contentDescription = "Portada elegida",
                        contentScale = ContentScale.Crop,
                        modifier = Modifier
                            .fillMaxSize()
                            .graphicsLayer { alpha = if (selected) 1f else 0.55f }
                    )
                    if (selected) {
                        Box(
                            Modifier
                                .fillMaxSize()
                                .border(2.dp, Ds.Verde, shape)
                        )
                        Text(
                            "Cambiar",
                            style = ds(10.sp, FontWeight.SemiBold, Color.White),
                            modifier = Modifier
                                .align(Alignment.BottomCenter)
                                .fillMaxWidth()
                                .background(Color(0x99000000))
                                .padding(vertical = 2.dp),
                            textAlign = TextAlign.Center
                        )
                    }
                }
                else -> Column(horizontalAlignment = Alignment.CenterHorizontally) {
                    Icon(painterResource(R.drawable.ds_plus), contentDescription = null, tint = Ds.Tenue, modifier = Modifier.size(22.dp))
                    Text("Subir", style = ds(12.sp, FontWeight.Medium, Ds.Tenue))
                }
            }
        }
        SelectedBadge(selected && !loading, Modifier.align(Alignment.TopEnd))
    }
}

@Composable
private fun SelectedBadge(visible: Boolean, modifier: Modifier) {
    AnimatedVisibility(
        visible = visible,
        enter = scaleIn(spring(dampingRatio = 0.5f, stiffness = 700f)) + fadeIn(),
        exit = scaleOut(tween(120)) + fadeOut(tween(120)),
        modifier = modifier.offset(x = 6.dp, y = (-6).dp)
    ) {
        Box(
            modifier = Modifier
                .size(21.dp)
                .clip(CircleShape)
                .background(Ds.Verde)
                .border(2.dp, Ds.Dialogo, CircleShape),
            contentAlignment = Alignment.Center
        ) {
            Icon(painterResource(R.drawable.ds_check), contentDescription = null, tint = Color.White, modifier = Modifier.size(13.dp))
        }
    }
}

@Composable
private fun ProjectNameField(value: TextFieldValue, placeholder: String, error: Boolean, onValue: (TextFieldValue) -> Unit, onDone: () -> Unit) {
    val focus = remember { FocusRequester() }
    var focused by remember { mutableStateOf(false) }
    val shape = RoundedCornerShape(13.dp)
    LaunchedEffect(Unit) {
        delay(150)
        runCatching { focus.requestFocus() }
    }
    val borderColor = when {
        error -> Ds.Rojo
        focused -> Ds.Verde
        else -> Ds.Borde
    }
    BasicTextField(
        value = value,
        onValueChange = onValue,
        singleLine = true,
        textStyle = ds(16.5.sp, FontWeight.Medium),
        cursorBrush = SolidColor(Ds.Verde),
        keyboardOptions = KeyboardOptions(capitalization = KeyboardCapitalization.Sentences, imeAction = ImeAction.Done),
        keyboardActions = KeyboardActions(onDone = { onDone() }),
        modifier = Modifier
            .fillMaxWidth()
            .focusRequester(focus)
            .onFocusChanged { focused = it.isFocused },
        decorationBox = { inner ->
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .heightIn(min = 54.dp)
                    .clip(shape)
                    .background(Color(0xFF12171B))
                    .border(1.5.dp, borderColor, shape)
                    .padding(horizontal = 16.dp, vertical = 15.dp),
                contentAlignment = Alignment.CenterStart
            ) {
                if (value.text.isEmpty()) {
                    Text(placeholder, style = ds(16.5.sp, FontWeight.Normal, Color(0xFF6E747B)), maxLines = 1, overflow = TextOverflow.Ellipsis)
                }
                inner()
            }
        }
    )
}

@Composable
internal fun DsDialogFrame(onDismiss: () -> Unit, border: Color, background: Brush? = null, content: @Composable ColumnScope.() -> Unit) {
    Dialog(onDismissRequest = onDismiss, properties = DialogProperties(usePlatformDefaultWidth = false)) {
        val visible = remember { MutableTransitionState(false).apply { targetState = true } }
        AnimatedVisibility(
            visibleState = visible,
            enter = scaleIn(spring(dampingRatio = 0.75f, stiffness = 520f), initialScale = 0.92f) + fadeIn(tween(160))
        ) {
            val shape = RoundedCornerShape(22.dp)
            Column(
                modifier = Modifier
                    .padding(horizontal = 16.dp, vertical = 24.dp)
                    .widthIn(max = 440.dp)
                    .fillMaxWidth()
                    .shadow(24.dp, shape)
                    .clip(shape)
                    .background(background ?: Brush.verticalGradient(listOf(Color(0xFF1E252B), Ds.Dialogo)))
                    .border(1.dp, border, shape)
                    .verticalScroll(rememberScrollState())
                    .padding(22.dp)
            ) {
                content()
            }
        }
    }
}

@Composable
internal fun DialogButton(
    text: String,
    background: Color,
    border: Color?,
    textColor: Color,
    enabled: Boolean,
    onClick: () -> Unit,
    modifier: Modifier
) {
    val source = remember { MutableInteractionSource() }
    val shape = RoundedCornerShape(15.dp)
    Box(
        modifier = modifier
            .pressScale(source, 0.95f)
            .height(52.dp)
            .graphicsLayer { alpha = if (enabled) 1f else 0.4f }
            .clip(shape)
            .background(background)
            .then(if (border != null) Modifier.border(1.dp, border, shape) else Modifier)
            .clickable(
                interactionSource = source,
                indication = ripple(color = Color.White),
                enabled = enabled,
                role = Role.Button,
                onClick = onClick
            ),
        contentAlignment = Alignment.Center
    ) {
        Text(text, style = ds(15.5.sp, FontWeight.SemiBold, textColor), maxLines = 1)
    }
}

@Composable
internal fun DeleteProjectDialog(project: Project, onDismiss: () -> Unit, onConfirm: () -> Unit) {
    val count = project.tracks.size
    DsDialogFrame(
        onDismiss = onDismiss,
        border = Color(0x59E5636A),
        background = Brush.verticalGradient(listOf(Color(0xFF261B1F), Color(0xFF181C21)))
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.Center,
            verticalAlignment = Alignment.CenterVertically
        ) {
            Icon(painterResource(R.drawable.ds_wave_off), contentDescription = null, tint = Color(0xFFFF7A80), modifier = Modifier.size(26.dp))
            Spacer(Modifier.width(10.dp))
            Text("Eliminar proyecto", style = ds(18.sp, FontWeight.Bold, Color(0xFFFF7A80)))
        }
        Spacer(Modifier.height(18.dp))
        Text(
            "¿Eliminar ${project.name}?",
            style = ds(21.sp, FontWeight.Bold, Color.White),
            maxLines = 2,
            overflow = TextOverflow.Ellipsis
        )
        Spacer(Modifier.height(8.dp))
        Text(
            buildAnnotatedString {
                if (count == 0) {
                    append("Se borrará permanentemente este proyecto.")
                } else {
                    append("Se borrarán permanentemente ")
                    withStyle(SpanStyle(fontWeight = FontWeight.Bold, color = Color.White)) {
                        append("$count ${if (count == 1) "pista" else "pistas"}")
                    }
                    append(" y toda la información de audio.")
                }
                append(" Esta acción no se puede deshacer.")
            },
            style = ds(14.5.sp, FontWeight.Normal, Color(0xFFB4B8BD))
        )
        Spacer(Modifier.height(24.dp))
        SlideToDelete(onConfirm = onConfirm)
        Spacer(Modifier.height(14.dp))
        DialogButton(
            text = "Cancelar",
            background = Color(0x12FFFFFF),
            border = Color(0x2EFFFFFF),
            textColor = Ds.Texto,
            enabled = true,
            onClick = onDismiss,
            modifier = Modifier.fillMaxWidth()
        )
    }
}

@Composable
private fun SlideToDelete(onConfirm: () -> Unit) {
    val haptics = LocalHapticFeedback.current
    val scope = rememberCoroutineScope()
    val drag = remember { Animatable(0f) }
    val target = remember { mutableFloatStateOf(0f) }
    var done by remember { mutableStateOf(false) }
    var armed by remember { mutableStateOf(false) }
    var dragging by remember { mutableStateOf(false) }
    val hintAlpha by animateFloatAsState(if (dragging || done) 0f else 1f, tween(if (dragging || done) 120 else 260), label = "hint")
    val confirmAction by rememberUpdatedState(onConfirm)
    BoxWithConstraints(
        Modifier
            .fillMaxWidth()
            .height(62.dp)
            .semantics {
                contentDescription = "Desliza para eliminar el proyecto"
                customActions = listOf(
                    CustomAccessibilityAction("Eliminar proyecto") {
                        confirmAction()
                        true
                    }
                )
            }
    ) {
        val density = LocalDensity.current
        val knob = 52.dp
        val inset = 5.dp
        val insetPx = with(density) { inset.toPx() }
        val trackWidth = maxWidth
        val maxPx = with(density) { (trackWidth - knob - inset * 2).toPx() }.coerceAtLeast(1f)
        val compact = trackWidth < 300.dp
        val tiny = trackWidth < 260.dp
        val progress = (drag.value / maxPx).coerceIn(0f, 1f)
        val pill = RoundedCornerShape(50)
        Box(
            Modifier
                .matchParentSize()
                .clip(pill)
                .background(Color(0xFF241316))
                .border(1.dp, Color(0x5CE5636A), pill)
        )
        Box(
            Modifier
                .fillMaxHeight()
                .width(with(density) { (drag.value + insetPx * 2).toDp() } + knob)
                .clip(pill)
                .background(Brush.horizontalGradient(listOf(Color(0x40E5484D), Color(0xA6D93B42))))
        )
        Row(
            modifier = Modifier
                .fillMaxSize()
                .padding(start = knob + inset * 2 + 6.dp, end = 48.dp)
                .graphicsLayer { alpha = hintAlpha },
            verticalAlignment = Alignment.CenterVertically
        ) {
            Chevrons()
            Spacer(Modifier.width(6.dp))
            Text(
                if (tiny) "Desliza" else "Desliza para eliminar",
                style = ds(if (compact) 13.5.sp else 14.5.sp, FontWeight.SemiBold, Color.White),
                maxLines = 1,
                softWrap = false
            )
        }
        TrashCan(
            open = ((progress - 0.35f) / 0.5f).coerceIn(0f, 1f),
            tint = lerpColor(Color(0xFF8E959C), Color(0xFFFF7A80), progress),
            modifier = Modifier
                .align(Alignment.CenterEnd)
                .padding(end = 15.dp)
                .size(27.dp)
        )
        Box(
            modifier = Modifier
                .align(Alignment.CenterStart)
                .offset { IntOffset((drag.value + insetPx).roundToInt(), 0) }
                .size(knob)
                .shadow(10.dp, CircleShape, ambientColor = Color(0xFFE5484D), spotColor = Color(0xFFE5484D))
                .clip(CircleShape)
                .background(Brush.verticalGradient(listOf(Color(0xFFF2626A), Color(0xFFD9363E))))
                .pointerInput(maxPx) {
                    detectHorizontalDragGestures(
                        onDragStart = {
                            if (!done) {
                                dragging = true
                                target.floatValue = drag.value
                                scope.launch { drag.stop() }
                            }
                        },
                        onDragEnd = {
                            dragging = false
                            if (!done) scope.launch {
                                if (target.floatValue >= maxPx * 0.86f) {
                                    done = true
                                    haptics.performHapticFeedback(HapticFeedbackType.LongPress)
                                    confirmAction()
                                    drag.animateTo(maxPx, tween(100))
                                } else {
                                    armed = false
                                    drag.animateTo(0f, spring(dampingRatio = 0.55f, stiffness = 380f))
                                }
                            }
                        },
                        onDragCancel = {
                            dragging = false
                            if (!done) scope.launch {
                                armed = false
                                drag.animateTo(0f, spring(dampingRatio = 0.55f, stiffness = 380f))
                            }
                        }
                    ) { change, amount ->
                        if (!done) {
                            change.consume()
                            val next = (target.floatValue + amount).coerceIn(0f, maxPx)
                            target.floatValue = next
                            scope.launch { drag.snapTo(next) }
                            val reached = next >= maxPx * 0.86f
                            if (next >= maxPx * 0.985f) {
                                done = true
                                dragging = false
                                haptics.performHapticFeedback(HapticFeedbackType.LongPress)
                                confirmAction()
                            } else {
                                if (reached && !armed) haptics.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                                armed = reached
                            }
                        }
                    }
                },
            contentAlignment = Alignment.Center
        ) {
            Icon(painterResource(R.drawable.ds_wave), contentDescription = null, tint = Color.White, modifier = Modifier.size(36.dp))
        }
    }
}

@Composable
private fun Chevrons() {
    val transition = rememberInfiniteTransition(label = "chevrons")
    val phase by transition.animateFloat(
        initialValue = 0f,
        targetValue = 1f,
        animationSpec = infiniteRepeatable(tween(1300, easing = LinearEasing), RepeatMode.Restart),
        label = "phase"
    )
    Row {
        for (i in 0 until 3) {
            val local = ((phase * 1.6f - i * 0.22f) % 1f + 1f) % 1f
            val glow = if (local < 0.5f) local * 2f else (1f - local) * 2f
            Icon(
                painterResource(R.drawable.ds_chevron),
                contentDescription = null,
                tint = Color(0xFFF26B72).copy(alpha = 0.3f + 0.7f * glow),
                modifier = Modifier
                    .size(13.dp)
                    .offset(x = (-4 * i).dp)
            )
        }
    }
}

@Composable
private fun TrashCan(open: Float, tint: Color, modifier: Modifier) {
    Box(modifier) {
        Icon(painterResource(R.drawable.ds_trash_body), contentDescription = null, tint = tint, modifier = Modifier.fillMaxSize())
        Icon(
            painterResource(R.drawable.ds_trash_lid),
            contentDescription = null,
            tint = tint,
            modifier = Modifier
                .fillMaxSize()
                .graphicsLayer {
                    transformOrigin = TransformOrigin(4.2f / 24f, 6.6f / 24f)
                    rotationZ = -38f * open
                    translationY = -2.dp.toPx() * open
                }
        )
    }
}
