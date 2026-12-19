package com.solagotchi

import android.animation.ValueAnimator
import android.app.Activity
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.content.res.Configuration
import android.content.res.Resources
import android.graphics.*
import android.graphics.drawable.GradientDrawable
import android.graphics.drawable.RippleDrawable
import android.content.res.ColorStateList
import android.util.TypedValue
import android.view.*
import android.view.ViewGroup.LayoutParams.MATCH_PARENT
import android.view.ViewGroup.LayoutParams.WRAP_CONTENT
import android.widget.*
import androidx.core.graphics.withTranslation
import androidx.core.view.ViewCompat
import androidx.core.view.WindowInsetsCompat
import androidx.core.view.WindowCompat
import com.journeyapps.barcodescanner.CameraPreview
import com.journeyapps.barcodescanner.CaptureActivity
import com.journeyapps.barcodescanner.DecoratedBarcodeView
import com.journeyapps.barcodescanner.Size
import kotlin.math.min
import kotlin.math.roundToInt
import kotlin.math.sin

internal const val PickSavedCode = "com.solagotchi.pick_saved_code"

/** Leave space for the shutter controls along the shorter dimension on either axis. */
internal fun captureSide(width: Int, height: Int, density: Float): Int {
    val short = min(width, height)
    val clearance = if (width > height) width - 468f * density else height - 344f * density
    return min(short * .80f, clearance.coerceAtLeast(short * .48f)).roundToInt().coerceAtLeast(1)
}

private fun Resources.px(dp: Int) = (displayMetrics.density * dp).roundToInt()

/** The existing capture activity still owns permission, rotation and decoding. */
class Scanner : CaptureActivity() {
    private lateinit var frame: ScanFrame
    private lateinit var reader: DecoratedBarcodeView
    private var lit = false

