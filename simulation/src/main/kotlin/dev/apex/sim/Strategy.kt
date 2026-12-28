package dev.apex.sim

import java.io.DataInputStream
import java.io.DataOutputStream
import kotlin.math.*

// Compressed wear for the six-lap cup. The quick Spa events use the original model.
enum class Rubber(val letter:String, val grip:Double, val life:Double) {
    SOFT("S",1.034,2.50), MEDIUM("M",1.013,3.55), HARD("H",0.997,4.90)
}
enum class Pace(val speed:Double, val wear:Double, val heat:Double) {
    SAVE(0.974,0.72,79.0), EASY(0.988,0.86,85.0), NORMAL(1.0,1.0,93.0),
    PUSH(1.016,1.19,104.0), MAX(1.032,1.47,121.0)
}
enum class Energy { RECOVER, AUTO, ATTACK, DEFEND }
enum class Mixture(val power:Double,val use:Double) { LEAN(0.95,0.89), BASE(1.0,1.0), RICH(1.065,1.16) }

data class Plan(val start:Rubber=Rubber.SOFT,val stop:Int=2,val next:Rubber=Rubber.HARD) {
    init { require(stop in 1 until Cup.LAPS) }
    fun write(out:DataOutputStream) {
        out.writeInt(start.ordinal);out.writeInt(stop);out.writeInt(next.ordinal)
    }
    companion object {
        fun read(r:DataInputStream)=Plan(Rubber.entries[r.readInt()],r.readInt(),Rubber.entries[r.readInt()])
    }
}

class Strategy {
    var enabled=false
    var player=false
    var tire=Rubber.MEDIUM
    var next=Rubber.HARD
    var pace=Pace.NORMAL
    var energy=Energy.AUTO
    var fuelMode=Mixture.BASE
    var stop=0
    var onLane=false
    var serviced=false
    var timer=0.0
    var stops=0
    var rubber=1.0
    var temperature=78.0
    var charge=0.78
    var preservation=0
    var crew=0
    var radio=false
    var startRank=0
    var lift=false
    var burst=0.0
    var defending=false
    val livePace get()=if(burst>0)Pace.PUSH else pace
    val liveEnergy get()=if(burst<=0)energy else if(defending)Energy.DEFEND else Energy.ATTACK
    fun burst(defend:Boolean):Boolean {
        if(!player || onLane || lift || burst>0 || charge<0.15)return false
        defending=defend;burst=12.0
        return true
    }
    var bonus=0.0
    val grip get()=if(!enabled) 1.0 else tire.grip*livePace.speed*
        (1.0-0.017*(1-rubber)-max(0.0,0.28-rubber)*0.46)*
        (1.0-max(0.0,abs(temperature-94)-12)*0.00155)
    fun configure(plan:Plan, human:Boolean, rank:Int) {
        enabled=true;player=human;startRank=rank
        tire=plan.start;stop=plan.stop;next=plan.next
    }
    fun request(lap:Int, compound:Rubber) {
        require(!onLane && lap in 1 until Cup.LAPS)
        stop=lap;next=compound;radio=false
    }
    fun box(c:Car,p:Pit)=p.stall(c.driver.teamId)
    fun prepare(c:Car,t:Circuit,lead:Car?,dist:Double) {
        val x=c.s-stop*t.length
        if(stop>0 && x>=t.pit.entry) {onLane=true;burst=0.0}
        if(!player && !onLane) {
            val left=(if(stop>0)stop else Cup.LAPS)-c.s/t.length
            pace=when {
                rubber<0.24 && left>0.42 -> Pace.SAVE
                temperature>110.0 -> Pace.NORMAL
                left<0.65 && rubber>0.35 -> Pace.MAX
                rubber*tire.life>left+0.35 -> Pace.PUSH
                else -> Pace.NORMAL
            }
            energy=when {
                charge<0.14 -> Energy.RECOVER
                (lead!=null && dist<39 || c.lap>=Cup.LAPS-1) && charge>0.25 -> Energy.ATTACK
                else -> Energy.AUTO
            }
            fuelMode=if(c.lap==Cup.LAPS-1 && c.fuel>2.0) Mixture.RICH else Mixture.BASE
        }
        bonus=if(charge<=0.006 || onLane || lift) 0.0 else when(liveEnergy) {
            Energy.RECOVER -> 0.0
            Energy.AUTO -> if(charge>0.26 && c.v in 35.0..78.0) 0.041 else 0.0
            Energy.ATTACK -> if(c.v>25.0) 0.145 else 0.0
            Energy.DEFEND -> if(c.v>62) 0.114 else 0.0
        }
    }

