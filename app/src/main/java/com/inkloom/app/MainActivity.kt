package com.inkloom.app

import android.content.Context
import android.content.ContentValues
import android.graphics.*
import android.graphics.Color as AColor
import android.net.Uri
import android.os.Bundle
import android.os.Build
import android.os.Environment
import android.os.Handler
import android.os.Looper
import android.provider.OpenableColumns
import android.provider.MediaStore
import android.media.MediaScannerConnection
import android.widget.Toast
import android.view.MotionEvent
import android.view.ScaleGestureDetector
import android.view.View
import androidx.activity.ComponentActivity
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.compose.BackHandler
import androidx.activity.compose.setContent
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.*
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.foundation.gestures.detectDragGestures
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.geometry.Offset
import java.io.File
import java.io.FileOutputStream
import java.util.UUID
import java.util.concurrent.Executors
import kotlin.math.atan2
import kotlin.math.PI
import kotlin.math.sqrt
import kotlin.math.abs
import kotlin.math.max
import kotlin.math.min

private val InkBackground=Color(0xFF101017); private val InkPanel=Color(0xFF191923); private val InkPurple=Color(0xFF8B7DFF)
class MainActivity:ComponentActivity(){override fun onCreate(b:Bundle?){super.onCreate(b);setContent{InkloomV2()}}}

data class ProjectMeta(val id:String,val name:String,val width:Int,val height:Int,val background:String,val updated:Long)
class ProjectStore(private val c:Context){
 private val root get()=File(c.filesDir,"inkloom_projects").apply{mkdirs()}
 fun list():List<ProjectMeta> = root.listFiles()?.mapNotNull{f->runCatching{val p=java.util.Properties().apply{load(File(f,"meta.properties").inputStream())};ProjectMeta(p.getProperty("id",f.name),p.getProperty("name","Untitled"),p.getProperty("width","1024").toInt(),p.getProperty("height","1024").toInt(),p.getProperty("background","transparent"),p.getProperty("updated","0").toLong())}.getOrNull()}?.sortedByDescending{it.updated}?:emptyList()
 fun create(name:String,w:Int,h:Int,bg:String):ProjectMeta{val m=ProjectMeta(UUID.randomUUID().toString(),name,w,h,bg,System.currentTimeMillis());saveMeta(m);return m}
 fun saveMeta(m:ProjectMeta){val d=File(root,m.id).apply{mkdirs()};java.util.Properties().apply{put("id",m.id);put("name",m.name);put("width",m.width.toString());put("height",m.height.toString());put("background",m.background);put("updated",m.updated.toString());store(FileOutputStream(File(d,"meta.properties")),"Inkloom project")}}
 fun dir(m:ProjectMeta)=File(root,m.id)
 fun rename(m:ProjectMeta,n:String){saveMeta(m.copy(name=n,updated=System.currentTimeMillis()))}
 fun delete(m:ProjectMeta){dir(m).deleteRecursively()}
}

enum class Tool{BRUSH,ERASER,BUCKET,AREA_ERASER,LINE,RECT,SQUARE,CIRCLE,ELLIPSE,TRIANGLE,POLYGON,SELECTOR}
enum class FillMode{STROKE,FILL}
data class InkLayer(var name:String,val bitmap:Bitmap,var visible:Boolean=true,var opacity:Float=1f,var locked:Boolean=false)

@Composable fun InkloomV2() {
    val ctx = LocalContext.current
    val store = remember { ProjectStore(ctx) }
    var projects by remember { mutableStateOf(store.list()) }
    var active by remember { mutableStateOf<ProjectMeta?>(null) }
    var showCreate by remember { mutableStateOf(false) }
    MaterialTheme(colorScheme = darkColorScheme(background = InkBackground, surface = InkPanel, primary = InkPurple)) {
        Surface(Modifier.fillMaxSize(), color = InkBackground) {
            if (active == null) {
                HomeScreen(projects, { showCreate = true }, { active = it },
                    { p, n -> store.rename(p, n); projects = store.list() },
                    { p -> store.delete(p); projects = store.list() })
            } else {
                EditorScreen(active!!, store) { active = null; projects = store.list() }
            }
            if (showCreate) CreateProjectDialog({ showCreate = false }) { n, w, h, b ->
                val p = store.create(n, w, h, b); projects = store.list(); showCreate = false; active = p
            }
        }
    }
}

@Composable fun HomeScreen(projects: List<ProjectMeta>, new: () -> Unit, open: (ProjectMeta) -> Unit, rename: (ProjectMeta, String) -> Unit, delete: (ProjectMeta) -> Unit) {
    var renaming by remember { mutableStateOf<ProjectMeta?>(null) }
    var renameText by remember { mutableStateOf("") }
    var deleting by remember { mutableStateOf<ProjectMeta?>(null) }
    Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(22.dp)) {
        Text("INKLOOM", color = Color.White, fontWeight = FontWeight.Bold, style = MaterialTheme.typography.headlineMedium)
        Text("line-aware drawing studio", color = Color(0xFFAAA6B8))
        Spacer(Modifier.height(24.dp))
        Button(onClick = new, modifier = Modifier.fillMaxWidth().height(54.dp)) { Text("＋ Yeni proje", fontWeight = FontWeight.Bold) }
        Spacer(Modifier.height(24.dp)); Text("Projelerin", color = Color.White, style = MaterialTheme.typography.titleLarge); Spacer(Modifier.height(10.dp))
        if (projects.isEmpty()) Text("Henüz proje yok. Yeni bir tuval oluşturarak başla.", color = Color(0xFFAAA6B8), modifier = Modifier.padding(vertical = 30.dp))
        projects.forEach { p ->
            Card(Modifier.fillMaxWidth().padding(vertical = 6.dp).clickable { open(p) }, colors = CardDefaults.cardColors(containerColor = InkPanel)) {
                Row(Modifier.padding(14.dp), verticalAlignment = Alignment.CenterVertically) {
                    CanvasPreview(p, Modifier.size(72.dp)); Column(Modifier.weight(1f).padding(start = 14.dp)) {
                        Text(p.name, color = Color.White, fontWeight = FontWeight.Bold)
                        Text("${p.width} × ${p.height}  •  ${if (p.background == "white") "Beyaz" else "Şeffaf"}", color = Color(0xFFAAA6B8), style = MaterialTheme.typography.labelSmall)
                    }
                    TextButton(onClick = { renaming = p; renameText = p.name }) { Text("Ad değiştir", color = InkPurple) }
                    TextButton(onClick = { deleting = p }) { Text("Sil", color = Color(0xFFFF6B7D)) }
                }
            }
        }
    }
    renaming?.let { p -> AlertDialog(onDismissRequest = { renaming = null }, title = { Text("Projeyi yeniden adlandır") }, text = { OutlinedTextField(renameText, { renameText = it }, singleLine = true, label = { Text("Proje adı") }) }, confirmButton = { Button(onClick = { if (renameText.isNotBlank()) rename(p, renameText.trim()); renaming = null }) { Text("Kaydet") } }, dismissButton = { TextButton(onClick = { renaming = null }) { Text("Vazgeç") } }) }
    deleting?.let { p -> AlertDialog(onDismissRequest = { deleting = null }, title = { Text("Projeyi sil?") }, text = { Text("${p.name} projesi ve kayıtlı çizimi silinecek.") }, confirmButton = { Button(onClick = { delete(p); deleting = null }) { Text("Sil") } }, dismissButton = { TextButton(onClick = { deleting = null }) { Text("Vazgeç") } }) }
}

