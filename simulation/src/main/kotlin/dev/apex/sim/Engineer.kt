package dev.apex.sim

import java.io.*
import kotlin.math.*

/** A positive interval means our car is ahead. Compare crossings of the same 50 m line. */
class Timing {
    private val times=DoubleArray(64){-1.0}
    var lastLap=0.0
    var line=-1
    fun cross(c:Car,now:Double,dt:Double) {
        val n=floor(c.s/50).toInt()
        if(n<0 || n==line || c.prevS>=n*50.0)return
        line=n
        times[n%64]=now+dt*(n*50-c.prevS)/(c.s-c.prevS)
    }
    fun at(n:Int)=if(n<0 || n>line || line-n>=64)-1.0 else times[n%64]
    fun write(out:DataOutputStream){
        out.writeDouble(lastLap);out.writeInt(line);times.forEach(out::writeDouble)
    }
    fun read(input:DataInputStream){
        lastLap=input.readDouble();line=input.readInt()
        times.indices.forEach{times[it]=input.readDouble()}
    }
}
class Duel {
    var rival=-1
    var lap=0
    var entry=-1.0
    var exit=-1.0
    var exitRank=0
    var before=0.0
    var after=0.0
    var settled=-1.0
    var waiting=0.0
    var traffic=false
    fun write(out:DataOutputStream){
        out.writeInt(rival);out.writeInt(lap);out.writeInt(exitRank)
        for(v in doubleArrayOf(entry,exit,before,after,settled,waiting))out.writeDouble(v)
        out.writeBoolean(traffic)
    }
    fun read(input:DataInputStream) {
        rival=input.readInt();lap=input.readInt();exitRank=input.readInt()
        entry=input.readDouble();exit=input.readDouble();before=input.readDouble()
        after=input.readDouble();settled=input.readDouble();waiting=input.readDouble()
        traffic=input.readBoolean()
    }
}
fun Race.interval(a:Car,b:Car):Double {
    if(a.done && b.done && a.lap==b.lap)return b.finish-a.finish
    val n=min(a.timing.line,b.timing.line)
    val x=a.timing.at(n);val y=b.timing.at(n)
    return if(x>=0 && y>=0 && (y-x)*(a.s-b.s)>=0 && !a.strategy.onLane && !b.strategy.onLane) y-x
        else (a.s-b.s)/((a.v+b.v)*0.5).coerceIn(42.0,90.0)
}
fun Race.opponent(c:Car):Car {
    if(c.duel.rival>=0)return cars[c.duel.rival]
    val defend=c.rank<=objective
    fun candidate(step:Int):Car? {
        var i=c.rank-1+step
        while(i in order.indices){
            val b=order[i]
            if(b.driver.teamId!=c.driver.teamId && !b.done && !b.strategy.onLane)return b
            i+=step
        }
        return null
    }
    val step=if(defend)1 else -1
    return candidate(step)?:candidate(-step)?:order.first{it.driver.teamId!=c.driver.teamId}
}
fun Race.lockDuel(c:Car) {
    if(c.duel.rival>=0)return
    val b=opponent(c)
    c.duel.rival=b.driver.id;c.duel.before=interval(c,b)
}
fun Race.recordStop(c:Car) {
    val d=c.duel
    val st=c.strategy
    if(st.onLane){
        if(d.entry<0){lockDuel(c);d.entry=elapsed;d.lap=st.stop}
        if(c.v<0.2 && st.timer==0.0)d.waiting+=dt
    } else if(d.entry>=0 && d.exit<0){
        d.exit=elapsed;d.exitRank=c.rank
        d.traffic=order.getOrNull(c.rank-2)?.let{!it.strategy.onLane && abs(interval(c,it))<1.6}?:false
    }
    if(d.exit>=0 && d.settled<0) {
        val b=cars[d.rival]
        if(b.strategy.stop==0 || finished) {d.after=interval(c,b);d.settled=elapsed}
    }
}
data class Option(val lap:Int,val rank:Int,val gap:Double,val traffic:Boolean,val delay:Double,
                  val worn:Boolean,val stack:Boolean,val netRank:Int)
class PitStudy(private val track:Circuit,private val grid:List<Driver>,private val bytes:ByteArray,
               private val id:Int,private val rival:Int) {
    // Each alternative runs on a private copy. No changes to the live RNG, clock or strategy.
    fun run(lap:Int,tire:Rubber,pace:Pace,energy:Energy,mix:Mixture,lift:Boolean,
            active:()->Boolean={true}):Option? {
        val race=Race.restore(track,grid,bytes)
        val c=race.cars[id];val d=c.duel
        val mate=race.cars.first{it!==c && it.driver.teamId==c.driver.teamId}
        d.rival=rival
        val stack=mate.strategy.stop==lap && abs(race.interval(c,mate))<5
        c.strategy.apply{request(lap,tire);this.pace=pace;this.energy=energy;fuelMode=mix;this.lift=lift}
        var worn=false
        val end=race.elapsed+850
        while(!race.finished && d.settled<0 && race.elapsed<end){
            if(race.ticks%32L==0L && !active())return null
            if(d.entry<0 && c.strategy.rubber<0.12)worn=true
            race.step()
        }
        if(d.settled<0)return null
        return Option(lap,d.exitRank,d.after,d.traffic,d.waiting,worn,stack,c.rank)
    }
}
