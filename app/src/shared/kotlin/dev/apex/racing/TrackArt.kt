package dev.apex.racing

import android.graphics.*
import dev.apex.scene.Camera
import dev.apex.sim.*
import kotlin.math.*

/** Caches paths for the timing line, curbs, pit road and the ideal line. */
class TrackArt(val track:Circuit, physics:Dynamics,grid:List<Driver>) {
    val scenery=Surroundings(track,grid)
    val center=Path()
    private val colors=intArrayOf(0xff22d39a.toInt(),0xffffb020.toInt(),0xffff3045.toInt(),0xff22c7ff.toInt())
    private val lines=Array(4){Path()}
    private val edges=Path()
    private val kerbs=Array(2){Path()}
    private val pit=Path()
    private val pitEdge=Path()
    private val stripe=Path()
    private val boxes=Path()
    private val sample=Pose()
    private val scratch=Path()
    private val ink=Paint(Paint.ANTI_ALIAS_FLAG).apply {style=Paint.Style.STROKE; strokeJoin=Paint.Join.ROUND}
    private fun Path.to(s:Double,d:Double,move:Boolean=false) {
        val p=track.pose(s,d,sample)
        if(move) moveTo(p.x.toFloat(),p.y.toFloat()) else lineTo(p.x.toFloat(),p.y.toFloat())
    }
    init {
        for((i,a) in track.sections.withIndex()) {
            val b=track[i+1]
            center.to(a.s,0.0,i==0)
            for(sign in -1..1 step 2) {
                val edge=sign*(a.p.width/2-0.18)
                edges.to(a.s,edge,true)
                edges.to(b.s,sign*(b.p.width/2-0.18))
                if(abs(a.curvature)>0.0032){
                    val k=kerbs[(i/2)%2]
                    k.to(a.s,edge+sign*0.68,true); k.to(b.s,edge+sign*0.68)
                }
            }
            val change=physics.limit[(i+2)%track.sections.size]-physics.limit[i]
            val color=when {
                change< -0.22 -> 2
                change>0.1 -> 0
                abs(a.curvature)>0.003 -> 1
                else -> 3
            }
            lines[color].to(a.s,a.ideal,true)
            lines[color].to(b.s,b.ideal)
        }
        center.close()
        val p=track.pit
        for(i in p.entry.toInt()..p.exit.toInt() step 2) {
            val s=i.toDouble()
            val offset=p.lateral(s)
            pit.to(s,offset,i==p.entry.toInt())
            if(s>=p.entry+p.blend && s<=p.exit-p.blend) pitEdge.to(s,offset+sign(p.offset)*2.5,pitEdge.isEmpty)
        }
        for(i in -7..6) {
            stripe.to(0.0,i.toDouble(),true); stripe.to(0.0,i+0.5)
            stripe.to(0.6,i+0.5,true); stripe.to(0.6,i+1.0)
        }
        stripe.to(track.startOffset,-7.0,true); stripe.to(track.startOffset,7.0)
        for(i in 0..21){
            val s=track.startOffset-i*8
            val d=if(i%2==0) -2.7 else 2.7
            boxes.to(s-2,d-1.42,true); boxes.to(s+2.9,d-1.42)
            boxes.to(s+2.9,d+1.42); boxes.to(s-2,d+1.42)
        }
    }
    fun world(c:Canvas,cam:Camera) {
        c.save()
        c.translate(cam.w/2,cam.h/2); c.scale(cam.scale,cam.scale); c.translate(-cam.x,-cam.y)
    }
    private fun Canvas.line(path:Path,color:Int,width:Float) {
        ink.color=color; ink.strokeWidth=width; drawPath(path,ink)
    }
    fun marks(c:Canvas,cam:Camera) {
        world(c,cam)
        if(cam.scale/cam.density>0.52f) {
            c.line(pitEdge,0xffd0d5dd.toInt(),0.25f)
            c.line(kerbs[0],0xfffff8e9.toInt(),1.25f)
            c.line(kerbs[1],0xffda3245.toInt(),1.25f)
            c.line(edges,0xffefeee9.toInt(),0.22f)
            c.line(boxes,0xbbeef3f4.toInt(),0.16f)
            c.line(stripe,Color.WHITE,0.52f)
        }
        c.restore()
    }
    fun pitPath() = pit
    fun overlay(c:Canvas,session:Session) {
        val f=session.frame
        val cam=f.camera
        val mode=session.pathMode
        if(mode==0) return
        world(c,cam)
        val width=max(0.30f,1.8f*cam.density/cam.scale)
        if(mode==1) {
            for(i in 0..3)c.line(lines[i],colors[i],width)
        } else {
            val selected=cam.selected
            val other=f.indices[if(f.ranks[selected]==1)1 else f.ranks[selected]-2]
            for(k in 0..(if(mode==3)1 else 0)) {
                val id=if(k==0) selected else other
                val trail=session.trails
                scratch.rewind()
                synchronized(session) {
                    for(i in 0 until trail.size) {
                        if(i==0)scratch.moveTo(trail.x(id,i),trail.y(id,i))
                        else scratch.lineTo(trail.x(id,i),trail.y(id,i))
                    }
                }
                c.line(scratch,(f.grid[id].color and 0xffffff) or 0xb9000000.toInt(),width)
            }
        }
        c.restore()
    }
}