@Composable fun CanvasPreview(p: ProjectMeta, mod: Modifier) { Box(mod.background(if (p.background == "white") Color.White else Color(0xFF373742)), contentAlignment = Alignment.Center) { Text("✦", color = if (p.background == "white") Color(0xFF22222A) else InkPurple) } }

@Composable fun CreateProjectDialog(close: () -> Unit, create: (String, Int, Int, String) -> Unit) {
    var name by remember { mutableStateOf("Yeni çizim") }; var ratio by remember { mutableStateOf("1:1") }; var bg by remember { mutableStateOf("transparent") }
    var customW by remember { mutableStateOf("1024") }; var customH by remember { mutableStateOf("1024") }
    val sizes = mapOf("1:1" to Pair(1024, 1024), "4:3 yatay" to Pair(1200, 900), "4:3 dikey" to Pair(900, 1200), "16:9 yatay" to Pair(1600, 900), "16:9 dikey" to Pair(900, 1600), "9:16" to Pair(900, 1600), "A4" to Pair(2480, 3508))
    AlertDialog(onDismissRequest = close, title = { Text("Yeni proje") }, text = {
        Column {
            OutlinedTextField(name, { name = it }, label = { Text("Proje adı") }, singleLine = true); Spacer(Modifier.height(10.dp)); Text("Tuval oranı", color = Color.White)
            Row(Modifier.horizontalScroll(rememberScrollState())) { sizes.keys.forEach { k -> FilterChip(selected = ratio == k, onClick = { ratio = k }, label = { Text(k) }, modifier = Modifier.padding(end = 4.dp)) } }
            FilterChip(selected = ratio == "Özel", onClick = { ratio = "Özel" }, label = { Text("Özel boyut") })
            if (ratio == "Özel") Row { OutlinedTextField(customW, { customW = it.filter(Char::isDigit) }, label = { Text("Genişlik") }, modifier = Modifier.weight(1f)); Spacer(Modifier.width(8.dp)); OutlinedTextField(customH, { customH = it.filter(Char::isDigit) }, label = { Text("Yükseklik") }, modifier = Modifier.weight(1f)) }
            Spacer(Modifier.height(12.dp)); Text("Arka plan", color = Color.White)
            Row { FilterChip(selected = bg == "transparent", onClick = { bg = "transparent" }, label = { Text("Şeffaf") }, modifier = Modifier.padding(end = 6.dp)); FilterChip(selected = bg == "white", onClick = { bg = "white" }, label = { Text("Beyaz") }) }
        }
    }, confirmButton = { Button(onClick = { val s = sizes[ratio] ?: Pair(customW.toIntOrNull() ?: 1024, customH.toIntOrNull() ?: 1024); create(name, s.first.coerceIn(64, 4096), s.second.coerceIn(64, 4096), bg) }) { Text("Oluştur") } }, dismissButton = { TextButton(onClick = close) { Text("Vazgeç") } })
}

