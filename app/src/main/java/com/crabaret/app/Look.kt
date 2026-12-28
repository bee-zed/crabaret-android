package com.crabaret.app

import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsFocusedAsState
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.statusBars
import androidx.compose.foundation.layout.windowInsetsTopHeight
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicText
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.ReadOnlyComposable
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.runtime.withFrameMillis
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ColorFilter
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.drawOutline
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.translate
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.graphics.vector.addPathNodes
import androidx.compose.ui.graphics.vector.rememberVectorPainter
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.ExperimentalTextApi
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.Font
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontVariation
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.VisualTransformation
import androidx.lifecycle.compose.LifecycleEventEffect
import androidx.lifecycle.Lifecycle
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.TextUnit
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.em
import androidx.compose.ui.unit.sp

/** The same roles and values as the web app: jellyfin-web/src/apps/modern/styles/tokens.scss */
class Colors(val ground: Color, val surface: Color, val raised: Color, val text: Color, val muted: Color, val faint: Color, val accent: Color, val onAccent: Color, val primary: Color, val onPrimary: Color,
    val tonal: Color, val line: Color, val control: Color, val glass: Color, val star: Color, val positive: Color, val negative: Color)
val Dark = Colors(Color(0xFF0B0C0E), Color(0xFF15171A), Color(0xFF1D2024), Color(0xFFF4F5F7), Color(0xFFB9BEC6), Color(0xFF9AA0A9), Color(0xFF35B8F0), Color(0xFF03141C), Color.White, Color(0xFF0B0C0E),
    Color(0x1FFFFFFF), Color(0x14FFFFFF), Color(0x66FFFFFF), Color(0xF0101215), Color(0xFFF5C518), Color(0xFF3FC07A), Color(0xFFF0566F))
val Light = Colors(Color(0xFFF7F8FA), Color.White, Color(0xFFECEEF2), Color(0xFF101216), Color(0xFF4B515C), Color(0xFF5F6672), Color(0xFF0077B6), Color.White, Color(0xFF111317), Color.White,
    Color(0x120C0E12), Color(0x1A0C0E12), Color(0x800C0E12), Color(0xF0FAFBFC), Color(0xFFB7860B), Color(0xFF1F7A4C), Color(0xFFC4242A))
val LocalColors = staticCompositionLocalOf { Dark }
/** Pictures of films, and the player, stay dark in every theme: white text over a dark shade reads on any picture */
@Composable
fun OnArt(content: @Composable () -> Unit) = CompositionLocalProvider(LocalColors provides Dark, content = content)

object Ui {
    val ground @Composable @ReadOnlyComposable get() = LocalColors.current.ground; val surface @Composable @ReadOnlyComposable get() = LocalColors.current.surface; val raised @Composable @ReadOnlyComposable get() = LocalColors.current.raised
    val text @Composable @ReadOnlyComposable get() = LocalColors.current.text; val muted @Composable @ReadOnlyComposable get() = LocalColors.current.muted; val faint @Composable @ReadOnlyComposable get() = LocalColors.current.faint
    val accent @Composable @ReadOnlyComposable get() = LocalColors.current.accent; val onAccent @Composable @ReadOnlyComposable get() = LocalColors.current.onAccent; val primary @Composable @ReadOnlyComposable get() = LocalColors.current.primary; val onPrimary @Composable @ReadOnlyComposable get() = LocalColors.current.onPrimary
    val tonal @Composable @ReadOnlyComposable get() = LocalColors.current.tonal; val line @Composable @ReadOnlyComposable get() = LocalColors.current.line; val control @Composable @ReadOnlyComposable get() = LocalColors.current.control; val glass @Composable @ReadOnlyComposable get() = LocalColors.current.glass
    val star @Composable @ReadOnlyComposable get() = LocalColors.current.star; val positive @Composable @ReadOnlyComposable get() = LocalColors.current.positive; val negative @Composable @ReadOnlyComposable get() = LocalColors.current.negative
    val pill = CircleShape; val media = RoundedCornerShape(10.dp); val panel = RoundedCornerShape(16.dp); val sheet = RoundedCornerShape(topStart = 22.dp, topEnd = 22.dp); val small = RoundedCornerShape(8.dp)
    val side = 16.dp
    @OptIn(ExperimentalTextApi::class)
    val font = FontFamily(listOf(400, 500, 600, 700, 800).map { Font(R.font.inter, FontWeight(it), variationSettings = FontVariation.Settings(FontVariation.weight(it))) })
}

