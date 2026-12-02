package com.memelab.editor.text

import android.app.Activity
import android.graphics.Color as AndroidColor
import android.graphics.Typeface
import android.view.ViewGroup
import android.widget.FrameLayout
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.gestures.detectDragGestures
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.animation.animateColorAsState
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.semantics.Role
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.graphics.nativeCanvas
import androidx.compose.ui.graphics.drawscope.drawIntoCanvas
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.Font
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.platform.ComposeView
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.ViewCompositionStrategy
import com.memelab.editor.CaptionItem
import com.memelab.editor.R
import com.memelab.editor.ui.StudioColors
import com.memelab.editor.ui.StudioIconButton
import com.memelab.editor.ui.StudioSliderRow
import com.memelab.editor.ui.StudioSwatch
import com.memelab.editor.ui.StudioSwatchColors
import com.memelab.editor.ui.StudioTnum
import com.memelab.editor.ui.StudioToggleChip
import java.io.File

private const val BG = 0xFF0B0B0D
private const val CANVAS_BG = 0xFF0B0B0D
private const val CARD_BG = 0xFF16161A
private const val ACCENT = 0xFFFFFFFF

private data class FontChoice(
    val name: String,
    val family: String,
    val custom: Boolean = false
)

private val bundledFontNames = listOf(
    "Cabin", "Cabin Bold", "Comic Neue", "Comic Neue Bold", "GFS Didot",
    "FreeSans", "FreeSerif", "FreeMono", "Amiri", "Cantarell"
)

private fun installBundledFonts(activity: Activity): List<FontChoice> {
    val fontsDir = File(activity.filesDir, "memelab_fonts").apply { mkdirs() }
    val assetFiles = listOf(
        "Cabin-Regular.otf", "Cabin-Bold.otf", "ComicNeue-Regular.otf", "ComicNeue-Bold.otf",
        "GFS-Didot.otf", "FreeSans.otf", "FreeSerif.otf", "FreeMono.otf", "Amiri-Regular.ttf",
        "Cantarell-VF.otf"
    )
    assetFiles.forEach { name ->
        val destination = File(fontsDir, name)
        if (!destination.exists() || destination.length() == 0L) {
            activity.assets.open("fonts/$name").use { input -> destination.outputStream().use(input::copyTo) }
        }
    }
    return assetFiles.mapIndexed { index, filename ->
        FontChoice(bundledFontNames[index], File(fontsDir, filename).absolutePath, true)
    }
}


object TextTool {

    fun show(
        activity: Activity,
        existing: CaptionItem? = null,
        defaultColor: Int = AndroidColor.WHITE,
        onFillColorChanged: ((Int) -> Unit)? = null,
        onApply: (CaptionItem) -> Unit
    ) {

        val root = activity.findViewById<ViewGroup>(
            android.R.id.content
        ) ?: return

        val fontChoices = installBundledFonts(activity)

        val initial = existing?.copy() ?: CaptionItem(
            text = "",
            color = defaultColor,
            xRatio = 0.5f,
            yRatio = 0.5f
        )

        val overlay = FrameLayout(activity).apply {
            layoutParams = ViewGroup.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT,
                ViewGroup.LayoutParams.MATCH_PARENT
            )
            setBackgroundColor(0xFF0B0B0D.toInt())
            elevation = 1000f
        }

        val composeView = ComposeView(activity).apply {

            setViewCompositionStrategy(
                ViewCompositionStrategy.DisposeOnDetachedFromWindow
            )

            setContent {

                val dialogTheme = darkColorScheme(
                    primary = Color(ACCENT),
                    onPrimary = Color(0xFF18181B),
                    background = Color(BG),
                    onBackground = Color.White,
                    surface = Color(CARD_BG),
                    onSurface = Color.White,
                    surfaceVariant = Color(0xFF222228),
                    onSurfaceVariant = Color(0xFFA1A1AA)
                )

                MaterialTheme(colorScheme = dialogTheme) {

                    TextEditorScreen(
                        initial = initial,
                        fontChoices = fontChoices,
                        onCancel = {
                            root.removeView(overlay)
                        },
                        onApply = { result ->

                            onFillColorChanged?.invoke(result.color)

                            onApply(result)

                            root.removeView(overlay)
                        }
                    )
                }
            }
        }