@Composable fun EditorScreen(meta: ProjectMeta, store: ProjectStore, back: () -> Unit) {
    BackHandler { back() }
    val ctx = LocalContext.current; val engine = remember(meta.id) { DrawingEngine(ctx, meta, store) }; var canvasView by remember { mutableStateOf<DrawingSurface?>(null) }; var tool by remember { mutableStateOf(Tool.BRUSH) }; var color by remember { mutableStateOf(Color(0xFF221F2A)) }; var size by remember { mutableFloatStateOf(18f) }; var opacity by remember { mutableFloatStateOf(1f) }; var fill by remember { mutableStateOf(FillMode.STROKE) }; var layersOpen by remember { mutableStateOf(false) }; var paletteOpen by remember { mutableStateOf(false) }; var clearConfirm by remember { mutableStateOf(false) }; var version by remember { mutableIntStateOf(0) }
    val imagePicker = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { u: Uri? -> u?.let { engine.importPixels(it) { version++; canvasView?.postInvalidate() } } }
    Column {
        Row(Modifier.fillMaxWidth().background(InkPanel).padding(6.dp), verticalAlignment = Alignment.CenterVertically) {
            Button(onClick = back, modifier = Modifier.weight(1f), contentPadding = PaddingValues(vertical = 8.dp)) { Text("ANA SAYFA") }
            Text(meta.name, color = Color.White, fontWeight = FontWeight.Bold, modifier = Modifier.weight(1.4f).padding(horizontal = 8.dp), maxLines = 1)
            Button(onClick = { engine.resetZoom(); version++ }, modifier = Modifier.weight(1f), contentPadding = PaddingValues(vertical = 8.dp)) { Text("%100") }
        }
        Row(Modifier.fillMaxWidth().background(InkPanel).padding(horizontal = 6.dp, vertical = 3.dp), horizontalArrangement = Arrangement.spacedBy(5.dp)) {
            Button(onClick = { engine.undo(); version++ }, modifier = Modifier.weight(1f), contentPadding = PaddingValues(vertical = 7.dp)) { Text("GERİ AL") }
            Button(onClick = { engine.redo(); version++ }, modifier = Modifier.weight(1f), contentPadding = PaddingValues(vertical = 7.dp)) { Text("İLERİ AL") }
            Button(onClick = { clearConfirm = true }, modifier = Modifier.weight(1.2f), colors = ButtonDefaults.buttonColors(containerColor = Color(0xFF8A3049)), contentPadding = PaddingValues(vertical = 7.dp)) { Text("TÜMÜNÜ SİL") }
        }
        Row(Modifier.fillMaxWidth().background(InkPanel).padding(horizontal = 6.dp, vertical = 3.dp), horizontalArrangement = Arrangement.spacedBy(5.dp)) {
            Button(onClick = { imagePicker.launch(arrayOf("image/*")) }, modifier = Modifier.weight(1.4f), contentPadding = PaddingValues(vertical = 7.dp)) { Text("PİKSEL AKTAR") }
            Button(onClick = { layersOpen = true }, modifier = Modifier.weight(1f), contentPadding = PaddingValues(vertical = 7.dp)) { Text("KATMANLAR") }
        }
        Box(Modifier.weight(1f)) { AndroidView(factory = { DrawingSurface(ctx, engine).also { canvasView = it } }, update = { v -> canvasView = v; v.tool = tool; v.paintColor = color.toArgb(); v.sizePx = size; v.paintOpacity = opacity; v.fillMode = fill; v.invalidate() }, modifier = Modifier.fillMaxSize()); if (layersOpen) LayerPanel(engine, { version++ }, { layersOpen = false }, Modifier.align(Alignment.CenterEnd)) }
        ToolDockV2(tool, { tool = it }, color, { color = it }, size, { size = it }, opacity, { opacity = it }, fill, { fill = it }, { paletteOpen = true }, { layersOpen = true }, { engine.undo(); version++ }, { engine.redo(); version++ }, { engine.exportPng(ctx) }, { clearConfirm = true }, { imagePicker.launch(arrayOf("image/*")) })
    }
    if (paletteOpen) ColorPalette(ctx, color, { color = it; paletteOpen = false }) { paletteOpen = false }
    if (clearConfirm) AlertDialog(onDismissRequest = { clearConfirm = false }, title = { Text("Tuvali temizle?") }, text = { Text("Bu projedeki tüm çizimler silinecek.") }, confirmButton = { Button(onClick = { engine.clearAll(); clearConfirm = false; version++ }) { Text("Tümünü sil") } }, dismissButton = { TextButton(onClick = { clearConfirm = false }) { Text("Vazgeç") } })
}

@Composable fun ToolDockV2(tool: Tool, setTool: (Tool) -> Unit, color: Color, setColor: (Color) -> Unit, size: Float, setSize: (Float) -> Unit, opacity: Float, setOpacity: (Float) -> Unit, fill: FillMode, setFill: (FillMode) -> Unit, palette: () -> Unit, layers: () -> Unit, undoAction: () -> Unit, redoAction: () -> Unit, exportAction: () -> Unit, clearAction: () -> Unit, import: () -> Unit) {
    Column(Modifier.fillMaxWidth().background(InkPanel).padding(8.dp)) { Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(5.dp)) { Button(onClick = undoAction, modifier = Modifier.weight(1f), contentPadding = PaddingValues(vertical = 6.dp)) { Text("GERİ AL") }; Button(onClick = redoAction, modifier = Modifier.weight(1f), contentPadding = PaddingValues(vertical = 6.dp)) { Text("İLERİ AL") }; Button(onClick = exportAction, modifier = Modifier.weight(1.35f), contentPadding = PaddingValues(vertical = 6.dp)) { Text("DIŞA AKTAR") }; Button(onClick = clearAction, modifier = Modifier.weight(1.25f), colors = ButtonDefaults.buttonColors(containerColor = Color(0xFF8A3049)), contentPadding = PaddingValues(vertical = 6.dp)) { Text("TÜMÜNÜ SİL") } }; Row(Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(4.dp)) { listOf(Tool.BRUSH to "Kalem", Tool.ERASER to "Silgi", Tool.BUCKET to "Kova", Tool.AREA_ERASER to "Alan", Tool.LINE to "Çizgi", Tool.RECT to "Dikdörtgen", Tool.SQUARE to "Kare", Tool.CIRCLE to "Daire", Tool.ELLIPSE to "Elips", Tool.TRIANGLE to "Üçgen", Tool.POLYGON to "Çokgen").forEach { (t, l) -> FilterChip(selected = tool == t, onClick = { setTool(t) }, label = { Text(l, style = MaterialTheme.typography.labelSmall) }) } }; Row(verticalAlignment = Alignment.CenterVertically) { Box(Modifier.size(34.dp).background(color, RoundedCornerShape(8.dp)).clickable { palette() }); TextButton(onClick = palette) { Text("Renk paleti") }; TextButton(onClick = layers) { Text("Katmanlar") }; TextButton(onClick = import) { Text("Piksel aktar") }; if (tool in listOf(Tool.LINE, Tool.RECT, Tool.SQUARE, Tool.CIRCLE, Tool.ELLIPSE, Tool.TRIANGLE, Tool.POLYGON)) FilterChip(selected = fill == FillMode.FILL, onClick = { setFill(if (fill == FillMode.FILL) FillMode.STROKE else FillMode.FILL) }, label = { Text(if (fill == FillMode.FILL) "Dolu" else "Çizgi") }) }; Row(verticalAlignment = Alignment.CenterVertically) { Text("Kalınlık", color = Color(0xFFAAA6B8), style = MaterialTheme.typography.labelSmall, modifier = Modifier.width(58.dp)); Slider(value = size, onValueChange = setSize, valueRange = 2f..100f, modifier = Modifier.weight(1f)); Text("%${(opacity * 100).toInt()}", color = Color.White); Slider(value = opacity, onValueChange = setOpacity, valueRange = .05f..1f, modifier = Modifier.width(120.dp)) } }
}