@Composable
fun Text(s: String, modifier: Modifier = Modifier, size: TextUnit = 15.sp, weight: Int = 400, color: Color = Ui.text, lines: Int = Int.MAX_VALUE, align: TextAlign = TextAlign.Start, leading: Float = 1.45f, tight: Boolean = false, onCut: ((Boolean) -> Unit)? = null) =
    BasicText(s, modifier, TextStyle(color, size, FontWeight(weight), fontFamily = Ui.font, textAlign = align, lineHeight = (size.value * leading).sp, letterSpacing = if (tight) (-0.02).em else TextUnit.Unspecified), maxLines = lines, overflow = TextOverflow.Ellipsis, onTextLayout = { onCut?.invoke(it.hasVisualOverflow) })

/** Icons on a 24 by 24 field, drawn for this app */
object Icons {
    private fun lines(vararg d: String) = make(false, d); private fun solid(vararg d: String) = make(true, d)
    private fun make(fill: Boolean, d: Array<out String>) = ImageVector.Builder(defaultWidth = 24.dp, defaultHeight = 24.dp, viewportWidth = 24f, viewportHeight = 24f).apply {
        d.forEach { addPath(addPathNodes(it), fill = if (fill) SolidColor(Color.Black) else null, stroke = SolidColor(Color.Black), strokeLineWidth = if (fill) 1.2f else 1.9f, strokeLineCap = StrokeCap.Round, strokeLineJoin = StrokeJoin.Round) }
    }.build()
    val play = solid("M8 5.5L18.5 12L8 18.5Z"); val pause = solid("M7 5.5H9.6V18.5H7Z", "M14.4 5.5H17V18.5H14.4Z")
    val home = lines("M4 11L12 4.2L20 11V19.5H14.5V14H9.5V19.5H4Z"); val homeOn = solid("M4 11L12 4.2L20 11V19.5H14.5V14H9.5V19.5H4Z")
    val search = lines("M10.8 4.5A6.3 6.3 0 1 1 10.8 17.1A6.3 6.3 0 1 1 10.8 4.5", "M15.5 15.5L20 20")
    private const val HEART = "M12 19.8C5.6 15.6 3.8 12.4 3.8 9.3C3.8 6.8 5.7 4.9 8 4.9C9.7 4.9 11.2 5.8 12 7.3C12.8 5.8 14.3 4.9 16 4.9C18.3 4.9 20.2 6.8 20.2 9.3C20.2 12.4 18.4 15.6 12 19.8Z"
    val heart = lines(HEART); val heartOn = solid(HEART)
    val person = lines("M12 4.2A3.9 3.9 0 1 1 12 12A3.9 3.9 0 1 1 12 4.2", "M4.8 20C5.4 16.6 8.4 14.8 12 14.8S18.6 16.6 19.2 20"); val back = lines("M14.8 5L7.8 12L14.8 19"); val next = lines("M9.2 5L16.2 12L9.2 19")
    val check = lines("M5 12.6L9.8 17.4L19.2 7.4"); val uncheck = lines("M5 12.6L9.8 17.4L19.2 7.4", "M4.5 4.5L19.5 19.5"); val selectAll = lines("M4.5 4.5H19.5V19.5H4.5Z", "M8 12.2L11 15.2L16.5 9.5"); val close = lines("M6 6L18 18", "M18 6L6 18"); val sort = lines("M4.5 7H19.5", "M7.5 12H16.5", "M10.5 17H13.5")
    val star = solid("M12 4.2L14.4 9.2L19.8 9.9L15.8 13.7L16.8 19.2L12 16.5L7.2 19.2L8.2 13.7L4.2 9.9L9.6 9.2Z"); val restart = lines("M5 12A7 7 0 1 0 7.6 6.6", "M8 3.4L7.2 7L10.8 7.8")
    val words = lines("M4 5.5H20V18.5H4Z", "M7.2 12H11", "M13.6 12H16.8", "M7.2 15.2H14"); val sound = lines("M4.5 9.5H8L12.5 5.8V18.2L8 14.5H4.5Z", "M16 9A4.2 4.2 0 0 1 16 15", "M18.4 6.6A7.6 7.6 0 0 1 18.4 17.4")
    val quality = lines("M3.5 5.5H20.5V18.5H3.5Z", "M7 9.2V14.8", "M10.6 9.2V14.8", "M7 12H10.6", "M13.8 9.2V14.8H14.4A2.8 2.8 0 0 0 14.4 9.2Z"); val skip = solid("M6 6L14.5 12L6 18Z", "M17 6H18V18H17Z"); val previous = solid("M18 6L9.5 12L18 18Z", "M6 6H7V18H6Z"); val full = lines("M4.5 9V4.5H9", "M15 4.5H19.5V9", "M19.5 15V19.5H15", "M9 19.5H4.5V15"); val fullOff = lines("M9 4.5V9H4.5", "M19.5 9H15V4.5", "M15 19.5V15H19.5", "M4.5 15H9V19.5"); val zoom = lines("M10.8 4.5A6.3 6.3 0 1 1 10.8 17.1A6.3 6.3 0 1 1 10.8 4.5", "M15.5 15.5L20 20", "M10.8 8V13.6", "M8 10.8H13.6")
    val gear = lines("M12 6.2A5.8 5.8 0 1 1 12 17.8A5.8 5.8 0 1 1 12 6.2", "M12 9.8A2.2 2.2 0 1 1 12 14.2A2.2 2.2 0 1 1 12 9.8", "M12 6V3.6", "M12 20.4V18", "M18 12H20.4", "M3.6 12H6", "M16.2 7.8L17.9 6.1", "M6.1 17.9L7.8 16.2", "M16.2 16.2L17.9 17.9", "M6.1 6.1L7.8 7.8")
    val folder = lines("M3.8 6.5H9.6L11.6 8.8H20.2V18.5H3.8Z"); val up = lines("M12 19V5.5", "M6 11.2L12 5.2L18 11.2"); val add = lines("M12 5V19", "M5 12H19")
    val sun = lines("M12 8A4 4 0 1 1 12 16A4 4 0 1 1 12 8", "M12 5V3", "M12 21V19", "M19 12H21", "M3 12H5", "M17 7L18.4 5.6", "M5.6 18.4L7 17", "M17 17L18.4 18.4", "M5.6 5.6L7 7"); val outside = lines("M10.5 5.5H5V19H18.5V13.5", "M14 4.5H19.5V10", "M19.2 4.8L11.5 12.5")
    val chapters = lines("M4.5 6.5H6", "M9.5 6.5H19.5", "M4.5 12H6", "M9.5 12H19.5", "M4.5 17.5H6", "M9.5 17.5H19.5"); val moon = lines("M19.2 14.2A7.8 7.8 0 1 1 9.8 4.8A6.2 6.2 0 0 0 19.2 14.2Z")
    val speed = lines("M5.6 17.6A8.2 8.2 0 1 1 18.4 17.6", "M12 13.2L15.6 8.8"); val window = lines("M20 11.5V5.5H4V18.5H11", "M14 14H20.5V19H14Z")
    val more = solid("M5.6 11.2A.8 .8 0 1 1 5.6 12.8A.8 .8 0 1 1 5.6 11.2", "M12 11.2A.8 .8 0 1 1 12 12.8A.8 .8 0 1 1 12 11.2", "M18.4 11.2A.8 .8 0 1 1 18.4 12.8A.8 .8 0 1 1 18.4 11.2")
    private const val PHONE = "M8.6 6.5H15.4V17.5H8.6Z"; val turn = lines(PHONE, "M4.2 14.5A8.2 8.2 0 0 1 8 4.8", "M5.2 4.2L8.3 4.6L7.6 7.6", "M19.8 9.5A8.2 8.2 0 0 1 16 19.2", "M18.8 19.8L15.7 19.4L16.4 16.4")
    private const val CASE = "M6 11H18V19.5H6Z"; val lock = lines(CASE, "M8.5 11V8A3.5 3.5 0 0 1 15.5 8V11"); val unlock = lines(CASE, "M8.5 11V8A3.5 3.5 0 0 1 15.1 6.6")
    private const val EYE = "M3 12C5 8.2 8.2 6.2 12 6.2S19 8.2 21 12C19 15.8 15.8 17.8 12 17.8S5 15.8 3 12Z"; private const val PUPIL = "M12 9.4A2.6 2.6 0 1 1 12 14.6A2.6 2.6 0 1 1 12 9.4"; val eye = lines(EYE, PUPIL); val eyeOff = lines(EYE, PUPIL, "M4.5 4.5L19.5 19.5")
    val server = lines("M4.5 5H19.5V10.5H4.5Z", "M4.5 13.5H19.5V19H4.5Z", "M8 7.8H8.1", "M8 16.2H8.1", "M12 7.8H16", "M12 16.2H16")
    val music = lines("M9.4 17V6.6L18.4 4.8V15.2", "M6.9 14.5A2.5 2.5 0 1 1 6.9 19.5A2.5 2.5 0 1 1 6.9 14.5", "M15.9 12.7A2.5 2.5 0 1 1 15.9 17.7A2.5 2.5 0 1 1 15.9 12.7"); val grip = lines("M5 9.2H19", "M5 14.8H19"); val later = lines("M6.5 5.5L13 12L6.5 18.5", "M12.5 5.5L19 12L12.5 18.5"); val sooner = lines("M17.5 5.5L11 12L17.5 18.5", "M11.5 5.5L5 12L11.5 18.5")
    private const val SHELF = "M4.5 5H8.5V19H4.5Z"; private const val BOOK = "M11 5H15V19H11Z"; val library = lines(SHELF, BOOK, "M17.4 6.2L19.9 5.6L21 18.4L18.5 19"); val libraryOn = solid(SHELF, BOOK, "M17.4 6.2L19.9 5.6L21 18.4L18.5 19Z")
    val film = lines("M4 5H20V19H4Z", "M8 5V19", "M16 5V19", "M4 9.7H8", "M4 14.3H8", "M16 9.7H20", "M16 14.3H20"); val screen = lines("M3.5 5.5H20.5V16H3.5Z", "M8.5 19.5H15.5"); val leave = lines("M13.5 4.5H5V19.5H13.5", "M10 12H20", "M16.4 8.2L20.2 12L16.4 15.8")
    val rewind = lines("M5 12A7 7 0 1 0 7.6 6.6", "M8 3.4L7.2 7L10.8 7.8"); val forward = lines("M19 12A7 7 0 1 1 16.4 6.6", "M16 3.4L16.8 7L13.2 7.8")
}
@Composable
fun Icon(i: ImageVector, size: Dp = 22.dp, color: Color = Ui.text, words: String? = null) = Image(rememberVectorPainter(i), words, Modifier.size(size), colorFilter = ColorFilter.tint(color))