    override fun initializeContent(): DecoratedBarcodeView {
        reader = super.initializeContent()
        val metrics = resources.displayMetrics
        val crop = captureSide(metrics.widthPixels, metrics.heightPixels, metrics.density)
        reader.barcodeView.framingRectSize = Size(crop, crop)
        reader.viewFinder.visibility = View.GONE
        reader.statusView?.visibility = View.GONE
        WindowCompat.setDecorFitsSystemWindows(window, false)
        val overlay = FrameLayout(this)
        frame = ScanFrame(this)
        reader.addView(frame, FrameLayout.LayoutParams(MATCH_PARENT, MATCH_PARENT))
        reader.addView(overlay, FrameLayout.LayoutParams(MATCH_PARENT, MATCH_PARENT))
        val gap = resources.px(16)
        ViewCompat.setOnApplyWindowInsetsListener(overlay) { v, windowInsets ->
            val safe = windowInsets.getInsets(WindowInsetsCompat.Type.systemBars() or
                WindowInsetsCompat.Type.displayCutout())
            v.setPadding(safe.left + gap, safe.top + gap, safe.right + gap, safe.bottom + gap)
            windowInsets
        }
        ViewCompat.requestApplyInsets(overlay)
        val ru = russian
        val landscape = resources.configuration.orientation == Configuration.ORIENTATION_LANDSCAPE
        val side = resources.px(50)
        fun control(icon: CameraIcon, name: String, gravity: Int, click: () -> Unit): CameraControl {
            val button = CameraControl(this, icon)
            button.contentDescription = name
            button.setOnClickListener {
                feedback(it)
                click()
            }
            overlay.addView(button, FrameLayout.LayoutParams(side, side, gravity))
            return button
        }

        control(CameraIcon.CLOSE, if (ru) "Закрыть камеру" else "Close camera", Gravity.TOP or Gravity.START) {
            finish()
        }
        if (packageManager.hasSystemFeature(PackageManager.FEATURE_CAMERA_FLASH)) {
            val off = if (ru) "Включить фонарик" else "Turn on flashlight"
            val on = if (ru) "Выключить фонарик" else "Turn off flashlight"
            val flash = control(CameraIcon.LIGHT, off, Gravity.TOP or Gravity.END) {
                if (lit) reader.setTorchOff() else reader.setTorchOn()
            }
            reader.setTorchListener(object : DecoratedBarcodeView.TorchListener {
                override fun onTorchOn() {
                    lit = true
                    flash.contentDescription = on
                    flash.isSelected = true
                }
                override fun onTorchOff() {
                    lit = false
                    flash.contentDescription = off
                    flash.isSelected = false
                }
            })
        }

        if (!landscape) {
            val header = LinearLayout(this).apply {
                gravity = Gravity.CENTER
                addView(ImageView(context).apply {
                    setImageResource(R.drawable.cheeky_badge)
                    importantForAccessibility = View.IMPORTANT_FOR_ACCESSIBILITY_NO
                    background = rounded(Color.WHITE, side.toFloat())
                    clipToOutline = true
                }, LinearLayout.LayoutParams(resources.px(36), resources.px(36)))
                addView(caption(if(intent.getBooleanExtra("payment_qr",false)) "Payment QR" else if (ru) "Запрос Zcash" else "Zcash QR", 18).apply {
                    setPadding(resources.px(9), 0, 0, 0)
                })
            }
            overlay.addView(header, FrameLayout.LayoutParams(WRAP_CONTENT, side, Gravity.TOP or Gravity.CENTER_HORIZONTAL))
        }
        val footer = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            gravity = Gravity.CENTER_HORIZONTAL
        }
        if (!landscape) {
            footer.addView(caption(if (ru) "Наведи на QR-код" else "Center the QR code", 17)
                .apply { setPadding(0, 0, 0, gap) }, LinearLayout.LayoutParams(MATCH_PARENT, WRAP_CONTENT))
        }
        val gallery = caption(if (ru) "Выбрать фото" else "Choose photo", if (landscape) 14 else 16).apply {
            setTextColor(0xff232047.toInt())
            setPadding(gap, resources.px(8), gap, resources.px(8))
            minHeight = resources.px(56)
            background = touchBackground(0xffb5f45c.toInt(), resources.px(19).toFloat(), 0x33232047)
            setOnClickListener {
                if (!isFinishing) {
                    feedback(it)
                    setResult(Activity.RESULT_CANCELED, Intent().putExtra(PickSavedCode, true))
                    finish()
                }
            }
        }
        footer.addView(gallery, LinearLayout.LayoutParams(MATCH_PARENT, WRAP_CONTENT))
        val footerWidth = if (landscape) resources.px(164) else MATCH_PARENT
        overlay.addView(footer, FrameLayout.LayoutParams(footerWidth, WRAP_CONTENT, Gravity.BOTTOM or Gravity.START))
        reader.barcodeView.addStateListener(object : CameraPreview.StateListener {
            override fun previewSized() = frame.update(reader.barcodeView.framingRect)
            override fun previewStarted() {
                frame.update(reader.barcodeView.framingRect)
                frame.startSweep()
            }
            override fun previewStopped() = frame.halt()
            override fun cameraClosed() = frame.halt()
            override fun cameraError(error: Exception) = frame.halt()
        })
        return reader
    }

    private fun caption(label: String, sp: Int) = TextView(this).apply {
        text = label
        gravity = Gravity.CENTER
        setTextColor(Color.WHITE)
        typeface = resources.getFont(R.font.nunito)
        fontVariationSettings = "'wght' 850"
        if (sp >= 17) setShadowLayer(resources.displayMetrics.density * 1.5f, 0f, 1f, 0x99000000.toInt())
        setTextSize(TypedValue.COMPLEX_UNIT_SP, sp.toFloat())
    }

    private fun feedback(view: View) {
        if (prefs.getBoolean("haptics", true)) view.performHapticFeedback(HapticFeedbackConstants.VIRTUAL_KEY)
    }

    override fun onPause() {
        frame.halt()
        if (lit) reader.setTorchOff()
        super.onPause()
    }
}

private fun rounded(fill: Int, radius: Float) = GradientDrawable().apply {
    setColor(fill)
    cornerRadius = radius
}

private fun touchBackground(fill: Int, radius: Float, ripple: Int = 0x55ffffff) =
    RippleDrawable(ColorStateList.valueOf(ripple), rounded(fill, radius), null)

private enum class CameraIcon { CLOSE, LIGHT }

