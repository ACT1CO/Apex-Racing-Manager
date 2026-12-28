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
    var panel=0
        set(value){field=value;invalidate()}
    private fun workshop() {
        val cup=game.cup?:return
        pen.save()
        val k=min(w/340f,h/198f)
        pen.translate(w/2-170*k,h/2-99*k);pen.scale(k,k)
        for(i in 0..15)box(10f+i*21,9f,0.6f,180f,0x18ffffff,0f)
        for(i in 0..8)box(10f,13f+i*21,320f,0.6f,0x18ffffff,0f)
        if(panel==1) {
            val len=248f
            val scale=len/5.4f
            pen.save();pen.translate(170f,99f)
            atlas.part(pen,-2,2f,6f,len,scale*2.025f,0f,0.7f)
            atlas.part(pen,driver.id,0f,0f,len,scale*2.025f,0f,1f)
            for(i in 0..3)atlas.part(pen,-1,(if(i<2)-1.84f else 1.5f)*scale,(if(i%2==0)-0.78f else 0.78f)*scale,0.72f*scale,0.33f*scale,0f,1f)
            pen.restore()
            val names=game.names(R.array.upgrades)
            for(i in 0..3) {
                val x=if(i%2==0)20f else 213f
                val y=if(i<2)19f else 164f
                val level=cup.levels[i]
                val color=if(level==0)MUTE else GREEN
                label(names[i],x,y,12f,WHITE,0,true,106f)
                repeat(4){box(x+it*24,y+10,21f,4f,if(it<level)GREEN else 0x55ffffff,2f)}
                val px=floatArrayOf(123f,281f,85f,239f)[i]
                val py=floatArrayOf(94f,75f,135f,135f)[i]
                ink.strokeWidth=1f;ink.color=color
                pen.drawLine(px,py,px,if(i<2)37f else 151f,ink)
                dot(px,py,5f,BG);dot(px,py,3f,color)
            }
        } else {
            fun face(color:Int,vararg a:Float) {
                val p=Path();p.moveTo(a[0],a[1])
                for(i in 2 until a.size step 2)p.lineTo(a[i],a[i+1])
                p.close();ink.color=color;pen.drawPath(p,ink)
            }
            for(i in 0..3) {
                pen.save();pen.translate(90f+160*(i%2),65f+90*(i/2))
                val active=cup.built[i]
                val pending=cup.construction==i
                val color=if(active)GREEN else if(pending)GOLD else MUTE
                face(0xff0d1822.toInt(),-72f,0f,-8f,-31f,72f,-4f,8f,27f)
                face(0xff3a4855.toInt(),-66f,0f,-8f,-28f,66f,-4f,8f,24f)
                if(active || pending) {
                    val z=if(pending)6f else 18f+i*2
                    face(0xff172332.toInt(),-50f,-1f,-50f,-1-z,10f,18-z,10f,18f)
                    face(0xff273849.toInt(),10f,18f,10f,18-z,50f,-1-z,50f,-1f)
                    face(if(pending)GOLD else 0xff9caebd.toInt(),-50f,-1-z,-10f,-20-z,50f,-1-z,10f,18-z)
                    if(active){
                        repeat(7){j->box(-47f+j*8,3-z+j*2.5f,6f,5f,color,0f)}
                        repeat(4){j->box(14f+j*9,16-z-j*4.2f,6f,z-6,0xff0a1422.toInt(),0f)}
                        pen.translate(0f,-z);pen.skew(0f,0.32f)
                        when(i) {
                            0->repeat(4){box(-18f+it*9,-7f,6f,14f,FIELD,1f)}
                            1->{dot(0f,0f,11f,FIELD);dot(0f,0f,7f,BLUE);dot(0f,0f,3f,BG)}
                            2->repeat(3){dot(-13f+it*13,0f,6f,FIELD);dot(-13f+it*13,-2f,4f,WHITE)}
                            else->box(-22f,-6f,44f,12f,ACTIVE,2f)
                        }
                    } else {box(-29f,-37f,3f,36f,GOLD);box(-39f,-37f,65f,3f,GOLD);box(21f,-35f,1f,16f,WHITE)}
                } else {
                    label("+",0f,-3f,24f,color,1,true)
                }
                pen.restore()
                label("0${i+1}   "+listOf("Стенд","Аэротруба","Лаборатория","Академия")[i],90f+160*(i%2),99f+90*(i/2),12f,color,1,true)
            }
        }
        pen.restore()
    }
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
        if(panel!=0){workshop();canvas.restore();return}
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
