package com.example.ui.pdf

import android.graphics.Bitmap
import android.graphics.Canvas as AndroidCanvas
import android.graphics.Color as AndroidColor
import android.graphics.Paint
import android.graphics.Path as AndroidPath
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectDragGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Slider
import androidx.compose.material3.SliderDefaults
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Dialog
import com.example.core.pdf.PdfEngine
import com.example.core.pdf.PdfOverlayPlacement
import com.example.core.pdf.PdfStampPreset
import com.example.core.storage.SavedSignatureItem
import com.example.core.storage.SignatureStore
import com.example.ui.components.GlassSurface
import com.example.ui.components.MScanIcons
import com.example.ui.theme.LocalMScanColors
import com.example.ui.theme.MScanRadii
import kotlin.math.roundToInt

private enum class SignatureModeTab(val label: String) {
    DRAW("Draw"),
    TYPE("Type"),
    SAVED("Saved")
}

private data class InkStroke(
    val points: List<Offset>,
    val colorInt: Int,
    val widthPx: Float
)

private val SignatureInkSwatches = listOf(
    Color(0xFF141518), // Ink Black
    Color(0xFF1D4ED8), // Royal Blue
    Color(0xFFDC2626), // Crimson Red
    Color(0xFFFF5A36)  // Signal Orange
)

private val StampColorSwatches = listOf(
    Color(0xFF0F766E), // Teal
    Color(0xFFDC2626), // Red
    Color(0xFF16A34A), // Green
    Color(0xFF2563EB), // Blue
    Color(0xFFD97706), // Amber
    Color(0xFF141518)  // Ink
)

/**
 * Full-featured Digital Signature dialog supporting:
 * - Freehand finger drawing with ink color, stroke thickness, undo & clear
 * - Typed cursive/italic signature generator
 * - Reusable saved signatures stored locally
 */
