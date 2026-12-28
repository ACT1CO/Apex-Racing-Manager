package dev.apex.sim

import java.io.*
import kotlin.math.*

class Car(val driver: Driver, start: Double, laps: Int) {
    val timing=Timing()
    val duel=Duel()
    val strategy=Strategy()
    var s = start-driver.id*8.0
    var d = if (driver.id%2==0) -2.7 else 2.7
    var v = 0.0
    var a = 0.0
    var prevS = s
    var prevD = d
    var fuel = 2.0+laps*1.67
    var lap = 0
    var finish = Double.POSITIVE_INFINITY
    var lastCross = 0.0
    var best = Double.POSITIVE_INFINITY
    var form = 0.0
    var commit = 0.0
    var side = 0
    var action = Action.LINE
    var rank = driver.id+1
    val done get() = finish.isFinite()
    val yaw get()=atan2(d-prevD,max(0.1,s-prevS)).let {
        if(strategy.onLane)it.coerceIn(-0.19,0.19) else it
    }
    var nextD = d
    var nextS = s
    var nextV = 0.0
}

class Race(val track: Circuit, val grid: List<Driver>, val laps: Int=3,
           val seed: Long=20260719, val stepNanos: Long=50_000_000L) {
    var objective=1
    val dt = stepNanos/1e9
    val physics = Dynamics(track)
    val cars = grid.map { Car(it,track.startOffset,laps) }
    val order = cars.toMutableList()
    var ticks = 0L
        private set
    val elapsed get() = ticks*dt
    val finished get() = order.last().done
    val lap get() = min(laps,order.first().lap+1)
    var passes = 0
        private set
    var lastPass = -1
        private set
    var lastPassTime = -10.0
        private set
    private var rng = seed
    private var checkered = Double.POSITIVE_INFINITY
    // Hysteresis: do not announce a new pass each time two overlapping noses trade places.
    private val swapped = BooleanArray(grid.size*grid.size)
    private val ranking = compareBy<Car> { !it.done }.thenByDescending { if (it.done) it.lap else 0 }
        .thenBy { it.finish }.thenByDescending { it.s }.thenBy { it.driver.id }

    init { require(laps in 1..100 && stepNanos in 10_000_000L..50_000_000L) }

    fun startGrid(positions:List<Int>) {
        require(ticks==0L && positions.sorted()==cars.indices.toList())
        positions.forEachIndexed { index,id ->
            val c=cars[id]
            c.s=track.startOffset-index*8.0; c.prevS=c.s
            c.d=if(index%2==0) -2.7 else 2.7; c.prevD=c.d
            c.rank=index+1;order[index]=c
        }
        for(i in cars.indices) for(j in i+1 until cars.size)
            swapped[i*cars.size+j]=cars[j].s>cars[i].s
    }

    private fun random(): Double {
        rng = rng*6364136223846793005L + 1442695040888963407L
        return (rng ushr 11)/9007199254740992.0
    }

    fun step() {
        if (finished) return
        for (c in cars) {
            if (ticks % (5_000_000_000L/stepNanos)==0L) c.form = (random()-0.5)*0.034
            var lead: Car? = null
            var ahead = 68.0
            for (other in cars) {
                if (c===other || abs(other.d-c.d)>9.0) continue
                val delta = track.gap(other.s-c.s)
                if (delta>0 && delta<ahead) { lead=other; ahead=delta }
            }
            if(c.strategy.enabled) c.strategy.prepare(c,track,lead,ahead)
            c.nextD = Decisions.steer(c,lead,ahead,track,dt)
            c.nextV = physics.speed(c, lead, ahead, dt)
            val arc = (1-c.d*track.at(c.s).curvature).coerceIn(0.82,1.18)
            c.nextS = c.s + 0.5*(c.v+c.nextV)*dt/arc
            if(c.strategy.enabled) c.strategy.guide(c,track,dt)
        }
        // Keep the second driver upstream until the team has released the first.
        for(c in cars) if(c.strategy.onLane && !c.strategy.serviced) {
            val p=track.pit
            val remaining=c.strategy.stop*track.length+p.stall(c.driver.teamId)-c.s
            if(remaining in 11.99..36.0 && cars.any { b ->
                b!==c && b.driver.teamId==c.driver.teamId && b.strategy.onLane &&
                    track.gap(b.s-c.s) in 0.00001..(remaining+10)
            }) {
                val limit=max(0.0,remaining-12)
                if(c.nextS>c.s+limit) {c.nextS=c.s+limit;c.nextV=0.0;c.nextD=p.offset}
            }
        }
        for(c in cars) if(c.strategy.onLane && c.strategy.serviced && abs(c.d-track.pit.apron)<0.01) {
            if(cars.any { b -> b!==c && b.strategy.onLane && abs(track.gap(b.s-c.s))<7.599 }) {
                c.nextV=0.0;c.nextS=c.s;c.nextD=c.d
            }
        }
        resolveTraffic()
        for (c in cars) {
            c.prevD=c.d; c.prevS=c.s
            c.d=c.nextD; c.s=c.nextS
            c.a=(c.nextV-c.v)/dt
            c.v=c.nextV
            if(c.strategy.enabled) c.strategy.update(c,track,dt) else c.fuel=max(0.0,c.fuel-(c.s-c.prevS)*1.6/track.length)
            if(c.strategy.enabled && !c.done)c.timing.cross(c,elapsed,dt)
            if (!c.done && c.s >= (c.lap+1)*track.length) {
                c.lap++
                val time = elapsed + dt*(track.length*c.lap-c.prevS)/(c.s-c.prevS)
                c.timing.lastLap=time-c.lastCross
                c.best = min(c.best,time-c.lastCross)
                c.lastCross = time
                if (c.lap==laps) checkered = min(checkered,time)
            }
        }
        // The flag is shown on the next crossing for lapped cars too.
        if (checkered.isFinite()) for (c in cars) {
            if (!c.done && c.lastCross>=checkered) c.finish=c.lastCross
        }
        ticks++
        order.sortWith(ranking)
        for ((i,c) in order.withIndex()) c.rank=i+1
        for(c in cars)if(c.strategy.player)recordStop(c)
        for (i in 0 until cars.lastIndex) for (j in i+1 until cars.size) {
            val delta=cars[j].s-cars[i].s
            val pair=i*cars.size+j
            if (!cars[i].done && !cars[j].done && abs(delta)>5.4 && swapped[pair]!=(delta>0)) {
                swapped[pair]=delta>0
                if(cars[i].strategy.onLane || cars[j].strategy.onLane)continue
                passes++
                lastPass=if(delta>0) j else i
                lastPassTime=elapsed
            }
        }
    }

    /** Work in unwrapped distance, including pairs that straddle the timing line.
     * Reserve lateral clearance before a pass. Propagate a queue back through the field. */
    private fun resolveTraffic() {
        val roadClearance = 3.15
        // Frenet distance overstates physical separation on the inside of a hairpin.
        // Leave room for the shorter inside arc and the rotated corners of the body.
        val roadLength = 10.6
        for (iteration in cars.indices) {
            var changed = false
            for (i in 0 until cars.lastIndex) for (j in i+1 until cars.size) {
                val x = cars[i]; val y = cars[j]
                val gap = track.gap(y.s-x.s)
                if (abs(gap)>16.0) continue
                val rear = if (gap>0) x else y
                val front = if (gap>0) y else x
                val bothPit=x.strategy.onLane && y.strategy.onLane
                val parked=bothPit && ((abs(x.d)>21.4 && x.nextS==x.s) || (abs(y.d)>21.4 && y.nextS==y.s))
                if(bothPit && !parked && abs(gap)<7.599 &&
                    abs(front.d-rear.d)>=roadClearance) {
                    if(rear.nextS>rear.s){rear.nextS=rear.s;rear.nextV=0.0;changed=true}
                }
                val singleFile=bothPit && !parked && abs(gap)>=7.599
                val clearance=if(singleFile) 30.0 else roadClearance
                if (abs(front.nextD-rear.nextD)>=clearance && abs(front.d-rear.d)>=clearance) continue
                // Cars are initially 8 m apart. Open the larger interval progressively.
                val length=if(x.strategy.onLane && y.strategy.onLane) 7.6 else roadLength
                val desired=min(length,abs(gap)+0.7*dt)
                val allowed = abs(gap)+(front.nextS-front.s)-desired
                if (abs(gap)<length-1e-6 && abs(front.d-rear.d)>=clearance) {
                    if (abs(front.nextD-rear.nextD)<clearance) {
                        for(car in arrayOf(rear,front)) {
                            if(car.strategy.onLane && abs(car.d)>14 && abs(car.nextD)<abs(car.d)) {
                                car.nextS=car.s;car.nextV=0.0
                            }
                            car.nextD=car.d
                        }
                        changed=true
                    }
                } else if (rear.nextS-rear.s>allowed+1e-8) {
                    rear.nextS = rear.s+max(0.0,allowed)
                    rear.nextV = min(rear.nextV,front.nextV)
                    rear.action=Action.YIELD
                    changed=true
                }
            }
            if (!changed) break
        }
    }

    fun save(): ByteArray {
        val bytes = ByteArrayOutputStream()
        DataOutputStream(bytes).use {
            it.writeUTF("APEX03"); it.writeUTF(track.id)
            it.writeInt(laps); it.writeLong(seed); it.writeLong(stepNanos)
            it.writeLong(ticks); it.writeLong(rng); it.writeDouble(checkered)
            it.writeInt(passes); it.writeInt(lastPass); it.writeDouble(lastPassTime)
            for(flag in swapped) it.writeBoolean(flag)
            for (c in cars) {
                it.writeInt(c.driver.number)
                it.writeInt(c.lap); it.writeInt(c.side); it.writeInt(c.action.ordinal)
                for (v in doubleArrayOf(c.s,c.d,c.v,c.a,c.prevS,c.prevD,c.fuel,c.finish,
                    c.lastCross,c.best,c.form,c.commit)) it.writeDouble(v)
            }
            for(c in cars)c.strategy.write(it)
            if(cars.any{c->c.strategy.enabled}) {
                it.writeInt(objective)
                for(c in cars){c.timing.write(it);c.duel.write(it);it.writeDouble(c.strategy.burst);it.writeBoolean(c.strategy.defending)}
            }
        }
        return bytes.toByteArray()
    }
    companion object {
        fun restore(track: Circuit, grid: List<Driver>, bytes: ByteArray): Race {
            val r = DataInputStream(ByteArrayInputStream(bytes))
            require(r.readUTF()=="APEX03" && r.readUTF()==track.id)
            val race = Race(track,grid,r.readInt(),r.readLong(),r.readLong())
            with(race) {
                ticks=r.readLong(); rng=r.readLong(); checkered=r.readDouble()
                passes=r.readInt(); lastPass=r.readInt(); lastPassTime=r.readDouble()
                for(i in swapped.indices) swapped[i]=r.readBoolean()
                for (c in cars) {
                    require(c.driver.number==r.readInt())
                    c.lap=r.readInt(); c.side=r.readInt(); c.action=Action.entries[r.readInt()]
                    c.s=r.readDouble(); c.d=r.readDouble(); c.v=r.readDouble(); c.a=r.readDouble()
                    c.prevS=r.readDouble(); c.prevD=r.readDouble(); c.fuel=r.readDouble()
                    c.finish=r.readDouble(); c.lastCross=r.readDouble(); c.best=r.readDouble()
                    c.form=r.readDouble(); c.commit=r.readDouble()
                    require(c.s.isFinite() && c.v in 0.0..110.0 && abs(c.d)<24 && c.lap in 0..laps)
                }
                if(r.available()>0) for(c in cars)c.strategy.read(r)
                if(r.available()>0){
                    objective=r.readInt()
                    for(c in cars){c.timing.read(r);c.duel.read(r);c.strategy.burst=r.readDouble();c.strategy.defending=r.readBoolean()}
                }
                require(r.available()==0)
                order.sortWith(ranking)
                order.forEachIndexed { i,c -> c.rank=i+1 }
            }
            return race
        }
    }
}

class RaceClock(val race: Race) {
    private var debt = 0L
    val alpha get() = debt.toDouble()/race.stepNanos
    fun advance(realNanos: Long, speed: Int, afterStep: (() -> Unit)? = null) {
        require(realNanos>=0 && speed in 0..32)
        debt += realNanos*speed
        while (debt>=race.stepNanos && !race.finished) {
            debt-=race.stepNanos
            race.step()
            afterStep?.invoke()
        }
        if (race.finished) debt=0
    }
}