@Composable fun ColorPalette(ctx: Context, current: Color, set: (Color) -> Unit, close: () -> Unit) {
    val presets = listOf("#12121A", "#FFFFFF", "#FF3B6B", "#FF8A34", "#FFD43B", "#52D273", "#28C7C7", "#3D7BFF", "#7B61FF", "#D65BFF", "#8B5E3C", "#A8A8B8")
    val prefs = remember { ctx.getSharedPreferences("inkloom_colors", Context.MODE_PRIVATE) }
    var chosen by remember { mutableStateOf(current) }
    var hex by remember { mutableStateOf(toHex(current)) }
    var favorites by remember { mutableStateOf(prefs.getStringSet("favorites", emptySet())?.toList() ?: emptyList()) }
    fun choose(c: Color) { chosen = c; hex = toHex(c) }
    AlertDialog(onDismissRequest = close, title = { Text("Renk paleti") }, text = {
        Column(horizontalAlignment = Alignment.CenterHorizontally) {
            ColorWheel(chosen) { choose(it) }
            Box(Modifier.size(54.dp).background(chosen, RoundedCornerShape(12.dp)).border(1.dp, Color.White, RoundedCornerShape(12.dp)))
            Row(Modifier.horizontalScroll(rememberScrollState())) { presets.forEach { value -> val c = Color(AColor.parseColor(value)); Box(Modifier.padding(4.dp).size(30.dp).background(c, RoundedCornerShape(50)).clickable { choose(c) }) } }
            Text("HEX / özel renk", color = Color.White, modifier = Modifier.padding(top = 10.dp))
            OutlinedTextField(hex, { hex = it }, singleLine = true, label = { Text("#RRGGBB") })
            Row { Button(onClick = { runCatching { choose(Color(AColor.parseColor(if (hex.startsWith("#")) hex else "#$hex"))) } }) { Text("Uygula") }; Spacer(Modifier.width(8.dp)); OutlinedButton(onClick = { val updated = (favorites + toHex(chosen)).distinct().takeLast(16); favorites = updated; prefs.edit().putStringSet("favorites", updated.toSet()).apply() }) { Text("Favoriye kaydet") } }
            if (favorites.isNotEmpty()) { Text("Favori renkler", color = Color.White, modifier = Modifier.padding(top = 8.dp)); Row(Modifier.horizontalScroll(rememberScrollState())) { favorites.forEach { value -> val c = Color(AColor.parseColor(value)); Box(Modifier.padding(4.dp).size(32.dp).background(c, RoundedCornerShape(50)).clickable { choose(c) }) } } }
        }
    }, confirmButton = { Button(onClick = { set(chosen); close() }) { Text("Rengi kullan") } }, dismissButton = { TextButton(onClick = close) { Text("Kapat") } })
}

@Composable private fun ColorWheel(selected: Color, onColor: (Color) -> Unit) {
    val wheelColors = listOf(Color.Red, Color.Yellow, Color.Green, Color.Cyan, Color.Blue, Color.Magenta, Color.Red)
    Canvas(Modifier.size(220.dp).pointerInput(Unit) { detectDragGestures { change, _ -> val center = Offset(size.width / 2f, size.height / 2f); val dx = change.position.x - center.x; val dy = change.position.y - center.y; val radius = min(center.x, center.y); val sat = (sqrt(dx * dx + dy * dy) / radius).coerceIn(0f, 1f); val hue = ((atan2(dy, dx) * 180f / PI + 360f) % 360f).toFloat(); onColor(Color(AColor.HSVToColor(floatArrayOf(hue, sat, 1f)))) } }) {
        val r = size.minDimension / 2f
        drawCircle(Brush.sweepGradient(wheelColors), r)
        drawCircle(Brush.radialGradient(listOf(Color.White.copy(alpha = .95f), Color.Transparent), radius = r), r)
        drawCircle(Color.Black.copy(alpha = .18f), r * .82f, style = androidx.compose.ui.graphics.drawscope.Stroke(width = r * .36f))
        drawCircle(selected, r * .08f)
    }
}

private fun toHex(c: Color): String = "#%02X%02X%02X".format((c.red * 255).toInt(), (c.green * 255).toInt(), (c.blue * 255).toInt())

@Composable fun LayerPanel(engine: DrawingEngine, changed: () -> Unit, close: () -> Unit, mod: Modifier) { Card(mod.width(260.dp).fillMaxHeight(.85f).padding(10.dp), colors = CardDefaults.cardColors(containerColor = Color(0xFF242331))) { Column(Modifier.padding(12.dp)) { Row { Text("Katmanlar", color = Color.White, fontWeight = FontWeight.Bold, modifier = Modifier.weight(1f)); Text("×", color = Color.White, modifier = Modifier.clickable { close() }) }; Column(Modifier.weight(1f).verticalScroll(rememberScrollState())) { engine.layers.asReversed().forEach { l -> Row(Modifier.fillMaxWidth().padding(vertical = 6.dp), verticalAlignment = Alignment.CenterVertically) { Text(if (l.visible) "◉" else "○", color = InkPurple, modifier = Modifier.clickable { l.visible = !l.visible; changed() }); Text(l.name, color = Color.White, modifier = Modifier.weight(1f).padding(start = 8.dp)); Text(if (l.locked) "▣" else "□", color = Color(0xFFAAA6B8), modifier = Modifier.clickable { l.locked = !l.locked; changed() }) } } }; Button(onClick = { engine.addLayer(); changed() }, modifier = Modifier.fillMaxWidth()) { Text("＋ Katman") }; OutlinedButton(onClick = { engine.removeActive(); changed() }, modifier = Modifier.fillMaxWidth()) { Text("Aktif katmanı sil") } } } }

