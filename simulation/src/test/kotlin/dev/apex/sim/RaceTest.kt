package dev.apex.sim

import org.junit.Assert.*
import org.junit.Test
import java.io.File
import kotlin.math.*

class RaceTest {
    private val track = Circuit.read(File("assets/tracks/spa.json").readText())
    private val drivers = Driver.grid(File("assets/grid.json").readText())
    @Test fun event() {
        assertEquals(7004.0, track.length, 0.0)
        assertEquals(308052.0, track.length*44-track.startOffset, 0.0)
        assertEquals(listOf(0.0,2254.0,5074.0),track.sectors)
        assertEquals(19,track.turns.size)
        assertEquals(11,drivers.map { it.team }.distinct().size)
        assertEquals("12,3,63,16,44,81,41,5,30,10,43,27,1,87,23,31,77,11,55,18,6,14",drivers.joinToString(","){ it.number.toString() })
        val p = track.pose(-1.0,0.0,Pose())
        val q = track.pose(1.0,0.0,Pose())
        assertEquals(2.0,hypot(q.x-p.x,q.y-p.y),0.03)
        println("Minimum R = ${track.sections.minOf { it.radius }}")
    }
    @Test fun raceAndTraffic() {
        val race = Race(track,drivers,3)
        val poses = List(22){ Pose() }
        var maxSpeed=0.0
        var nearest = 999.0
        while (!race.finished && race.elapsed < 650) {
            race.step()
            for ((i,c) in race.cars.withIndex()) {
                assertTrue(c.v in 0.0..103.0)
                assertTrue(c.s>=c.prevS && c.s-c.prevS<=6.5)
                assertTrue(abs(c.d)+1.0<=track.at(c.s).p.width/2)
                if(!c.done) assertEquals(max(0,(c.s/track.length).toInt()),c.lap)
                assertSame(c,race.order[c.rank-1])
                if(!c.done && c.rank>1) assertTrue(race.order[c.rank-2].s>=c.s)
                maxSpeed=max(maxSpeed,c.v)
                val p=track.pose(c.s,c.d,poses[i])
                for(j in 0 until i) {
                    val b=race.cars[j]
                    if (abs(track.gap(c.s-b.s))<7.699)
                        assertTrue("Unsafe pass at ${race.elapsed}",abs(c.d-b.d)>=3.149)
                    val q=poses[j]
                    val dx=p.x-q.x; val dy=p.y-q.y
                    if(abs(dx)>9 || abs(dy)>9) continue
                    nearest = min(nearest,hypot(dx,dy))
                    // Separating axis test for rotated 5.4 x 1.9 m bodies.
                    fun clear(a: Double, bAngle: Double): Boolean {
                        val h=abs(cos(a-bAngle)); val k=abs(sin(a-bAngle))
                        return abs(dx*cos(a)+dy*sin(a))>2.7*(1+h)+0.95*k ||
                            abs(dy*cos(a)-dx*sin(a))>0.95*(1+h)+2.7*k
                    }
                    assertTrue("Overlap at ${race.elapsed}, $i, $j",clear(p.angle,q.angle)||clear(q.angle,p.angle))
                }
            }
        }
        println("3 laps ${race.elapsed}s, passes ${race.passes}, peak ${maxSpeed*3.6} km/h, min distance $nearest")
        assertTrue(maxSpeed>80)
        assertTrue(race.passes>0)
        assertTrue(race.finished)
        assertTrue(race.order.all { it.lap==3 && it.finish.isFinite() })
        assertTrue(race.order.zipWithNext().all { (a,b)-> a.finish<=b.finish })
    }
    @Test fun startLineIsNotALap() {
        val r=Race(track,drivers)
        repeat(150){r.step()}
        assertTrue(r.cars.last().s>0)
        assertTrue(r.cars.all { it.lap==0 })
    }
    @Test fun passingNeedsClearance() {
        val r=Race(track,drivers)
        val front=r.cars[0]; val challenger=r.cars[1]
        challenger.s=front.s+1
        r.step()
        assertEquals(1,challenger.rank)
        assertEquals(0,r.passes)
        challenger.s=front.s+5.6
        r.step()
        assertEquals(1,r.passes)
        repeat(5){r.step()}
        assertEquals(1,r.passes)
    }
    @Test fun repeatability() {
        fun run(seed:Long):ByteArray {
            val r=Race(track,drivers,1,seed)
            repeat(4000){r.step()}
            assertTrue(r.finished)
            return r.save()
        }
        assertArrayEquals(run(11),run(11))
        assertFalse(run(11).contentEquals(run(12)))
    }
    @Test fun saveResume() {
        val r=Race(track,drivers,2)
        repeat(1843){r.step()}
        val b=Race.restore(track,drivers,r.save())
        repeat(5000){r.step(); b.step()}
        assertTrue(b.finished)
        assertArrayEquals(r.save(),b.save())
        assertThrows(IllegalArgumentException::class.java){ Race.restore(track,drivers.reversed(),r.save()) }
    }
    @Test fun frameRates() {
        fun run(fps:Int, speed:Int): ByteArray {
            val r=Race(track,drivers,2)
            val clock=RaceClock(r)
            clock.advance(1000000000,0)
            assertEquals(0,r.ticks)
            repeat(192*fps/speed) { i ->
                clock.advance((i+1)*1000000000L/fps-i*1000000000L/fps,speed)
            }
            assertEquals(3840,r.ticks)
            return r.save()
        }
        assertArrayEquals(run(30,1),run(60,1))
        assertArrayEquals(run(144,1),run(60,32))
    }
    @Test fun fullDistance() {
        val r = Race(track,drivers,44)
        while(!r.finished && r.elapsed<8000) r.step()
        println("Full GP ${r.elapsed}s, laps ${r.order.last().lap} to ${r.order.first().lap}, passes ${r.passes}")
        assertTrue(r.finished)
        assertEquals(44,r.order.first().lap)
        assertTrue(r.cars.all { it.done && it.lap<=44 })
    }
}
