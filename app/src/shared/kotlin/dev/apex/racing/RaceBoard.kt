package dev.apex.racing

import android.graphics.*
import android.view.*
import dev.apex.sim.Dynamics
import kotlin.math.*

class RaceBoard(val session:Session,private val underlay:Underlay?=null):Draw(session.activity) {
    private val venue=session.game.venue()
    private val paceNames=session.game.names(R.array.pace_names)
    private val f=session.frame
    private val cam=f.camera
    private val art=TrackArt(f.track,Dynamics(f.track),f.grid)
    private val turns=f.track.turns.mapIndexed { i,s ->
        f.track.pose(s,0.0,dev.apex.sim.Pose()) to "T${i+1}"
    }
    private var lastTime=System.nanoTime()
    private var leaving=false
    private var handlingCall=false
    private val quickOrders get()=session.tactics && !session.showTable && !compact && session.rate.value>0
    private val promptY get()=h-card-56f
    private fun promptVisible()=session.tactics && !compact && session.rate.value==0 &&
        !session.hidden && !session.showTable && !f.done
    private var firstRow=0
    private val rateList=intArrayOf(1,2,4,8,16,32)
    private val paths=intArrayOf(R.string.paths,R.string.ideal,R.string.actual,R.string.compare)
    private val placed=Array(22){RectF()}
    private val badge=RectF()
    private val names=Array(22){i->Array(22){r->"${r+1}  ${f.grid[i].code}"}}
    private val compact get() = h<450
    private val top get()=if(compact) 46f else 84f
    private val card get()=if(compact) 49f else 78f
    private val rows get() = max(1,min(22,((h-card-top-12)/32).toInt()))
    private val toolbar get()=if(compact) h-card-43 else 48f
    private var debug=false
    private var frames=0
    private var lastFps=0
    private var fpsAt=lastTime
    private var scrolling=0f
    private var pinching=false
    private val gestures=GestureDetector(context,object:GestureDetector.SimpleOnGestureListener(){
        override fun onDown(e:MotionEvent)=true
        override fun onSingleTapConfirmed(e:MotionEvent):Boolean {
            if(!pinching) tap(e.x/dpi,e.y/dpi)
            return true
        }
        override fun onLongPress(e:MotionEvent) {
            if(e.y/dpi<48) debug=!debug
        }
        override fun onDoubleTap(e:MotionEvent):Boolean {
            val x=e.x/dpi; val y=e.y/dpi
            if(!session.hidden && (y<top || y>h-card || (y in toolbar..toolbar+36))) {
                tap(x,y); return true
            }
            synchronized(f) {
                val id=hit(x,y)
                if(id!=null) cam.select(id,f) else cam.zoom(4f,e.x,e.y)
            }
            return true
        }
        override fun onScroll(e1:MotionEvent?,e2:MotionEvent,dx:Float,dy:Float):Boolean {
            if(pinching) return true
            if(!session.hidden && session.showTable && (e1?.x ?: e2.x)<150*dpi) {
                scrolling+=dy/dpi
                val count=(scrolling/32).toInt()
                scrolling-=32*count
                firstRow=(firstRow+count).coerceIn(0,22-rows)
            } else synchronized(f) {cam.pan(dx,dy)}
            return true
        }
        override fun onFling(e1:MotionEvent?,e2:MotionEvent,dx:Float,dy:Float):Boolean {
            if(!pinching && !session.showTable) synchronized(f){cam.fling(-dx,-dy)}
            return true
        }
    })
    private val pinch=ScaleGestureDetector(context,object:ScaleGestureDetector.SimpleOnScaleGestureListener(){
        override fun onScale(detector:ScaleGestureDetector):Boolean {
            synchronized(f){cam.zoom(detector.scaleFactor,detector.focusX,detector.focusY)}
            return true
        }
    }).apply {isQuickScaleEnabled=false}