class DrawingSurface(c:Context,private val engine:DrawingEngine):View(c){
 var tool=Tool.BRUSH;var paintColor=AColor.BLACK;var sizePx=18f;var paintOpacity=1f;var fillMode=FillMode.STROKE
 private var sx=0f;private var sy=0f;private var ex=0f;private var ey=0f;private var drawing=false;private var previewing=false
 private var pinchMode=false;private var lastFocusX=0f;private var lastFocusY=0f
 private val detector=ScaleGestureDetector(c,object:ScaleGestureDetector.SimpleOnScaleGestureListener(){override fun onScaleBegin(d:ScaleGestureDetector):Boolean{pinchMode=true;lastFocusX=d.focusX;lastFocusY=d.focusY;return true};override fun onScale(d:ScaleGestureDetector):Boolean{val factor=(d.currentSpan/max(1f,d.previousSpan)).coerceIn(.5f,2f);engine.zoomAt(factor,d.focusX,d.focusY);engine.panBy(d.focusX-lastFocusX,d.focusY-lastFocusY);lastFocusX=d.focusX;lastFocusY=d.focusY;invalidate();return true};override fun onScaleEnd(d:ScaleGestureDetector){pinchMode=false}})
 private fun isShape()=tool in setOf(Tool.LINE,Tool.RECT,Tool.SQUARE,Tool.CIRCLE,Tool.ELLIPSE,Tool.TRIANGLE,Tool.POLYGON)
 override fun onDraw(c:Canvas){engine.viewWidth=width;engine.viewHeight=height;engine.ensureSize();c.drawColor(AColor.rgb(30,30,38));engine.draw(c);if(previewing)engine.drawPreview(c,tool,sx,sy,ex,ey,paintColor,sizePx,paintOpacity,fillMode)}
 override fun onTouchEvent(e:MotionEvent):Boolean{val action=e.actionMasked;if(action==MotionEvent.ACTION_POINTER_DOWN){pinchMode=true;drawing=false;previewing=false};detector.onTouchEvent(e);if(action==MotionEvent.ACTION_MOVE&&(e.pointerCount>1||pinchMode)){drawing=false;previewing=false;return true};if(action==MotionEvent.ACTION_POINTER_UP){drawing=false;previewing=false;return true};if(action==MotionEvent.ACTION_CANCEL){drawing=false;previewing=false;pinchMode=false;return true};if(action==MotionEvent.ACTION_UP&&pinchMode){drawing=false;previewing=false;pinchMode=false;return true};if(pinchMode)return true;val p=engine.toCanvas(e.x,e.y);when(action){MotionEvent.ACTION_DOWN->{sx=p.x;sy=p.y;ex=sx;ey=sy;drawing=true;if(tool==Tool.BUCKET||tool==Tool.AREA_ERASER){engine.applyPoint(tool,p.x.toInt(),p.y.toInt(),paintColor,paintOpacity){postInvalidate()}}else if(isShape()){previewing=true;invalidate()}else engine.beginStroke()};MotionEvent.ACTION_MOVE->{if(drawing&&(tool==Tool.BRUSH||tool==Tool.ERASER)){engine.stroke(sx,sy,p.x,p.y,tool,paintColor,sizePx,paintOpacity);sx=p.x;sy=p.y;invalidate()}else if(drawing&&isShape()){ex=p.x;ey=p.y;invalidate()}};MotionEvent.ACTION_UP->{if(drawing&&isShape()){ex=p.x;ey=p.y;engine.shape(tool,sx,sy,ex,ey,paintColor,sizePx,paintOpacity,fillMode);previewing=false;invalidate()}else if(drawing&&(tool==Tool.BRUSH||tool==Tool.ERASER))engine.endStroke();drawing=false}};return true}}

