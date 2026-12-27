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

class Game(val context: Context) {
    private fun read(path:String)=context.assets.open(path).bufferedReader().use { it.readText() }
    val track=Circuit.read(read("tracks/spa.json"))
    val grid=Driver.grid(read("grid.json"))
    val atlas by lazy { Atlas(this) }
    val prefs=context.getSharedPreferences("weekend",Context.MODE_PRIVATE)
    var team= prefs.getInt("team",2)
    var laps= prefs.getInt("laps",3)
    var fps= prefs.getInt("fps",60)
    fun pair()=grid.filter{it.teamId==team}
    fun saved(): Race? = runCatching {
        val encoded=prefs.getString("race",null) ?: return null
        Race.restore(track,grid,Base64.decode(encoded,Base64.NO_WRAP))
    }.getOrNull()
    fun save(race: Race) {
        prefs.edit().putString("race",Base64.encodeToString(race.save(),Base64.NO_WRAP)).apply()
    }
    fun clear() {prefs.edit().remove("race").apply()}
    fun launch(activity:Activity,resume:Boolean) {
        if(!resume) {
            prefs.edit().putInt("laps",laps).putInt("team",team).apply()
            save(Race(track,grid,laps,System.nanoTime()))
        }
        prefs.edit().putInt("fps",fps).apply()
        activity.startActivity(Intent(activity,RaceActivity::class.java))
    }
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
    val game=Game(activity.applicationContext)
    private val race=game.saved() ?: Race(game.track,game.grid,game.laps)
    private val clock=RaceClock(race)
    val frame=Frame(game.track,game.grid)
    val trails=Trails(game.grid.size)
    val pair=game.pair()
    val laps=race.laps
    private val scope=CoroutineScope(SupervisorJob()+Dispatchers.Default)
    private val speed=MutableStateFlow(0)
    val rate:StateFlow<Int> = speed.asStateFlow()
    var lastSpeed=state?.getInt("last",1) ?: 1
    var pathMode=state?.getInt("paths",0) ?: 0
    var hidden=false
    var showTable=false
    @Volatile private var active=false
    private var anchor=0L
    var stepMicros=0L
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
    }
    @Synchronized fun sample() {
        frame.sample(race,if(race.finished) 1.0 else clock.alpha)
    }
    @Synchronized fun play(value:Int) {
        if(value>0) lastSpeed=value
        anchor=System.nanoTime(); speed.value=value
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