    /** Brake towards the pit entry, follow the same offset curve used by the renderer.
     * A stationary car can hold up the next one. Service starts only after traffic resolution. */
    fun guide(c:Car,t:Circuit,dt:Double) {
        if(stop==0) return
        val p=t.pit
        val x=c.s-stop*t.length
        if(x<p.entry-240) return
        val entrySpeed=22.2
        val cap=if(!onLane) sqrt(entrySpeed*entrySpeed+2*21*(p.entry-x))
            else if(serviced) entrySpeed else min(entrySpeed,sqrt(32*max(0.0,box(c,p)-x)))
        if(onLane) {
            c.nextV=if(timer>0) 0.0 else min(cap,c.v+10*dt)
        } else c.nextV=min(c.nextV,cap)
        c.nextS=c.s+(c.v+c.nextV)*0.5*dt
        if(!onLane) return
        if(!serviced) c.nextS=max(c.s,min(c.nextS,stop*t.length+box(c,p)))
        // Yield at the merge when a car on the racing surface prevents lateral return.
        if(serviced && abs(c.d)>abs(p.lane(x,c.driver.teamId))+1.0 && abs(c.d)>5.0) {
            c.nextS=c.s;c.nextV=0.0
        }
        // Older saves can be paused at a stall farther along the pit road.
        val desired=if(!serviced && x>=box(c,p)) p.apron else p.lane(c.nextS-stop*t.length,c.driver.teamId)
        c.nextD=c.d+(desired-c.d).coerceIn(-dt*8,dt*8)
    }
    fun update(c:Car,t:Circuit,dt:Double) {
        val fraction=(c.s-c.prevS)/t.length
        c.fuel=max(0.0,c.fuel-1.6*fraction*fuelMode.use)
        val regen=if(c.a< -4) 0.042 else if(liveEnergy==Energy.RECOVER) 0.009 else 0.0
        charge=(charge+dt*(regen-if(c.a>=-1.0) bonus*0.235 else 0.0)).coerceIn(0.0,1.0)
        val target=if(onLane) 65.0 else livePace.heat+min(9.0,abs(t.at(c.s).curvature)*400)
        temperature+=(target-temperature)*dt/15
        val loss=livePace.wear*t.at(c.s).p.wear*(1+max(0.0,temperature-105)*0.018)
        rubber=max(0.0,rubber-fraction*loss*(1-0.06*preservation)/tire.life)
        burst=if(burst<=dt+1e-8 || lift)0.0 else burst-dt
        if(!onLane) return
        val x=c.s-stop*t.length
        if(!serviced && x>=box(c,t.pit)-0.00001) {
            c.v=0.0
            if(abs(c.d-t.pit.apron)>0.05)return
            if(timer<=0) timer=3.15-crew*0.32
            timer=max(0.0,timer-dt)
            if(timer<0.00001) {
                timer=0.0;serviced=true;stops++;tire=next;rubber=1.0;temperature=72.0
            }
        }
        if(x>=t.pit.exit && serviced && abs(c.d)<=6.0) {
            onLane=false;stop=0;serviced=false;radio=false
        }
    }
    fun write(out:DataOutputStream)=with(out) {
        writeBoolean(enabled);writeBoolean(player)
        for(v in intArrayOf(tire.ordinal,next.ordinal,pace.ordinal,energy.ordinal,fuelMode.ordinal,
            stop,stops,preservation,crew,startRank)) writeInt(v)
        for(v in doubleArrayOf(timer,rubber,temperature,charge)) writeDouble(v)
        writeBoolean(onLane);writeBoolean(serviced);writeBoolean(radio);writeBoolean(lift)
    }
    fun read(r:DataInputStream)=with(r) {
        enabled=readBoolean();player=readBoolean()
        tire=Rubber.entries[readInt()];next=Rubber.entries[readInt()];pace=Pace.entries[readInt()]
        energy=Energy.entries[readInt()];fuelMode=Mixture.entries[readInt()]
        stop=readInt();stops=readInt();preservation=readInt();crew=readInt();startRank=readInt()
        timer=readDouble();rubber=readDouble();temperature=readDouble();charge=readDouble()
        onLane=readBoolean();serviced=readBoolean();radio=readBoolean();lift=readBoolean()
    }
}
