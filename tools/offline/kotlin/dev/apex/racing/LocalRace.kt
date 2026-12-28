package dev.apex.racing

import android.app.Activity
import android.graphics.*
import android.os.Bundle
import dev.apex.scene.*

class RaceActivity : Activity() {
    private lateinit var session:Session
    override fun onCreate(state:Bundle?) {
        super.onCreate(state)
        session=Session(this,state)
        content(RaceBoard(session,CanvasRace(session)))
    }
    override fun onResume(){super.onResume();session.resume()}
    override fun onPause(){session.pause();super.onPause()}
    override fun onSaveInstanceState(out:Bundle){session.store(out);super.onSaveInstanceState(out)}
    override fun onDestroy(){session.dispose();super.onDestroy()}
}

/** Optional native Android preview when Google Maven and Maven Central are unavailable. */
class CanvasRace(private val session:Session):Underlay,Parts {
    private val atlas=Atlas(session.game)
    private val asphalt=session.activity.assets.open("asphalt.png").use{BitmapFactory.decodeStream(it)!!}
    private val texture=BitmapShader(asphalt,Shader.TileMode.REPEAT,Shader.TileMode.REPEAT).apply {
        setLocalMatrix(Matrix().apply{setScale(0.052f,0.052f)})
    }
    private val paint=Paint(Paint.ANTI_ALIAS_FLAG).apply{
        style=Paint.Style.STROKE;strokeJoin=Paint.Join.ROUND;strokeCap=Paint.Cap.ROUND
    }
    private val sections=session.game.track.sections.chunked(32).map { chunk->
        val p=Path()
        val bounds=RectF()
        val start=session.game.track.index(chunk.first().s+0.001)
        for(i in 0..chunk.size) {
            val pt=session.game.track[start+i].p
            if(i==0)p.moveTo(pt.x.toFloat(),pt.y.toFloat()) else p.lineTo(pt.x.toFloat(),pt.y.toFloat())
        }
        @Suppress("DEPRECATION")
        p.computeBounds(bounds,true)
        bounds.inset(-20f,-20f)
        Triple(bounds,p,chunk[chunk.size/2].p.width.toFloat())
    }
    private val visible=RectF()
    private lateinit var surface:Canvas
    override fun paint(canvas:Canvas,art:TrackArt) {
        surface=canvas
        val f=session.frame;val cam=f.camera
        val q=cam.scale/cam.density
        canvas.drawColor(if(q>0.42)when(f.track.id.substringBefore('-')){"uae"->0xffb49e7c.toInt();"netherlands"->0xff948e5d.toInt();"italy"->0xff486f43.toInt();"brazil"->0xff426e50.toInt();"hungary"->0xff737f48.toInt();else->0xff315c42.toInt()} else 0xff101b21.toInt())
        art.world(canvas,cam)
        if(q<0.44) {
            paint.strokeWidth=cam.mapWidth+3/q;paint.color=0xff0a1016.toInt()
            canvas.drawPath(art.center,paint)
            paint.strokeWidth=cam.mapWidth;paint.color=0xff75818e.toInt()
            canvas.drawPath(art.center,paint)
        } else {
            art.scenery.draw(canvas,cam,true)
            val w=cam.w/2/cam.scale; val h=cam.h/2/cam.scale
            visible.set(cam.x-w,cam.y-h,cam.x+w,cam.y+h)
            for(i in 0..2) {
                paint.color=when(i){0->0xff69766c.toInt();1->0xff879d89.toInt();else->0xff414449.toInt()}
                if(i==2 && q>1.3) paint.shader=texture
                for((area,path,width) in sections) if(RectF.intersects(visible,area)) {
                    paint.strokeWidth=width+when(i){0->8f;1->3f;else->0f}
                    canvas.drawPath(path,paint)
                }
                paint.strokeWidth=if(i==2)8f else 9.5f
                canvas.drawPath(art.pitPath(),paint)
                paint.shader=null
            }
        }
        canvas.restore()
        drawCars(f,this)
    }
    override fun draw(id:Int,x:Float,y:Float,length:Float,width:Float,rotation:Float,opacity:Float) {
        atlas.part(surface,id,x,y,length,width,rotation,opacity)
    }
    override fun release() {atlas.bitmap.recycle();asphalt.recycle()}
}
