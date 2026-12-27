package dev.apex.racing

import android.graphics.*
import dev.apex.sim.Driver
import kotlin.math.*

class Atlas(val game:Game) {
    val bitmap=game.context.assets.open("cars.png").use { BitmapFactory.decodeStream(it)!! }
    val parts=Array(23){id ->
        if(id==22)Rect(1620,8,1690,40) else {
            val x=8+(id%3)*528;val y=8+(id/3)*208
            Rect(x,y,x+512,y+192)
        }
    }
    private val dst=RectF()
    private val paint=Paint(Paint.ANTI_ALIAS_FLAG or Paint.FILTER_BITMAP_FLAG)
    private val black=PorterDuffColorFilter(Color.BLACK,PorterDuff.Mode.SRC_IN)
    fun part(c:Canvas,id:Int,x:Float,y:Float,l:Float,b:Float,a:Float,alpha:Float) {
        c.save();c.translate(x,y);c.rotate(a*57.29578f)
        dst.set(-l/2,-b/2,l/2,b/2)
        paint.colorFilter=if(id == -2) black else null
        paint.alpha=(alpha*255).toInt().coerceIn(0,255)
        c.drawBitmap(bitmap,parts[when(id){-1->22;-2->0;else->id}],dst,paint)
        c.restore()
    }
}
class Poster(val game:Game):Draw(game.context) {
    private val atlas=game.atlas
    private val circuit=game.track
    private val date=game.names(R.array.dates)[game.event.ordinal]
    private val venue=game.venue()
    private val country=game.names(R.array.events)[game.event.ordinal]
    private val path=Path()
    private val ink=Paint(Paint.ANTI_ALIAS_FLAG)
    var driver:Driver=game.pair().first()
        set(value){field=value;invalidate()}
    init {
        game.track.sections.forEachIndexed { index,s ->
            if(index==0)path.moveTo(s.p.x.toFloat(),s.p.y.toFloat()) else path.lineTo(s.p.x.toFloat(),s.p.y.toFloat())
        }
        path.close()
    }
    override fun onDraw(canvas:Canvas){
        pen=canvas;canvas.save();canvas.scale(dpi,dpi)
        val accent=driver.color
        ink.shader=LinearGradient(0f,h,w,0f,SHEET,Color.rgb(Color.red(accent)/3+10,
            Color.green(accent)/3+12,Color.blue(accent)/3+18),Shader.TileMode.CLAMP)
        canvas.drawRoundRect(0f,0f,w,h,16f,16f,ink)
        ink.shader=null
        val t=circuit
        canvas.save()
        val k=min(w*0.39f/(t.right-t.left).toFloat(),h*0.88f/(t.bottom-t.top).toFloat())
        canvas.translate(w*0.79f,h*0.5f)
        canvas.scale(k,k);canvas.translate(-(t.left+t.right).toFloat()/2,-(t.top+t.bottom).toFloat()/2)
        ink.style=Paint.Style.STROKE; ink.strokeWidth=3.0f/k; ink.color=0xbbffffff.toInt()
        canvas.drawPath(path,ink)
        val p=t.at(0.0).p
        ink.style=Paint.Style.FILL; ink.color=RED;canvas.drawCircle(p.x.toFloat(),p.y.toFloat(),5f/k,ink)
        canvas.restore()
        label(date,17f,21f,11f,accent,0,true)
        label(country,16f,49f,24f,WHITE,0,true,w*0.60f)
        label(venue,17f,73f,14f,MUTE)
        val len=min(w*0.59f,h*1.07f)
        canvas.save();canvas.translate(w*0.325f,h*0.695f);canvas.rotate(-9f)
        val s=len/5.4f
        atlas.part(canvas,-2,3f,7f,len,2.025f*s,0f,0.65f)
        atlas.part(canvas,driver.id,0f,0f,len,2.025f*s,0f,1f)
        for(i in 0..3)atlas.part(canvas,-1,(if(i<2)-1.84f else 1.50f)*s,(if(i%2==0)-0.78f else 0.78f)*s,0.72f*s,0.33f*s,0f,1f)
        canvas.restore()
        label(context.getString(R.string.track_stats,t.length.toInt(),t.turns.size),17f,h-15,11f,WHITE,0,false,w*0.75f)
        canvas.restore()
    }
}