        overlay.addView(
            composeView,
            FrameLayout.LayoutParams(
                FrameLayout.LayoutParams.MATCH_PARENT,
                FrameLayout.LayoutParams.MATCH_PARENT
            )
        )

        root.addView(overlay)
    }
}

@Composable
private fun TextEditorScreen(
    initial: CaptionItem,
    fontChoices: List<FontChoice>,
    onCancel: () -> Unit,
    onApply: (CaptionItem) -> Unit
) {

    var text by remember {
        mutableStateOf(initial.text)
    }

    var fillColor by remember {
        mutableIntStateOf(initial.color)
    }

    var outlineColor by remember {
        mutableIntStateOf(initial.outlineColor)
    }

    var fontSize by remember {
        mutableFloatStateOf(
            initial.fontSizeSp.coerceIn(12f, 72f)
        )
    }

    var bold by remember {
        mutableStateOf(initial.bold)
    }

    var italic by remember {
        mutableStateOf(initial.italic)
    }

    var outlineEnabled by remember {
        mutableStateOf(initial.outlineEnabled)
    }

    var outlineWidth by remember {
        mutableFloatStateOf(
            initial.outlineWidth.coerceIn(0.02f, 0.35f)
        )
    }

    var fontFamily by remember {
        mutableStateOf(initial.fontFamily)
    }

    var activeColor by remember {
        mutableStateOf(true)
    }

    var fontPopupExpanded by remember { mutableStateOf(false) }

    val displayedFonts = fontChoices

    // Curated Dark Studio palette: avoid the legacy neon preset row.
    val colors = StudioSwatchColors

    fun updateCurrentColor(value: Int) {

        if (activeColor) {
            fillColor = value
        } else {
            outlineColor = value
        }
    }

    // The preview backdrop adapts so dark ink (or light ink) never disappears into it.
    val fillLum = Color(fillColor).luminance()
    val outlineLum = Color(outlineColor).luminance()
    val needsLightBackdrop = fillLum < 0.1f && !(outlineEnabled && outlineLum > 0.5f)
    val previewBackdrop by animateColorAsState(
        targetValue = if (needsLightBackdrop) Color(0xFFE4E4E7) else StudioColors.Canvas,
        label = "previewBackdrop"
    )

    Column(
        modifier = Modifier
            .fillMaxSize()
            .background(StudioColors.Canvas)
            .windowInsetsPadding(WindowInsets.safeDrawing)
            .imePadding()
    ) {

        // HEADER

        Row(
            modifier = Modifier
                .fillMaxWidth()
                .height(60.dp)
                .padding(horizontal = 8.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {

            StudioIconButton(
                icon = R.drawable.ic_chevron_left,
                description = "Back",
                onClick = onCancel
            )

            Text(
                text = "Text",
                color = Color.White,
                fontSize = 18.sp,
                fontWeight = FontWeight.SemiBold,
                modifier = Modifier
                    .weight(1f)
                    .padding(start = 4.dp)
            )

            // Font selector lives in the header so its list no longer competes
            // with the keyboard or the bottom editing controls.
            Row(
                modifier = Modifier
                    .height(38.dp)
                    .clip(RoundedCornerShape(19.dp))
                    .background(StudioColors.Chip)
                    .border(1.dp, StudioColors.Hairline, RoundedCornerShape(19.dp))
                    .clickable(role = Role.Button) { fontPopupExpanded = true }
                    .padding(start = 14.dp, end = 10.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text(
                    fontChoices.firstOrNull { it.family == fontFamily }?.name ?: "Font",
                    color = Color.White,
                    fontSize = 12.5.sp,
                    fontWeight = FontWeight.Medium,
                    maxLines = 1,
                    modifier = Modifier.widthIn(max = 110.dp)
                )
                Spacer(Modifier.width(4.dp))
                Icon(
                    painterResource(R.drawable.ic_chevron_down),
                    contentDescription = null,
                    tint = StudioColors.Muted,
                    modifier = Modifier.size(16.dp)
                )
            }
            Spacer(Modifier.width(8.dp))

            Row(
                modifier = Modifier
                    .height(38.dp)
                    .alpha(if (text.isNotBlank()) 1f else 0.4f)
                    .clip(RoundedCornerShape(19.dp))
                    .background(Color.White)
                    .clickable(role = Role.Button) {

                        if (text.isNotBlank()) {

                            onApply(
                                initial.copy(
                                    text = text,
                                    color = fillColor,
                                    fontFamily = fontFamily,
                                    fontSizeSp = fontSize,
                                    bold = bold,
                                    italic = italic,
                                    outlineEnabled = outlineEnabled,
                                    outlineColor = outlineColor,
                                    outlineWidth = outlineWidth
                                )
                            )
                        }
                    }
                    .padding(horizontal = 16.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Icon(
                    painterResource(R.drawable.ic_check),
                    contentDescription = null,
                    tint = StudioColors.OnLight,
                    modifier = Modifier.size(18.dp)
                )
                Spacer(Modifier.width(6.dp))
                Text(
                    "Done",
                    color = StudioColors.OnLight,
                    fontSize = 13.5.sp,
                    fontWeight = FontWeight.Bold
                )
            }
        }

        // LIVE PREVIEW

        Box(
            modifier = Modifier
                .fillMaxWidth()
                .weight(1.2f)
                .padding(horizontal = 16.dp, vertical = 6.dp)
                .clip(RoundedCornerShape(20.dp))
                .background(previewBackdrop)
                .border(1.dp, StudioColors.Hairline, RoundedCornerShape(20.dp))
                .padding(20.dp),
            contentAlignment = Alignment.Center
        ) {

            val previewFamily = composeFontFamily(fontFamily)
            val previewStrokePx = with(LocalDensity.current) {
                (fontSize.sp.toPx() * outlineWidth).coerceAtLeast(0.5f)
            }
            val previewStyle = TextStyle(
                fontSize = fontSize.sp,
                fontWeight = if (bold) FontWeight.Bold else FontWeight.Normal,
                fontStyle = if (italic) FontStyle.Italic else FontStyle.Normal,
                fontFamily = previewFamily,
                textAlign = androidx.compose.ui.text.style.TextAlign.Center,
                lineHeight = (fontSize * 1.2f).sp
            )

            // Both layers share identical text, typography, width and alignment.
            // This prevents the outline from appearing offset like a shadow.
            Box(
                modifier = Modifier.fillMaxWidth(),
                contentAlignment = Alignment.Center
            ) {
                if (outlineEnabled && text.isNotEmpty()) {
                    Text(
                        text = text,
                        modifier = Modifier.fillMaxWidth(),
                        style = previewStyle.copy(
                            color = Color(outlineColor),
                            drawStyle = Stroke(width = previewStrokePx)
                        )
                    )
                }

                BasicTextField(
                    value = text,
                    onValueChange = { text = it },
                    textStyle = previewStyle.copy(color = Color(fillColor)),
                    cursorBrush = SolidColor(if (needsLightBackdrop) Color(0xFF18181B) else Color.White),
                    modifier = Modifier.fillMaxWidth(),
                    decorationBox = { innerTextField ->
                        Box(
                            modifier = Modifier.fillMaxWidth(),
                            contentAlignment = Alignment.Center
                        ) {
                            if (text.isEmpty()) {
                                Text(
                                    "Type your text...",
                                    color = if (needsLightBackdrop) Color(0xFF71717A) else Color(0xFF52525B),
                                    fontSize = 22.sp,
                                    textAlign = androidx.compose.ui.text.style.TextAlign.Center,
                                    modifier = Modifier.fillMaxWidth()
                                )
                            }
                            innerTextField()
                        }
                    }
                )
            }
        }

        // STYLE SHEET

        val sheetShape = RoundedCornerShape(topStart = 24.dp, topEnd = 24.dp)

        Column(
            modifier = Modifier
                .fillMaxWidth()
                .clip(sheetShape)
                .background(StudioColors.Panel)
                .border(1.dp, StudioColors.Hairline, sheetShape)
                .padding(start = 16.dp, end = 16.dp, top = 10.dp, bottom = 10.dp)
        ) {

            Box(
                Modifier
                    .align(Alignment.CenterHorizontally)
                    .padding(bottom = 10.dp)
                    .size(width = 36.dp, height = 4.dp)
                    .clip(RoundedCornerShape(2.dp))
                    .background(StudioColors.SwatchRing)
            )

            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically
            ) {
                // Fill chip and its independent color swatch/palette.
                ColorControlGroup(
                    icon = R.drawable.ic_fill_style,
                    label = "Fill",
                    color = fillColor,
                    colors = colors,
                    selected = activeColor,
                    enabled = true,
                    indicator = false,
                    onIconClick = { activeColor = true },
                    onColorSelected = { fillColor = it }
                )

                Spacer(Modifier.width(8.dp))

                // Outline chip toggles the stroke; its color swatch remains independently usable.
                ColorControlGroup(
                    icon = R.drawable.ic_outline_style,
                    label = "Outline",
                    color = outlineColor,
                    colors = colors,
                    selected = !activeColor,
                    enabled = outlineEnabled,
                    indicator = outlineEnabled,
                    onIconClick = {
                        outlineEnabled = !outlineEnabled
                        activeColor = false
                    },
                    onColorSelected = { outlineColor = it }
                )

                Spacer(Modifier.weight(1f))

                StudioToggleChip(
                    icon = R.drawable.ic_bold,
                    description = "Bold",
                    selected = bold,
                    onClick = { bold = !bold }
                )

                Spacer(Modifier.width(6.dp))

                StudioToggleChip(
                    icon = R.drawable.ic_italic,
                    description = "Italic",
                    selected = italic,
                    onClick = { italic = !italic }
                )
            }

            // Curated swatches for whichever target (Fill / Outline) is active.
            val activeSwatch = if (activeColor) fillColor else outlineColor
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(top = 10.dp)
                    .horizontalScroll(rememberScrollState()),
                horizontalArrangement = Arrangement.spacedBy(10.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                colors.forEach { swatch ->
                    StudioSwatch(
                        color = swatch,
                        selected = swatch == activeSwatch,
                        onClick = { updateCurrentColor(swatch) }
                    )
                }
            }

            Spacer(Modifier.height(4.dp))

            StudioSliderRow(
                label = "Size",
                readout = "${fontSize.toInt()}",
                value = fontSize,
                onValueChange = { fontSize = it },
                valueRange = 12f..72f
            )

            if (outlineEnabled) {
                StudioSliderRow(
                    label = "Outline",
                    readout = "${(outlineWidth * 100f).toInt()}%",
                    value = outlineWidth,
                    onValueChange = { outlineWidth = it },
                    valueRange = 0.02f..0.35f
                )
            }
        }

        // Keyboard-safe font chooser. It is opened from the header and uses a
        // bounded, independently scrollable dialog rather than a bottom popup.
        if (fontPopupExpanded) {
            Dialog(
                onDismissRequest = { fontPopupExpanded = false },
                properties = DialogProperties(usePlatformDefaultWidth = false)
            ) {
                Surface(
                    modifier = Modifier.fillMaxWidth(0.92f).heightIn(max = 460.dp),
                    color = StudioColors.Panel,
                    shape = RoundedCornerShape(24.dp),
                    border = BorderStroke(1.dp, StudioColors.Hairline),
                    shadowElevation = 24.dp
                ) {
                    Column(Modifier.padding(16.dp)) {
                        Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                            Column(Modifier.weight(1f)) {
                                Text("Choose font", color = Color.White, fontWeight = FontWeight.SemiBold, fontSize = 16.sp)
                                Text("Tap a preview to apply instantly", color = StudioColors.MutedLabel, fontSize = 12.sp)
                            }
                            StudioIconButton(
                                icon = R.drawable.ic_close,
                                description = "Close",
                                onClick = { fontPopupExpanded = false },
                                size = 40.dp,
                                iconSize = 20.dp,
                                tint = StudioColors.MutedLabel,
                                background = StudioColors.Chip,
                                bordered = true
                            )
                        }
                        Spacer(Modifier.height(10.dp))
                        Column(
                            Modifier.weight(1f, fill = false).heightIn(max = 380.dp).verticalScroll(rememberScrollState()),
                            verticalArrangement = Arrangement.spacedBy(4.dp)
                        ) {
                            displayedFonts.forEach { choice ->
                                val selected = fontFamily == choice.family
                                Row(
                                    Modifier.fillMaxWidth()
                                        .clip(RoundedCornerShape(14.dp))
                                        .background(if (selected) StudioColors.Chip else Color.Transparent)
                                        .then(if (selected) Modifier.border(1.dp, StudioColors.SwatchRing, RoundedCornerShape(14.dp)) else Modifier)
                                        .clickable {
                                            fontFamily = choice.family
                                            fontPopupExpanded = false
                                        }
                                        .padding(horizontal = 14.dp, vertical = 11.dp),
                                    verticalAlignment = Alignment.CenterVertically
                                ) {
                                    Column(Modifier.weight(1f)) {
                                        Text(
                                            "Sample Text",
                                            fontSize = 20.sp,
                                            fontWeight = if (bold) FontWeight.Bold else FontWeight.Normal,
                                            fontStyle = if (italic) FontStyle.Italic else FontStyle.Normal,
                                            fontFamily = composeFontFamily(choice.family),
                                            color = Color.White,
                                            maxLines = 1
                                        )
                                        Text(choice.name, fontSize = 12.sp, color = StudioColors.MutedLabel)
                                    }
                                    if (selected) {
                                        Icon(
                                            painterResource(R.drawable.ic_check),
                                            contentDescription = "Selected",
                                            tint = Color.White,
                                            modifier = Modifier.size(20.dp)
                                        )
                                    }
                                }
                            }
                        }
                    }
                }
            }
        }

    }
}

/**
 * Fill / Outline control: a squircle chip (icon + label) plus its own live swatch that opens the
 * full color picker. `selected` = this target is the one the swatch row edits; `enabled` dims the
 * chip when the stroke is off.
 */
@Composable
private fun ColorControlGroup(
    icon: Int,
    label: String,
    color: Int,
    colors: List<Int>,
    selected: Boolean,
    enabled: Boolean,
    indicator: Boolean,
    onIconClick: () -> Unit,
    onColorSelected: (Int) -> Unit
) {
    var paletteExpanded by remember { mutableStateOf(false) }
    val shape = RoundedCornerShape(14.dp)
    val highlighted = selected || indicator

    Row(
        modifier = Modifier
            .height(44.dp)
            .clip(shape)
            .background(StudioColors.Chip)
            .border(
                width = if (selected) 1.5.dp else 1.dp,
                color = if (selected) Color.White else StudioColors.Hairline,
                shape = shape
            )
            .clickable(role = Role.Button, onClick = onIconClick)
            .padding(start = 12.dp, end = 8.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Icon(
            painterResource(icon),
            contentDescription = null,
            tint = if (enabled || highlighted) Color.White else StudioColors.MutedLabel,
            modifier = Modifier.size(18.dp)
        )
        Spacer(Modifier.width(7.dp))
        Text(
            label,
            color = if (enabled) Color.White else StudioColors.MutedLabel,
            fontSize = 12.5.sp,
            fontWeight = FontWeight.Medium
        )
        Spacer(Modifier.width(8.dp))
        Box {
            Box(
                modifier = Modifier
                    .size(26.dp)
                    .clip(CircleShape)
                    .clickable(role = Role.Button) { paletteExpanded = true }
                    .border(2.dp, if (enabled) Color.White else StudioColors.SwatchRing, CircleShape)
                    .padding(4.dp)
                    .background(Color(color), CircleShape)
            )
            if (paletteExpanded) {
                StudioColorPickerDialog(
                    title = label,
                    initialColor = color,
                    onDismiss = { paletteExpanded = false },
                    onApply = { chosen ->
                        onColorSelected(chosen)
                        paletteExpanded = false
                    }
                )
            }
        }
    }
}


@Composable
private fun composeFontFamily(family: String): FontFamily {

    return try {

        val file = File(family)

        if (file.exists()) {

            FontFamily(Font(file))

        } else {

            FontFamily(
                Typeface.create(
                    family,
                    Typeface.NORMAL
                )
            )
        }

    } catch (_: Exception) {

        FontFamily.SansSerif
    }
}

@Composable
private fun StudioColorPickerDialog(
    title: String,
    initialColor: Int,
    onDismiss: () -> Unit,
    onApply: (Int) -> Unit
) {
    val hsv = remember(initialColor) {
        FloatArray(3).also { AndroidColor.colorToHSV(initialColor, it) }
    }
    var hue by remember(initialColor) { mutableFloatStateOf(hsv[0]) }
    var saturation by remember(initialColor) { mutableFloatStateOf(hsv[1]) }
    var value by remember(initialColor) { mutableFloatStateOf(hsv[2]) }
    var hex by remember(initialColor) { mutableStateOf(String.format("#%06X", initialColor and 0xFFFFFF)) }
    val selected = AndroidColor.HSVToColor(floatArrayOf(hue, saturation, value))

    // Presets: the curated studio swatches, then soft tints, then deep tones. No neon primaries.
    val presets: List<Int> = StudioSwatchColors + listOf(
        0xFFFDA4AF.toInt(), 0xFFFDBA74.toInt(), 0xFFFCD34D.toInt(), 0xFF6EE7B7.toInt(),
        0xFF7DD3FC.toInt(), 0xFFA5B4FC.toInt(), 0xFFF9A8D4.toInt(), 0xFFE4E4E7.toInt(),
        0xFFA1A1AA.toInt(),
        0xFFBE123C.toInt(), 0xFFC2410C.toInt(), 0xFFB45309.toInt(), 0xFF047857.toInt(),
        0xFF0369A1.toInt(), 0xFF4338CA.toInt(), 0xFFBE185D.toInt(), 0xFF52525B.toInt(),
        0xFF09090B.toInt()
    )

    Dialog(onDismissRequest = onDismiss, properties = DialogProperties(usePlatformDefaultWidth = false)) {
        Surface(
            modifier = Modifier.fillMaxWidth(0.94f).wrapContentHeight(),
            color = StudioColors.Panel, shape = RoundedCornerShape(24.dp),
            border = BorderStroke(1.dp, StudioColors.Hairline),
            shadowElevation = 24.dp
        ) {
            Column(Modifier.padding(18.dp).heightIn(max = 600.dp).verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(14.dp)) {
                Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                    Column(Modifier.weight(1f)) {
                        Text(title, color = Color.White, fontWeight = FontWeight.SemiBold, fontSize = 16.sp)
                        Text(
                            String.format("#%06X", selected and 0xFFFFFF),
                            color = StudioColors.MutedLabel, fontSize = 12.sp, style = StudioTnum
                        )
                    }
                    Box(Modifier.size(38.dp).clip(CircleShape).background(Color(selected)).border(2.dp, Color.White, CircleShape))
                }
                // Saturation/value field: white-to-hue horizontally, black overlay vertically.
                Canvas(Modifier.fillMaxWidth().height(190.dp).clip(RoundedCornerShape(16.dp))
                    .pointerInput(hue) {
                        fun setSV(x: Float, y: Float) {
                            saturation = (x / size.width).coerceIn(0f, 1f)
                            value = (1f - y / size.height).coerceIn(0f, 1f)
                            hex = String.format("#%06X", AndroidColor.HSVToColor(floatArrayOf(hue, saturation, value)) and 0xFFFFFF)
                        }
                        detectTapGestures { setSV(it.x, it.y) }
                    }
                    .pointerInput(hue) {
                        detectDragGestures { change, _ ->
                            change.consume()
                            saturation = (change.position.x / size.width).coerceIn(0f, 1f)
                            value = (1f - change.position.y / size.height).coerceIn(0f, 1f)
                            hex = String.format("#%06X", AndroidColor.HSVToColor(floatArrayOf(hue, saturation, value)) and 0xFFFFFF)
                        }
                    }) {
                    val pureHue = Color(AndroidColor.HSVToColor(floatArrayOf(hue, 1f, 1f)))
                    drawRect(Brush.horizontalGradient(listOf(Color.White, pureHue)))
                    drawRect(Brush.verticalGradient(listOf(Color.Transparent, Color.Black)))
                    val cx = saturation * size.width
                    val cy = (1f - value) * size.height
                    drawCircle(Color.White, radius = 8.dp.toPx(), center = androidx.compose.ui.geometry.Offset(cx, cy), style = Stroke(width = 2.dp.toPx()))
                    drawCircle(Color.Black.copy(alpha = 0.55f), radius = 10.dp.toPx(), center = androidx.compose.ui.geometry.Offset(cx, cy), style = Stroke(width = 1.dp.toPx()))
                }
                // Full hue strip with a ring thumb.
                Canvas(Modifier.fillMaxWidth().height(24.dp).clip(RoundedCornerShape(50))
                    .pointerInput(Unit) {
                        detectTapGestures {
                            hue = (it.x / size.width * 360f).coerceIn(0f, 360f)
                            hex = String.format("#%06X", AndroidColor.HSVToColor(floatArrayOf(hue, saturation, value)) and 0xFFFFFF)
                        }
                    }
                    .pointerInput(Unit) {
                        detectDragGestures { change, _ ->
                            change.consume()
                            hue = (change.position.x / size.width * 360f).coerceIn(0f, 360f)
                            hex = String.format("#%06X", AndroidColor.HSVToColor(floatArrayOf(hue, saturation, value)) and 0xFFFFFF)
                        }
                    }) {
                    val hues = (0..6).map { Color(AndroidColor.HSVToColor(floatArrayOf(it * 60f, 1f, 1f))) }
                    drawRect(Brush.horizontalGradient(hues))
                    val r = size.height / 2f - 2.dp.toPx()
                    val x = (hue / 360f * size.width).coerceIn(r + 2.dp.toPx(), size.width - r - 2.dp.toPx())
                    val c = androidx.compose.ui.geometry.Offset(x, size.height / 2f)
                    drawCircle(Color(AndroidColor.HSVToColor(floatArrayOf(hue, 1f, 1f))), radius = r, center = c)
                    drawCircle(Color.White, radius = r, center = c, style = Stroke(width = 2.5.dp.toPx()))
                }
                Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                    Text("HEX", color = StudioColors.MutedLabel, fontSize = 11.sp, fontWeight = FontWeight.Medium, modifier = Modifier.width(42.dp))
                    OutlinedTextField(
                        value = hex,
                        onValueChange = { input ->
                            val normalized = input.uppercase().let { if (it.startsWith("#")) it else "#$it" }
                            hex = normalized.take(7)
                            val digits = normalized.removePrefix("#")
                            if (digits.length == 6 && digits.all { it in "0123456789ABCDEF" }) {
                                val parsed = try { AndroidColor.parseColor("#${digits}") } catch (_: Exception) { null }
                                if (parsed != null) AndroidColor.colorToHSV(parsed, hsv).also { hue = hsv[0]; saturation = hsv[1]; value = hsv[2] }
                            }
                        },
                        singleLine = true,
                        shape = RoundedCornerShape(14.dp),
                        textStyle = TextStyle(color = Color.White, fontSize = 14.sp, fontFeatureSettings = "tnum"),
                        modifier = Modifier.weight(1f).height(52.dp),
                        colors = OutlinedTextFieldDefaults.colors(
                            focusedBorderColor = Color.White, unfocusedBorderColor = StudioColors.Hairline,
                            focusedContainerColor = StudioColors.Background, unfocusedContainerColor = StudioColors.Background,
                            cursorColor = Color.White, focusedTextColor = Color.White, unfocusedTextColor = Color.White
                        )
                    )
                }
                Text("Presets", color = StudioColors.MutedLabel, fontSize = 12.sp, fontWeight = FontWeight.Medium)
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    presets.chunked(9).forEach { rowColors ->
                        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                            rowColors.forEach { swatch ->
                                Box(Modifier.weight(1f), contentAlignment = Alignment.Center) {
                                    StudioSwatch(
                                        color = swatch,
                                        selected = swatch == selected,
                                        size = 30.dp,
                                        onClick = {
                                            AndroidColor.colorToHSV(swatch, hsv)
                                            hue = hsv[0]; saturation = hsv[1]; value = hsv[2]
                                            hex = String.format("#%06X", swatch and 0xFFFFFF)
                                        }
                                    )
                                }
                            }
                        }
                    }
                }
                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.End, verticalAlignment = Alignment.CenterVertically) {
                    TextButton(onClick = onDismiss) { Text("Cancel", color = StudioColors.MutedLabel) }
                    Spacer(Modifier.width(6.dp))
                    Button(
                        onClick = { onApply(selected) },
                        shape = RoundedCornerShape(22.dp),
                        contentPadding = PaddingValues(horizontal = 22.dp),
                        modifier = Modifier.height(44.dp),
                        colors = ButtonDefaults.buttonColors(containerColor = Color.White, contentColor = StudioColors.OnLight)
                    ) {
                        Text("Apply", fontWeight = FontWeight.Bold)
                    }
                }
            }
        }
    }
}
