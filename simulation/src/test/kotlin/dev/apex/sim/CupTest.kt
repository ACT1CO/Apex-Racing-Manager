package dev.apex.sim

import org.junit.Assert.*
import org.junit.Test
import java.io.File
import kotlin.math.*

class CupTest {
    private val grid=Driver.grid(File("assets/grid.json").readText())
    private fun circuit(r:Round)=Circuit.read(File("assets/tracks/${r.file}.json").readText())
    private val spa=circuit(Round.SPA)
    private fun weekend():Race {
        val cup=Cup(grid,2,27)
        cup.qualify(spa)
        return cup.start(spa)
    }
    @Test fun pitStudyMatchesRace(){
        val a=weekend()
        val c=a.cars.first{it.strategy.player}
        while(c.s<spa.length*1.68 && a.elapsed<240)a.step()
        a.lockDuel(c)
        val snapshot=a.save()
        val study=PitStudy(spa,a.grid,snapshot,c.driver.id,c.duel.rival)
        val st=c.strategy
        val early=study.run(2,st.next,st.pace,st.energy,st.fuelMode,st.lift)!!
        val late=study.run(3,st.next,st.pace,st.energy,st.fuelMode,st.lift)!!
        assertNotEquals(early.gap,late.gap,0.001)
        assertArrayEquals(snapshot,a.save())
        assertNull(study.run(3,st.next,st.pace,st.energy,st.fuelMode,st.lift){false})
        while(c.duel.settled<0 && a.elapsed<800)a.step()
        val d=c.duel
        assertTrue(d.exit>d.entry && d.settled>=d.exit)
        assertEquals(early.rank,d.exitRank)
        assertEquals(early.gap,d.after,0.00001)
        assertEquals(early.netRank,c.rank)
        val copy=Race.restore(spa,a.grid,a.save())
        assertArrayEquals(a.save(),copy.save())
        assertEquals(d.rival,copy.opponent(copy.cars[c.driver.id]).driver.id)
        assertEquals(a.objective,copy.objective)
    }
    @Test fun shortOrderResumes(){
        val a=weekend()
        repeat(400){a.step()}
        val c=a.cars.first{it.strategy.player}
        val st=c.strategy
        st.energy=Energy.RECOVER;st.pace=Pace.EASY
        assertTrue(st.burst(false))
        assertFalse(st.burst(true))
        repeat(80){a.step()}
        val copy=Race.restore(spa,a.grid,a.save())
        assertEquals(Energy.ATTACK,copy.cars[c.driver.id].strategy.liveEnergy)
        repeat(160){a.step();copy.step()}
        assertEquals(Energy.RECOVER,st.liveEnergy)
        assertEquals(Pace.EASY,st.livePace)
        assertArrayEquals(a.save(),copy.save())
        assertTrue(st.burst(true))
        assertEquals(Energy.DEFEND,st.liveEnergy)
    }
    @Test fun oldCupRaceLoads(){
        val r=weekend()
        val bytes=r.save()
        val telemetry=4+22*(8+4+64*8+3*4+6*8+1+9)
        val old=Race.restore(spa,r.grid,bytes.copyOf(bytes.size-telemetry))
        assertEquals(r.order.map{it.driver.id},old.order.map{it.driver.id})
        assertTrue(old.cars.all{it.strategy.enabled && it.duel.rival<0})
    }
    @Test fun factories() {
        val c=Cup(grid,2,435)
        val legacy=c.save().dropLast(12).toByteArray()
        assertEquals(0,Cup.restore(grid,legacy).research)
        assertTrue(c.build(Facility.DYNO))
        assertFalse(c.build(Facility.LAB))
        assertTrue(c.buy(Upgrade.ENGINE))
        assertFalse(c.unlocked(Upgrade.ENGINE))
        val saved=Cup.restore(grid,c.save())
        assertEquals(0,saved.construction)
        saved.qualify(spa)
        val race=saved.start(spa)
        while(!race.finished && race.elapsed<1000)race.step()
        saved.settle(race)
        val next=Cup.restore(grid,saved.save())
        assertTrue(next.unlocked(Upgrade.ENGINE))
        assertEquals(2,next.research)
        assertFalse(next.build(Facility.DYNO))
        val second=circuit(next.event)
        next.qualify(second)
        val r=next.start(second)
        while(!r.finished && r.elapsed<1000)r.step()
        next.settle(r)
        assertTrue(next.buy(Upgrade.ENGINE))
        assertEquals(2,next.levels[0])
        assertEquals(2,next.research)
    }
    @Test fun massStop(){
        runCup(2,7419,false,true)
    }
    @Test fun career()=runCup(2,1111,true)
    @Test fun fullGridTraffic() {
        for(team in 0..10)runCup(team,562703L+team*3,false)
    }
    private fun runCup(team:Int,seed:Long,develop:Boolean,mass:Boolean=false) {
        var cup=Cup(grid,team,seed)
        for(event in Round.entries) {
            assertEquals(event,cup.event)
            val t=circuit(event)
            val initial=cup.cash
            cup.contract(cup.index%2)
            val upgrade=Upgrade.entries[cup.index]
            val cost=cup.price(upgrade)
            if(develop && initial>=cost) {
                assertTrue(cup.buy(upgrade))
                assertFalse(cup.buy(Upgrade.TYRES))
                assertEquals(initial-cost,cup.cash)
            } else if(develop)assertFalse(cup.buy(upgrade))
            cup.qualify(t)
            assertFalse(cup.buy(Upgrade.AERO))
            assertTrue(cup.times!!.all{it in 45.0..170.0})
            val bytes=cup.save()
            cup=Cup.restore(grid,bytes)
            assertArrayEquals(bytes,cup.save())
            val r=cup.start(t)
            if(mass)r.cars.forEach{it.strategy.request(2,Rubber.HARD)}
            assertEquals(cup.startingOrder,r.order.map{it.driver.id})
            assertEquals(0,r.passes)
            val before=cup.cash
            val poses=List(22){Pose()}
            while(!r.finished && r.elapsed<1100) {
                r.step()
                for((i,c) in r.cars.withIndex()) {
                    val p=t.pose(c.s,c.d,poses[i])
                    if(c.strategy.onLane)p.angle+=c.yaw
                    if(c.strategy.timer>0) {
                        assertEquals(t.pit.apron,c.d,0.051)
                        assertEquals(t.pit.stall(c.driver.teamId),c.s-c.strategy.stop*t.length,0.001)
                        assertEquals(0.0,c.v,0.0)
                    }
                    check(c.s>=c.prevS-1e-8 && c.v in 0.0..110.0)
                    check(abs(c.d)<=(if(c.strategy.onLane) abs(t.pit.apron)+0.01 else 7.0)) {
                        "$event off road t=${r.elapsed} ${c.driver.code} ${c.s},${c.d}"
                    }
                    check(c.strategy.rubber in 0.0..1.0 && c.strategy.charge in 0.0..1.0)
                    for(j in 0 until i) {
                        val b=r.cars[j]
                        val q=poses[j]
                        val dx=p.x-q.x;val dy=p.y-q.y
                        if(abs(dx)>9 || abs(dy)>9)continue
                        fun clear(a:Double,other:Double):Boolean {
                            val h=abs(cos(a-other));val k=abs(sin(a-other))
                            return abs(dx*cos(a)+dy*sin(a))>2.7*(1+h)+0.95*k ||
                                abs(dy*cos(a)-dx*sin(a))>0.95*(1+h)+2.7*k
                        }
                        check(clear(p.angle,q.angle)||clear(q.angle,p.angle)) {
                            "$event overlap t=${r.elapsed} $i/$j ${c.s},${c.d} ${b.s},${b.d}"
                        }
                    }
                }
            }
            if(develop) println("$event ${r.elapsed}s, passes ${r.passes}, grid ${r.order.take(5).map{it.driver.code}}, own ${r.cars.filter{it.strategy.player}.map{it.rank}}")
            check(r.finished && r.cars.all{it.strategy.stops==1 && !it.strategy.onLane}) {
                r.order.map{listOf(it.driver.code,it.s,it.d,it.strategy.stops)}.toString()
            }
            val report=cup.report(r)
            val result=cup.settle(r)
            assertEquals(report,result)
            assertEquals(before+result.award+result.sponsor+if(cup.won)3000 else if(cup.complete)1000 else 0,cup.cash)
            assertThrows(IllegalArgumentException::class.java){cup.settle(r)}
            assertEquals(cup.index*101,cup.table(true).sumOf{cup.teamPoints(it)})
            assertEquals(cup.index*101,cup.table(false).sumOf{cup.driverPoints(it)})
        }
        assertTrue(cup.complete)
        val cash=cup.cash
        cup.nextSeason()
        assertEquals(2,cup.season)
        assertEquals(0,cup.index)
        assertEquals(cash,cup.cash)
        assertEquals(0,cup.teamPoints(2))
    }
    @Test fun commandsAndResumeDuringService() {
        val a=weekend();val b=weekend()
        val driver=a.cars.first{it.strategy.player}
        driver.strategy.apply {
            pace=Pace.MAX;energy=Energy.ATTACK;fuelMode=Mixture.RICH;request(1,Rubber.MEDIUM)
        }
        repeat(770){a.step();b.step()}
        val normal=b.cars[driver.driver.id]
        assertTrue(driver.strategy.rubber<normal.strategy.rubber)
        assertTrue(driver.strategy.charge<normal.strategy.charge)
        assertTrue(driver.fuel<normal.fuel)
        assertNotEquals(driver.s,normal.s,0.2)
        while(driver.strategy.timer==0.0 && a.elapsed<220)a.step()
        assertTrue(driver.strategy.onLane && driver.strategy.timer>0)
        val restored=Race.restore(spa,a.grid,a.save())
        while(!a.finished && a.elapsed<900){a.step();restored.step()}
        assertTrue(a.finished)
        assertEquals(Rubber.MEDIUM,driver.strategy.tire)
        assertArrayEquals(a.save(),restored.save())
    }
    @Test fun oldRaceAndNewClock() {
        val r=Race(spa,grid)
        val size=java.io.ByteArrayOutputStream().also{r.cars[0].strategy.write(java.io.DataOutputStream(it))}.size()
        val bytes=r.save()
        val legacy=bytes.copyOf(bytes.size-size*22)
        assertArrayEquals(bytes,Race.restore(spa,grid,legacy).save())
        fun run(fps:Int,speed:Int):ByteArray {
            val race=weekend()
            val clock=RaceClock(race)
            repeat(320*fps/speed) { i->
                clock.advance((i+1)*1000000000L/fps-i*1000000000L/fps,speed)
            }
            return race.save()
        }
        assertArrayEquals(run(30,1),run(60,32))
    }
    @Test fun realLengths() {
        val circuits=Round.entries.map(::circuit)
        assertEquals(listOf(7004,4381,4259,5793,4309,5281),circuits.map{it.length.toInt()})
        assertEquals(listOf(19,14,14,11,15,16),circuits.map{it.turns.size})
        val laps=listOf(44,70,72,53,71,58)
        val distances=listOf(308054,306630,306592,306720,305879,306188)
        circuits.forEachIndexed { i,t->
            assertEquals(distances[i].toDouble(),t.length*laps[i]-t.startOffset,0.0)
            assertTrue(t.sectors.zipWithNext().all { (left,right)->left<right && right<t.length })
        }
    }
    @Test fun practiceAndSetup() {
        val c=Cup(grid,2,123)
        for(e in Round.entries) {
            val t=circuit(e)
            val trial=c.practice(t)
            assertEquals(3,trial.size)
            assertTrue(trial.all{it.size==2 && it[0]>45})
            val best=trial.indices.minBy {trial[it].average()}
            println("Practice $e ${trial.map{(it.average()*1000).roundToInt()}}")
            c.tune(Setup.entries[best])
            val loaded=Cup.restore(grid,c.save())
            assertEquals(c.setup,loaded.setup)
            assertEquals(c.field(),loaded.field())
            c.qualify(t)
            assertThrows(IllegalArgumentException::class.java){c.tune(Setup.HIGH)}
            val r=c.start(t)
            while(!r.finished && r.elapsed<980)r.step()
            c.settle(r)
            assertEquals(Setup.BALANCED,c.setup)
        }
    }
    @Test fun investment() {
        val a=Cup(grid,10,7);val b=Cup(grid,10,7)
        b.buy(Upgrade.ENGINE)
        a.qualify(spa);b.qualify(spa)
        for(d in grid) {
            val old=a.times!![d.id];val new=b.times!![d.id]
            if(d.teamId==a.team) assertTrue(old>new) else assertEquals(old,new,0.0)
        }
        assertTrue(b.projection(0,spa).pitLoss>0)
    }
}
