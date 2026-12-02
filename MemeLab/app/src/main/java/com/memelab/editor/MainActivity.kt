package com.memelab.editor

import android.app.Dialog
import android.content.res.ColorStateList
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Color
import android.graphics.Typeface
import android.graphics.drawable.GradientDrawable
import android.os.Build
import android.os.Bundle
import android.text.Editable
import android.text.SpannableStringBuilder
import android.text.Spanned
import android.text.TextWatcher
import android.text.style.ForegroundColorSpan
import android.view.Gravity
import android.view.MotionEvent
import android.view.View
import android.view.ViewGroup
import android.view.WindowInsets
import android.widget.Button
import android.widget.EditText
import android.widget.FrameLayout
import android.widget.GridLayout
import android.widget.HorizontalScrollView
import android.widget.ImageButton
import android.widget.ImageView
import android.widget.LinearLayout
import android.widget.SeekBar
import android.widget.TextView
import android.widget.Toast
import androidx.activity.ComponentActivity
import androidx.activity.result.contract.ActivityResultContracts
import com.memelab.editor.export.ExportManager
import com.memelab.editor.text.TextTool
import com.memelab.editor.tools.EraserPreview
import com.memelab.editor.tools.ShapesRenderer
import com.memelab.editor.ui.CropOverlayView
import com.memelab.editor.ui.EraserDropdownPanel
import com.memelab.editor.ui.Studio
import com.memelab.editor.ui.StrokePreviewView
import com.memelab.editor.ui.StudioToolButton
import com.memelab.editor.ui.tabular
import kotlin.math.roundToInt

/**
 * MemeLab editor screen — "Dark Studio" layout.
 *
 *  ┌ header ─ wordmark · undo · redo · Export ┐
 *  │ stage   obsidian canvas well (photo = hero) │  ← floating sheets (Color, Brush Studio,
 *  │                                             │    Layers, Eraser presets) rise over it
 *  └ dock ── size strip (contextual) · tool row ┘
 *
 * All drawing / layer / text / export behaviour still lives in MemeCanvasView, TextTool,
 * EraserDropdownPanel and ExportManager; this class only arranges and styles the controls.
 */
class MainActivity : ComponentActivity() {

    private lateinit var editor: MemeCanvasView
    private lateinit var brushSizeLabel: TextView
    private lateinit var sizeTitle: TextView
    private lateinit var sizeStrip: LinearLayout
    private lateinit var captionSheet: LinearLayout
    private lateinit var colorSheet: LinearLayout
    private lateinit var layersPanel: LinearLayout
    private lateinit var layersListContainer: LinearLayout
    private lateinit var layersToggleButton: StudioToolButton
    private lateinit var activeColorButton: StudioToolButton
    private lateinit var opacityRow: Studio.SliderRow
    private lateinit var layersTitle: TextView
    private lateinit var layersSubtitle: TextView
    private lateinit var layersAddBtn: ImageButton
    private lateinit var layersMergeBtn: ImageButton
    private lateinit var layersOpacityBox: LinearLayout
    private lateinit var layersMergeBar: LinearLayout
    private lateinit var mergeActionPill: LinearLayout
    private lateinit var mergeActionLabel: TextView

    // Picsart-style multi-select merge.
    private var mergeMode = false
    private val mergeSelection = mutableSetOf<Int>()
    private lateinit var brushSubBar: LinearLayout
    private lateinit var eraserSettingsBar: LinearLayout
    private lateinit var eraserPanel: EraserDropdownPanel
    private lateinit var eraserSummaryThumb: ImageView
    private lateinit var eraserSummaryName: TextView
    private lateinit var eraserSummaryDetail: TextView
    private lateinit var sizeSeekBar: SeekBar
    private lateinit var zoomReadout: TextView
    private lateinit var handButton: ImageButton

    private var strokePreview: StrokePreviewView? = null
    private var brushStudioSize: Studio.SliderRow? = null

    private var isSyncingSizeUi = false
    private var brushSizePx = 18
    private var brushOpacityPct = 100
    private var brushHardnessPct = 85

    private val toolButtons = mutableMapOf<EditorTool, StudioToolButton>()
    private val brushStyleButtons = mutableMapOf<BrushStyle, TextView>()

    // Remembered between openings so the Shapes sheet survives a trip to the full color picker.
    private var shapeName = "Square"
    private var shapeScalePct = 40
    private var shapeOpacityPct = 100
    private var shapeFillMode = true

    /** Curated studio swatches (shared with Text Studio). */
    private val palette = Studio.SWATCHES

    private var selectedColor = Color.parseColor("#F43F5E")
    private var selectedTool = EditorTool.MOVE
    private var selectedBrushStyle = BrushStyle.PEN
    private var returnToColorPickerAfterSample = false