private class CameraControl @JvmOverloads constructor(
    context: Context,
    private val icon: CameraIcon = CameraIcon.CLOSE
) : View(context) {
    private val paint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        strokeWidth = 2.4f
        strokeCap = Paint.Cap.ROUND
        strokeJoin = Paint.Join.ROUND
        style = Paint.Style.STROKE
    }
    private val mark = Path().apply {
        if (icon == CameraIcon.CLOSE) {
            moveTo(-7f, -7f); lineTo(7f, 7f)
            moveTo(7f, -7f); lineTo(-7f, 7f)
        } else {
            moveTo(2f, -11f); lineTo(-8f, 2f); lineTo(-1f, 2f)
            lineTo(-2f, 11f); lineTo(8f, -2f); lineTo(1f, -2f); close()
        }
    }

    init {
        isFocusable = true
        background = touchBackground(0xcc252447.toInt(), resources.px(25).toFloat())
    }

    override fun getAccessibilityClassName(): CharSequence = Button::class.java.name

    override fun onDraw(canvas: Canvas) {
        super.onDraw(canvas)
        paint.color = if (isSelected) 0xffb5f45c.toInt() else Color.WHITE
        val density = resources.displayMetrics.density
        canvas.withTranslation(width * .5f, height * .5f) {
            scale(density, density)
            drawPath(mark, paint)
        }
    }
}

/** Trace the preview's actual crop, including after rotation. No per-frame geometry allocation. */
private class ScanFrame(context: Context) : View(context) {
    private val density = resources.displayMetrics.density
    private val box = RectF()
    private val veil = Path()
    private val corners = Path()
    private val shade = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = 0xbb11112b.toInt() }
    private val rim = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        strokeWidth = 7f * density
        strokeCap = Paint.Cap.ROUND
        strokeJoin = Paint.Join.ROUND
        style = Paint.Style.STROKE
        color = 0x88302156.toInt()
    }
    private val accent = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        color = 0xffb5f45c.toInt()
        style = Paint.Style.STROKE
        strokeJoin = Paint.Join.ROUND
        strokeCap = Paint.Cap.ROUND
    }
    private var progress = 1f
    private val sweep = ValueAnimator.ofFloat(0f, 1f).apply {
        duration = 1250
        addUpdateListener {
            progress = it.animatedFraction
            invalidate()
        }
    }

    fun startSweep() {
        if (isAttachedToWindow && !box.isEmpty && ValueAnimator.areAnimatorsEnabled()) sweep.start()
    }

    fun halt() {
        sweep.cancel()
        progress = 1f
        invalidate()
    }

    override fun onDetachedFromWindow() {
        halt()
        super.onDetachedFromWindow()
    }

    override fun onSizeChanged(w: Int, h: Int, oldw: Int, oldh: Int) {
        super.onSizeChanged(w, h, oldw, oldh)
        rebuild()
    }

    fun update(area: Rect?) {
        if (area == null) box.setEmpty() else box.set(area)
        rebuild()
    }

    private fun rebuild() {
        veil.rewind()
        corners.rewind()
        veil.fillType = Path.FillType.EVEN_ODD
        veil.addRect(0f, 0f, width.toFloat(), height.toFloat(), Path.Direction.CW)
        if (!box.isEmpty) {
            val radius = min(22f * density, min(box.width(), box.height()) * .105f)
            val length = radius * 1.8f
            veil.addRoundRect(box, radius, radius, Path.Direction.CW)
            for (sx in -1..1 step 2) for (sy in -1..1 step 2) {
                val x = if (sx == 1) box.left else box.right
                val y = if (sy == 1) box.top else box.bottom
                corners.moveTo(x + sx * length, y)
                corners.lineTo(x + sx * radius, y)
                corners.quadTo(x, y, x, y + sy * radius)
                corners.lineTo(x, y + sy * length)
            }
        }
        invalidate()
    }

    override fun onDraw(canvas: Canvas) {
        canvas.drawPath(veil, shade)
        if (box.isEmpty) return
        canvas.drawPath(corners, rim)
        accent.strokeWidth = 4f * density
        accent.alpha = 255
        canvas.drawPath(corners, accent)
        if (progress > 0f && progress < 1f) {
            val y = box.top + box.height() * progress
            val inset = min(17f * density, box.width() * .15f)
            accent.alpha = (sin(Math.PI * progress) * 233).toInt()
            accent.strokeWidth = 2f * density
            canvas.drawLine(box.left + inset, y, box.right - inset, y, accent)
        }
    }
}