/** Something to tap: it dims while it is pressed, and has an outline while a keyboard or a remote control points at it. [shape]: what the outline follows. */
@Composable
fun Modifier.tap(words: String? = null, on: Boolean = true, role: Role = Role.Button, held: (() -> Unit)? = null, shape: Shape = Ui.media, does: () -> Unit): Modifier {
    val s = remember { MutableInteractionSource() }; val down by s.collectIsPressedAsState(); val here by s.collectIsFocusedAsState(); val ring = Ui.accent
    // Not alpha(): that adds and removes a layer, and what is behind a button that is switched on was then not drawn again
    val strong = if (!on) 0.45f else if (down) 0.62f else 1f
    return this.graphicsLayer { alpha = strong }.then(if (here) Modifier.drawWithContent { drawContent(); val w = 2.dp.toPx(); translate(w / 2, w / 2) { drawOutline(shape.createOutline(Size(size.width - w, size.height - w), layoutDirection, this), ring, style = Stroke(w)) } } else Modifier).then(if (held == null) Modifier.clickable(s, null, on, words, role, does) else Modifier.combinedClickable(s, null, on, words, role, "Select", held, onClick = does))
}
@Composable
fun IconButton(i: ImageVector, words: String, modifier: Modifier = Modifier, color: Color = Ui.text, size: Dp = 22.dp, place: Dp = 48.dp, ground: Color = Color.Transparent, on: Boolean = true, does: () -> Unit) =
    Box(modifier.hint(words).size(place).clip(Ui.pill).background(ground).tap(on = on, shape = Ui.pill, does = does).semantics { contentDescription = words }, Alignment.Center) { Icon(i, size, color) }