    private val imagePicker =
        registerForActivityResult(ActivityResultContracts.GetContent()) { uri ->
            uri?.let {
                try {
                    contentResolver.openInputStream(it)?.use { stream ->
                        val bitmap = BitmapFactory.decodeStream(stream)

                        if (bitmap != null) {
                            editor.addImage(bitmap)
                            selectTool(EditorTool.MOVE)
                        } else {
                            Studio.toast(this, "Couldn't decode that image")
                        }
                    }
                } catch (_: Exception) {
                    Studio.toast(this, "Couldn't open that image")
                }
            }
        }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)

        window.statusBarColor = Studio.CANVAS
        window.navigationBarColor = Studio.PANEL

        val root = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setBackgroundColor(Studio.CANVAS)
            layoutParams = ViewGroup.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT,
                ViewGroup.LayoutParams.MATCH_PARENT
            )
        }

        // ── Header ────────────────────────────────────────────────────────────────────────────
        val header = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            setBackgroundColor(Studio.CANVAS)
            setPadding(dp(20), dp(6), dp(12), dp(6))
            minimumHeight = dp(60)
        }

        val wordmark = SpannableStringBuilder("MemeLab").apply {
            setSpan(ForegroundColorSpan(Studio.ACTIVE), 0, 4, Spanned.SPAN_EXCLUSIVE_EXCLUSIVE)
            setSpan(ForegroundColorSpan(Studio.MUTED), 4, 7, Spanned.SPAN_EXCLUSIVE_EXCLUSIVE)
        }

        header.addView(
            Studio.text(this, wordmark, 19f, Studio.ACTIVE, 700).apply { letterSpacing = 0.01f },
            LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f)
        )

        header.addView(
            Studio.iconButton(this, R.drawable.ic_undo, "Undo", 44, 22, Studio.ACTIVE) { editor.undo() }
        )
        header.addView(
            Studio.iconButton(this, R.drawable.ic_redo, "Redo", 44, 22, Studio.ACTIVE) { editor.redo() }
        )

        header.addView(
            Studio.pillButton(this, "Export", true, R.drawable.ic_export, heightDp = 38) { exportImage() },
            LinearLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, dp(38)).apply {
                marginStart = dp(8)
            }
        )

        root.addView(header)

        // ── Canvas ────────────────────────────────────────────────────────────────────────────
        editor = MemeCanvasView(this).apply {
            setColor(selectedColor)
            setTool(selectedTool)
            setBrushStyle(selectedBrushStyle)

            onLayersChanged = {
                refreshLayersPanel()
            }

            onCaptionTap = { index, _, _, _ ->
                val existing = editor.getCaptionAt(index)

                if (existing != null) {
                    TextTool.show(
                        activity = this@MainActivity,
                        existing = existing,
                        onFillColorChanged = { newColor ->
                            applySelectedColor(newColor)
                        }
                    ) { updated ->
                        editor.updateCaptionItemAt(index, updated)
                        selectTool(EditorTool.MOVE)
                    }
                }
            }

            onColorSampled = { sampledColor, finishedPicking ->
                applySelectedColor(sampledColor)

                if (finishedPicking) {
                    if (returnToColorPickerAfterSample) {
                        returnToColorPickerAfterSample = false
                        selectTool(EditorTool.BRUSH)
                        openColorSheet(sampledColor)
                    } else {
                        selectTool(EditorTool.BRUSH)
                    }
                }
            }
        }

        // The canvas sits in an obsidian well with a hairline frame; the photo stays the hero.
        val canvasCard = FrameLayout(this).apply {
            background = GradientDrawable().apply {
                cornerRadius = dp(16).toFloat()
                setColor(Color.WHITE)
            }
            foreground = Studio.surface(this@MainActivity, Color.TRANSPARENT, 16f, Studio.HAIRLINE)
            clipToOutline = true

            addView(
                editor,
                FrameLayout.LayoutParams(
                    ViewGroup.LayoutParams.MATCH_PARENT,
                    ViewGroup.LayoutParams.MATCH_PARENT
                )
            )
        }

        captionSheet = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            visibility = View.GONE
            elevation = dp(16).toFloat()
            background = Studio.surface(this@MainActivity, Studio.PANEL, 24f)
            setPadding(dp(16), dp(14), dp(16), dp(16))
        }

        colorSheet = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            visibility = View.GONE
            elevation = dp(20).toFloat()
            background = Studio.surface(this@MainActivity, Studio.PANEL, 24f)
            setPadding(dp(16), dp(10), dp(16), dp(14))
        }

        layersPanel = buildLayersPanel()

        eraserPanel = EraserDropdownPanel(
            this,
            (resources.displayMetrics.heightPixels * 0.5f).toInt()
        ).apply {
            visibility = View.GONE

            onSettingsChanged = { newSettings ->
                editor.setEraserSettings(newSettings)
                refreshEraserSummary()
                syncSizeUi()
            }

            onClose = { hideEraserPanel() }
        }

        // Tapping the canvas dismisses the dropdown; the preset stays active.
        editor.setOnTouchListener { _, ev ->
            if (
                ev.actionMasked == MotionEvent.ACTION_DOWN &&
                eraserPanel.visibility == View.VISIBLE
            ) {
                hideEraserPanel()
            }
            false
        }

        val stage = FrameLayout(this).apply {
            setBackgroundColor(Studio.CANVAS)
            setPadding(dp(16), dp(6), dp(16), dp(14))
            clipChildren = false
            clipToPadding = false

            addView(
                canvasCard,
                FrameLayout.LayoutParams(
                    ViewGroup.LayoutParams.MATCH_PARENT,
                    ViewGroup.LayoutParams.MATCH_PARENT
                )
            )

            addView(
                layersPanel,
                FrameLayout.LayoutParams(
                    dp(252),
                    ViewGroup.LayoutParams.MATCH_PARENT,
                    Gravity.END
                )
            )

            addView(
                colorSheet,
                FrameLayout.LayoutParams(
                    ViewGroup.LayoutParams.MATCH_PARENT,
                    ViewGroup.LayoutParams.WRAP_CONTENT,
                    Gravity.BOTTOM
                )
            )

            addView(
                captionSheet,
                FrameLayout.LayoutParams(
                    ViewGroup.LayoutParams.MATCH_PARENT,
                    ViewGroup.LayoutParams.WRAP_CONTENT,
                    Gravity.BOTTOM
                )
            )

            addView(
                eraserPanel,
                FrameLayout.LayoutParams(
                    ViewGroup.LayoutParams.MATCH_PARENT,
                    ViewGroup.LayoutParams.WRAP_CONTENT,
                    Gravity.BOTTOM
                )
            )
        }

        brushSubBar = buildBrushSubBar()
        // Brush Studio is a floating panel over the canvas, not an inline toolbar.
        stage.addView(
            brushSubBar,
            FrameLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT,
                ViewGroup.LayoutParams.WRAP_CONTENT,
                Gravity.BOTTOM
            )
        )

        stage.addView(
            buildZoomPill(),
            FrameLayout.LayoutParams(
                ViewGroup.LayoutParams.WRAP_CONTENT,
                ViewGroup.LayoutParams.WRAP_CONTENT,
                Gravity.TOP or Gravity.START
            ).apply { setMargins(dp(10), dp(10), 0, 0) }
        )

        editor.onViewportChanged = { zoom ->
            zoomReadout.text = "${(zoom * 100f).roundToInt()}%"
        }

        Studio.enablePanelTransitions(stage)

        root.addView(
            stage,
            LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT,
                0,
                1f
            )
        )

        // ── Dock ──────────────────────────────────────────────────────────────────────────────
        val bottomPanel = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            background = Studio.topSurface(this@MainActivity, Studio.PANEL, 24f)
            elevation = dp(12).toFloat()
            setPadding(0, dp(10), 0, dp(8))
        }

        eraserSettingsBar = buildEraserSettingsBar()
        bottomPanel.addView(eraserSettingsBar)

        // Contextual size strip: only shown for Brush and Eraser.
        sizeStrip = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            visibility = View.GONE
            setPadding(dp(20), dp(0), dp(20), dp(4))
        }

        sizeTitle = Studio.text(this, "Size", 12f, Studio.MUTED_LABEL, 500)
        sizeStrip.addView(
            sizeTitle,
            LinearLayout.LayoutParams(dp(48), ViewGroup.LayoutParams.WRAP_CONTENT)
        )

        sizeSeekBar = Studio.seekBar(this, max = 118, progress = 16).apply {
            setOnSeekBarChangeListener(
                object : SeekBar.OnSeekBarChangeListener {
                    override fun onProgressChanged(
                        s: SeekBar?,
                        p: Int,
                        fromUser: Boolean
                    ) {
                        if (isSyncingSizeUi) return

                        val px = p + 2

                        if (selectedTool == EditorTool.ERASER) {
                            editor.setEraserSize(px.toFloat())
                            eraserPanel.setSettings(editor.getEraserSettings())
                        } else {
                            brushSizePx = px
                            editor.setBrushSize(px.toFloat())
                            brushStudioSize?.setValue(px)
                            strokePreview?.apply { sizePx = px.toFloat(); refresh() }
                        }

                        brushSizeLabel.text = sizeLabelText(px)
                    }

                    override fun onStartTrackingTouch(s: SeekBar?) {}
                    override fun onStopTrackingTouch(s: SeekBar?) {}
                }
            )
        }

        sizeStrip.addView(
            sizeSeekBar,
            LinearLayout.LayoutParams(0, dp(36), 1f)
        )

        brushSizeLabel = Studio.readout(this, "18 px")
        sizeStrip.addView(
            brushSizeLabel,
            LinearLayout.LayoutParams(dp(52), ViewGroup.LayoutParams.WRAP_CONTENT)
        )

        bottomPanel.addView(sizeStrip)

        val toolScroll = HorizontalScrollView(this).apply {
            isHorizontalScrollBarEnabled = false
            overScrollMode = View.OVER_SCROLL_NEVER
            setPadding(dp(10), dp(2), dp(10), dp(0))
            clipToPadding = false
        }

        val toolRow = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
        }

        fun dockDivider(): View = View(this).apply {
            setBackgroundColor(Studio.HAIRLINE)
            layoutParams = LinearLayout.LayoutParams(dp(1), dp(28)).apply {
                marginStart = dp(6)
                marginEnd = dp(6)
            }
        }

        fun dockButton(btn: StudioToolButton): StudioToolButton {
            btn.layoutParams = LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.WRAP_CONTENT,
                ViewGroup.LayoutParams.WRAP_CONTENT
            ).apply { marginEnd = dp(2) }
            toolRow.addView(btn)
            return btn
        }

        activeColorButton = dockButton(
            StudioToolButton(this, null, "Color", "Color Picker").apply {
                setOnClickListener { toggleColorSheet() }
            }
        )

        toolRow.addView(dockDivider())

        val modeButtons = listOf(
            Triple(EditorTool.MOVE, R.drawable.ic_move, "Move"),
            Triple(EditorTool.BRUSH, R.drawable.ic_brush, "Brush"),
            Triple(EditorTool.ERASER, R.drawable.ic_eraser, "Eraser")
        )

        modeButtons.forEach { (mode, iconRes, label) ->
            val btn = dockButton(StudioToolButton(this, iconRes, label))

            btn.setOnClickListener {
                returnToColorPickerAfterSample = false

                if (mode == EditorTool.ERASER) {
                    onEraserButtonTapped()
                } else {
                    selectTool(mode)
                }
            }

            if (mode == EditorTool.ERASER) {
                // Holding the eraser button always opens the preset dropdown.
                btn.setOnLongClickListener {
                    returnToColorPickerAfterSample = false
                    selectTool(EditorTool.ERASER)
                    showEraserPanel()
                    true
                }
            }

            toolButtons[mode] = btn
        }

        toolRow.addView(dockDivider())

        dockButton(StudioToolButton(this, R.drawable.ic_text, "Text")).setOnClickListener {
            hideEraserPanel()

            TextTool.show(
                activity = this,
                defaultColor = selectedColor,
                onFillColorChanged = { newColor ->
                    applySelectedColor(newColor)
                }
            ) { newCaption ->
                editor.addCaptionItem(newCaption)
                selectTool(EditorTool.MOVE)
            }
        }

        dockButton(StudioToolButton(this, R.drawable.ic_shapes, "Shapes")).setOnClickListener {
            showShapesDialog()
        }

        dockButton(StudioToolButton(this, R.drawable.ic_add_photo_plus, "Photo", "Image")).setOnClickListener {
            imagePicker.launch("image/*")
        }

        dockButton(StudioToolButton(this, R.drawable.ic_crop, "Crop")).setOnClickListener {
            showCropDialog()
        }

        toolRow.addView(dockDivider())

        layersToggleButton = dockButton(StudioToolButton(this, R.drawable.ic_layers, "Layers")).apply {
            setOnClickListener { toggleLayersPanel() }
        }

        dockButton(StudioToolButton(this, R.drawable.ic_clear, "Clear")).setOnClickListener {
            editor.clearArtwork()
        }

        toolScroll.addView(toolRow)
        bottomPanel.addView(toolScroll)

        root.addView(bottomPanel)

        setContentView(root)

        applySelectedColor(selectedColor)
        selectBrushStyle(selectedBrushStyle)
        selectTool(EditorTool.MOVE)
        refreshLayersPanel()
        refreshLayersToggleState()

        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
            root.setOnApplyWindowInsetsListener { _, insets ->
                val sysBars = insets.getInsets(WindowInsets.Type.systemBars())

                header.setPadding(dp(20), dp(6) + sysBars.top, dp(12), dp(6))
                bottomPanel.setPadding(0, dp(10), 0, dp(8) + sysBars.bottom)

                insets
            }
        } else {
            @Suppress("DEPRECATION")
            root.setOnApplyWindowInsetsListener { _, insets ->
                @Suppress("DEPRECATION")
                val topInset = insets.systemWindowInsetTop

                @Suppress("DEPRECATION")
                val bottomInset = insets.systemWindowInsetBottom

                header.setPadding(dp(20), dp(6) + topInset, dp(12), dp(6))
                bottomPanel.setPadding(0, dp(10), 0, dp(8) + bottomInset)

                insets
            }
        }
    }

    // ── Zoom ──────────────────────────────────────────────────────────────────────────────────

    /** Floating zoom control: Hand (pan/pinch) · − · 100% (tap = fit) · +. */
    private fun buildZoomPill(): LinearLayout {
        val pill = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            elevation = dp(10).toFloat()
            background = Studio.surface(this@MainActivity, Studio.PANEL_GLASS, 22f)
            setPadding(dp(4), dp(4), dp(4), dp(4))
        }

        handButton = Studio.iconButton(this, R.drawable.ic_hand, "Hand tool: drag to pan, pinch to zoom", 36, 18, Studio.MUTED_LABEL) {
            setHandMode(!editor.isHandMode())
        }

        pill.addView(handButton)
        pill.addView(Studio.iconButton(this, R.drawable.ic_minus, "Zoom out", 36, 16, Studio.MUTED_LABEL) {
            editor.zoomBy(1f / 1.5f)
        })

        zoomReadout = Studio.readout(this, "100%").apply {
            gravity = Gravity.CENTER
            isClickable = true
            contentDescription = "Zoom level. Tap to fit canvas to screen"
            setOnClickListener { editor.resetZoom() }
        }
        pill.addView(zoomReadout, LinearLayout.LayoutParams(dp(50), dp(36)))

        pill.addView(Studio.iconButton(this, R.drawable.ic_plus, "Zoom in", 36, 16, Studio.MUTED_LABEL) {
            editor.zoomBy(1.5f)
        })

        return pill
    }

    private fun setHandMode(on: Boolean) {
        if (!::handButton.isInitialized) return
        editor.setHandMode(on)
        if (on) {
            Studio.styleIconButton(handButton, true)
            Studio.toast(this, "Hand: drag to pan, pinch to zoom")
        } else {
            handButton.imageTintList = ColorStateList.valueOf(Studio.MUTED_LABEL)
            handButton.background = Studio.ripple(this, null, 14f)
        }
    }

    // ── Eraser summary + panel ────────────────────────────────────────────────────────────────

    /**
     * Compact row shown above the dock while the eraser tool is active: the active preset's
     * thumbnail and name. Tapping it opens the full dropdown.
     */
    private fun buildEraserSettingsBar(): LinearLayout {
        val container = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            visibility = View.GONE
            setPadding(dp(16), dp(0), dp(16), dp(8))
        }

        val card = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            setPadding(dp(8), dp(8), dp(14), dp(8))
            isClickable = true
            contentDescription = "Eraser presets"
            background = Studio.ripple(
                this@MainActivity,
                Studio.surface(this@MainActivity, Studio.PANEL_ELEVATED, 16f),
                16f
            )
            setOnClickListener { toggleEraserPanel() }
        }

        eraserSummaryThumb = ImageView(this).apply {
            scaleType = ImageView.ScaleType.FIT_XY
            clipToOutline = true
            background = Studio.surface(this@MainActivity, Studio.CHIP, 10f, Studio.HAIRLINE, 0f)
        }

        card.addView(eraserSummaryThumb, LinearLayout.LayoutParams(dp(54), dp(38)))

        val texts = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(dp(12), 0, dp(8), 0)
        }

        eraserSummaryName = Studio.text(this, "", 13.5f, Studio.ACTIVE, 700)
        eraserSummaryDetail = Studio.text(this, "", 11.5f, Studio.MUTED_LABEL).tabular().apply {
            setPadding(0, dp(3), 0, 0)
        }

        texts.addView(eraserSummaryName)
        texts.addView(eraserSummaryDetail)

        card.addView(
            texts,
            LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f)
        )

        card.addView(
            ImageView(this).apply {
                setImageResource(R.drawable.ic_chevron_up)
                imageTintList = ColorStateList.valueOf(Studio.MUTED)
            },
            LinearLayout.LayoutParams(dp(20), dp(20))
        )

        container.addView(
            card,
            LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT,
                ViewGroup.LayoutParams.WRAP_CONTENT
            )
        )

        refreshEraserSummary()

        return container
    }

    private fun refreshEraserSummary() {
        val s = editor.getEraserSettings()
        val density = resources.displayMetrics.density

        val thumb = EraserPreview.render(s, dp(54), dp(38), density)
        eraserSummaryThumb.setImageBitmap(thumb)

        eraserSummaryName.text = "${s.type.label} eraser"

        val parts = mutableListOf("${s.size.toInt()} px", "${s.opacity}%")
        if (s.type.usesShape) parts.add(s.shape.label)

        eraserSummaryDetail.text = parts.joinToString("  ·  ")
    }

    private fun showEraserPanel() {
        layersPanel.visibility = View.GONE
        refreshLayersToggleState()
        colorSheet.visibility = View.GONE
        captionSheet.visibility = View.GONE
        brushSubBar.visibility = View.GONE

        eraserPanel.setSettings(editor.getEraserSettings())
        eraserPanel.visibility = View.VISIBLE
    }

    private fun hideEraserPanel() {
        if (::eraserPanel.isInitialized) {
            eraserPanel.visibility = View.GONE
        }
    }

    private fun toggleEraserPanel() {
        if (eraserPanel.visibility == View.VISIBLE) {
            hideEraserPanel()
        } else {
            showEraserPanel()
        }
    }

    private fun onEraserButtonTapped() {
        if (selectedTool != EditorTool.ERASER) {
            selectTool(EditorTool.ERASER)
            showEraserPanel()
        } else {
            toggleEraserPanel()
        }
    }

    private fun sizeLabelText(px: Int): String = "$px px"

    /** Points the shared size slider at the active tool's own size. */
    private fun syncSizeUi() {
        if (!::sizeSeekBar.isInitialized) return

        val px = if (selectedTool == EditorTool.ERASER) {
            editor.getEraserSettings().size.toInt()
        } else {
            brushSizePx
        }.coerceIn(2, 120)

        isSyncingSizeUi = true
        sizeSeekBar.progress = px - 2
        isSyncingSizeUi = false

        sizeTitle.text = if (selectedTool == EditorTool.ERASER) "Eraser" else "Size"
        brushSizeLabel.text = sizeLabelText(px)
    }

    // ── Color sheet ───────────────────────────────────────────────────────────────────────────

    private fun toggleColorSheet() {
        if (colorSheet.visibility == View.VISIBLE) {
            colorSheet.visibility = View.GONE
        } else {
            openColorSheet(selectedColor)
        }
    }

    private fun openColorSheet(initialColor: Int) {
        hideEraserPanel()
        layersPanel.visibility = View.GONE
        refreshLayersToggleState()
        captionSheet.visibility = View.GONE
        brushSubBar.visibility = View.GONE

        var currentColor = Color.rgb(
            Color.red(initialColor),
            Color.green(initialColor),
            Color.blue(initialColor)
        )

        var modeHsb = true

        colorSheet.removeAllViews()
        colorSheet.visibility = View.VISIBLE

        colorSheet.addView(Studio.grabHandle(this))

        // Header: live preview chip + hex readout on the left, actions on the right.
        val previewBox = View(this)
        val hexText = Studio.readout(this, "", Studio.MUTED_LABEL).apply {
            gravity = Gravity.START
            setPadding(0, dp(3), 0, 0)
        }

        val topBar = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
        }

        topBar.addView(previewBox, LinearLayout.LayoutParams(dp(40), dp(40)))

        val titles = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(dp(12), 0, 0, 0)
        }
        titles.addView(Studio.text(this, "Color", 16f, Studio.ACTIVE, 700))
        titles.addView(hexText)

        topBar.addView(titles, LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f))

        val eyedropperPickBtn = Studio.iconButton(
            this, R.drawable.ic_eyedropper, "Sample from canvas", 40, 20, Studio.ACTIVE, true
        ) {
            colorSheet.visibility = View.GONE
            returnToColorPickerAfterSample = true
            selectTool(EditorTool.EYEDROPPER)
        }

        val closeBtn = Studio.iconButton(
            this, R.drawable.ic_close, "Close color picker", 40, 20, Studio.MUTED_LABEL, true
        ) {
            colorSheet.visibility = View.GONE
        }

        val confirmBtn = Studio.iconButton(
            this, R.drawable.ic_check, "Apply color", 40, 20, Studio.ON_LIGHT
        ) {
            applySelectedColor(currentColor)
            colorSheet.visibility = View.GONE
        }
        Studio.styleIconButton(confirmBtn, true)

        listOf(eyedropperPickBtn, closeBtn, confirmBtn).forEach {
            (it.layoutParams as LinearLayout.LayoutParams).marginStart = dp(6)
            topBar.addView(it)
        }

        colorSheet.addView(topBar)

        // Curated swatches, always visible, equal width, crisp 2dp white selection ring.
        val swatchRow = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            layoutParams = LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT,
                dp(38)
            ).apply {
                topMargin = dp(12)
                bottomMargin = dp(4)
            }
        }

        colorSheet.addView(swatchRow)

        val wheelView = ColorWheelDiamondView(this).apply {
            layoutParams = LinearLayout.LayoutParams(
                dp(160),
                dp(160)
            ).apply {
                gravity = Gravity.CENTER_HORIZONTAL
                topMargin = dp(6)
                bottomMargin = dp(10)
            }
        }

        colorSheet.addView(wheelView)

        // Segmented HSB / RGB switch.
        val tabRow = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER
            setPadding(dp(3), dp(3), dp(3), dp(3))
            background = Studio.surface(this@MainActivity, Studio.BACKGROUND, 17f)
            layoutParams = LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.WRAP_CONTENT,
                ViewGroup.LayoutParams.WRAP_CONTENT
            ).apply {
                gravity = Gravity.CENTER_HORIZONTAL
                bottomMargin = dp(8)
            }
        }

        val hsbTab = Studio.chip(this, "HSB", true, 30) {}
        val rgbTab = Studio.chip(this, "RGB", false, 30) {}

        tabRow.addView(hsbTab, LinearLayout.LayoutParams(dp(72), dp(30)))
        tabRow.addView(rgbTab, LinearLayout.LayoutParams(dp(72), dp(30)).apply { marginStart = dp(3) })
        colorSheet.addView(tabRow)

        data class ChannelControl(
            val row: LinearLayout,
            val label: TextView,
            val minusBtn: ImageButton,
            val seekBar: SeekBar,
            val valueText: TextView,
            val plusBtn: ImageButton
        )

        fun makeChannelRow(
            initialTitle: String,
            maxVal: Int
        ): ChannelControl {
            val row = LinearLayout(this).apply {
                orientation = LinearLayout.HORIZONTAL
                gravity = Gravity.CENTER_VERTICAL

                layoutParams = LinearLayout.LayoutParams(
                    LinearLayout.LayoutParams.MATCH_PARENT,
                    ViewGroup.LayoutParams.WRAP_CONTENT
                )
            }

            val label = Studio.text(this, initialTitle, 12f, Studio.MUTED_LABEL, 500)

            val minusBtn = Studio.iconButton(this, R.drawable.ic_minus, "Decrease", 32, 16, Studio.MUTED_LABEL) {}
            val seekBar = Studio.seekBar(this, maxVal)
            val valueText = Studio.readout(this, "0")
            val plusBtn = Studio.iconButton(this, R.drawable.ic_plus, "Increase", 32, 16, Studio.MUTED_LABEL) {}

            row.addView(
                label,
                LinearLayout.LayoutParams(
                    dp(18),
                    ViewGroup.LayoutParams.WRAP_CONTENT
                )
            )

            row.addView(minusBtn)

            row.addView(
                seekBar,
                LinearLayout.LayoutParams(
                    0,
                    dp(34),
                    1f
                )
            )

            row.addView(
                valueText,
                LinearLayout.LayoutParams(
                    dp(32),
                    ViewGroup.LayoutParams.WRAP_CONTENT
                )
            )

            row.addView(plusBtn)

            return ChannelControl(
                row,
                label,
                minusBtn,
                seekBar,
                valueText,
                plusBtn
            )
        }

        val ch1 = makeChannelRow("H", 360)
        val ch2 = makeChannelRow("S", 100)
        val ch3 = makeChannelRow("B", 100)

        colorSheet.addView(ch1.row)
        colorSheet.addView(ch2.row)
        colorSheet.addView(ch3.row)

        var syncLock = false

        val swatchViews = mutableListOf<View>()
        fun refreshSwatchSelection() {
            swatchViews.forEachIndexed { index, swatch ->
                swatch.background = Studio.swatchDrawable(this, palette[index], palette[index] == currentColor)
            }
        }

        fun updatePreviewAndTabs() {
            previewBox.background = GradientDrawable().apply {
                cornerRadius = dp(12).toFloat()
                setColor(currentColor)
                setStroke(dp(1), Color.parseColor("#3F3F46"))
            }

            hexText.text = String.format("#%06X", currentColor and 0xFFFFFF)

            Studio.styleChip(hsbTab, modeHsb)
            Studio.styleChip(rgbTab, !modeHsb)
            refreshSwatchSelection()
        }

        fun syncControlsFromColor(col: Int) {
            if (syncLock) return

            syncLock = true

            val hsv = FloatArray(3)
            Color.colorToHSV(col, hsv)

            wheelView.setHsv(hsv[0], hsv[1], hsv[2])

            if (modeHsb) {
                ch1.label.text = "H"
                ch2.label.text = "S"
                ch3.label.text = "B"

                ch1.seekBar.max = 360
                ch2.seekBar.max = 100
                ch3.seekBar.max = 100

                val hVal = hsv[0].roundToInt().coerceIn(0, 360)
                val sVal = (hsv[1] * 100f).roundToInt().coerceIn(0, 100)
                val bVal = (hsv[2] * 100f).roundToInt().coerceIn(0, 100)

                ch1.seekBar.progress = hVal
                ch2.seekBar.progress = sVal
                ch3.seekBar.progress = bVal

                ch1.valueText.text = hVal.toString()
                ch2.valueText.text = sVal.toString()
                ch3.valueText.text = bVal.toString()
            } else {
                ch1.label.text = "R"
                ch2.label.text = "G"
                ch3.label.text = "B"

                ch1.seekBar.max = 255
                ch2.seekBar.max = 255
                ch3.seekBar.max = 255

                val rVal = Color.red(col)
                val gVal = Color.green(col)
                val bVal = Color.blue(col)

                ch1.seekBar.progress = rVal
                ch2.seekBar.progress = gVal
                ch3.seekBar.progress = bVal

                ch1.valueText.text = rVal.toString()
                ch2.valueText.text = gVal.toString()
                ch3.valueText.text = bVal.toString()
            }

            updatePreviewAndTabs()
            syncLock = false
        }

        fun applyChannelsToColor() {
            if (syncLock) return

            currentColor = if (modeHsb) {
                Color.HSVToColor(
                    floatArrayOf(
                        ch1.seekBar.progress.toFloat(),
                        ch2.seekBar.progress / 100f,
                        ch3.seekBar.progress / 100f
                    )
                )
            } else {
                Color.rgb(
                    ch1.seekBar.progress,
                    ch2.seekBar.progress,
                    ch3.seekBar.progress
                )
            }

            syncControlsFromColor(currentColor)
        }

        wheelView.onColorChanged = { picked ->
            if (!syncLock) {
                currentColor = picked
                syncControlsFromColor(currentColor)
            }
        }

        fun bindChannelListeners(ctrl: ChannelControl) {
            ctrl.seekBar.setOnSeekBarChangeListener(
                object : SeekBar.OnSeekBarChangeListener {
                    override fun onProgressChanged(
                        s: SeekBar?,
                        p: Int,
                        fromUser: Boolean
                    ) {
                        if (syncLock) return

                        ctrl.valueText.text = p.toString()
                        applyChannelsToColor()
                    }

                    override fun onStartTrackingTouch(s: SeekBar?) {}
                    override fun onStopTrackingTouch(s: SeekBar?) {}
                }
            )

            ctrl.minusBtn.setOnClickListener {
                ctrl.seekBar.progress =
                    (ctrl.seekBar.progress - 1).coerceAtLeast(0)
            }

            ctrl.plusBtn.setOnClickListener {
                ctrl.seekBar.progress =
                    (ctrl.seekBar.progress + 1).coerceAtMost(ctrl.seekBar.max)
            }
        }

        bindChannelListeners(ch1)
        bindChannelListeners(ch2)
        bindChannelListeners(ch3)

        hsbTab.setOnClickListener {
            modeHsb = true
            syncControlsFromColor(currentColor)
        }

        rgbTab.setOnClickListener {
            modeHsb = false
            syncControlsFromColor(currentColor)
        }

        palette.forEachIndexed { index, preset ->
            val slot = FrameLayout(this).apply {
                isClickable = true
                contentDescription = String.format("Swatch #%06X", preset and 0xFFFFFF)
                setOnClickListener {
                    currentColor = preset
                    syncControlsFromColor(currentColor)
                }
            }
            val dot = View(this)
            slot.addView(dot, FrameLayout.LayoutParams(dp(32), dp(32), Gravity.CENTER))
            swatchViews.add(dot)
            swatchRow.addView(slot, LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.MATCH_PARENT, 1f))
        }

        syncControlsFromColor(currentColor)
    }

    // ── Layers ────────────────────────────────────────────────────────────────────────────────

    private fun toggleLayersPanel() {
        val show = layersPanel.visibility != View.VISIBLE

        if (show) {
            hideEraserPanel()
            colorSheet.visibility = View.GONE
            captionSheet.visibility = View.GONE
        }

        mergeMode = false
        mergeSelection.clear()

        layersPanel.visibility = if (show) View.VISIBLE else View.GONE

        if (show) {
            applyMergeModeChrome()
            refreshLayersPanel()
        }

        refreshLayersToggleState()
    }

    private fun refreshLayersToggleState() {
        layersToggleButton.setActive(layersPanel.visibility == View.VISIBLE)
    }

    private fun buildLayersPanel(): LinearLayout =
        LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            visibility = View.GONE
            elevation = dp(16).toFloat()
            background = Studio.surface(this@MainActivity, Studio.PANEL_GLASS, 20f)
            setPadding(dp(12), dp(12), dp(12), dp(12))

            // Header: title / merge-mode subtitle, then Add · Merge · Close.
            val header = LinearLayout(this@MainActivity).apply {
                orientation = LinearLayout.HORIZONTAL
                gravity = Gravity.CENTER_VERTICAL
            }
            val titles = LinearLayout(this@MainActivity).apply { orientation = LinearLayout.VERTICAL }
            layersTitle = Studio.text(this@MainActivity, "Layers", 16f, Studio.ACTIVE, 700)
            layersSubtitle = Studio.text(this@MainActivity, "", 11f, Studio.MUTED_LABEL).tabular().apply {
                setPadding(0, dp(3), 0, 0)
                visibility = View.GONE
            }
            titles.addView(layersTitle)
            titles.addView(layersSubtitle)
            header.addView(titles, LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f))

            layersAddBtn = Studio.iconButton(this@MainActivity, R.drawable.ic_plus, "Add layer", 36, 18, Studio.ACTIVE, true) {
                editor.addBlankPaintLayer()
            }
            layersMergeBtn = Studio.iconButton(this@MainActivity, R.drawable.ic_merge, "Merge layers", 36, 18, Studio.ACTIVE, true) {
                setMergeMode(true)
            }
            val closeBtn = Studio.iconButton(this@MainActivity, R.drawable.ic_close, "Close layers", 36, 18, Studio.MUTED_LABEL, true) {
                if (mergeMode) {
                    setMergeMode(false)
                } else {
                    layersPanel.visibility = View.GONE
                    refreshLayersToggleState()
                }
            }
            listOf(layersAddBtn, layersMergeBtn, closeBtn).forEach {
                (it.layoutParams as LinearLayout.LayoutParams).marginStart = dp(6)
                header.addView(it)
            }
            addView(
                header,
                LinearLayout.LayoutParams(
                    LinearLayout.LayoutParams.MATCH_PARENT,
                    ViewGroup.LayoutParams.WRAP_CONTENT
                ).apply { bottomMargin = dp(10) }
            )

            val scroll = android.widget.ScrollView(this@MainActivity).apply {
                isVerticalScrollBarEnabled = false
                overScrollMode = View.OVER_SCROLL_NEVER

                layoutParams = LinearLayout.LayoutParams(
                    LinearLayout.LayoutParams.MATCH_PARENT,
                    0,
                    1f
                )
            }

            layersListContainer = LinearLayout(this@MainActivity).apply {
                orientation = LinearLayout.VERTICAL
            }

            scroll.addView(layersListContainer)
            addView(scroll)

            // Normal mode: opacity for the active layer.
            layersOpacityBox = LinearLayout(this@MainActivity).apply {
                orientation = LinearLayout.VERTICAL
                setPadding(dp(12), dp(4), dp(8), dp(4))
                background = Studio.surface(this@MainActivity, Studio.BACKGROUND, 14f)
            }

            opacityRow = Studio.SliderRow(
                this@MainActivity, "Opacity", 0, 100, 100, "%",
                labelWidthDp = 54, readoutWidthDp = 40
            ) { p, _ ->
                editor.setActiveLayerOpacity(p / 100f)
            }

            layersOpacityBox.addView(opacityRow.root)
            addView(
                layersOpacityBox,
                LinearLayout.LayoutParams(
                    LinearLayout.LayoutParams.MATCH_PARENT,
                    ViewGroup.LayoutParams.WRAP_CONTENT
                ).apply { topMargin = dp(8) }
            )

            // Merge mode: Select-all chip + primary Merge pill.
            layersMergeBar = LinearLayout(this@MainActivity).apply {
                orientation = LinearLayout.HORIZONTAL
                gravity = Gravity.CENTER_VERTICAL
                visibility = View.GONE
            }
            layersMergeBar.addView(
                Studio.chip(this@MainActivity, "All", false, 44) { selectAllMergeable() },
                LinearLayout.LayoutParams(dp(56), dp(44)).apply { marginEnd = dp(8) }
            )
            mergeActionPill = Studio.pillButton(this@MainActivity, "Merge", true, R.drawable.ic_merge, 44) { performMerge() }
            mergeActionLabel = mergeActionPill.getChildAt(mergeActionPill.childCount - 1) as TextView
            layersMergeBar.addView(mergeActionPill, LinearLayout.LayoutParams(0, dp(44), 1f))
            addView(
                layersMergeBar,
                LinearLayout.LayoutParams(
                    LinearLayout.LayoutParams.MATCH_PARENT,
                    ViewGroup.LayoutParams.WRAP_CONTENT
                ).apply { topMargin = dp(8) }
            )
        }

    private fun layerMergeable(info: LayerCardInfo): Boolean = info.visible && !info.locked

    private fun setMergeMode(on: Boolean, preselect: Int? = null) {
        mergeMode = on
        mergeSelection.clear()
        if (on && preselect != null) mergeSelection.add(preselect)
        applyMergeModeChrome()
        refreshLayersPanel()
    }

    /** Swaps the panel chrome between normal and merge mode. */
    private fun applyMergeModeChrome() {
        layersTitle.text = if (mergeMode) "Merge layers" else "Layers"
        layersSubtitle.visibility = if (mergeMode) View.VISIBLE else View.GONE
        layersAddBtn.visibility = if (mergeMode) View.GONE else View.VISIBLE
        layersMergeBtn.visibility = if (mergeMode) View.GONE else View.VISIBLE
        layersOpacityBox.visibility = if (mergeMode) View.GONE else View.VISIBLE
        layersMergeBar.visibility = if (mergeMode) View.VISIBLE else View.GONE
        updateMergeUi()
    }

    private fun updateMergeUi() {
        if (!::layersSubtitle.isInitialized) return
        val n = mergeSelection.size
        layersSubtitle.text = if (n < 2) "Pick 2 or more · $n selected" else "$n selected"
        mergeActionLabel.text = if (n >= 2) "Merge $n layers" else "Merge"
        mergeActionPill.alpha = if (n >= 2) 1f else 0.4f
    }

    private fun selectAllMergeable() {
        val ids = editor.getLayerStackTopToBottom().filter { layerMergeable(it) }.map { it.index }
        if (mergeSelection.containsAll(ids)) mergeSelection.clear() else mergeSelection.addAll(ids)
        updateMergeUi()
        refreshLayersPanel()
    }

    private fun performMerge() {
        val picked = mergeSelection.toList()
        if (picked.size < 2) {
            Studio.toast(this, "Select at least 2 layers to merge")
            return
        }
        mergeMode = false
        mergeSelection.clear()
        applyMergeModeChrome()
        if (editor.mergeLayers(picked)) {
            Studio.toast(this, "Merged ${picked.size} layers")
        } else {
            Studio.toast(this, "Layers must be visible and unlocked to merge")
        }
        refreshLayersPanel()
    }

    /** Round selection indicator used in merge mode. */
    private fun mergeCheckbox(checked: Boolean): View =
        FrameLayout(this).apply {
            layoutParams = LinearLayout.LayoutParams(dp(36), dp(36))
            val dot = FrameLayout(this@MainActivity).apply {
                background = GradientDrawable().apply {
                    shape = GradientDrawable.OVAL
                    setColor(if (checked) Studio.ACTIVE else Color.TRANSPARENT)
                    setStroke(dp(2), if (checked) Studio.ACTIVE else Color.parseColor("#52525B"))
                }
                if (checked) {
                    addView(
                        ImageView(this@MainActivity).apply {
                            setImageResource(R.drawable.ic_check)
                            imageTintList = ColorStateList.valueOf(Studio.ON_LIGHT)
                        },
                        FrameLayout.LayoutParams(dp(16), dp(16), Gravity.CENTER)
                    )
                }
            }
            addView(dot, FrameLayout.LayoutParams(dp(22), dp(22), Gravity.CENTER))
        }

    private fun refreshLayersPanel() {
        layersListContainer.removeAllViews()

        val items = editor.getLayerStackTopToBottom()
        val activeIdx = editor.activeLayerIndex

        // Drop selections that no longer exist (undo/redo, deletes).
        mergeSelection.retainAll(items.filter { layerMergeable(it) }.map { it.index }.toSet())
        if (mergeMode) updateMergeUi()

        val activeOpacityPct = (
            (editor.getActiveLayerOpacity() ?: 1f) * 100f
        ).toInt().coerceIn(0, 100)

        opacityRow.setValue(activeOpacityPct)

        if (items.isEmpty()) {
            layersListContainer.addView(
                Studio.text(this, "No layers", 12f, Studio.MUTED_LABEL).apply {
                    setPadding(dp(6), dp(12), dp(6), dp(12))
                }
            )

            return
        }

        items.forEach { info ->
            val isSelected = !mergeMode && info.index == activeIdx
            val picked = mergeMode && info.index in mergeSelection
            val eligible = !mergeMode || layerMergeable(info)

            val card = LinearLayout(this).apply {
                orientation = LinearLayout.VERTICAL
                setPadding(dp(6), dp(6), dp(6), dp(6))
                alpha = if (eligible) 1f else 0.45f

                background = Studio.ripple(
                    this@MainActivity,
                    Studio.surface(
                        this@MainActivity,
                        if (isSelected || picked) Studio.CHIP else Studio.PANEL_ELEVATED,
                        14f,
                        if (isSelected || picked) Studio.ACTIVE else Studio.HAIRLINE,
                        if (isSelected || picked) 1.5f else 1f
                    ),
                    14f
                )

                layoutParams = LinearLayout.LayoutParams(
                    LinearLayout.LayoutParams.MATCH_PARENT,
                    ViewGroup.LayoutParams.WRAP_CONTENT
                ).apply {
                    bottomMargin = dp(8)
                }

                setOnClickListener {
                    if (!mergeMode) {
                        editor.selectLayer(info.index)
                    } else if (!eligible) {
                        Studio.toast(this@MainActivity, if (info.locked) "Unlock this layer to merge it" else "Show this layer to merge it")
                    } else {
                        if (!mergeSelection.add(info.index)) mergeSelection.remove(info.index)
                        updateMergeUi()
                        refreshLayersPanel()
                    }
                }
            }

            val topRow = LinearLayout(this).apply {
                orientation = LinearLayout.HORIZONTAL
                gravity = Gravity.CENTER_VERTICAL
            }

            if (mergeMode) {
                topRow.addView(mergeCheckbox(picked))
            } else {
                topRow.addView(
                    Studio.iconButton(
                        this,
                        if (info.visible) R.drawable.ic_eye else R.drawable.ic_eye_off,
                        if (info.visible) "Hide layer" else "Show layer",
                        36, 18,
                        if (info.visible) Studio.ACTIVE else Studio.MUTED
                    ) {
                        editor.toggleLayerVisibility(info.index)
                    }
                )
            }

            val thumbBox = FrameLayout(this).apply {
                background = GradientDrawable().apply {
                    cornerRadius = dp(8).toFloat()
                    setColor(Color.WHITE)
                }

                clipToOutline = true

                layoutParams = LinearLayout.LayoutParams(
                    dp(44),
                    dp(44)
                ).apply {
                    marginEnd = dp(10)
                }
            }

            thumbBox.addView(
                ImageView(this).apply {
                    setImageBitmap(info.thumbnail)
                    scaleType = ImageView.ScaleType.CENTER_CROP
                    alpha = if (info.visible) 1f else 0.35f
                },
                FrameLayout.LayoutParams(
                    FrameLayout.LayoutParams.MATCH_PARENT,
                    FrameLayout.LayoutParams.MATCH_PARENT
                )
            )

            topRow.addView(thumbBox)

            val metaCol = LinearLayout(this).apply {
                orientation = LinearLayout.VERTICAL

                layoutParams = LinearLayout.LayoutParams(
                    0,
                    ViewGroup.LayoutParams.WRAP_CONTENT,
                    1f
                )
            }

            metaCol.addView(
                Studio.text(this, info.title, 12.5f, Studio.ACTIVE, if (isSelected || picked) 700 else 500).apply {
                    maxLines = 1
                    ellipsize = android.text.TextUtils.TruncateAt.END
                }
            )

            metaCol.addView(
                Studio.text(
                    this,
                    "${info.kind} · ${(info.opacity * 100f).toInt()}%${if (info.locked) " · Locked" else ""}${if (!info.visible) " · Hidden" else ""}",
                    10.5f,
                    Studio.MUTED_LABEL
                ).tabular().apply {
                    setPadding(0, dp(3), 0, 0)
                    maxLines = 1
                    ellipsize = android.text.TextUtils.TruncateAt.END
                }
            )

            topRow.addView(metaCol)
            card.addView(topRow)

            // Actions are revealed for the active layer only, in two tidy rows of four.
            if (isSelected) {
                val grid = LinearLayout(this).apply {
                    orientation = LinearLayout.VERTICAL
                    setPadding(0, dp(6), 0, 0)
                }
                var row: LinearLayout? = null
                var inRow = 0

                fun actionButton(icon: Int, desc: String, enabled: Boolean = true, tint: Int = Studio.MUTED_LABEL, action: () -> Unit) {
                    if (row == null || inRow == 4) {
                        row = LinearLayout(this).apply { orientation = LinearLayout.HORIZONTAL }
                        grid.addView(row)
                        inRow = 0
                    }
                    val b = Studio.iconButton(this, icon, desc, 36, 18, tint) { action() }
                    b.layoutParams = LinearLayout.LayoutParams(0, dp(38), 1f)
                    b.alpha = if (enabled) 1f else 0.3f
                    row!!.addView(b)
                    inRow++
                }

                actionButton(
                    if (info.locked) R.drawable.ic_lock else R.drawable.ic_unlock,
                    if (info.locked) "Unlock layer" else "Lock layer"
                ) {
                    editor.setLayerLocked(info.index, !info.locked)
                }
                actionButton(R.drawable.ic_rename, "Rename layer") {
                    Studio.promptSheet(this, "Rename layer", info.title, "Save") { name ->
                        editor.renameLayer(info.index, name)
                    }
                }
                actionButton(R.drawable.ic_copy, "Duplicate layer") { editor.duplicateLayer(info.index) }
                actionButton(R.drawable.ic_clear, "Delete layer", tint = Studio.DANGER) { editor.deleteActiveLayer() }

                val topIdx = editor.layerCount() - 1
                actionButton(R.drawable.ic_arrow_up, "Move layer up", info.index < topIdx) {
                    if (info.index < topIdx) editor.moveLayer(info.index, info.index + 1)
                }
                actionButton(R.drawable.ic_arrow_down, "Move layer down", info.index > 0) {
                    if (info.index > 0) editor.moveLayer(info.index, info.index - 1)
                }
                actionButton(R.drawable.ic_merge_down, "Merge down", info.index > 0, Studio.ACTIVE) {
                    if (info.index == 0) {
                        Studio.toast(this, "No layer below to merge into")
                    } else if (editor.mergeLayerDown(info.index)) {
                        Studio.toast(this, "Merged down")
                    } else {
                        Studio.toast(this, "Both layers must be visible and unlocked")
                    }
                }
                actionButton(R.drawable.ic_merge, "Select layers to merge", editor.layerCount() > 1, Studio.ACTIVE) {
                    setMergeMode(true, info.index)
                }
                card.addView(grid)
            }

            layersListContainer.addView(card)
        }
    }

    // ── Brush Studio ──────────────────────────────────────────────────────────────────────────

    private fun buildBrushSubBar(): LinearLayout {
        val ctx = this
        val panel = LinearLayout(ctx).apply {
            orientation = LinearLayout.VERTICAL
            visibility = View.GONE
            elevation = dp(20).toFloat()
            background = Studio.surface(ctx, Studio.PANEL, 24f)
            setPadding(dp(16), dp(10), dp(16), dp(12))
        }

        panel.addView(Studio.grabHandle(ctx))

        panel.addView(
            Studio.sheetHeader(
                ctx, "Brush Studio", "Style, size and feel",
                Studio.iconButton(ctx, R.drawable.ic_close, "Close Brush Studio", 40, 20, Studio.MUTED_LABEL, true) {
                    brushSubBar.visibility = View.GONE
                }
            ),
            LinearLayout.LayoutParams(-1, -2)
        )

        val preview = StrokePreviewView(ctx).apply {
            background = Studio.surface(ctx, Studio.BACKGROUND, 16f)
            strokeColor = selectedColor
            sizePx = brushSizePx.toFloat()
            opacityPct = brushOpacityPct
            hardnessPct = brushHardnessPct
            style = selectedBrushStyle
        }
        strokePreview = preview
        panel.addView(
            preview,
            LinearLayout.LayoutParams(-1, dp(64)).apply {
                topMargin = dp(12)
                bottomMargin = dp(12)
            }
        )

        val styles = listOf(
            BrushStyle.PEN to "Pen", BrushStyle.PENCIL to "Pencil", BrushStyle.MARKER to "Marker",
            BrushStyle.AIRBRUSH to "Airbrush", BrushStyle.NEON to "Neon", BrushStyle.CHALK to "Chalk",
            BrushStyle.CALLIGRAPHY to "Calligraphy", BrushStyle.SOFT to "Soft"
        )

        val scroll = HorizontalScrollView(ctx).apply {
            isHorizontalScrollBarEnabled = false
            overScrollMode = View.OVER_SCROLL_NEVER
        }
        val styleRow = LinearLayout(ctx).apply { orientation = LinearLayout.HORIZONTAL }

        styles.forEach { (style, label) ->
            val chip = Studio.chip(ctx, label, false, 36) { selectBrushStyle(style) }
            brushStyleButtons[style] = chip
            styleRow.addView(
                chip,
                LinearLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, dp(36)).apply { marginEnd = dp(6) }
            )
        }

        scroll.addView(styleRow)
        panel.addView(scroll, LinearLayout.LayoutParams(-1, -2).apply { bottomMargin = dp(6) })

        val sizeRow = Studio.SliderRow(ctx, "Size", 2, 120, brushSizePx, " px", labelWidthDp = 72, readoutWidthDp = 52) { v, fromUser ->
            if (fromUser) {
                brushSizePx = v
                editor.setBrushSize(v.toFloat())
                syncSizeUi()
            }
            preview.sizePx = v.toFloat()
            preview.refresh()
        }
        brushStudioSize = sizeRow
        panel.addView(sizeRow.root)

        panel.addView(
            Studio.SliderRow(ctx, "Opacity", 0, 100, brushOpacityPct, "%", labelWidthDp = 72, readoutWidthDp = 52) { v, fromUser ->
                brushOpacityPct = v
                if (fromUser) editor.setBrushOpacity(v)
                preview.opacityPct = v
                preview.refresh()
            }.root
        )

        panel.addView(
            Studio.SliderRow(ctx, "Hardness", 0, 100, brushHardnessPct, "%", labelWidthDp = 72, readoutWidthDp = 52) { v, fromUser ->
                brushHardnessPct = v
                if (fromUser) editor.setBrushHardness(v)
                preview.hardnessPct = v
                preview.refresh()
            }.root
        )

        panel.addView(
            Studio.SliderRow(ctx, "Smoothing", 0, 90, 55, "%", labelWidthDp = 72, readoutWidthDp = 52) { v, _ ->
                editor.setStrokeSmoothing(v / 100f)
            }.root
        )

        return panel
    }

    private fun selectBrushStyle(style: BrushStyle) {
        selectedBrushStyle = style
        editor.setBrushStyle(style)

        brushStyleButtons.forEach { (item, chip) ->
            Studio.styleChip(chip, item == style)
        }

        strokePreview?.apply {
            this.style = style
            refresh()
        }
    }

    // ── Legacy caption sheet (unchanged; Text Studio replaced it as the entry point) ─────────

    private fun openCaptionSheet(
        editingIndex: Int?,
        initialText: String,
        initialColor: Int,
        initialScale: Float
    ) {
        colorSheet.visibility = View.GONE

        var activeColor: Int = initialColor
        var activeScale: Float = initialScale.coerceIn(0.5f, 2.0f)

        captionSheet.removeAllViews()
        captionSheet.visibility = View.VISIBLE

        val topHeader = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL

            layoutParams = LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT,
                ViewGroup.LayoutParams.WRAP_CONTENT
            ).apply {
                bottomMargin = dp(8)
            }
        }

        topHeader.addView(
            TextView(this).apply {
                text = if (editingIndex == null) "New Caption" else "Edit Caption"
                textSize = 14f
                setTypeface(null, Typeface.BOLD)
                setTextColor(Color.WHITE)
            },
            LinearLayout.LayoutParams(
                0,
                ViewGroup.LayoutParams.WRAP_CONTENT,
                1f
            )
        )

        topHeader.addView(
            Button(this).apply {
                text = "Close"
                textSize = 11f
                isAllCaps = false
                maxLines = 1
                minimumWidth = 0
                minWidth = 0
                minimumHeight = 0
                minHeight = 0
                setPadding(dp(10), 0, dp(10), 0)
                setTextColor(Color.parseColor("#A1A1AA"))
                backgroundTintList = ColorStateList.valueOf(
                    Color.parseColor("#242429")
                )

                layoutParams = LinearLayout.LayoutParams(
                    ViewGroup.LayoutParams.WRAP_CONTENT,
                    dp(30)
                )

                setOnClickListener {
                    captionSheet.visibility = View.GONE
                }
            }
        )

        captionSheet.addView(topHeader)

        val previewBox = FrameLayout(this).apply {
            background = GradientDrawable().apply {
                cornerRadius = dp(12).toFloat()
                setColor(Color.parseColor("#1A1A1E"))
            }

            setPadding(dp(12), dp(10), dp(12), dp(10))

            layoutParams = LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT,
                ViewGroup.LayoutParams.WRAP_CONTENT
            ).apply {
                bottomMargin = dp(8)
            }
        }

        val previewText = TextView(this).apply {
            gravity = Gravity.CENTER
            text = if (initialText.isBlank()) {
                "PREVIEW TEXT"
            } else {
                initialText.uppercase()
            }

            textSize = 18f * activeScale
            setTypeface(Typeface.create("sans-serif-black", Typeface.BOLD))
            setTextColor(activeColor)
            setShadowLayer(4f, 0f, 3f, Color.BLACK)
        }

        previewBox.addView(
            previewText,
            FrameLayout.LayoutParams(
                FrameLayout.LayoutParams.MATCH_PARENT,
                FrameLayout.LayoutParams.WRAP_CONTENT,
                Gravity.CENTER
            )
        )

        captionSheet.addView(previewBox)

        val input = EditText(this).apply {
            hint = "Write your caption..."
            setText(initialText)
            setSelection(text.length)
            textSize = 14f
            setTextColor(Color.WHITE)
            setHintTextColor(Color.parseColor("#A1A1AA"))
            setPadding(dp(12), dp(10), dp(12), dp(10))

            background = GradientDrawable().apply {
                cornerRadius = dp(12).toFloat()
                setColor(Color.parseColor("#0E0E10"))
                setStroke(dp(1), Color.parseColor("#2C2C32"))
            }

            layoutParams = LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT,
                ViewGroup.LayoutParams.WRAP_CONTENT
            ).apply {
                bottomMargin = dp(8)
            }

            addTextChangedListener(
                object : TextWatcher {
                    override fun beforeTextChanged(
                        s: CharSequence?,
                        start: Int,
                        count: Int,
                        after: Int
                    ) {}

                    override fun onTextChanged(
                        s: CharSequence?,
                        start: Int,
                        before: Int,
                        count: Int
                    ) {
                        val str = s?.toString()?.trim().orEmpty()

                        previewText.text = if (str.isEmpty()) {
                            "PREVIEW TEXT"
                        } else {
                            str.uppercase()
                        }
                    }

                    override fun afterTextChanged(s: Editable?) {}
                }
            )
        }

        captionSheet.addView(input)

        val colorScroll = HorizontalScrollView(this).apply {
            isHorizontalScrollBarEnabled = false

            layoutParams = LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT,
                ViewGroup.LayoutParams.WRAP_CONTENT
            ).apply {
                bottomMargin = dp(8)
            }
        }

        val colorRow = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
        }

        val sheetDots = mutableListOf<Pair<Int, View>>()

        fun refreshSheetDots() {
            sheetDots.forEach { (hexColor, dot) ->
                val isSelected = hexColor == activeColor

                dot.background = GradientDrawable().apply {
                    shape = GradientDrawable.OVAL
                    setColor(hexColor)

                    setStroke(
                        if (isSelected) dp(3) else dp(1),
                        if (isSelected) Color.WHITE
                        else Color.parseColor("#2C2C32")
                    )
                }

                dot.scaleX = if (isSelected) 1.12f else 1.0f
                dot.scaleY = if (isSelected) 1.12f else 1.0f
            }
        }

        palette.forEach { hexColor ->
            val dot = View(this).apply {
                layoutParams = LinearLayout.LayoutParams(
                    dp(26),
                    dp(26)
                ).apply {
                    marginEnd = dp(8)
                }

                setOnClickListener {
                    activeColor = hexColor
                    previewText.setTextColor(activeColor)
                    refreshSheetDots()
                }
            }

            sheetDots.add(hexColor to dot)
            colorRow.addView(dot)
        }

        refreshSheetDots()
        colorScroll.addView(colorRow)
        captionSheet.addView(colorScroll)

        val scaleRow = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL

            layoutParams = LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT,
                ViewGroup.LayoutParams.WRAP_CONTENT
            ).apply {
                bottomMargin = dp(10)
            }
        }

        val scaleLabel = TextView(this).apply {
            text = "Scale: ${(activeScale * 100f).toInt()}%"
            textSize = 11f
            setTextColor(Color.parseColor("#A1A1AA"))
        }

        scaleRow.addView(
            scaleLabel,
            LinearLayout.LayoutParams(
                dp(74),
                ViewGroup.LayoutParams.WRAP_CONTENT
            )
        )

        val initialProgress = (
            (activeScale * 100f).toInt() - 50
        ).coerceIn(0, 150)

        scaleRow.addView(
            SeekBar(this).apply {
                max = 150
                progress = initialProgress
                progressTintList = ColorStateList.valueOf(Color.WHITE)
                progressBackgroundTintList = ColorStateList.valueOf(Color.parseColor("#2C2C32"))
                thumbTintList = null
                setThumb(resources.getDrawable(com.memelab.editor.R.drawable.studio_seek_thumb, this@MainActivity.theme))
                progressDrawable = resources.getDrawable(com.memelab.editor.R.drawable.studio_seek_track, this@MainActivity.theme)

                setOnSeekBarChangeListener(
                    object : SeekBar.OnSeekBarChangeListener {
                        override fun onProgressChanged(
                            s: SeekBar?,
                            p: Int,
                            fromUser: Boolean
                        ) {
                            val nextScale = (p + 50) / 100f

                            activeScale = nextScale
                            scaleLabel.text =
                                "Scale: ${(nextScale * 100f).toInt()}%"

                            previewText.textSize = 18f * nextScale
                        }

                        override fun onStartTrackingTouch(s: SeekBar?) {}
                        override fun onStopTrackingTouch(s: SeekBar?) {}
                    }
                )
            },
            LinearLayout.LayoutParams(
                0,
                ViewGroup.LayoutParams.WRAP_CONTENT,
                1f
            )
        )

        captionSheet.addView(scaleRow)

        val actions = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
        }

        if (editingIndex != null) {
            actions.addView(
                Button(this).apply {
                    text = "Delete"
                    textSize = 12f
                    isAllCaps = false
                    setTextColor(Color.WHITE)
                    backgroundTintList = ColorStateList.valueOf(
                        Color.parseColor("#EF4444")
                    )

                    layoutParams = LinearLayout.LayoutParams(
                        ViewGroup.LayoutParams.WRAP_CONTENT,
                        dp(36)
                    ).apply {
                        marginEnd = dp(8)
                    }

                    setOnClickListener {
                        editor.removeElementAt(editingIndex)
                        captionSheet.visibility = View.GONE
                    }
                }
            )
        }

        actions.addView(
            Button(this).apply {
                text = if (editingIndex == null) {
                    "Add to Canvas"
                } else {
                    "Apply"
                }

                textSize = 12f
                isAllCaps = false
                setTextColor(Color.WHITE)
                backgroundTintList = ColorStateList.valueOf(
                    Color.parseColor("#FFFFFF")
                )

                layoutParams = LinearLayout.LayoutParams(
                    0,
                    dp(36),
                    1f
                )

                setOnClickListener {
                    val cleaned = input.text.toString().trim()

                    if (cleaned.isNotEmpty()) {
                        if (editingIndex == null) {
                            editor.addCaption(
                                cleaned,
                                activeColor,
                                activeScale
                            )
                        } else {
                            editor.updateCaptionAt(
                                editingIndex,
                                cleaned.uppercase(),
                                activeColor,
                                activeScale
                            )
                        }

                        captionSheet.visibility = View.GONE
                        selectTool(EditorTool.MOVE)
                    } else {
                        Toast.makeText(
                            this@MainActivity,
                            "Type a caption first",
                            Toast.LENGTH_SHORT
                        ).show()
                    }
                }
            }
        )

        captionSheet.addView(actions)
    }

    // ── Color + tool state ────────────────────────────────────────────────────────────────────

    private fun applySelectedColor(newColor: Int) {
        selectedColor = newColor

        editor.setColor(newColor)

        activeColorButton.setSwatch(newColor)

        strokePreview?.apply {
            strokeColor = newColor
            refresh()
        }
    }

    private fun selectTool(tool: EditorTool) {
        if (::handButton.isInitialized && editor.isHandMode()) setHandMode(false)
        selectedTool = tool
        editor.setTool(tool)

        // Brush tool opens/closes the floating Brush Studio; other tools dismiss it.
        if (tool != EditorTool.BRUSH) {
            brushSubBar.visibility = View.GONE
        } else {
            brushSubBar.visibility = if (brushSubBar.visibility == View.VISIBLE) View.GONE else View.VISIBLE
        }

        eraserSettingsBar.visibility =
            if (tool == EditorTool.ERASER) {
                View.VISIBLE
            } else {
                View.GONE
            }

        sizeStrip.visibility =
            if (tool == EditorTool.ERASER || tool == EditorTool.BRUSH) {
                View.VISIBLE
            } else {
                View.GONE
            }

        if (tool != EditorTool.ERASER) {
            hideEraserPanel()
        }

        syncSizeUi()

        toolButtons.forEach { (mode, button) ->
            button.setActive(mode == tool)
        }
    }

    // ── Shapes ────────────────────────────────────────────────────────────────────────────────

    private fun showShapesDialog() {
        val ctx = this
        var dialog: Dialog? = null
        val eraserMode = editor.getActiveTool() == EditorTool.ERASER

        val panel = LinearLayout(ctx).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(dp(18), dp(12), dp(18), dp(18))
        }

        panel.addView(Studio.grabHandle(ctx))
        panel.addView(
            Studio.sheetHeader(
                ctx,
                if (eraserMode) "Shape Eraser" else "Shapes",
                if (eraserMode) "Drag on the canvas to erase with a clean shape" else "Adds a new shape layer",
                Studio.iconButton(ctx, R.drawable.ic_close, "Close", 40, 20, Studio.MUTED_LABEL, true) { dialog?.dismiss() }
            ),
            LinearLayout.LayoutParams(-1, -2).apply { bottomMargin = dp(14) }
        )

        // Shape tiles are drawn by the real ShapesRenderer, so the picker always matches the result.
        val names = ShapesRenderer.shapeNames
        val grid = GridLayout(ctx).apply { columnCount = 5 }
        val iconCache = mutableMapOf<Pair<String, Boolean>, Bitmap>()

        fun shapeIcon(name: String, selected: Boolean): Bitmap =
            iconCache.getOrPut(name to selected) {
                ShapesRenderer.render(
                    120, 120, name,
                    if (selected) Studio.ON_LIGHT else Color.WHITE,
                    72, 100, false
                )
            }

        class Tile(val root: LinearLayout, val icon: ImageView, val label: TextView)

        val tiles = mutableMapOf<String, Tile>()

        fun updateTiles() {
            tiles.forEach { (name, tile) ->
                val on = name == shapeName
                tile.root.background = Studio.ripple(
                    ctx,
                    Studio.surface(ctx, if (on) Studio.ACTIVE else Studio.CHIP, 14f, if (on) Studio.ACTIVE else Studio.HAIRLINE),
                    14f
                )
                tile.icon.setImageBitmap(shapeIcon(name, on))
                tile.label.setTextColor(if (on) Studio.ON_LIGHT else Studio.MUTED_LABEL)
            }
        }

        names.forEach { name ->
            val icon = ImageView(ctx).apply { scaleType = ImageView.ScaleType.FIT_CENTER }
            val label = Studio.text(ctx, name, 9.5f, Studio.MUTED_LABEL, 500).apply {
                maxLines = 1
                gravity = Gravity.CENTER
            }
            val tile = LinearLayout(ctx).apply {
                orientation = LinearLayout.VERTICAL
                gravity = Gravity.CENTER
                isClickable = true
                contentDescription = name
                setPadding(dp(2), dp(6), dp(2), dp(5))
                addView(icon, LinearLayout.LayoutParams(dp(28), dp(28)))
                addView(label, LinearLayout.LayoutParams(-2, -2).apply { topMargin = dp(4) })
                setOnClickListener {
                    shapeName = name
                    updateTiles()
                }
            }
            tiles[name] = Tile(tile, icon, label)
            grid.addView(
                tile,
                GridLayout.LayoutParams().apply {
                    width = 0
                    height = dp(62)
                    columnSpec = GridLayout.spec(GridLayout.UNDEFINED, 1f)
                    setMargins(dp(3), dp(3), dp(3), dp(3))
                }
            )
        }
        updateTiles()
        panel.addView(grid, LinearLayout.LayoutParams(-1, -2).apply { bottomMargin = dp(10) })

        panel.addView(Studio.SliderRow(ctx, "Scale", 12, 100, shapeScalePct, "%", labelWidthDp = 64) { v, _ ->
            shapeScalePct = v
        }.root)

        panel.addView(Studio.SliderRow(ctx, "Opacity", 0, 100, shapeOpacityPct, "%", labelWidthDp = 64) { v, _ ->
            shapeOpacityPct = v
        }.root)

        // Fill / Stroke segmented control.
        val segment = LinearLayout(ctx).apply {
            orientation = LinearLayout.HORIZONTAL
            setPadding(dp(3), dp(3), dp(3), dp(3))
            background = Studio.surface(ctx, Studio.BACKGROUND, 18f)
        }
        val fillChip = Studio.chip(ctx, "Fill", shapeFillMode, 36) {}
        val strokeChip = Studio.chip(ctx, "Stroke", !shapeFillMode, 36) {}
        fun updateMode() {
            Studio.styleChip(fillChip, shapeFillMode)
            Studio.styleChip(strokeChip, !shapeFillMode)
        }
        fillChip.setOnClickListener { shapeFillMode = true; updateMode() }
        strokeChip.setOnClickListener { shapeFillMode = false; updateMode() }
        segment.addView(fillChip, LinearLayout.LayoutParams(0, dp(36), 1f))
        segment.addView(strokeChip, LinearLayout.LayoutParams(0, dp(36), 1f).apply { marginStart = dp(3) })
        panel.addView(segment, LinearLayout.LayoutParams(-1, -2).apply { topMargin = dp(10); bottomMargin = dp(12) })

        panel.addView(Studio.sectionTitle(ctx, if (eraserMode) "Erase mode" else "Color"), LinearLayout.LayoutParams(-2, -2).apply { bottomMargin = dp(6) })

        val hex = EditText(ctx).apply {
            setSingleLine()
            hint = "#RRGGBB"
            textSize = 13f
            setTextColor(Studio.ACTIVE)
            setHintTextColor(Color.parseColor("#71717A"))
            fontFeatureSettings = "tnum"
            setPadding(dp(12), 0, dp(12), 0)
            background = Studio.surface(ctx, Studio.BACKGROUND, 14f)
        }

        if (eraserMode) {
            panel.addView(
                Studio.text(ctx, "Color is ignored while erasing", 12.5f, Studio.MUTED_LABEL),
                LinearLayout.LayoutParams(-2, -2).apply { bottomMargin = dp(4) }
            )
        } else {
            val swatchRow = LinearLayout(ctx).apply { orientation = LinearLayout.HORIZONTAL }
            val dots = mutableListOf<View>()
            fun updateColorChips() {
                dots.forEachIndexed { i, v ->
                    v.background = Studio.swatchDrawable(ctx, palette[i], palette[i] == selectedColor)
                }
            }
            palette.forEachIndexed { i, c ->
                val slot = FrameLayout(ctx).apply {
                    isClickable = true
                    contentDescription = String.format("Swatch #%06X", c and 0xFFFFFF)
                    setOnClickListener {
                        applySelectedColor(c)
                        updateColorChips()
                    }
                }
                val dot = View(ctx)
                slot.addView(dot, FrameLayout.LayoutParams(dp(32), dp(32), Gravity.CENTER))
                dots.add(dot)
                swatchRow.addView(slot, LinearLayout.LayoutParams(0, dp(38), 1f))
            }
            updateColorChips()
            panel.addView(swatchRow, LinearLayout.LayoutParams(-1, -2).apply { bottomMargin = dp(8) })

            val pickerRow = LinearLayout(ctx).apply {
                orientation = LinearLayout.HORIZONTAL
                gravity = Gravity.CENTER_VERTICAL
            }
            pickerRow.addView(hex, LinearLayout.LayoutParams(dp(112), dp(44)).apply { marginEnd = dp(8) })
            pickerRow.addView(
                Studio.chip(ctx, "Full color picker", false, 44) {
                    dialog?.dismiss()
                    openColorSheet(selectedColor)
                }.apply { minHeight = dp(44) },
                LinearLayout.LayoutParams(0, dp(44), 1f)
            )
            panel.addView(pickerRow)

            // Backgrounds are just layers: fill the whole canvas edge to edge with the current color.
            panel.addView(
                Studio.pillButton(ctx, "Fill canvas background", false, R.drawable.ic_layers, 44) {
                    var bgColor = selectedColor
                    val rawBg = hex.text.toString().trim().removePrefix("#")
                    if (rawBg.length == 6) runCatching { bgColor = Color.parseColor("#${rawBg}") }
                    editor.addBackgroundLayer(bgColor)
                    Studio.toast(this, "Background layer added")
                    dialog?.dismiss()
                },
                LinearLayout.LayoutParams(-1, dp(44)).apply { topMargin = dp(10) }
            )
        }

        val actions = LinearLayout(ctx).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.END
            setPadding(0, dp(18), 0, 0)
        }
        actions.addView(Studio.pillButton(ctx, "Cancel", false) { dialog?.dismiss() })
        actions.addView(
            Studio.pillButton(ctx, if (eraserMode) "Use Shape Eraser" else "Add Shape", true) {
                if (eraserMode) {
                    val settings = editor.getEraserSettings()
                    val mapped = when (shapeName) {
                        "Square", "Rounded" -> com.memelab.editor.tools.EraserShape.SQUARE
                        "Diamond" -> com.memelab.editor.tools.EraserShape.DIAMOND
                        "Triangle" -> com.memelab.editor.tools.EraserShape.TRIANGLE
                        "Star", "Burst" -> com.memelab.editor.tools.EraserShape.STAR
                        "Heart" -> com.memelab.editor.tools.EraserShape.HEART
                        else -> com.memelab.editor.tools.EraserShape.CIRCLE
                    }
                    editor.setEraserSettings(settings.copy(
                        type = com.memelab.editor.tools.EraserType.SHAPE,
                        shape = mapped,
                        shapeMode = if (shapeFillMode) com.memelab.editor.tools.EraserShapeMode.FILL else com.memelab.editor.tools.EraserShapeMode.STROKE,
                        size = shapeScalePct.toFloat()
                    ))
                    refreshEraserSummary()
                } else {
                    var shapeColor = selectedColor // rich picker selection is the current editor color
                    val raw = hex.text.toString().trim().removePrefix("#")
                    if (raw.length == 6) runCatching { shapeColor = Color.parseColor("#${raw}") }
                    editor.addShapeLayer(shapeName, shapeColor, shapeScalePct, shapeOpacityPct, shapeFillMode)
                }
                dialog?.dismiss()
            },
            LinearLayout.LayoutParams(0, -2, 1f).apply { marginStart = dp(8) }
        )
        panel.addView(actions)

        dialog = Studio.showSheet(this, panel, 0.88f)
    }

    // ── Crop ──────────────────────────────────────────────────────────────────────────────────

    private fun showCropDialog() {
        val ctx = this
        val source = editor.exportBitmap(includeSelectionGuides = false)
        var dialog: Dialog? = null

        val panel = LinearLayout(ctx).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(dp(18), dp(12), dp(18), dp(18))
        }

        panel.addView(Studio.grabHandle(ctx))
        panel.addView(
            Studio.sheetHeader(
                ctx, "Crop", "Drag to move · pull the corner to resize",
                Studio.iconButton(ctx, R.drawable.ic_close, "Close", 40, 20, Studio.MUTED_LABEL, true) { dialog?.dismiss() }
            ),
            LinearLayout.LayoutParams(-1, -2).apply { bottomMargin = dp(14) }
        )

        val cropView = CropOverlayView(ctx, source).apply {
            background = Studio.surface(ctx, Studio.CANVAS, 16f)
            clipToOutline = true
        }
        panel.addView(cropView, LinearLayout.LayoutParams(-1, dp(300)))

        val ratios = LinearLayout(ctx).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER
            setPadding(0, dp(14), 0, dp(2))
        }
        val ratioChips = mutableListOf<Pair<TextView, Float?>>()
        var selectedRatioIdx = 0
        fun refreshRatioChips() {
            ratioChips.forEachIndexed { i, (chip, _) -> Studio.styleChip(chip, i == selectedRatioIdx) }
        }
        fun ratioButton(label: String, ratio: Float?) {
            val idx = ratioChips.size
            val chip = Studio.chip(ctx, label, idx == 0, 38) {
                selectedRatioIdx = idx
                refreshRatioChips()
                cropView.setRatio(ratio)
            }
            ratioChips.add(chip to ratio)
            ratios.addView(chip, LinearLayout.LayoutParams(0, dp(38), 1f).apply { if (idx > 0) marginStart = dp(6) })
        }
        ratioButton("Free", null)
        ratioButton("1:1", 1f)
        ratioButton("4:5", 0.8f)
        ratioButton("16:9", 16f / 9f)
        ratioButton("9:16", 9f / 16f)
        panel.addView(ratios)

        val actions = LinearLayout(ctx).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.END
            setPadding(0, dp(14), 0, 0)
        }
        actions.addView(Studio.pillButton(ctx, "Cancel", false) { dialog?.dismiss() })
        actions.addView(
            Studio.pillButton(ctx, "Apply Crop", true, R.drawable.ic_check) {
                editor.cropArtwork(cropView.normalizedCrop())
                dialog?.dismiss()
            },
            LinearLayout.LayoutParams(0, -2, 1f).apply { marginStart = dp(8) }
        )
        panel.addView(actions)

        val shown = Studio.showSheet(this, panel, 0.92f)
        dialog = shown
        shown.setOnDismissListener { if (!source.isRecycled) source.recycle() }
    }

    // ── Export ────────────────────────────────────────────────────────────────────────────────

    private fun exportImage() {
        val bitmap = editor.exportBitmap(includeSelectionGuides = false)

        val saved = ExportManager.savePng(this, bitmap)

        Studio.toast(
            this,
            if (saved) "Saved to Pictures/MemeLab" else "Export failed",
            if (saved) 3200L else 2200L
        )

        bitmap.recycle()
    }

    private fun dp(value: Int): Int =
        (value * resources.displayMetrics.density).toInt()
}
