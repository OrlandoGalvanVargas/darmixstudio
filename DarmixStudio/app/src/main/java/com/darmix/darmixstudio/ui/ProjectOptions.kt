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
import androidx.compose.animation.animateColorAsState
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
internal fun ProjectOptionsPopup(
    state: MutableTransitionState<Boolean>,
    cardWidthPx: Int,
    onDismiss: () -> Unit,
    onEdit: () -> Unit,
    onDuplicate: () -> Unit,
    onBackup: () -> Unit,
    onDelete: () -> Unit
) {
    val density = LocalDensity.current
    val kebabSpace = 50.dp
    val itemWidth = with(density) { ((cardWidthPx.toDp() - kebabSpace - 34.dp) / 4).coerceIn(52.dp, 66.dp) }
    val offsetX = with(density) { -kebabSpace.roundToPx() }
    Popup(
        alignment = Alignment.CenterEnd,
        offset = IntOffset(offsetX, 0),
        onDismissRequest = onDismiss,
        properties = PopupProperties(focusable = true)
    ) {
        AnimatedVisibility(
            visibleState = state,
            enter = fadeIn(tween(150)) + scaleIn(
                animationSpec = spring(dampingRatio = 0.72f, stiffness = 520f),
                initialScale = 0.55f,
                transformOrigin = TransformOrigin(1f, 0.5f)
            ),
            exit = fadeOut(tween(130)) + scaleOut(
                animationSpec = tween(150),
                targetScale = 0.7f,
                transformOrigin = TransformOrigin(1f, 0.5f)
            )
        ) {
            val pill = RoundedCornerShape(50)
            val appear = List(4) { index ->
                transition.animateFloat(
                    transitionSpec = { tween(durationMillis = 220, delayMillis = if (targetState == EnterExitState.Visible) 40 * (3 - index) else 0) },
                    label = "item$index"
                ) { if (it == EnterExitState.Visible) 1f else 0f }
            }
            Row(
                modifier = Modifier
                    .padding(8.dp)
                    .shadow(18.dp, pill, ambientColor = Color.Black, spotColor = Color.Black)
                    .clip(pill)
                    .background(Brush.verticalGradient(listOf(Color(0xFF252C33), Color(0xFF1B2127))))
                    .border(1.dp, Color(0xFF3A444B), pill)
                    .padding(horizontal = 9.dp, vertical = 7.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                OptionItem(R.drawable.ds_edit, "Renombrar", itemWidth, danger = false, appear = appear[0].value, onClick = onEdit)
                OptionItem(R.drawable.ds_copy_add, "Duplicar", itemWidth, danger = false, appear = appear[1].value, onClick = onDuplicate)
                OptionItem(R.drawable.ds_cloud_up, "Respaldo", itemWidth, danger = false, appear = appear[2].value, onClick = onBackup)
                OptionItem(R.drawable.ds_trash, "Eliminar", itemWidth, danger = true, appear = appear[3].value, onClick = onDelete)
            }
        }
    }
}

@Composable
private fun OptionItem(
    icon: Int,
    label: String,
    width: Dp,
    danger: Boolean,
    appear: Float,
    onClick: () -> Unit
) {
    val source = remember { MutableInteractionSource() }
    val pressed by source.collectIsPressedAsState()
    var active by remember { mutableStateOf(false) }
    val scope = rememberCoroutineScope()
    val lit = pressed || active
    val shift = with(LocalDensity.current) { 18.dp.toPx() }
    val spec = tween<Color>(if (lit) 90 else 260)
    val circle by animateColorAsState(
        when {
            danger -> if (lit) Color(0xFF52232A) else Color(0xFF3A1D21)
            lit -> Color(0xFF1C3428)
            else -> Color(0xFF262D34)
        },
        spec,
        label = "circle"
    )
    val ring by animateColorAsState(
        when {
            danger -> if (lit) Color(0xFFB4454E) else Color(0xFF74323A)
            lit -> Color(0xFF3C8F68)
            else -> Color(0xFF3D4850)
        },
        spec,
        label = "ring"
    )
    val tint by animateColorAsState(
        when {
            danger -> if (lit) Color(0xFFFF868C) else Color(0xFFF26B72)
            lit -> Color(0xFF52C994)
            else -> Color(0xFFCDD2D7)
        },
        spec,
        label = "tint"
    )
    val labelColor by animateColorAsState(
        when {
            danger -> if (lit) Color(0xFFFF868C) else Color(0xFFF26B72)
            lit -> Color(0xFF52C994)
            else -> Ds.Tenue
        },
        spec,
        label = "label"
    )
    Column(
        modifier = Modifier
            .width(width)
            .graphicsLayer {
                alpha = appear
                translationX = (1f - appear) * shift
            }
            .pressScale(source, 0.88f)
            .clip(RoundedCornerShape(14.dp))
            .clickable(
                interactionSource = source,
                indication = null,
                enabled = !active,
                role = Role.Button,
                onClick = {
                    active = true
                    scope.launch {
                        delay(150)
                        onClick()
                    }
                }
            )
            .padding(vertical = 2.dp),
        horizontalAlignment = Alignment.CenterHorizontally
    ) {
        Box(
            modifier = Modifier
                .size(42.dp)
                .clip(CircleShape)
                .background(circle)
                .border(1.dp, ring, CircleShape),
            contentAlignment = Alignment.Center
        ) {
            Icon(painterResource(icon), contentDescription = null, tint = tint, modifier = Modifier.size(21.dp))
        }
        Spacer(Modifier.height(5.dp))
        Text(label, style = ds(11.sp, FontWeight.Medium, labelColor), maxLines = 1, softWrap = false)
    }
}
