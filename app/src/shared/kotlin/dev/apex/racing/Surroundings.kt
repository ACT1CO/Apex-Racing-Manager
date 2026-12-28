package dev.apex.racing

import android.graphics.*
import dev.apex.scene.Camera
import dev.apex.sim.*
import kotlin.math.*

class Surroundings(private val t:Circuit,grid:List<Driver>) {
    private val p=t.pit
    private val side=sign(p.offset)
    private val id=t.id.substringBefore('-')
    private val paint=Paint(Paint.ANTI_ALIAS_FLAG)
    private val random=java.util.Random(t.id.hashCode().toLong())
    private val teams=List(11){i->grid.first{it.teamId==i}}
    private val crowd=intArrayOf(0xfffaf0cf.toInt(),0xff19253c.toInt(),0xffcd3a32.toInt(),0xff418ccb.toInt(),
        when(id){"netherlands"->0xffff7a15.toInt();"italy"->RED;"brazil"->GOLD;else->WHITE})
    private val stands=mutableListOf<Pose>()
    private val trees=mutableListOf<Pose>()
    private val garages=List(11){t.pose(p.stall(it),p.apron,Pose())}
    private val guard=Path()
    private val concrete=Path()
    private val sand=Path()
    private val temp=Pose()
    private fun Path.point(s:Double,d:Double,start:Boolean){
        t.pose(s,d,temp)
        if(start)moveTo(temp.x.toFloat(),temp.y.toFloat()) else lineTo(temp.x.toFloat(),temp.y.toFloat())
    }
    private fun clear(pt:Pose,r:Double)=t.sections.none {
        val dx=it.p.x-pt.x;val dy=it.p.y-pt.y
        abs(dx)<r && dx*dx+dy*dy<r*r
    }
    init {
        for(i in -85..85) concrete.point(p.stall(5)+i,p.apron,i == -85)
        for(i in -6..5)stands.add(t.pose(p.stall(5)+i*21,-side*24,Pose()))
        if(id=="italy")for(i in 7..17)stands.add(t.pose(i*21.0,-side*24,Pose()))
        for((i,a) in t.sections.withIndex()){
            val s=t.gap(a.s)
            val near=s in p.entry-25..p.exit+25
            for(sign in listOf(-1.0,1.0)){
                if(near && sign==side)continue
                val outside=a.curvature*sign< -0.003
                val edge=a.p.width/2
                if(outside && !near && abs(a.curvature)<0.04){
                    sand.point(a.s,sign*(edge+6),true)
                    sand.point(a.s+t.ds,sign*(edge+6),false)
                }
                if(!outside && abs(a.curvature)<0.022) {
                    guard.point(a.s,sign*(edge+6),true)
                    guard.point(a.s+t.ds,sign*(edge+6),false)
                }
                if(near)continue
                if(i%12==0 && abs(a.curvature)<0.005 && (i/48)%5==0 && sign*side<0){
                    val pt=t.pose(a.s,sign*26,Pose())
                    if(clear(pt,24.0))stands.add(pt)
                } else if(i%3==0 && random.nextDouble() < when(id){"spa","italy"->0.94;"uae"->0.12;else->0.52}){
                    val pt=t.pose(a.s,sign*(34+random.nextDouble()*42),Pose())
                    if(clear(pt,18.0))trees.add(pt)
                }
            }
        }
    }
    private fun Canvas.stroke(path:Path,color:Int,width:Float){
        paint.style=Paint.Style.STROKE;paint.color=color;paint.strokeWidth=width;drawPath(path,paint)
    }
    fun draw(c:Canvas,cam:Camera,ground:Boolean) {
        val q=cam.scale/cam.density
        if(q<0.44f)return
        fun visible(pt:Pose)=abs(pt.x-cam.x)<cam.w/2/cam.scale+22 && abs(pt.y-cam.y)<cam.h/2/cam.scale+22
        fun rect(x:Float,y:Float,w:Float,h:Float,color:Int){
            paint.color=color;c.drawRect(x,y,x+w,y+h,paint)
        }
        fun local(pt:Pose){
            c.save();c.translate(pt.x.toFloat(),pt.y.toFloat());c.rotate(Math.toDegrees(pt.angle).toFloat())
        }
        if(ground){
            c.stroke(sand,when(id){"uae"->0xff49b2bc.toInt();"brazil"->0xff499c7d.toInt();else->0xffbcab89.toInt()},8f)
            c.stroke(guard,0xff293a39.toInt(),1.15f)
            c.stroke(guard,0xffb3bec2.toInt(),0.45f)
            c.stroke(concrete,0xff666b70.toInt(),8.2f)
        }
        paint.style=Paint.Style.FILL
        for((i,pt) in trees.withIndex())if(visible(pt)){
            val x=pt.x.toFloat();val y=pt.y.toFloat();val r=2.8f+i%5*0.52f
            paint.color=0x65071118;c.drawCircle(x+1.6f,y+2,r,paint)
            paint.color=if(id=="netherlands")0xff777b45.toInt() else 0xff173e31.toInt()
            c.drawCircle(x,y,r,paint)
            paint.color=if(id=="netherlands")0xffb7a16c.toInt() else 0xff386b43.toInt()
            c.drawCircle(x-0.8f,y-0.9f,r*0.73f,paint)
        }
        for((i,pt) in stands.withIndex())if(visible(pt)){
            local(pt);c.scale(1f,side.toFloat())
            rect(-9f,-6f,21f,19f,0x77071018)
            rect(-10f,-9f,20f,18f,0xffaebac4.toInt())
            rect(-9.7f,-8.7f,19.4f,17f,0xff344455.toInt())
            repeat(9){r->
                val y=7f-r*1.52f
                rect(-9.6f,y,19.2f,0.9f,crowd[if(r%3==0)4 else 3])
                if(q>1.3f)repeat(21){j->
                    val n=(r*193+j*37+i*29+j*r)%13
                    if(n!=0){
                        paint.color=crowd[if(n>7)4 else n%4]
                        c.drawCircle(-9f+j*0.9f,y,0.42f,paint)
                    }
                }
            }
            rect(-0.65f,-7f,1.3f,15f,0xff9fa9ae.toInt())
            rect(-10f,-9f,20f,4f,0xffdce4e5.toInt())
            rect(-10f,-5f,20f,0.7f,0x88091122.toInt())
            rect(-10f,8f,20f,1f,crowd[4])
            c.restore()
        }
        for((i,pt) in garages.withIndex())if(visible(pt)){
            local(pt)
            val team=teams[i]
            c.save();c.scale(1f,side.toFloat())
            rect(-6.9f,3.8f,13.8f,14f,0xff172332.toInt())
            rect(-6.7f,6f,13.4f,11.5f,0xff98a6ae.toInt())
            rect(-6.7f,4f,13.4f,2f,team.color)
            rect(-6f,7f,12f,5f,FIELD)
            repeat(3){rect(-5.4f+it*4,13f,3f,2.4f,0xff6a757c.toInt())}
            rect(-3.7f,2f,7.4f,0.28f,team.color)
            rect(-3.7f,-2f,0.25f,4f,WHITE);rect(3.45f,-2f,0.25f,4f,WHITE)
            for(x in listOf(-2.1f,1.6f)){
                paint.color=team.color;c.drawCircle(x,3f,0.48f,paint)
                paint.color=BG;c.drawCircle(x+0.9f,3f,0.4f,paint)
            }
            c.restore()
            paint.color=WHITE;paint.textSize=1.65f;paint.textAlign=Paint.Align.CENTER;paint.isFakeBoldText=true
            val name=team.team.take(12)
            paint.textSize*=min(1f,11f/paint.measureText(name))
            c.drawText(name,0f,9.5f*side.toFloat()+0.55f,paint)
            c.restore()
        }
    }
}
