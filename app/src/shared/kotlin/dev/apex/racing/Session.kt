package dev.apex.racing

import android.app.Activity
import android.content.Context
import android.content.Intent
import android.os.Bundle
import android.util.Base64
import android.view.View
import android.widget.FrameLayout
import dev.apex.sim.*
import dev.apex.scene.*
import kotlinx.coroutines.*
import kotlinx.coroutines.flow.*
import java.util.Locale
import kotlin.math.*

class Game(val context:Context, career:Boolean=false) {
    private fun read(path:String)=context.assets.open(path).bufferedReader().use { it.readText() }
    val grid=Driver.grid(read("grid.json"))
    val atlas by lazy { Atlas(this) }
    val prefs=context.getSharedPreferences("weekend",Context.MODE_PRIVATE)
    var cup: Cup?=prefs.getString("cup",null)?.let { Cup.restore(grid,decode(it)) }
    var career=career && cup!=null
    private var current:Round?=null
    private var cached:Circuit?=null
    val event get()=if(career)cup!!.event else Round.SPA
    val track:Circuit get() {
        if(current!=event) {
            cached=Circuit.read(read("tracks/${event.file}.json"))
            current=event
        }
        return cached!!
    }
    val slot get()=if(career)"cup_race" else "race"
    var team=if(this.career) cup!!.team else prefs.getInt("team",2)
    var laps=prefs.getInt("laps",3)
    var fps=prefs.getInt("fps",60)
    var radio=prefs.getBoolean("radio",true)
    fun pair()=grid.filter{it.teamId==team}
    fun bytes(data:ByteArray)=Base64.encodeToString(data,Base64.NO_WRAP)
    private fun decode(s:String)=Base64.decode(s,Base64.NO_WRAP)
    fun saved(): Race? = runCatching {
        val encoded=prefs.getString(slot,null) ?: return null
        val field=if(career) cup!!.field() else grid
        Race.restore(track,field,decode(encoded)).also {
            if(career) {require(it.seed==cup!!.raceSeed && cup!!.times!=null);it.objective=cup!!.target}
        }
    }.getOrNull()
    fun save(race:Race) {
        prefs.edit().putString(slot,bytes(race.save())).apply()
    }
    fun store(clear:Boolean=false) {
        val edit=prefs.edit().putInt("fps",fps).putBoolean("radio",radio)
        cup?.let{edit.putString("cup",bytes(it.save()))}
        if(clear) edit.remove(slot)
        edit.apply()
    }
    fun launch(activity:Activity,race:Race) {
        if(!career) prefs.edit().putInt("laps",laps).putInt("team",team).apply()
        save(race)
        activity.startActivity(Intent(activity,RaceActivity::class.java).putExtra("career",career))
    }
    fun names(id:Int)=context.resources.getStringArray(id)
    fun venue()=names(R.array.venues)[event.ordinal]
}
fun stamp(t:Double):String {
    if(!t.isFinite()) return "—"
    val ms=(t*1000).roundToLong()
    return String.format(Locale.ROOT,"%d:%02d.%03d",ms/60000,ms/1000%60,ms%1000)
}
fun resultText(race:Race,c:Car,ctx:Context):String {
    val leader=race.order.first()
    return when {
        leader===c -> stamp(c.finish)
        c.lap<leader.lap -> ctx.getString(R.string.laps_down,leader.lap-c.lap)
        else -> String.format(Locale.ROOT,"+%.3f",c.finish-leader.finish)
    }
}

@Suppress("DEPRECATION")
fun Activity.content(vararg children:View) {
    val box=FrameLayout(this)
    box.setBackgroundColor(0xff0b0d12.toInt())
    for(view in children) box.addView(view,FrameLayout.LayoutParams(-1,-1))
    if (android.os.Build.VERSION.SDK_INT>=30) {
        window.setDecorFitsSystemWindows(false)
        box.setOnApplyWindowInsetsListener { v,insets ->
            val mask=android.view.WindowInsets.Type.systemBars() or android.view.WindowInsets.Type.displayCutout()
            val b=insets.getInsets(mask)
            v.setPadding(b.left,b.top,b.right,b.bottom)
            insets
        }
    }
    setContentView(box)
}

