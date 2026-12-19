package com.solagotchi

import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.net.Uri
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts.CreateDocument
import androidx.compose.animation.core.*
import androidx.compose.foundation.*
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.ProvideTextStyle
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.*
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.*
import androidx.compose.ui.graphics.layer.GraphicsLayer
import androidx.compose.ui.graphics.layer.drawLayer
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalWindowInfo
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.semantics.*
import androidx.compose.ui.unit.dp
import com.google.zxing.*
import com.google.zxing.common.HybridBinarizer
import com.google.zxing.qrcode.QRCodeReader
import com.google.zxing.qrcode.QRCodeWriter
import java.io.ByteArrayOutputStream
import kotlin.math.max
import kotlinx.coroutines.*

fun mintCode(mint:String):Bitmap{
    require(mintFrom(mint)==mint)
    return paymentQr(mint)
}
internal fun paymentQr(mint:String):Bitmap{
    val bits=QRCodeWriter().encode(mint,BarcodeFormat.QR_CODE,530,530)
    val pixels=IntArray(bits.width*bits.height){ i->
        if(bits[i%bits.width,i/bits.width]) 0xff302044.toInt() else 0xffffffff.toInt()
    }
    return Bitmap.createBitmap(pixels,bits.width,bits.height,Bitmap.Config.ARGB_8888)
}
fun readMintCode(image:Bitmap):String{
    val w=image.width
    val h=image.height
    val pixels=IntArray(w*h)
    image.getPixels(pixels,0,w,0,0,w,h)
    return QRCodeReader().decode(BinaryBitmap(HybridBinarizer(RGBLuminanceSource(w,h,pixels))),
        mapOf(DecodeHintType.TRY_HARDER to true)).text
}
fun Context.readPhoto(uri:Uri):String{
    val opts=BitmapFactory.Options().apply { inJustDecodeBounds=true }
    contentResolver.openInputStream(uri)?.use { BitmapFactory.decodeStream(it,null,opts) }
    require(opts.outWidth>0 && opts.outHeight>0)
    while(max(opts.outWidth,opts.outHeight)/opts.inSampleSize.coerceAtLeast(1)>2100)opts.inSampleSize=opts.inSampleSize.coerceAtLeast(1)*2
    opts.inJustDecodeBounds=false
    opts.inPreferredConfig=Bitmap.Config.ARGB_8888
    val bitmap=contentResolver.openInputStream(uri)?.use { BitmapFactory.decodeStream(it,null,opts) }
    return readMintCode(requireNotNull(bitmap))
}

private enum class ExportState { IDLE, PREPARING, PICKING, WRITING, SAVED, FAILED }

internal fun Modifier.recordPass(layer: GraphicsLayer, painted: CompletableDeferred<Unit>) = drawWithContent {
    layer.record { this@drawWithContent.drawContent() }
    drawLayer(layer)
    if (!painted.isCompleted) painted.complete(Unit)
}

internal suspend fun encodePass(layer: GraphicsLayer, id: MintIdentity): ByteArray {
    val captured = layer.toImageBitmap().asAndroidBitmap()
    return withContext(Dispatchers.Default) {
        val image = if (captured.config == Bitmap.Config.HARDWARE) {
            requireNotNull(captured.copy(Bitmap.Config.ARGB_8888, false))
        } else captured
        check(readMintCode(image) == id.mint)
        ByteArrayOutputStream().use { output ->
            check(image.compress(Bitmap.CompressFormat.PNG, 100, output))
            output.toByteArray()
        }
    }
}

@Composable
private fun SavePass(
    id: MintIdentity, layer: GraphicsLayer, painted: Deferred<Unit>, ru: Boolean, buzz: () -> Unit,
    modifier: Modifier, motion: Boolean
) {
    val context = LocalContext.current.applicationContext
    var target by rememberSaveable(id.mint) { mutableStateOf<Uri?>(null) }
    var stage by rememberSaveable(id.mint) { mutableStateOf(ExportState.IDLE) }
    // No image data in saved instance state. Re-record the public card if the
    // Activity is recreated while the user is in the system document picker.
    var bytes by remember(id) { mutableStateOf<ByteArray?>(null) }
    val picker = rememberLauncherForActivityResult(CreateDocument("image/png")) { uri ->
        target = uri
        stage = if (uri == null) ExportState.IDLE else ExportState.WRITING
        if (uri == null) bytes = null
    }
    LaunchedEffect(stage, id, painted) {
        if (stage != ExportState.PREPARING && stage != ExportState.WRITING) return@LaunchedEffect
        try {
            val data = bytes ?: run {
                // Recreating the Activity in the picker can leave us with a
                // fresh layer and a portrait whose first frame is still in flight.
                check(withTimeoutOrNull(5_000) { painted.await() } != null)
                withFrameNanos { }
                encodePass(layer, id)
            }
            if (stage == ExportState.PREPARING) {
                bytes = data
                picker.launch(id.fileName)
                stage = ExportState.PICKING
            } else {
                val uri = requireNotNull(target)
                withContext(Dispatchers.IO) {
                    requireNotNull(context.contentResolver.openOutputStream(uri, "wt")).use { it.write(data) }
                }
                bytes = null
                target = null
                stage = ExportState.SAVED
            }
        } catch (cancelled: CancellationException) {
            throw cancelled
        } catch (_: Exception) {
            bytes = null
            target = null
            stage = ExportState.FAILED
        }
    }
    val busy = stage == ExportState.PREPARING || stage == ExportState.PICKING || stage == ExportState.WRITING
    val text = when {
        busy -> if (ru) "Сохраняем…" else "Saving…"
        stage == ExportState.SAVED -> if (ru) "Сохранено" else "Saved"
        stage == ExportState.FAILED -> if (ru) "Повторить" else "Try again"
        ru -> "Сохранить PNG"
        else -> "Save PNG"
    }
    Column(modifier, horizontalAlignment = Alignment.CenterHorizontally) {
        PassButton(text, primary = true, Modifier.fillMaxWidth(), motion, enabled = !busy) {
            if (!busy) {
                buzz()
                stage = ExportState.PREPARING
            }
        }
        if (stage == ExportState.FAILED) {
            Label(if (ru) "Не удалось сохранить изображение." else "Couldn’t save the image.",
                13, 800, Red, Modifier.semantics { liveRegion = LiveRegionMode.Polite }, center = true)
        }
    }
}

