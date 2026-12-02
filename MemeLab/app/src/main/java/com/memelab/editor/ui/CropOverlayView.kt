package com.memelab.editor.ui

import android.content.Context
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.graphics.RectF
import android.view.MotionEvent
import android.view.View
import kotlin.math.abs

/** Interactive crop frame over a bitmap preview. Crop bounds are returned in bitmap-normalized coordinates. */
class CropOverlayView(context: Context, private val bitmap: Bitmap) : View(context) {
    private val imageRect = RectF()
    private val crop = RectF()
    private val imagePaint = Paint(Paint.ANTI_ALIAS_FLAG or Paint.FILTER_BITMAP_FLAG)
    private val dimPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = 0xB30B0B0D.toInt() }
    private val framePaint = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = 0xCCFFFFFF.toInt(); style = Paint.Style.STROKE; strokeWidth = dp(1f) }
    private val bracketPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = Color.WHITE; style = Paint.Style.STROKE; strokeWidth = dp(3f); strokeCap = Paint.Cap.ROUND; strokeJoin = Paint.Join.ROUND }
    private val gridPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = 0x55FFFFFF; strokeWidth = dp(0.75f) }
    private val handlePaint = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = Color.WHITE; style = Paint.Style.FILL }
    private var dragMode = 0 // 0 move, 1 resize
    private var downX = 0f; private var downY = 0f
    private var initialCrop = RectF()
    private var fixedRatio: Float? = null

    init { setLayerType(View.LAYER_TYPE_SOFTWARE, null) }
    private fun dp(v: Float) = v * resources.displayMetrics.density

    override fun onDraw(canvas: Canvas) {
        super.onDraw(canvas)
        val scale = minOf(width.toFloat() / bitmap.width, height.toFloat() / bitmap.height)
        val w = bitmap.width * scale; val h = bitmap.height * scale
        imageRect.set((width-w)/2f, (height-h)/2f, (width+w)/2f, (height+h)/2f)
        canvas.drawBitmap(bitmap, null, imageRect, imagePaint)
        if (crop.isEmpty) crop.set(imageRect.left+imageRect.width()*0.08f, imageRect.top+imageRect.height()*0.08f, imageRect.right-imageRect.width()*0.08f, imageRect.bottom-imageRect.height()*0.08f)
        canvas.drawRect(imageRect.left, imageRect.top, imageRect.right, crop.top, dimPaint)
        canvas.drawRect(imageRect.left, crop.bottom, imageRect.right, imageRect.bottom, dimPaint)
        canvas.drawRect(imageRect.left, crop.top, crop.left, crop.bottom, dimPaint)
        canvas.drawRect(crop.right, crop.top, imageRect.right, crop.bottom, dimPaint)
        canvas.drawRect(crop, framePaint)
        for (i in 1..2) {
            val x = crop.left + crop.width()*i/3f; val y = crop.top + crop.height()*i/3f
            canvas.drawLine(x,crop.top,x,crop.bottom,gridPaint); canvas.drawLine(crop.left,y,crop.right,y,gridPaint)
        }
        // Pro-style corner brackets instead of dots (hit-testing is unchanged).
        val arm = minOf(dp(18f), crop.width() / 3f, crop.height() / 3f)
        val l = crop.left; val t = crop.top; val r = crop.right; val b = crop.bottom
        canvas.drawPath(android.graphics.Path().apply { moveTo(l, t + arm); lineTo(l, t); lineTo(l + arm, t) }, bracketPaint)
        canvas.drawPath(android.graphics.Path().apply { moveTo(r - arm, t); lineTo(r, t); lineTo(r, t + arm) }, bracketPaint)
        canvas.drawPath(android.graphics.Path().apply { moveTo(l, b - arm); lineTo(l, b); lineTo(l + arm, b) }, bracketPaint)
        canvas.drawPath(android.graphics.Path().apply { moveTo(r - arm, b); lineTo(r, b); lineTo(r, b - arm) }, bracketPaint)
    }
    override fun onTouchEvent(event: MotionEvent): Boolean {
        when(event.action) {
            MotionEvent.ACTION_DOWN -> { downX=event.x; downY=event.y; initialCrop.set(crop); dragMode=if (nearHandle(event.x,event.y)) 1 else 0; return true }
            MotionEvent.ACTION_MOVE -> {
                val dx=event.x-downX; val dy=event.y-downY
                if(dragMode==0) { crop.set(initialCrop); crop.offset(dx,dy); crop.offset(if(crop.left<imageRect.left) imageRect.left-crop.left else if(crop.right>imageRect.right) imageRect.right-crop.right else 0f, if(crop.top<imageRect.top) imageRect.top-crop.top else if(crop.bottom>imageRect.bottom) imageRect.bottom-crop.bottom else 0f) }
                else {
                    crop.set(initialCrop)
                    var newW=(crop.width()+dx).coerceIn(dp(60f), imageRect.width())
                    var newH=(crop.height()+dy).coerceIn(dp(60f), imageRect.height())
                    fixedRatio?.let { r -> newH=(newW/r).coerceIn(dp(60f), imageRect.height()); newW=(newH*r).coerceIn(dp(60f), imageRect.width()) }
                    crop.right=(crop.left+newW).coerceAtMost(imageRect.right)
                    crop.bottom=(crop.top+newH).coerceAtMost(imageRect.bottom)
                }
                invalidate(); return true
            }
            MotionEvent.ACTION_UP -> { invalidate(); return true }
        }; return true
    }
    private fun nearHandle(x:Float,y:Float)=abs(x-crop.right)<dp(28f)&&abs(y-crop.bottom)<dp(28f)
    fun setRatio(ratio: Float?) {
        fixedRatio=ratio; if(ratio==null || imageRect.isEmpty) return
        val cx=crop.centerX(); val cy=crop.centerY(); var w=crop.width(); var h=crop.height()
        if(w/h>ratio) w=h*ratio else h=w/ratio
        if(w>imageRect.width()) { w=imageRect.width(); h=w/ratio }
        if(h>imageRect.height()) { h=imageRect.height(); w=h*ratio }
        crop.set(cx-w/2,cy-h/2,cx+w/2,cy+h/2)
        if(crop.left<imageRect.left) crop.offset(imageRect.left-crop.left,0f)
        if(crop.right>imageRect.right) crop.offset(imageRect.right-crop.right,0f)
        if(crop.top<imageRect.top) crop.offset(0f,imageRect.top-crop.top)
        if(crop.bottom>imageRect.bottom) crop.offset(0f,imageRect.bottom-crop.bottom)
        invalidate()
    }
    fun normalizedCrop(): RectF { val r=RectF(crop); r.offset(-imageRect.left,-imageRect.top); r.left=(r.left/imageRect.width()).coerceIn(0f,1f); r.right=(r.right/imageRect.width()).coerceIn(0f,1f); r.top=(r.top/imageRect.height()).coerceIn(0f,1f); r.bottom=(r.bottom/imageRect.height()).coerceIn(0f,1f); return r }
}
