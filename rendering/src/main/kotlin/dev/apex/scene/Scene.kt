package dev.apex.scene

import dev.apex.sim.*
import kotlin.math.*

class Camera(val track: Circuit) {
    var w = 1f
    var h = 1f
    var x = (track.left+track.right).toFloat()/2
    var y = (track.top+track.bottom).toFloat()/2
    var scale = 1f
    var fit = 1f
    var maxZoom = 80f
    var density = 1f
    var selected = 0
    var follow = false
    var overview = true
    private var vx = 0f
    private var vy = 0f
    fun resize(width: Int,height: Int,dpi: Float) {
        w=width.toFloat(); h=height.toFloat(); density=dpi
        fit=min(w*0.86f/(track.right-track.left).toFloat(),h*0.81f/(track.bottom-track.top).toFloat())
        maxZoom=min(w,h)/11f
        if(overview) reset() else scale=scale.coerceIn(fit,maxZoom)
    }
    fun reset() {
        follow=false; overview=true
        x=(track.left+track.right).toFloat()/2
        y=(track.top+track.bottom).toFloat()/2
        scale=fit; vx=0f; vy=0f
    }
    fun px(u:Double) = (u.toFloat()-x)*scale+w/2
    fun py(v:Double) = (v.toFloat()-y)*scale+h/2
    fun zoom(factor: Float, focusX: Float,focusY: Float) {
        val old=scale
        scale=(scale*factor).coerceIn(fit,maxZoom)
        if(scale==fit) { reset(); return }
        overview=false
        if (!follow) {
            x+=(focusX-w/2)*(1/old-1/scale)
            y+=(focusY-h/2)*(1/old-1/scale)
        }
        clamp()
    }
    fun pan(dx: Float,dy: Float) {
        follow=false; overview=false; vx=0f; vy=0f
        x+=dx/scale; y+=dy/scale
        clamp()
    }
    fun fling(dx: Float,dy: Float) { vx=dx/scale; vy=dy/scale }
    fun select(id: Int,frame: Frame) {
        selected=id; overview=false; follow=true
        scale=max(scale,min(w,h)/46f)
        x=frame.poses[id].x.toFloat(); y=frame.poses[id].y.toFloat()
        vx=0f; vy=0f
    }
    fun update(frame: Frame,dt: Float) {
        if(follow) {
            val p=frame.poses[selected]
            x=p.x.toFloat(); y=p.y.toFloat()
        } else {
            x+=vx*dt; y+=vy*dt
            val decay=exp(-6f*dt)
            vx*=decay; vy*=decay
            clamp()
        }
    }
    private fun clamp() {
        x=x.coerceIn(track.left.toFloat()-30,track.right.toFloat()+30)
        y=y.coerceIn(track.top.toFloat()-30,track.bottom.toFloat()+30)
    }
    val carAlpha get() = ((scale*5.4f/density-4f)/6f).coerceIn(0f,1f)
    val mapWidth get() = (5f*density/scale).coerceAtLeast(0f)
}