/** A single coroutine owns time. The UI copies poses under a short lock. */
class Session(val activity:Activity,state:Bundle?) {
    val game=Game(activity.applicationContext,activity.intent.getBooleanExtra("career",false))
    private val race=game.saved() ?: Race(game.track,game.grid,game.laps)
    private val clock=RaceClock(race)
    val frame=Frame(race.track,race.grid)
    val trails=Trails(game.grid.size)
    val pair=game.pair()
    val laps=race.laps
    private val scope=CoroutineScope(SupervisorJob()+Dispatchers.Default)
    private val speed=MutableStateFlow(0)
    val rate:StateFlow<Int> = speed.asStateFlow()
    var lastSpeed=state?.getInt("last") ?: if(game.career) 4 else 1
    var pathMode=state?.getInt("paths",0) ?: 0
    var hidden=false
    var showTable=false
    @Volatile private var active=false
    private var anchor=0L
    var stepMicros=0L
    @Volatile var prompt=-1
    val tactics=game.career
    private var savedAt=race.elapsed
    private val trace:()->Unit={ trails.append(race) }

    init {
        frame.sample(race,1.0)
        frame.camera.selected=state?.getInt("selected") ?: pair.first().id
        scope.launch {
            while(isActive) {
                if(active && speed.value>0) tick()
                delay(if(active && speed.value>0) 8 else 32)
            }
        }
    }
    @Synchronized private fun tick() {
        if(!active || speed.value==0) return
        val now=System.nanoTime()
        val before=race.ticks
        clock.advance((now-anchor).coerceIn(0L,150_000_000L),speed.value,trace)
        anchor=now
        if(race.ticks>before) stepMicros=(System.nanoTime()-now)/1000/(race.ticks-before)
        if(race.finished) speed.value=0
        if(tactics && game.radio && !race.finished && prompt<0) {
            for(d in pair) {
                val c=race.cars[d.id]
                val plan=c.strategy
                if(!c.done && !plan.onLane && plan.stop>0 && !plan.radio &&
                    c.s>(plan.stop-0.31)*race.track.length) {
                    prompt=d.id;speed.value=0
                    break
                }
            }
        }
        if(race.elapsed-savedAt>=35.0) { game.save(race);savedAt=race.elapsed }
    }
    @Synchronized fun sample() {
        frame.sample(race,if(race.finished) 1.0 else clock.alpha)
    }
    @Synchronized fun play(value:Int) {
        if(value>0) lastSpeed=value
        anchor=System.nanoTime(); speed.value=value
    }
    @Synchronized fun burst(id:Int) {
        val c=race.cars[id]
        if(!c.done && !race.finished && c.strategy.burst(c.rank<=race.objective))game.save(race)
    }
    @Synchronized fun command(id:Int) {
        if(!tactics || race.finished) return
        val before=speed.value
        play(0)
        val c=race.cars[id]
        val radio=prompt==id
        if(radio) {prompt=-1;c.strategy.radio=true;race.lockDuel(c)}
        Orders(activity,race,c,radio).open {
            game.save(race)
            if(active && (before>0 || radio)) play(if(radio)lastSpeed else before)
        }
    }
    fun toggle()=play(if(speed.value>0) 0 else lastSpeed)
    @Synchronized fun resume() {anchor=System.nanoTime(); active=true}
    @Synchronized fun pause() {active=false; play(0); game.save(race)}
    fun dispose() {scope.cancel()}
    fun store(out:Bundle) {
        out.putInt("last",lastSpeed); out.putInt("paths",pathMode)
        out.putInt("selected",frame.camera.selected)
    }
    fun exit() { pause(); activity.finish() }
}