@Composable
fun Button(s: String, modifier: Modifier = Modifier, icon: ImageVector? = null, main: Boolean = true, on: Boolean = true, shape: Shape = Ui.pill, does: () -> Unit) =
    Row(modifier.heightIn(min = 48.dp).tap(on = on, shape = shape, does = does).clip(shape).background(if (main) Ui.primary else Ui.tonal).padding(horizontal = 22.dp, vertical = 10.dp), Arrangement.Center, Alignment.CenterVertically) {
        val c = if (main) Ui.onPrimary else Ui.text
        if (icon != null) { Icon(icon, 20.dp, c); Spacer(Modifier.width(8.dp)) }
        Text(s, weight = 600, color = c, lines = 2, align = TextAlign.Center, leading = 1.3f)
    }
@Composable
fun Chip(s: String, chosen: Boolean, does: () -> Unit) =
    Box(Modifier.heightIn(min = 40.dp).clip(Ui.pill).background(if (chosen) Ui.primary else Ui.tonal).tap(shape = Ui.pill, does = does).padding(horizontal = 16.dp), Alignment.Center) { Text(s, size = 14.sp, weight = 600, color = if (chosen) Ui.onPrimary else Ui.text, lines = 1) }

/** Goes up when a form is sent: passwords that were shown are hidden again */
object Secrets { var turn by mutableIntStateOf(0); private set; fun hide() { turn++ } }
/** [secret]: dots instead of letters, with a button that shows them. The keyboard stays one for passwords meanwhile, so it learns nothing. */
@Composable
fun Field(value: String, label: String, modifier: Modifier = Modifier, keys: KeyboardOptions = KeyboardOptions.Default, secret: Boolean = false, icon: ImageVector? = null, hint: String = label, on: Boolean = true, done: () -> Unit = {}, change: (String) -> Unit) {
    var shown by remember(Secrets.turn) { mutableStateOf(false) }
    if (secret) LifecycleEventEffect(Lifecycle.Event.ON_STOP) { shown = false }
    BasicTextField(value, change, modifier.fillMaxWidth().semantics { contentDescription = label }, on, textStyle = TextStyle(if (on) Ui.text else Ui.muted, 16.sp, FontWeight.Medium, fontFamily = Ui.font), singleLine = true, keyboardOptions = keys, keyboardActions = KeyboardActions(onAny = { done() }), visualTransformation = if (secret && !shown) PasswordVisualTransformation() else VisualTransformation.None, cursorBrush = SolidColor(Ui.accent)) { inner ->
        Row(Modifier.heightIn(min = 52.dp).clip(Ui.small).background(if (on) Ui.raised else Ui.surface).padding(start = 14.dp, end = if (secret) 2.dp else 14.dp), verticalAlignment = Alignment.CenterVertically) {
            if (icon != null) { Icon(icon, 20.dp, Ui.faint); Spacer(Modifier.width(10.dp)) }
            Box(Modifier.weight(1f)) { if (value.isEmpty()) Text(hint, size = 16.sp, color = Ui.faint, lines = 1); inner() }
            if (icon != null && value.isNotEmpty()) IconButton(Icons.close, "Clear", size = 18.dp, place = 44.dp) { change("") }
            if (!on) Icon(Icons.lock, 18.dp, Ui.faint)
            if (secret) IconButton(if (shown) Icons.eyeOff else Icons.eye, (if (shown) "Hide " else "Show ") + if (label.endsWith("key")) "key" else "password", color = Ui.muted) { shown = !shown }
        }
    }
}

/** Keeps the clock and the battery readable when content moves under them */
@Composable
fun TopShade(on: Boolean) { if (on) Box(Modifier.fillMaxWidth().windowInsetsTopHeight(WindowInsets.statusBars).background(Ui.ground.copy(alpha = 0.9f))) }
@Composable
fun Waiting(modifier: Modifier = Modifier, size: Dp = 34.dp) {
    var turn by remember { mutableFloatStateOf(0f) }
    LaunchedEffect(Unit) { while (true) withFrameMillis { turn = (it % 1000) * 0.36f } }
    val ring = Ui.tonal; val accent = Ui.accent
    Box(modifier.size(size).semantics { contentDescription = "Loading" }.drawBehind { val w = 3.dp.toPx(); drawArc(ring, 0f, 360f, false, style = Stroke(w)); drawArc(accent, turn, 90f, false, style = Stroke(w, cap = StrokeCap.Round)) })
}
