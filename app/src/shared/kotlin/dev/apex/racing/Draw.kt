package dev.apex.racing

import android.content.Context
import android.graphics.*
import android.view.View
import kotlin.math.*

val BG=0xff0b0d12.toInt()
val SHEET=0xff151922.toInt()
val FIELD=0xff202632.toInt()
val RED=0xffff3045.toInt()
val BLUE=0xff22c7ff.toInt()
val MUTE=0xff929bad.toInt()
val WHITE=Color.WHITE
val GREEN=0xff22d39a.toInt()

abstract class Draw(context:Context):View(context) {
    val dpi=resources.displayMetrics.density
    val w get()=width/dpi
    val h get()=height/dpi
    protected lateinit var pen:Canvas
    protected val brush=Paint(Paint.ANTI_ALIAS_FLAG)
    private val rect=RectF()
    private val display=Typeface.create("sans-serif-black",Typeface.ITALIC)
    private val normal=Typeface.create("sans-serif-medium",Typeface.NORMAL)
    private val bold=Typeface.create("sans-serif",Typeface.BOLD)
    private val labels=HashMap<Int,String>()
    fun str(id:Int)=labels.getOrPut(id){context.getString(id)}
    fun box(x:Float,y:Float,width:Float,height:Float,color:Int,r:Float=10f) {
        rect.set(x,y,x+width,y+height)
        brush.style=Paint.Style.FILL; brush.color=color
        pen.drawRoundRect(rect,r,r,brush)
    }
    fun dot(x:Float,y:Float,r:Float,color:Int) {
        brush.color=color; brush.style=Paint.Style.FILL; pen.drawCircle(x,y,r,brush)
    }
    fun label(value:String,x:Float,y:Float,size:Float,color:Int=WHITE,align:Int=0,
              heavy:Boolean=false,limit:Float=1000f,italic:Boolean=false) {
        brush.style=Paint.Style.FILL; brush.color=color
        brush.textAlign=when(align){1->Paint.Align.CENTER;2->Paint.Align.RIGHT;else->Paint.Align.LEFT}
        brush.typeface=if(italic) display else if(heavy) bold else normal
        brush.textSize=size
        val width=brush.measureText(value)
        if(width>limit) brush.textSize=size*limit/width
        pen.drawText(value,x,y-(brush.ascent()+brush.descent())*0.5f,brush)
    }
    fun chip(x:Float,y:Float,b:Float,t:Float,title:String,fill:Int=FIELD,fg:Int=WHITE) {
        box(x,y,b,t,fill,9f)
        label(title,x+b/2,y+t/2,13f,fg,1,true,b-8)
    }
}
interface Underlay {
    fun paint(canvas:Canvas,art:TrackArt)
    fun release()
}