/** The renderer reads this presentation buffer only, never advances the race. */
class Frame(val track: Circuit, val grid: List<Driver>) {
    val camera=Camera(track)
    val poses=Array(grid.size){Pose()}
    val speeds=DoubleArray(grid.size)
    val distances=DoubleArray(grid.size)
    val tires=Array(grid.size){Rubber.MEDIUM}
    val rubber=IntArray(grid.size)
    val battery=IntArray(grid.size)
    val pace=IntArray(grid.size)
    val rival=IntArray(grid.size){-1}
    val gap=DoubleArray(grid.size)
    val lapDelta=DoubleArray(grid.size)
    val swing=DoubleArray(grid.size)
    val notice=BooleanArray(grid.size)
    val burst=IntArray(grid.size)
    val defense=BooleanArray(grid.size)
    val locked=BooleanArray(grid.size)
    val service=IntArray(grid.size)
    val pits=IntArray(grid.size)
    val ranks=IntArray(grid.size)
    val indices=IntArray(grid.size)
    val steer=FloatArray(grid.size)
    var lap=1
    var elapsed=0.0
    var done=false
    var overtaker=-1
    var passTime=0.0
    fun sample(race: Race,alpha: Double) {
        for ((i,c) in race.cars.withIndex()) {
            val s=c.prevS+(c.s-c.prevS)*alpha
            val d=c.prevD+(c.d-c.prevD)*alpha
            val p=track.pose(s,d,poses[i])
            p.angle+=c.yaw
            steer[i]=atan(3.35*track.at(s).curvature).toFloat()
            val st=c.strategy
            tires[i]=st.tire; rubber[i]=(100*st.rubber).roundToInt()
            battery[i]=(100*st.charge).roundToInt();pace[i]=st.livePace.ordinal
            if(st.player){
                val b=race.opponent(c)
                rival[i]=b.driver.id;gap[i]=race.interval(c,b)
                lapDelta[i]=if(c.timing.lastLap>0 && b.timing.lastLap>0 && c.lap==b.lap)
                    b.timing.lastLap-c.timing.lastLap else Double.NaN
                val d=c.duel
                notice[i]=d.settled>=0 && race.elapsed-d.settled<16
                swing[i]=d.after-d.before
                burst[i]=ceil(st.burst).toInt()
                defense[i]=if(st.burst>0)st.defending else c.rank<=race.objective
                locked[i]=st.onLane || st.lift || c.done || st.charge<0.15
            }
            service[i]=ceil(st.timer*10).toInt()
            pits[i]=if(st.onLane) -1 else st.stop
            speeds[i]=c.v; distances[i]=s; ranks[i]=c.rank; indices[c.rank-1]=i
        }
        lap=race.lap; elapsed=race.elapsed; done=race.finished
        overtaker=race.lastPass; passTime=race.lastPassTime
    }
}

/** Fixed capacity, chronological sample access without allocating point objects. */
class Trails(count: Int) {
    private val n=320
    private var head=0
    var size=0
        private set
    private val paths=Array(count){ FloatArray(n*2) }
    private val point=Pose()
    fun append(race: Race) {
        for ((i,c) in race.cars.withIndex()) {
            race.track.pose(c.s,c.d,point)
            paths[i][head*2]=point.x.toFloat()
            paths[i][head*2+1]=point.y.toFloat()
        }
        head=(head+1)%n; size=min(n,size+1)
    }
    fun x(id: Int,j: Int)=paths[id][2*((head+n-size+j)%n)]
    fun y(id: Int,j: Int)=paths[id][2*((head+n-size+j)%n)+1]
}

interface Parts {
    fun draw(id:Int,x:Float,y:Float,length:Float,width:Float,rotation:Float,opacity:Float)
}

fun drawCars(f: Frame, canvas: Parts) {
    val cam=f.camera
    val opacity=cam.carAlpha
    if(opacity==0f) return
    val k=cam.scale
    for ((id,p) in f.poses.withIndex()) {
        val x=cam.px(p.x); val y=cam.py(p.y)
        if (x< -4*k || y< -4*k || x>cam.w+4*k || y>cam.h+4*k) continue
        val a=p.angle.toFloat()
        val u=cos(a)*k; val v=sin(a)*k
        canvas.draw(-2,x+k*0.11f,y+k*0.18f,5.4f*k,2.025f*k,a,opacity*0.6f)
        canvas.draw(id,x,y,5.4f*k,2.025f*k,a,opacity)
        for(i in 0..3) {
            val r=if(i<2) -1.84f else 1.50f
            val d=if(i%2==0) -0.78f else 0.78f
            canvas.draw(-1,x+r*u-d*v,y+r*v+d*u,0.72f*k,if(i<2)0.34f*k else 0.29f*k,
                if(i<2)a else a+f.steer[id],opacity)
        }
    }
}