@Composable
internal fun PassButton(
    label: String, primary: Boolean, modifier: Modifier, motion: Boolean, enabled: Boolean = true, act: () -> Unit
) {
    val shape = remember { RoundedCornerShape(18.dp) }
    val input = remember { MutableInteractionSource() }
    val pressed by input.collectIsPressedAsState()
    val lift = animateFloatAsState(if (pressed && enabled) 1f else 0f, when {
        !motion || !enabled -> snap()
        pressed -> tween(62)
        else -> spring(.66f, 630f)
    }, label = "Pass button")
    val face = if (!enabled) DuoSurface else if (primary) DuoGreen else Paper
    val edge = if (primary && enabled) DuoGreenEdge else DuoBorderDark
    val ink = if (!enabled) Soft else if (primary) Paper else Ink
    val shadow = if (enabled && primary)
        Shadow(Color(0xff206200), Offset(0f, with(LocalDensity.current) { 1.dp.toPx() }), 1f) else null
    // The tap target never moves, even if the picker interrupts a held press.
    Box(modifier.testTag(if (primary) "pass-save" else "pass-close")
        .clickable(input, null, enabled, role = Role.Button, onClick = act)
    ) {
        Box(Modifier.matchParentSize().padding(top = 4.dp).background(edge, shape))
        Box(Modifier.fillMaxWidth().padding(bottom = 4.dp).heightIn(min = 48.dp).graphicsLayer {
            translationY = if (motion) lift.value.coerceIn(0f, 1f) * 3.5.dp.toPx() else 0f
        }.background(if (!motion && pressed && enabled) lerp(face, Ink, .11f) else face, shape)
            .then(if (primary && enabled) Modifier else Modifier.border(2.dp, DuoBorder, shape))
            .padding(horizontal = 6.dp, vertical = 8.dp), contentAlignment = Alignment.Center) {
            ProvideTextStyle(TextStyle(shadow = shadow)) {
                Label(label, if (LocalDensity.current.fontScale >= 1.2f) 14 else 15, 900, ink, center = true)
            }
        }
    }
}

@Composable fun TokenCard(g: Garden) {
    // The market may refresh while this sheet is open. Only the selected public mint belongs here.
    val mint = rememberSaveable { g.share?.mint.orEmpty() }
    val symbol = rememberSaveable { g.share?.symbol.orEmpty() }
    if (mint.isEmpty() || mintFrom(mint) != mint) {
        Label(g.l("Select a token first.", "Сначала выбери токен."))
        PassButton(g.l("Close", "Закрыть"), primary = false, Modifier.fillMaxWidth(), systemMotionEnabled()) { g.panel = "" }
        return
    }
    val id = remember(mint, symbol) { requireNotNull(MintIdentity.from(mint, symbol)) }
    key(id) {
        PassSheet(id, g.p, g.ru, g::buzz) { g.buzz(); g.panel="" }
    }
}

@Composable internal fun MintPass(mint: String, symbol: String, pet: Pet, ru: Boolean, close: () -> Unit) {
    val id = remember(mint, symbol) { requireNotNull(MintIdentity.from(mint, symbol)) }
    key(id) { PassSheet(id, pet, ru, {}, close) }
}

@Composable
private fun PassSheet(
    id: MintIdentity, pet: Pet, ru: Boolean, buzz: () -> Unit, close: () -> Unit
) {
    val motion = systemMotionEnabled()
    val context = LocalContext.current
    val layer = rememberGraphicsLayer()
    val age = Growth.at(pet.xp)
    // The sheet keeps the same size before and after the GL and QR workers finish.
    // Keep the document picker registered throughout Activity recreation.
    val art by produceState(PassArtwork(null, emptyArray()), id, pet.skin, pet.hat, age, motion) {
        value = preparePass(context, id, pet, motion)
    }
    val painted = remember(id, layer, pet.skin, pet.hat, age, motion) { CompletableDeferred<Unit>() }
    val record = if (art.frames.isNotEmpty()) Modifier.recordPass(layer, painted) else Modifier
    MintPass(id, pet, art, ru, motion, buzz, record)

    val window = LocalWindowInfo.current.containerSize
    val landscape = window.width > window.height && window.width >= with(LocalDensity.current) { 550.dp.toPx() }
    val instructions = if (ru) "В QR только адрес токена. Считай код другим телефоном или открой PNG в сканере."
        else "Scan from another phone or open the PNG in Scout. Only the token mint is encoded."
    val dismiss = if (ru) "Закрыть" else "Close"
    if (!landscape) Label(instructions, 14, 800, Soft, Modifier.fillMaxWidth(), center = true)
    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(10.dp),
        verticalAlignment = Alignment.CenterVertically) {
        if (landscape) Label(
            if (ru) "В QR только адрес токена." else "The QR only contains the token mint.",
            13, 800, Soft, Modifier.weight(1.45f), center = true)
        SavePass(id, layer, painted, ru, buzz, Modifier.weight(1.35f), motion)
        PassButton(dismiss, primary = false, Modifier.weight(1f), motion, act = close)
    }
}