class DrawingEngine(private val ctx:Context,private val meta:ProjectMeta,private val store:ProjectStore){private val operationQueue=Executors.newSingleThreadExecutor();@Volatile private var operationBusy=false;var viewWidth=1;var viewHeight=1;var zoom=1f;private var panX=0f;private var panY=0f;private var ready=false;val layers=mutableStateListOf<InkLayer>();private val undo=ArrayDeque<List<Bitmap>>();private val redo=ArrayDeque<List<Bitmap>>();private var w=meta.width;private var h=meta.height
 init{layers.add(InkLayer("Linework",Bitmap.createBitmap(w,h,Bitmap.Config.ARGB_8888)));load()}
 fun ensureSize(){if(ready)return;ready=true}
 fun resetZoom(){zoom=1f;panX=0f;panY=0f}
 fun panBy(dx:Float,dy:Float){panX+=dx;panY+=dy;val scale=min(viewWidth.toFloat()/w,viewHeight.toFloat()/h)*zoom;clampPan(scale)}
 private fun clampPan(scale:Float){val maxX=max(0f,(w*scale-viewWidth)/2f);val maxY=max(0f,(h*scale-viewHeight)/2f);panX=panX.coerceIn(-maxX,maxX);panY=panY.coerceIn(-maxY,maxY)}
 fun zoomAt(factor:Float,focusX:Float,focusY:Float){val base=min(viewWidth.toFloat()/w,viewHeight.toFloat()/h);val oldScale=base*zoom;val safeOld=max(0.0001f,oldScale);val canvasX=(focusX-((viewWidth-w*safeOld)/2+panX))/safeOld;val canvasY=(focusY-((viewHeight-h*safeOld)/2+panY))/safeOld;zoom=(zoom*factor.coerceIn(.25f,4f)).coerceIn(.35f,6f);val newScale=base*zoom;panX=focusX-canvasX*newScale-(viewWidth-w*newScale)/2;panY=focusY-canvasY*newScale-(viewHeight-h*newScale)/2;clampPan(newScale)}
 fun toCanvas(x:Float,y:Float):PointF{val scale=min(viewWidth.toFloat()/w,viewHeight.toFloat()/h)*zoom;val ox=(viewWidth-w*scale)/2+panX;val oy=(viewHeight-h*scale)/2+panY;return PointF(((x-ox)/scale).coerceIn(0f,w-1f),((y-oy)/scale).coerceIn(0f,h-1f))}
 fun draw(c:Canvas){val scale=min(viewWidth.toFloat()/w,viewHeight.toFloat()/h)*zoom;val ox=(viewWidth-w*scale)/2+panX;val oy=(viewHeight-h*scale)/2+panY;c.save();c.translate(ox,oy);c.scale(scale,scale);if(meta.background=="white")c.drawColor(AColor.WHITE) else checker(c);layers.filter{it.visible}.forEach{val p=Paint();p.alpha=(it.opacity*255).toInt();c.drawBitmap(it.bitmap,0f,0f,p)};c.restore()}
 private fun checker(c:Canvas){val p=Paint();val s=32;for(y in 0..h/s+1)for(x in 0..w/s+1){p.color=if((x+y)%2==0)AColor.rgb(52,52,62) else AColor.rgb(42,42,51);c.drawRect((x*s).toFloat(),(y*s).toFloat(),(x*s+s).toFloat(),(y*s+s).toFloat(),p)}}
 fun addLayer(){layers.add(InkLayer("Layer ${layers.size+1}",Bitmap.createBitmap(w,h,Bitmap.Config.ARGB_8888)));save()};fun removeActive(){if(layers.size>1){layers.removeLast();save()}};private fun active()=layers.lastOrNull{!it.locked}
 fun beginStroke(){undo.addLast(snapshot());if(undo.size>20)undo.removeFirst();redo.clear()}
 private fun sameColor(a:Int,b:Int):Boolean{return AColor.alpha(a)>40&&abs(AColor.red(a)-AColor.red(b))<18&&abs(AColor.green(a)-AColor.green(b))<18&&abs(AColor.blue(a)-AColor.blue(b))<18}
 private fun blockedByExisting(x:Int,y:Int,col:Int,current:InkLayer):Boolean{for(layer in layers)if(layer.visible){val c=layer.bitmap.getPixel(x,y);if(AColor.alpha(c)>60&&!sameColor(c,col))return true};return false}
 fun stroke(x1:Float,y1:Float,x2:Float,y2:Float,t:Tool,col:Int,size:Float,a:Float){val l=active()?:return;val p=Paint(3).apply{color=col;strokeWidth=size;strokeCap=Paint.Cap.ROUND;strokeJoin=Paint.Join.ROUND;alpha=(a*255).toInt();xfermode=if(t==Tool.ERASER)PorterDuffXfermode(PorterDuff.Mode.CLEAR)else null};if(t==Tool.ERASER){Canvas(l.bitmap).drawLine(x1,y1,x2,y2,p);return};val r=size/2f+2f;val left=max(0,min(x1,x2).toInt()-r.toInt());val top=max(0,min(y1,y2).toInt()-r.toInt());val right=min(w-1,max(x1,x2).toInt()+r.toInt());val bottom=min(h-1,max(y1,y2).toInt()+r.toInt());val tw=right-left+1;val th=bottom-top+1;val mask=Bitmap.createBitmap(tw,th,Bitmap.Config.ARGB_8888);Canvas(mask).drawLine(x1-left,y1-top,x2-left,y2-top,p);val pixels=IntArray(tw*th);mask.getPixels(pixels,0,tw,0,0,tw,th);for(y in 0 until th)for(x in 0 until tw){val i=y*tw+x;if(AColor.alpha(pixels[i])>0){val ax=left+x;val ay=top+y;if(blockedByExisting(ax,ay,col,l))pixels[i]=0}};mask.setPixels(pixels,0,tw,0,0,tw,th);Canvas(l.bitmap).drawBitmap(mask,left.toFloat(),top.toFloat(),Paint(Paint.ANTI_ALIAS_FLAG))}
 fun endStroke(){save()}
 fun shape(t:Tool,x1:Float,y1:Float,x2:Float,y2:Float,col:Int,size:Float,a:Float,fill:FillMode){val l=active()?:return;undo.addLast(snapshot());if(undo.size>20)undo.removeFirst();redo.clear();drawShape(Canvas(l.bitmap),t,x1,y1,x2,y2,col,size,a,fill);save()}
 private fun drawShape(c:Canvas,t:Tool,x1:Float,y1:Float,x2:Float,y2:Float,col:Int,size:Float,a:Float,fill:FillMode){val p=Paint(3).apply{color=col;strokeWidth=size;alpha=(a*255).toInt();style=if(fill==FillMode.FILL)Paint.Style.FILL else Paint.Style.STROKE};val r=RectF(min(x1,x2),min(y1,y2),max(x1,x2),max(y1,y2));when(t){Tool.LINE->c.drawLine(x1,y1,x2,y2,p);Tool.RECT->c.drawRect(r,p);Tool.SQUARE->{val d=max(abs(x2-x1),abs(y2-y1));c.drawRect(x1,y1,if(x2>=x1)x1+d else x1-d,if(y2>=y1)y1+d else y1-d,p)};Tool.CIRCLE->c.drawCircle(r.centerX(),r.centerY(),min(r.width(),r.height())/2,p);Tool.ELLIPSE->c.drawOval(r,p);Tool.TRIANGLE->{val q=Path();q.moveTo(r.centerX(),r.top);q.lineTo(r.right,r.bottom);q.lineTo(r.left,r.bottom);q.close();c.drawPath(q,p)};Tool.POLYGON->{val q=Path();for(i in 0..5){val a0=(-90+i*60)*Math.PI/180;val px=r.centerX()+r.width()/2*kotlin.math.cos(a0).toFloat();val py=r.centerY()+r.height()/2*kotlin.math.sin(a0).toFloat();if(i==0)q.moveTo(px,py)else q.lineTo(px,py)};q.close();c.drawPath(q,p)};else->{}}}
 fun drawPreview(c:Canvas,t:Tool,x1:Float,y1:Float,x2:Float,y2:Float,col:Int,size:Float,a:Float,fill:FillMode){val scale=min(viewWidth.toFloat()/w,viewHeight.toFloat()/h)*zoom;val ox=(viewWidth-w*scale)/2+panX;val oy=(viewHeight-h*scale)/2+panY;c.save();c.translate(ox,oy);c.scale(scale,scale);drawShape(c,t,x1,y1,x2,y2,col,size,a,fill);c.restore()}
 fun applyPoint(t:Tool,x:Int,y:Int,col:Int,a:Float,done:()->Unit={}){if(operationBusy)return;operationBusy=true;operationQueue.execute{try{synchronized(this){undo.addLast(snapshot());if(undo.size>20)undo.removeFirst();redo.clear();val l=active();if(l!=null){if(t==Tool.AREA_ERASER)eraseRegion(l.bitmap,x,y)else smartFill(l,x,y,col,a);save()}}}finally{operationBusy=false;Handler(Looper.getMainLooper()).post{done()}}}}
 private fun isGreenScreen(c:Int):Boolean{val r=AColor.red(c);val g=AColor.green(c);val b=AColor.blue(c);return AColor.alpha(c)>12&&g-r>=10&&g-b>=8&&g>=42}
 private fun greenStrength(c:Int):Int{val r=AColor.red(c);val g=AColor.green(c);val b=AColor.blue(c);return g-max(r,b)}
 private fun colorDistance(a:Int,b:Int):Int{val dr=AColor.red(a)-AColor.red(b);val dg=AColor.green(a)-AColor.green(b);val db=AColor.blue(a)-AColor.blue(b);return sqrt((dr*dr+dg*dg+db*db).toDouble()).toInt()}
 private fun floodCompatible(c:Int,seed:Int,greenSeed:Boolean):Boolean{if(AColor.alpha(c)<=8)return false;if(greenSeed){val gs=greenStrength(seed);val gc=greenStrength(c);return isGreenScreen(c)&&gc>=max(7,gs-28)&&colorDistance(c,seed)<=145};return colorDistance(c,seed)<=58}
 private fun regionMask(sx:Int,sy:Int):BooleanArray{val ref=composite();val pix=IntArray(w*h);ref.getPixels(pix,0,w,0,0,w,h);val mask=BooleanArray(w*h);if(sx !in 0 until w||sy !in 0 until h)return mask;val seed=pix[sy*w+sx];val greenSeed=isGreenScreen(seed);val q=ArrayDeque<Int>();q.add(sy*w+sx);while(q.isNotEmpty()){val i=q.removeFirst();if(i !in pix.indices||mask[i]||!floodCompatible(pix[i],seed,greenSeed))continue;mask[i]=true;val x=i%w;val y=i/w;if(x>0)q.add(i-1);if(x<w-1)q.add(i+1);if(y>0)q.add(i-w);if(y<h-1)q.add(i+w)};return mask}
 private fun smartFill(l:InkLayer,sx:Int,sy:Int,col:Int,a:Float){val mask=regionMask(sx,sy);val out=IntArray(w*h);l.bitmap.getPixels(out,0,w,0,0,w,h);val value=AColor.argb((a*255).toInt(),AColor.red(col),AColor.green(col),AColor.blue(col));for(i in out.indices)if(mask[i])out[i]=value;l.bitmap.setPixels(out,0,w,0,0,w,h)}
 private fun dominantChannel(c:Int):Int{val r=AColor.red(c);val g=AColor.green(c);val b=AColor.blue(c);return if(r>=g&&r>=b)0 else if(g>=r&&g>=b)1 else 2}
 private fun dominantMargin(c:Int):Int{val values=intArrayOf(AColor.red(c),AColor.green(c),AColor.blue(c));values.sort();return values[2]-values[1]}
 private fun eraseRegion(b:Bitmap,sx:Int,sy:Int){if(sx !in 0 until w||sy !in 0 until h)return;val pixels=IntArray(w*h);b.getPixels(pixels,0,w,0,0,w,h);val start=pixels[sy*w+sx];if(AColor.alpha(start)>0){val greenSeed=isGreenScreen(start);val mask=BooleanArray(pixels.size);val q=ArrayDeque<Int>();q.add(sy*w+sx);while(q.isNotEmpty()){val i=q.removeFirst();if(i !in pixels.indices||mask[i]||!floodCompatible(pixels[i],start,greenSeed))continue;mask[i]=true;val x=i%w;val y=i/w;if(x>0)q.add(i-1);if(x<w-1)q.add(i+1);if(y>0)q.add(i-w);if(y<h-1)q.add(i+w)};for(i in pixels.indices)if(mask[i])pixels[i]=0;if(greenSeed){for(y in 0 until h)for(x in 0 until w){val i=y*w+x;if(AColor.alpha(pixels[i])<=8||!isGreenScreen(pixels[i]))continue;var near=false;for(dy in -3..3)for(dx in -3..3){val nx=x+dx;val ny=y+dy;if(nx in 0 until w&&ny in 0 until h&&mask[ny*w+nx])near=true};if(near&&greenStrength(pixels[i])>=6)pixels[i]=0}}}else{val mask=regionMask(sx,sy);for(i in pixels.indices)if(mask[i])pixels[i]=0};b.setPixels(pixels,0,w,0,0,w,h)}
 private fun composite():Bitmap{val b=Bitmap.createBitmap(w,h,Bitmap.Config.ARGB_8888);val c=Canvas(b);layers.filter{it.visible}.forEach{val p=Paint();p.alpha=(it.opacity*255).toInt();c.drawBitmap(it.bitmap,0f,0f,p)};return b}
 fun importPixels(uri:Uri,done:()->Unit={}){if(operationBusy)return;operationBusy=true;operationQueue.execute{try{val bounds=BitmapFactory.Options().apply{inJustDecodeBounds=true};ctx.contentResolver.openInputStream(uri)?.use{BitmapFactory.decodeStream(it,null,bounds)};if(bounds.outWidth<=0||bounds.outHeight<=0)throw IllegalArgumentException("Invalid image");var sample=1;while(bounds.outWidth/(sample*2)>=w&&bounds.outHeight/(sample*2)>=h)sample*=2;val opts=BitmapFactory.Options().apply{inSampleSize=sample;inPreferredConfig=Bitmap.Config.ARGB_8888};val src=ctx.contentResolver.openInputStream(uri)?.use{BitmapFactory.decodeStream(it,null,opts)}?:throw IllegalArgumentException("Cannot decode image");val pixels=if(src.width==w&&src.height==h)src.copy(Bitmap.Config.ARGB_8888,true)else Bitmap.createScaledBitmap(src,w,h,false).copy(Bitmap.Config.ARGB_8888,true);if(!src.isRecycled)src.recycle();Handler(Looper.getMainLooper()).post{layers.add(InkLayer("Piksel görsel",pixels));undo.addLast(snapshot().dropLast(1));if(undo.size>20)undo.removeFirst();redo.clear();operationQueue.execute{save();operationBusy=false;Handler(Looper.getMainLooper()).post{done()}}}}catch(_:Exception){operationBusy=false;Handler(Looper.getMainLooper()).post{done()}}}}
 fun importOutline(uri:Uri,done:()->Unit={}){if(operationBusy)return;operationBusy=true;operationQueue.execute{try{val bounds=BitmapFactory.Options().apply{inJustDecodeBounds=true};ctx.contentResolver.openInputStream(uri)?.use{BitmapFactory.decodeStream(it,null,bounds)};val sample=max(1,max(bounds.outWidth/(w*2),bounds.outHeight/(h*2)));val opts=BitmapFactory.Options().apply{inSampleSize=sample};val src=ctx.contentResolver.openInputStream(uri)?.use{BitmapFactory.decodeStream(it,null,opts)}?:return@execute;val scale=min((w*0.92f)/src.width,(h*0.92f)/src.height);val sw=max(1,(src.width*scale).toInt());val sh=max(1,(src.height*scale).toInt());val scaled=Bitmap.createScaledBitmap(src,sw,sh,true);val left=(w-sw)/2;val top=(h-sh)/2;val colorBitmap=Bitmap.createBitmap(w,h,Bitmap.Config.ARGB_8888);Canvas(colorBitmap).drawBitmap(scaled,left.toFloat(),top.toFloat(),Paint(Paint.FILTER_BITMAP_FLAG));val input=IntArray(sw*sh);scaled.getPixels(input,0,sw,0,0,sw,sh);val gray=IntArray(sw*sh);for(i in input.indices)gray[i]=v(input[i]);val outPixels=IntArray(w*h);for(y in 1 until sh-1)for(x in 1 until sw-1){val i=y*sw+x;val gx=-gray[i-sw-1]-2*gray[i-1]-gray[i+sw-1]+gray[i-sw+1]+2*gray[i+1]+gray[i+sw+1];val gy=-gray[i-sw-1]-2*gray[i-sw]-gray[i-sw+1]+gray[i+sw-1]+2*gray[i+sw]+gray[i+sw+1];val edge=min(255,sqrt((gx*gx+gy*gy).toFloat()).toInt());if(edge>55){val alpha=min(255,(edge-55)*4);val dx=left+x;val dy=top+y;if(dx in 0 until w&&dy in 0 until h)outPixels[dy*w+dx]=AColor.argb(alpha,15,15,20)}};val lineBitmap=Bitmap.createBitmap(w,h,Bitmap.Config.ARGB_8888);lineBitmap.setPixels(outPixels,0,w,0,0,w,h);synchronized(this){undo.addLast(snapshot());if(undo.size>20)undo.removeFirst();redo.clear();layers.add(InkLayer("Renkli referans",colorBitmap));layers.add(InkLayer("Kontur çizgileri",lineBitmap));layers.add(InkLayer("Boyama",Bitmap.createBitmap(w,h,Bitmap.Config.ARGB_8888)));save()}}catch(_:Exception){}finally{operationBusy=false;Handler(Looper.getMainLooper()).post{done()}}}}
 private fun v(c:Int)=((AColor.red(c)+AColor.green(c)+AColor.blue(c))/3)
 private fun snapshot()=layers.map{it.bitmap.copy(Bitmap.Config.ARGB_8888,true)};private fun restoreSnapshot(s:List<Bitmap>){while(layers.size>s.size)layers.removeLast();while(layers.size<s.size)layers.add(InkLayer("Layer ${layers.size+1}",Bitmap.createBitmap(w,h,Bitmap.Config.ARGB_8888)));layers.forEachIndexed{i,l->Canvas(l.bitmap).drawColor(AColor.TRANSPARENT,PorterDuff.Mode.CLEAR);Canvas(l.bitmap).drawBitmap(s[i],0f,0f,Paint())}};fun undo(){if(undo.isEmpty()||operationBusy)return;redo.addLast(snapshot());val s=undo.removeLast();restoreSnapshot(s);save()};fun redo(){if(redo.isEmpty()||operationBusy)return;undo.addLast(snapshot());val s=redo.removeLast();restoreSnapshot(s);save()};fun clearAll(){if(operationBusy)return;undo.addLast(snapshot());if(undo.size>20)undo.removeFirst();redo.clear();layers.forEach{Canvas(it.bitmap).drawColor(AColor.TRANSPARENT,PorterDuff.Mode.CLEAR)};save()}
 private fun save(){try{val d=store.dir(meta);d.mkdirs();FileOutputStream(File(d,"canvas.png")).use{composite().compress(Bitmap.CompressFormat.PNG,100,it)};store.saveMeta(meta.copy(updated=System.currentTimeMillis()))}catch(_:Exception){}}
 private fun load(){val f=File(store.dir(meta),"canvas.png");if(f.exists())BitmapFactory.decodeFile(f.absolutePath)?.let{Canvas(layers.last().bitmap).drawBitmap(it,null,Rect(0,0,w,h),Paint())}}
 fun exportPng(c:Context){operationQueue.execute{try{val name="Inkloom_${System.currentTimeMillis()}.png";val image=composite();if(Build.VERSION.SDK_INT>=Build.VERSION_CODES.Q){val values=ContentValues().apply{put(MediaStore.Images.Media.DISPLAY_NAME,name);put(MediaStore.Images.Media.MIME_TYPE,"image/png");put(MediaStore.Images.Media.RELATIVE_PATH,Environment.DIRECTORY_PICTURES+"/Inkloom");put(MediaStore.Images.Media.IS_PENDING,1)};val uri=c.contentResolver.insert(MediaStore.Images.Media.EXTERNAL_CONTENT_URI,values)?:throw IllegalStateException("Gallery insert failed");c.contentResolver.openOutputStream(uri).use{out->if(out==null||!image.compress(Bitmap.CompressFormat.PNG,100,out))throw IllegalStateException("Export failed")};values.clear();values.put(MediaStore.Images.Media.IS_PENDING,0);c.contentResolver.update(uri,values,null,null)}else{val dir=File(Environment.getExternalStoragePublicDirectory(Environment.DIRECTORY_PICTURES),"Inkloom");dir.mkdirs();val file=File(dir,name);FileOutputStream(file).use{image.compress(Bitmap.CompressFormat.PNG,100,it)};MediaScannerConnection.scanFile(c,arrayOf(file.absolutePath),arrayOf("image/png"),null)};image.recycle();Handler(Looper.getMainLooper()).post{Toast.makeText(c,"PNG galeriye kaydedildi: Pictures/Inkloom",Toast.LENGTH_LONG).show()}}catch(_:Exception){Handler(Looper.getMainLooper()).post{Toast.makeText(c,"PNG dışa aktarılamadı",Toast.LENGTH_LONG).show()}}}}
}