@Composable
fun DigitalSignatureDialog(
    onDismiss: () -> Unit,
    onSignatureReady: (bitmap: Bitmap, label: String) -> Unit
) {
    val context = LocalContext.current
    val ext = LocalMScanColors.current
    val store = remember(context) { SignatureStore(context) }

    var activeTab by remember { mutableStateOf(SignatureModeTab.DRAW) }
    var selectedInk by remember { mutableStateOf(SignatureInkSwatches.first()) }
    var strokeWidthPx by remember { mutableFloatStateOf(7f) }
    var saveForReuse by remember { mutableStateOf(true) }

    val strokes = remember { mutableStateListOf<InkStroke>() }
    var currentPoints by remember { mutableStateOf<List<Offset>>(emptyList()) }
    var canvasWidthPx by remember { mutableFloatStateOf(620f) }
    var canvasHeightPx by remember { mutableFloatStateOf(260f) }

    var typedName by remember { mutableStateOf("") }
    var savedList by remember { mutableStateOf<List<SavedSignatureItem>>(emptyList()) }

    LaunchedEffect(activeTab) {
        if (activeTab == SignatureModeTab.SAVED) {
            savedList = store.listSavedSignatures()
        }
    }

    Dialog(onDismissRequest = onDismiss) {
        GlassSurface(
            shape = MScanRadii.CardShape,
            strong = true,
            shadowElevation = 20.dp,
            modifier = Modifier.fillMaxWidth()
        ) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .verticalScroll(rememberScrollState())
                    .padding(20.dp),
                verticalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text("Digital signature", style = MaterialTheme.typography.titleLarge)
                    IconButton(onClick = onDismiss, modifier = Modifier.size(48.dp)) {
                        Icon(MScanIcons.Close, contentDescription = "Close", modifier = Modifier.size(20.dp))
                    }
                }

                // Mode selector (Draw / Type / Saved)
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    SignatureModeTab.entries.forEach { tab ->
                        val active = activeTab == tab
                        Box(
                            modifier = Modifier
                                .weight(1f)
                                .height(42.dp)
                                .clip(MScanRadii.PillShape)
                                .background(if (active) ext.actionAccent else ext.glassSurface)
                                .border(1.dp, if (active) ext.actionAccent else ext.glassBorder, MScanRadii.PillShape)
                                .clickable { activeTab = tab }
                                .testTag("signature_tab_${tab.name.lowercase()}"),
                            contentAlignment = Alignment.Center
                        ) {
                            Text(
                                text = tab.label,
                                style = MaterialTheme.typography.labelLarge,
                                color = if (active) Color.White else MaterialTheme.colorScheme.onSurface
                            )
                        }
                    }
                }

                if (activeTab != SignatureModeTab.SAVED) {
                    // Ink color swatches
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.SpaceBetween
                    ) {
                        Text("Ink color", style = MaterialTheme.typography.labelMedium)
                        Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                            SignatureInkSwatches.forEach { swatch ->
                                val isSel = swatch == selectedInk
                                Box(
                                    modifier = Modifier
                                        .size(32.dp)
                                        .clip(CircleShape)
                                        .background(swatch)
                                        .border(
                                            width = if (isSel) 3.dp else 1.dp,
                                            color = if (isSel) ext.actionAccent else Color.White.copy(alpha = 0.5f),
                                            shape = CircleShape
                                        )
                                        .clickable { selectedInk = swatch }
                                )
                            }
                        }
                    }
                }

                when (activeTab) {
                    SignatureModeTab.DRAW -> {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.SpaceBetween
                        ) {
                            Text("Pen tip", style = MaterialTheme.typography.labelMedium)
                            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                listOf("Fine" to 4.5f, "Medium" to 7.5f, "Bold" to 11.5f).forEach { (lbl, w) ->
                                    val sel = strokeWidthPx == w
                                    Box(
                                        modifier = Modifier
                                            .height(34.dp)
                                            .clip(MScanRadii.PillShape)
                                            .background(if (sel) ext.selectedTint else ext.glassSurface)
                                            .border(1.dp, if (sel) ext.actionAccent else ext.glassBorder, MScanRadii.PillShape)
                                            .clickable { strokeWidthPx = w }
                                            .padding(horizontal = 12.dp),
                                        contentAlignment = Alignment.Center
                                    ) {
                                        Text(
                                            lbl,
                                            style = MaterialTheme.typography.labelSmall,
                                            color = if (sel) ext.onSelectedTint else MaterialTheme.colorScheme.onSurface
                                        )
                                    }
                                }
                            }
                        }

                        Box(
                            modifier = Modifier
                                .fillMaxWidth()
                                .height(186.dp)
                                .clip(MScanRadii.SmallShape)
                                .background(Color.White)
                                .border(1.dp, MaterialTheme.colorScheme.outline, MScanRadii.SmallShape)
                                .onSizeChanged {
                                    if (it.width > 0 && it.height > 0) {
                                        canvasWidthPx = it.width.toFloat()
                                        canvasHeightPx = it.height.toFloat()
                                    }
                                }
                                .pointerInput(selectedInk, strokeWidthPx) {
                                    detectDragGestures(
                                        onDragStart = { start -> currentPoints = listOf(start) },
                                        onDrag = { change, _ ->
                                            change.consume()
                                            currentPoints = currentPoints + change.position
                                        },
                                        onDragEnd = {
                                            if (currentPoints.size > 1) {
                                                strokes.add(
                                                    InkStroke(
                                                        points = currentPoints,
                                                        colorInt = selectedInk.toArgb(),
                                                        widthPx = strokeWidthPx
                                                    )
                                                )
                                            }
                                            currentPoints = emptyList()
                                        }
                                    )
                                }
                                .testTag("signature_draw_canvas")
                        ) {
                            Canvas(modifier = Modifier.fillMaxSize()) {
                                // Subtle signature guide line
                                drawLine(
                                    color = Color(0xFFE2E8F0),
                                    start = Offset(24f, size.height * 0.78f),
                                    end = Offset(size.width - 24f, size.height * 0.78f),
                                    strokeWidth = 2f
                                )
                                strokes.forEach { st ->
                                    if (st.points.size > 1) {
                                        val path = Path().apply {
                                            moveTo(st.points.first().x, st.points.first().y)
                                            for (i in 1 until st.points.size) lineTo(st.points[i].x, st.points[i].y)
                                        }
                                        drawPath(
                                            path = path,
                                            color = Color(st.colorInt),
                                            style = Stroke(width = st.widthPx, cap = StrokeCap.Round, join = StrokeJoin.Round)
                                        )
                                    }
                                }
                                if (currentPoints.size > 1) {
                                    val path = Path().apply {
                                        moveTo(currentPoints.first().x, currentPoints.first().y)
                                        for (i in 1 until currentPoints.size) lineTo(currentPoints[i].x, currentPoints[i].y)
                                    }
                                    drawPath(
                                        path = path,
                                        color = selectedInk,
                                        style = Stroke(width = strokeWidthPx, cap = StrokeCap.Round, join = StrokeJoin.Round)
                                    )
                                }
                            }
                            if (strokes.isEmpty() && currentPoints.isEmpty()) {
                                Text(
                                    text = "Sign here with your finger",
                                    style = MaterialTheme.typography.bodySmall,
                                    color = Color(0xFF94A3B8),
                                    modifier = Modifier.align(Alignment.Center)
                                )
                            }
                        }

                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.SpaceBetween
                        ) {
                            Text("Save signature for reuse", style = MaterialTheme.typography.bodySmall)
                            Switch(checked = saveForReuse, onCheckedChange = { saveForReuse = it })
                        }

                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            OutlinedButton(
                                onClick = { if (strokes.isNotEmpty()) strokes.removeAt(strokes.lastIndex) },
                                enabled = strokes.isNotEmpty(),
                                shape = MScanRadii.PillShape,
                                modifier = Modifier.weight(1f).height(48.dp)
                            ) { Text("Undo") }

                            OutlinedButton(
                                onClick = { strokes.clear(); currentPoints = emptyList() },
                                enabled = strokes.isNotEmpty(),
                                shape = MScanRadii.PillShape,
                                modifier = Modifier.weight(1f).height(48.dp)
                            ) { Text("Clear") }
                        }

                        Button(
                            onClick = {
                                val w = canvasWidthPx.toInt().coerceAtLeast(360)
                                val h = canvasHeightPx.toInt().coerceAtLeast(180)
                                val bmp = Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888)
                                val c = AndroidCanvas(bmp)
                                strokes.forEach { st ->
                                    if (st.points.size > 1) {
                                        val paint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
                                            color = st.colorInt
                                            strokeWidth = st.widthPx * 1.15f
                                            style = Paint.Style.STROKE
                                            strokeCap = Paint.Cap.ROUND
                                            strokeJoin = Paint.Join.ROUND
                                        }
                                        val p = AndroidPath().apply {
                                            moveTo(st.points.first().x, st.points.first().y)
                                            for (i in 1 until st.points.size) lineTo(st.points[i].x, st.points[i].y)
                                        }
                                        c.drawPath(p, paint)
                                    }
                                }
                                if (saveForReuse) {
                                    runCatching { store.saveSignature(bmp, "Drawn_Signature") }
                                }
                                onSignatureReady(bmp, "Signature")
                            },
                            enabled = strokes.isNotEmpty(),
                            shape = MScanRadii.PillShape,
                            colors = ButtonDefaults.buttonColors(containerColor = ext.actionAccent),
                            modifier = Modifier
                                .fillMaxWidth()
                                .height(48.dp)
                                .testTag("signature_apply_button")
                        ) {
                            Text("Insert signature")
                        }
                    }

                    SignatureModeTab.TYPE -> {
                        OutlinedTextField(
                            value = typedName,
                            onValueChange = { typedName = it },
                            label = { Text("Full name or initials") },
                            placeholder = { Text("e.g. Mey Astra") },
                            singleLine = true,
                            shape = MScanRadii.SmallShape,
                            modifier = Modifier
                                .fillMaxWidth()
                                .testTag("signature_type_input")
                        )

                        val previewBmp = remember(typedName, selectedInk) {
                            if (typedName.isBlank()) null
                            else PdfEngine.renderTypedSignatureBitmap(typedName, selectedInk.toArgb())
                        }
                        Box(
                            modifier = Modifier
                                .fillMaxWidth()
                                .height(120.dp)
                                .clip(MScanRadii.SmallShape)
                                .background(Color.White)
                                .border(1.dp, MaterialTheme.colorScheme.outline, MScanRadii.SmallShape),
                            contentAlignment = Alignment.Center
                        ) {
                            if (previewBmp != null) {
                                Image(
                                    bitmap = previewBmp.asImageBitmap(),
                                    contentDescription = "Typed signature preview",
                                    contentScale = ContentScale.Fit,
                                    modifier = Modifier
                                        .fillMaxSize()
                                        .padding(10.dp)
                                )
                            } else {
                                Text("Preview will appear here", color = Color(0xFF94A3B8), style = MaterialTheme.typography.bodySmall)
                            }
                        }

                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.SpaceBetween
                        ) {
                            Text("Save signature for reuse", style = MaterialTheme.typography.bodySmall)
                            Switch(checked = saveForReuse, onCheckedChange = { saveForReuse = it })
                        }

                        Button(
                            onClick = {
                                val bmp = PdfEngine.renderTypedSignatureBitmap(typedName, selectedInk.toArgb())
                                if (saveForReuse) {
                                    runCatching { store.saveSignature(bmp, typedName) }
                                }
                                onSignatureReady(bmp, typedName.trim().ifBlank { "Signature" })
                            },
                            enabled = typedName.isNotBlank(),
                            shape = MScanRadii.PillShape,
                            colors = ButtonDefaults.buttonColors(containerColor = ext.actionAccent),
                            modifier = Modifier.fillMaxWidth().height(48.dp)
                        ) {
                            Text("Insert typed signature")
                        }
                    }

                    SignatureModeTab.SAVED -> {
                        if (savedList.isEmpty()) {
                            Text(
                                text = "No saved signatures yet. Draw or type one with 'Save for reuse' enabled.",
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                                modifier = Modifier.padding(vertical = 18.dp)
                            )
                        } else {
                            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                                savedList.forEach { item ->
                                    val bmp = remember(item.file.absolutePath) { store.loadBitmap(item.file) }
                                    Row(
                                        modifier = Modifier
                                            .fillMaxWidth()
                                            .clip(MScanRadii.SmallShape)
                                            .background(Color.White)
                                            .border(1.dp, MaterialTheme.colorScheme.outline, MScanRadii.SmallShape)
                                            .clickable(enabled = bmp != null) {
                                                bmp?.let { onSignatureReady(it, item.label) }
                                            }
                                            .padding(horizontal = 12.dp, vertical = 8.dp),
                                        verticalAlignment = Alignment.CenterVertically
                                    ) {
                                        if (bmp != null) {
                                            Image(
                                                bitmap = bmp.asImageBitmap(),
                                                contentDescription = item.label,
                                                contentScale = ContentScale.Fit,
                                                modifier = Modifier
                                                    .weight(1f)
                                                    .height(54.dp)
                                            )
                                        }
                                        IconButton(
                                            onClick = {
                                                store.deleteSignature(item.file)
                                                savedList = store.listSavedSignatures()
                                            },
                                            modifier = Modifier.size(44.dp)
                                        ) {
                                            Icon(
                                                MScanIcons.Trash,
                                                contentDescription = "Delete saved signature",
                                                tint = MaterialTheme.colorScheme.error,
                                                modifier = Modifier.size(18.dp)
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
}

/**
 * Custom & Preset Rubber Stamp creator dialog.
 */
@OptIn(ExperimentalLayoutApi::class)
@Composable
fun RubberStampDialog(
    onDismiss: () -> Unit,
    onStampReady: (bitmap: Bitmap, label: String) -> Unit
) {
    val ext = LocalMScanColors.current
    var selectedPreset by remember { mutableStateOf<PdfStampPreset?>(PdfStampPreset.APPROVED) }
    var customLabel by remember { mutableStateOf(PdfStampPreset.APPROVED.label) }
    var subtext by remember { mutableStateOf("") }
    var includeDate by remember { mutableStateOf(true) }
    var selectedColor by remember { mutableStateOf(StampColorSwatches.first()) }

    val previewBitmap = remember(customLabel, subtext, includeDate, selectedColor) {
        PdfEngine.renderStampBitmap(
            label = customLabel.ifBlank { "APPROVED" },
            colorInt = selectedColor.toArgb(),
            includeDate = includeDate,
            subtext = subtext
        )
    }

    Dialog(onDismissRequest = onDismiss) {
        GlassSurface(
            shape = MScanRadii.CardShape,
            strong = true,
            shadowElevation = 20.dp,
            modifier = Modifier.fillMaxWidth()
        ) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .verticalScroll(rememberScrollState())
                    .padding(20.dp),
                verticalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text("Insert stamp", style = MaterialTheme.typography.titleLarge)
                    IconButton(onClick = onDismiss, modifier = Modifier.size(48.dp)) {
                        Icon(MScanIcons.Close, contentDescription = "Close", modifier = Modifier.size(20.dp))
                    }
                }

                // Live stamp preview
                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(112.dp)
                        .clip(MScanRadii.SmallShape)
                        .background(Color.White)
                        .border(1.dp, MaterialTheme.colorScheme.outline, MScanRadii.SmallShape),
                    contentAlignment = Alignment.Center
                ) {
                    Image(
                        bitmap = previewBitmap.asImageBitmap(),
                        contentDescription = "Stamp preview",
                        contentScale = ContentScale.Fit,
                        modifier = Modifier
                            .fillMaxSize()
                            .padding(12.dp)
                    )
                }

                Text("Quick presets", style = MaterialTheme.typography.labelMedium)
                FlowRow(
                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                    verticalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    PdfStampPreset.entries.forEach { preset ->
                        val active = selectedPreset == preset
                        Box(
                            modifier = Modifier
                                .height(36.dp)
                                .clip(MScanRadii.PillShape)
                                .background(if (active) ext.actionAccent else ext.glassSurface)
                                .border(1.dp, if (active) ext.actionAccent else ext.glassBorder, MScanRadii.PillShape)
                                .clickable {
                                    selectedPreset = preset
                                    customLabel = preset.label
                                    selectedColor = Color(AndroidColor.parseColor(preset.defaultColorHex))
                                }
                                .padding(horizontal = 12.dp)
                                .testTag("stamp_preset_${preset.name.lowercase()}"),
                            contentAlignment = Alignment.Center
                        ) {
                            Text(
                                text = preset.label,
                                style = MaterialTheme.typography.labelSmall.copy(fontWeight = FontWeight.SemiBold),
                                color = if (active) Color.White else MaterialTheme.colorScheme.onSurface
                            )
                        }
                    }
                }

                OutlinedTextField(
                    value = customLabel,
                    onValueChange = {
                        customLabel = it
                        selectedPreset = null
                    },
                    label = { Text("Stamp text") },
                    singleLine = true,
                    shape = MScanRadii.SmallShape,
                    modifier = Modifier.fillMaxWidth()
                )

                OutlinedTextField(
                    value = subtext,
                    onValueChange = { subtext = it },
                    label = { Text("Optional subtitle (e.g. By Mey Astra)") },
                    singleLine = true,
                    shape = MScanRadii.SmallShape,
                    modifier = Modifier.fillMaxWidth()
                )

                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween
                ) {
                    Text("Stamp color", style = MaterialTheme.typography.labelMedium)
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        StampColorSwatches.forEach { swatch ->
                            val isSel = swatch == selectedColor
                            Box(
                                modifier = Modifier
                                    .size(30.dp)
                                    .clip(CircleShape)
                                    .background(swatch)
                                    .border(
                                        width = if (isSel) 3.dp else 1.dp,
                                        color = if (isSel) ext.actionAccent else Color.White.copy(alpha = 0.45f),
                                        shape = CircleShape
                                    )
                                    .clickable { selectedColor = swatch }
                            )
                        }
                    }
                }

                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween
                ) {
                    Text("Include today's date", style = MaterialTheme.typography.bodyMedium)
                    Switch(checked = includeDate, onCheckedChange = { includeDate = it })
                }

                Button(
                    onClick = {
                        val finalLabel = customLabel.trim().uppercase().ifBlank { "APPROVED" }
                        val finalBmp = PdfEngine.renderStampBitmap(
                            label = finalLabel,
                            colorInt = selectedColor.toArgb(),
                            includeDate = includeDate,
                            subtext = subtext
                        )
                        onStampReady(finalBmp, finalLabel)
                    },
                    enabled = customLabel.isNotBlank(),
                    shape = MScanRadii.PillShape,
                    colors = ButtonDefaults.buttonColors(containerColor = ext.actionAccent),
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(48.dp)
                        .testTag("stamp_insert_button")
                ) {
                    Text("Insert stamp")
                }
            }
        }
    }
}