    override fun onTouchEvent(event:MotionEvent):Boolean {
        if(event.actionMasked==MotionEvent.ACTION_DOWN)pinching=false
        if(event.pointerCount>1)pinching=true
        pinch.onTouchEvent(event)
        gestures.onTouchEvent(event)
        return true
    }
    private fun hit(x:Float,y:Float):Int? {
        var best=max(16f,cam.scale*2.7f/dpi)
        var id:Int?=null
        for((i,p) in f.poses.withIndex()) {
            if(placed[i].contains(x,y))return i
            val distance=hypot(x-cam.px(p.x)/dpi,y-cam.py(p.y)/dpi)
            if(distance<best){ best=distance;id=i }
        }
        return id
    }
    private fun choose(id:Int) {
        synchronized(f){cam.select(id,f)}
        session.showTable=false
    }
    private fun tap(x:Float,y:Float) {
        if(session.hidden) {
            if(y<55 && x>w-106) session.hidden=false
            else hit(x,y)?.let(::choose)
            return
        }
        when {
            y<46 -> when {
                x<67 -> session.exit()
                x>w-65 -> session.play(rateList[(rateList.indexOf(session.lastSpeed)+1)%rateList.size])
                x>w-142 -> session.toggle()
            }
            promptVisible() && y in promptY..promptY+46 && abs(x-w/2)<120 -> session.toggle()
            quickOrders && y in (h-card-44)..(h-card) -> {
                val id=session.pair[if(x<w/2)0 else 1].id
                choose(id)
                if(!f.locked[id])session.burst(id)
            }
            session.tactics && !session.showTable && !compact && y in (top+35)..(top+99) && x<w-142 -> {
                choose(session.pair[if(cam.selected==session.pair[0].id)1 else 0].id)
            }
            y>h-card -> {
                val id=session.pair[if(x<w/2)0 else 1].id
                choose(id)
                if(session.tactics) session.command(id)
            }
            y in toolbar..toolbar+37 -> when((4*x/w).toInt()) {
                0 -> {session.showTable=!session.showTable;firstRow=0}
                1 -> session.pathMode=(session.pathMode+1)%paths.size
                2 -> synchronized(f){cam.reset()}
                3 -> session.hidden=true
            }
            session.showTable && x<150 && y>=top && y<top+32*rows -> {
                val row=firstRow+((y-top)/32).toInt()
                if(row in f.indices.indices)choose(f.indices[row])
            }
            else -> hit(x,y)?.let(::choose)
        }
    }
    private var initialView=true
    override fun onSizeChanged(width:Int,height:Int,oldWidth:Int,oldHeight:Int) {
        synchronized(f){
            cam.resize(width,height,dpi)
            if(initialView && width>0 && height>0){
                initialView=false
                cam.select(cam.selected,f)
                cam.scale=max(cam.fit,min(width,height)/98f)
            }
        }
        firstRow=firstRow.coerceIn(0,22-rows)
    }
    override fun onDraw(canvas:Canvas) {
        val now=System.nanoTime()
        pen=canvas
        synchronized(f) {
            session.sample()
            cam.update(f,((now-lastTime)/1e9f).coerceIn(0f,0.12f))
        }
        lastTime=now; frames++
        if(now-fpsAt>=1_000_000_000L){lastFps=frames;frames=0;fpsAt=now}
        underlay?.paint(canvas,art)
        if(underlay==null){art.world(canvas,cam);art.scenery.draw(canvas,cam,false);canvas.restore()}
        art.marks(canvas,cam)
        art.overlay(canvas,session)
        canvas.save();canvas.scale(dpi,dpi)
        if(!session.hidden && cam.scale/dpi in 0.33f..4.5f) {
            for((point,name) in turns) {
                val x=cam.px(point.x)/dpi
                val y=cam.py(point.y)/dpi
                if(x !in -60f..w+60 || y !in 0f..h) continue
                val margin=cam.scale/dpi*10+18
                val tx=x+sin(point.angle).toFloat()*margin
                val ty=y-cos(point.angle).toFloat()*margin
                box(tx-15,ty-9,30f,18f,0xcd0b0d12.toInt(),5f)
                label(name,tx,ty,10f,BLUE,1,true)
            }
        }
        markers()
        if(!session.hidden) controls() else chip(w-95,8f,87f,36f,str(R.string.show))
        canvas.restore()
        val call=session.prompt
        if(call>=0 && !leaving && !handlingCall) {
            handlingCall=true
            post {
                if(isAttachedToWindow && !session.activity.isFinishing && session.prompt==call)session.command(call)
                handlingCall=false
            }
        }
        if(f.done && !leaving){leaving=true; post {session.exit()}; return}
        if(session.game.fps==30)postInvalidateDelayed(30) else postInvalidateOnAnimation()
    }
    private fun markers() {
        for(r in placed)r.setEmpty()
        val alpha=((1-cam.carAlpha)*255).toInt()
        for(n in -1..21) {
            val i=if(n<0) cam.selected else f.indices[n]
            if(n>=0 && i==cam.selected) continue
            val p=f.poses[i]
            val x=cam.px(p.x)/dpi;val y=cam.py(p.y)/dpi
            if(x< -18 || x>w+18 || y< -18 || y>h+18)continue
            val d=f.grid[i]
            if(alpha>0) {
                dot(x,y,5.6f,Color.argb(alpha,9,13,18))
                dot(x,y,4.2f,Color.argb(alpha,Color.red(d.color),Color.green(d.color),Color.blue(d.color)))
            }
            if(cam.carAlpha>=1 && (session.hidden || cam.scale/dpi>14 || f.pits[i]==-1 && i!=cam.selected))continue
            val title=names[i][f.ranks[i]-1]
            val bw=50f
            val left=(x-bw/2).coerceIn(2f,w-bw-2)
            val delta=max(9f,cam.scale/dpi*2.75f)
            for (step in 0..3) {
                val yy=if(step%2==0)y-delta-17f-step/2*18 else y+delta+step/2*18
                badge.set(left,yy,left+bw,yy+16)
                if(yy<1 || yy>h-17 || placed.any{!it.isEmpty && RectF.intersects(it,badge)}) continue
                box(left,yy,bw,16f,if(i==cam.selected) d.color else 0xea0b0d12.toInt(),4f)
                label(title,left+bw/2,yy+8,10.5f,if(i==cam.selected) BG else WHITE,1,true)
                placed[i].set(badge);break
            }
        }
    }
    private fun controls() {
        val rate=session.rate.value
        box(0f,0f,w,top,0xf50b0d12.toInt(),0f)
        chip(6f,6f,56f,34f,str(R.string.menu))
        label(venue,72f,15f,14f,WHITE,0,true,w-218)
        label(context.getString(R.string.lap,f.lap,session.laps),72f,32f,12f,MUTE,0,false,w-218)
        chip(w-140,6f,72f,34f,str(if(rate==0) R.string.play else R.string.pause),if(rate==0) RED else FIELD)
        chip(w-62,6f,56f,34f,"×${session.lastSpeed}",FIELD,BLUE)
        val quarter=w/4
        for(i in 0..3) {
            val title=when(i){0->R.string.positions;1->paths[session.pathMode];2->R.string.map;else->R.string.hide}
            chip(quarter*i+4,toolbar,quarter-8,32f,str(title),SHEET,
                if(i==1 && session.pathMode!=0 || i==0 && session.showTable) BLUE else WHITE)
        }
        if(session.showTable) {
            box(5f,top,142f,rows*32f,0xf3151922.toInt(),9f)
            for(j in 0 until rows) {
                val pos=firstRow+j
                val id=f.indices[pos]; val cy=top+j*32+16
                val d=f.grid[id]
                if(id==cam.selected) box(5f,cy-15,142f,30f,FIELD,6f)
                label((pos+1).toString(),22f,cy,12f,WHITE,2)
                box(28f,cy-8,3f,16f,d.color,1f)
                label(d.code,39f,cy,13f,WHITE,0,true)
                label(if(pos==0)str(R.string.leader) else context.getString(R.string.meters,
                    (f.distances[f.indices[0]]-f.distances[id]).roundToInt().coerceAtLeast(0)),138f,cy,11f,MUTE,2,false,64f)
            }
        } else if(!compact && f.elapsed<4 && rate==0) {
            label(str(if(session.tactics)R.string.hud_hint else R.string.hint),w/2,top+18,12f,WHITE,1,false,w-22)
        } else if(f.overtaker>=0 && f.elapsed-f.passTime<2.8) {
            val id=f.overtaker
            box(w/2-106,top+5,212f,26f,0xf2151922.toInt(),13f)
            label(context.getString(R.string.pass,f.grid[id].name,f.ranks[id]),w/2,top+18,12f,GREEN,1,true,197f)
        }
        if(session.tactics && !session.showTable && !compact && (rate>0 || f.elapsed>=4) &&
            (f.overtaker<0 || f.elapsed-f.passTime>=2.8)) {
            val a=f.ranks[session.pair[0].id];val b=f.ranks[session.pair[1].id]
            val target=session.game.cup!!.target
            box(w/2-124,top+5,248f,26f,0xee0b0d12.toInt(),13f)
            label(context.getString(R.string.hud_team,target,a,b),w/2,top+18,12f,
                if(min(a,b)<=target)GREEN else WHITE,1,true,236f)
        }
        if(cam.follow) {
            val i=cam.selected
            box(w-133,top+40,126f,45f,0xec151922.toInt())
            label("P${f.ranks[i]}  ${f.grid[i].name}",w-16,top+53,12f,WHITE,2,true,111f)
            val service=f.service[i]
            val speed=when {
                service>0 -> "Шины   ${service/10},${service%10} с"
                f.pits[i]==-1 && f.speeds[i]<0.1 -> "Ждёт выезда"
                else -> context.getString(R.string.speed,(f.speeds[i]*3.6).roundToInt())
            }
            label(speed,w-16,top+72,15f,if(service>0)GOLD else BLUE,2,true,112f)
        }
        if(session.tactics && !compact && !session.showTable && w>275) {
            val i=if(f.rival[cam.selected]>=0)cam.selected else session.pair[0].id
            val b=f.rival[i]
            if(b>=0){
                val x=8f;val y=top+39;val width=min(w-150f,238f)
                val gap=f.gap[i]
                val fg=if(gap>=0)GREEN else GOLD
                val delta=f.lapDelta[i]
                box(x,y,width,58f,0xee101620.toInt())
                box(x,y+6,3f,46f,fg)
                label("P${f.ranks[i]} ${f.grid[i].code}   /   P${f.ranks[b]} ${f.grid[b].code}",x+10,y+12,12f,WHITE,0,true,width-15)
                val interval=if(f.pits[i]==-1 || f.pits[b]==-1)"Пит-лейн" else
                    (if(gap>=0)"Впереди " else "Позади ")+"%.1f с".format(abs(gap))
                label(interval,x+10,y+29,14f,fg,0,true,width-15)
                val message=when {
                    f.notice[i]->"После питов %+.1f с".format(f.swing[i])
                    delta.isFinite()->"За круг %+.1f с".format(delta)
                    else->"Коснитесь для смены пилота"
                }
                label(message,x+10,y+46,10.5f,if(f.notice[i])BLUE else MUTE,0,false,width-15)
            }
        }
        if(quickOrders)for((n,d) in session.pair.withIndex()) {
            val i=d.id
            val mode=if(f.defense[i])"Защита" else "Атака"
            val left=f.burst[i]
            val active=left>0
            val text=when {
                active->"$mode  •  $left с"
                f.pits[i]==-1->"Пит-лейн"
                f.locked[i]->if(f.battery[i]<15)"Мало заряда" else "Недоступно"
                else->"$mode  •  12 с"
            }
            chip(w/2*n+5,h-card-42,w/2-10,38f,text,if(active)BLUE else ACTIVE,if(active)BG else if(f.locked[i])MUTE else WHITE)
        }
        if(promptVisible()) {
            chip(w/2-120,promptY,240f,44f,
                context.getString(if(f.elapsed<0.1)R.string.pre_race else R.string.race_res,session.lastSpeed),RED)
        }
        for((n,d) in session.pair.withIndex()) {
            val x=w/2*n+5;val y=h-card+2
            val b=w/2-10
            box(x,y,b,card-7,if(cam.follow && cam.selected==d.id) FIELD else SHEET)
            box(x+8,y+9,4f,card-25,d.color,2f)
            if(compact && session.tactics) {
                val i=d.id
                label("P${f.ranks[i]}   ${d.code}   ·   ${paceNames[f.pace[i]]}",x+19,y+13,13f,WHITE,0,true,b-26)
                label(context.getString(R.string.team_hud,f.tires[i].letter,f.rubber[i],f.battery[i]),
                    x+19,y+31,11f,BLUE,0,true,b-26)
                continue
            }
            label("P${f.ranks[d.id]}",x+19,y+18,16f,WHITE,0,true,35f)
            label(d.name,x+57,y+18,14f,WHITE,0,true,b-66)
            if(session.tactics && !compact) {
                val i=d.id
                val stop=when(f.pits[i]) {
                    -1->str(R.string.pit)
                    0->str(R.string.hud_done)
                    else->context.getString(R.string.hud_box,f.pits[i])
                }
                label(context.getString(R.string.hud_rubber,f.tires[i].letter,f.rubber[i],stop),
                    x+19,y+39,12f,if(f.rubber[i]<24)RED else WHITE,0,true,b-26)
                val bar=(b-28f)/2
                box(x+19,y+66,bar,2.4f,FIELD,1f)
                box(x+22+bar,y+66,bar,2.4f,FIELD,1f)
                box(x+19,y+66,bar*f.rubber[i]/100f,2.4f,if(f.rubber[i]<24)RED else GREEN,1f)
                box(x+22+bar,y+66,bar*f.battery[i]/100f,2.4f,BLUE,1f)
                label(context.getString(R.string.hud_pace,paceNames[f.pace[i]],f.battery[i]),
                    x+19,y+57,12f,BLUE,0,true,b-26)
            } else if(!compact) {
                label(d.team,x+19,y+39,11f,MUTE,0,false,b-27)
                label(context.getString(R.string.speed,(f.speeds[d.id]*3.6).roundToInt()),x+19,y+57,13f,BLUE,0,true)
                label("#${d.number}",x+b-10,y+57,12f,MUTE,2)
            }
        }
        if(debug) {
            val p=f.poses[cam.selected];val rt=Runtime.getRuntime()
            box(7f,top+36,225f,46f,BG)
            label("$lastFps FPS   ·  ${session.stepMicros} µs   ·  ${(rt.totalMemory()-rt.freeMemory())/1048576} MB",15f,top+49,12f,GREEN)
            label("X ${p.x.roundToInt()}   Y ${p.y.roundToInt()}   ×$rate",15f,top+69,12f)
        }
    }
    override fun onDetachedFromWindow() {underlay?.release();super.onDetachedFromWindow()}
}