/**
 * Interactive PDF / Scan page canvas where placed signatures and stamps can be dragged freely,
 * scaled, rotated, assigned to a specific page or all pages, and removed before exporting.
 */
@Composable
fun InteractiveOverlayPageCanvas(
    pageBitmap: Bitmap?,
    pageIndex: Int,
    totalPages: Int,
    overlays: List<PdfOverlayPlacement>,
    selectedOverlayId: String?,
    onSelectOverlay: (String?) -> Unit,
    onUpdateOverlay: (PdfOverlayPlacement) -> Unit,
    onDeleteOverlay: (String) -> Unit,
    modifier: Modifier = Modifier
) {
    val ext = LocalMScanColors.current
    val density = LocalDensity.current

    val pageOverlays = remember(overlays, pageIndex) {
        overlays.filter { it.pageIndex == -1 || it.pageIndex == pageIndex }
    }
    val selectedOverlay = overlays.firstOrNull { it.id == selectedOverlayId }

    Column(
        modifier = modifier.fillMaxWidth(),
        verticalArrangement = Arrangement.spacedBy(10.dp)
    ) {
        BoxWithConstraints(
            modifier = Modifier
                .fillMaxWidth()
                .height(340.dp)
                .clip(RoundedCornerShape(18.dp))
                .background(MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.55f))
                .border(1.dp, ext.glassBorder, RoundedCornerShape(18.dp))
                .padding(8.dp),
            contentAlignment = Alignment.Center
        ) {
            if (pageBitmap != null) {
                val imgAspect = (pageBitmap.width.toFloat() / pageBitmap.height.coerceAtLeast(1).toFloat())
                    .coerceIn(0.4f, 2.2f)
                val boxAspect = if (maxHeight.value > 0f) maxWidth.value / maxHeight.value else 1f
                val fittedW = if (imgAspect > boxAspect) maxWidth else maxHeight * imgAspect
                val fittedH = if (imgAspect > boxAspect) maxWidth / imgAspect else maxHeight
                val fittedWPx = with(density) { fittedW.toPx() }.coerceAtLeast(1f)
                val fittedHPx = with(density) { fittedH.toPx() }.coerceAtLeast(1f)

                Box(
                    modifier = Modifier
                        .size(width = fittedW, height = fittedH)
                        .clip(RoundedCornerShape(10.dp))
                        .background(Color.White)
                        .border(1.dp, Color(0xFFCBD5E1), RoundedCornerShape(10.dp))
                        .clickable { onSelectOverlay(null) }
                ) {
                    Image(
                        bitmap = pageBitmap.asImageBitmap(),
                        contentDescription = "Page ${pageIndex + 1} preview",
                        contentScale = ContentScale.FillBounds,
                        modifier = Modifier.fillMaxSize()
                    )

                    pageOverlays.forEach { item ->
                        val isSelected = item.id == selectedOverlayId
                        val itemW = fittedW * item.widthFraction.coerceIn(0.12f, 0.78f)
                        val aspect = item.bitmap.height.toFloat() / item.bitmap.width.coerceAtLeast(1).toFloat()
                        val itemH = itemW * aspect
                        val itemWPx = with(density) { itemW.toPx() }
                        val itemHPx = with(density) { itemH.toPx() }
                        val leftPx = (item.normalizedX * fittedWPx - itemWPx / 2f).roundToInt()
                        val topPx = (item.normalizedY * fittedHPx - itemHPx / 2f).roundToInt()

                        var currentItem by remember(item) { mutableStateOf(item) }

                        Box(
                            modifier = Modifier
                                .offset { IntOffset(leftPx, topPx) }
                                .size(width = itemW, height = itemH)
                                .graphicsLayer {
                                    rotationZ = item.rotationDeg
                                    alpha = item.opacity
                                }
                                .then(
                                    if (isSelected) {
                                        Modifier.border(
                                            width = 1.8.dp,
                                            color = ext.actionAccent,
                                            shape = RoundedCornerShape(6.dp)
                                        )
                                    } else {
                                        Modifier
                                    }
                                )
                                .pointerInput(item.id, fittedWPx, fittedHPx) {
                                    detectDragGestures(
                                        onDragStart = { onSelectOverlay(item.id) },
                                        onDrag = { change, dragAmount ->
                                            change.consume()
                                            val nextX = (currentItem.normalizedX + dragAmount.x / fittedWPx).coerceIn(0.08f, 0.92f)
                                            val nextY = (currentItem.normalizedY + dragAmount.y / fittedHPx).coerceIn(0.06f, 0.94f)
                                            val updated = currentItem.copy(normalizedX = nextX, normalizedY = nextY)
                                            currentItem = updated
                                            onUpdateOverlay(updated)
                                        }
                                    )
                                }
                                .clickable { onSelectOverlay(item.id) }
                        ) {
                            Image(
                                bitmap = item.bitmap.asImageBitmap(),
                                contentDescription = item.label,
                                contentScale = ContentScale.Fit,
                                modifier = Modifier.fillMaxSize()
                            )
                        }
                    }
                }
            } else {
                Text(
                    text = "Rendering page preview...",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
        }

        // Selected overlay inspector controls (size, rotation, page scope, delete)
        if (selectedOverlay != null) {
            GlassSurface(
                shape = MScanRadii.SmallShape,
                modifier = Modifier.fillMaxWidth()
            ) {
                Column(
                    modifier = Modifier.padding(12.dp),
                    verticalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Text(
                            text = "Selected: ${selectedOverlay.label}",
                            style = MaterialTheme.typography.titleSmall,
                            fontWeight = FontWeight.SemiBold
                        )
                        IconButton(
                            onClick = { onDeleteOverlay(selectedOverlay.id) },
                            modifier = Modifier.size(40.dp)
                        ) {
                            Icon(
                                MScanIcons.Trash,
                                contentDescription = "Remove overlay",
                                tint = MaterialTheme.colorScheme.error,
                                modifier = Modifier.size(18.dp)
                            )
                        }
                    }

                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        Text("Size", style = MaterialTheme.typography.labelMedium, modifier = Modifier.width(56.dp))
                        Slider(
                            value = selectedOverlay.widthFraction,
                            onValueChange = { onUpdateOverlay(selectedOverlay.copy(widthFraction = it)) },
                            valueRange = 0.14f..0.72f,
                            colors = SliderDefaults.colors(thumbColor = ext.actionAccent, activeTrackColor = ext.actionAccent),
                            modifier = Modifier.weight(1f)
                        )
                    }

                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        Text("Tilt", style = MaterialTheme.typography.labelMedium, modifier = Modifier.width(56.dp))
                        Slider(
                            value = selectedOverlay.rotationDeg,
                            onValueChange = { onUpdateOverlay(selectedOverlay.copy(rotationDeg = it)) },
                            valueRange = -35f..35f,
                            colors = SliderDefaults.colors(thumbColor = ext.actionAccent, activeTrackColor = ext.actionAccent),
                            modifier = Modifier.weight(1f)
                        )
                        Text("${selectedOverlay.rotationDeg.toInt()}°", style = MaterialTheme.typography.labelSmall)
                    }

                    if (totalPages > 1) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            val onThisPage = selectedOverlay.pageIndex == pageIndex
                            val onAllPages = selectedOverlay.pageIndex == -1
                            OutlinedButton(
                                onClick = { onUpdateOverlay(selectedOverlay.copy(pageIndex = pageIndex)) },
                                shape = MScanRadii.PillShape,
                                modifier = Modifier.weight(1f).height(40.dp)
                            ) {
                                Text(if (onThisPage) "✓ Page ${pageIndex + 1}" else "Page ${pageIndex + 1}")
                            }
                            OutlinedButton(
                                onClick = { onUpdateOverlay(selectedOverlay.copy(pageIndex = -1)) },
                                shape = MScanRadii.PillShape,
                                modifier = Modifier.weight(1f).height(40.dp)
                            ) {
                                Text(if (onAllPages) "✓ All pages" else "All pages")
                            }
                        }
                    }
                }
            }
        } else if (overlays.isNotEmpty()) {
            Text(
                text = "Tip: Drag any signature or stamp on the page to move it, or tap it to resize & rotate.",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
        }
    }
}
