package dev.apex.sim

import kotlinx.serialization.json.*
import kotlin.math.*

data class Driver(val id: Int, val name: String, val team: String, val color: Int,
                  val skill: Int, val power: Int, val number: Int, val code: String,
                  val teamId: Int, val entrant: String) {
    companion object {
        fun grid(json: String): List<Driver> {
            val root = Json.parseToJsonElement(json).jsonObject
            val teams = root.getValue("teams").jsonArray
            return root.getValue("grid").jsonArray.mapIndexed { i, row ->
                val data = row.jsonArray.map { it.jsonPrimitive.content }
                val teamId = data[3].toInt()
                val team = teams[teamId].jsonArray.map { it.jsonPrimitive.content }
                Driver(i, data[2], team[0], team[1].toInt(16) or (255 shl 24),
                    data[4].toInt(), team[2].toInt(), data[0].toInt(), data[1],teamId,team[3])
            }.also { require(it.size==22 && it.groupBy(Driver::teamId).values.all { pair -> pair.size==2 }) }
        }
    }
}

data class Point(val x: Double, val y: Double, val z: Double, val width: Double,
                 val grip: Double, val wear: Double)
data class Pit(val entry: Double, val exit: Double, val box: Double,
               val offset: Double, val blend: Double) {
    fun stall(team:Int)=box.coerceIn(entry+blend+86,exit-blend-86)+(team-5)*14.0
    val apron get()=offset+sign(offset)*5.5
    fun lane(s:Double,team:Int):Double {
        val u=(1-abs(s-stall(team))/9).coerceIn(0.0,1.0)
        return lateral(s)+(apron-offset)*u*u*(3-2*u)
    }
    fun lateral(s: Double): Double {
        val t = (min(s - entry, exit - s) / blend).coerceIn(0.0,1.0)
        return offset * t*t*(3-2*t)
    }
}
data class Section(val p: Point, val s: Double, val heading: Double, val curvature: Double,
                   val slope: Double, val ideal: Double, val passing: Boolean) {
    val nx = -sin(heading)
    val ny = cos(heading)
    val radius get() = if (abs(curvature)<1e-8) Double.POSITIVE_INFINITY else 1/abs(curvature)
}
class Pose(var x: Double=0.0, var y: Double=0.0, var angle: Double=0.0)

fun turn(a: Double) = when {
    a > PI -> a-2*PI
    a < -PI -> a+2*PI
    else -> a
}

/** Closed Hermite curve. Resample by arc length so that s and laterals are in metres. */
class Circuit private constructor(val id: String, val length: Double, val sections: List<Section>,
                                  val pit: Pit, val sectors: List<Double>, val startOffset: Double,
                                  val turns:List<Double>) {
    val ds = length / sections.size
    val left = sections.minOf { it.p.x }
    val right = sections.maxOf { it.p.x }
    val top = sections.minOf { it.p.y }
    val bottom = sections.maxOf { it.p.y }
    fun wrap(s: Double) = s - floor(s / length)*length
    fun gap(s: Double) = s - round(s / length)*length
    fun index(s: Double) = (wrap(s)/ds).toInt().coerceIn(0, sections.lastIndex)
    operator fun get(i: Int) = sections[Math.floorMod(i, sections.size)]
    fun at(s: Double) = sections[index(s)]

    fun pose(s: Double, d: Double, out: Pose): Pose {
        val i = index(s)
        val a = sections[i]
        val b = get(i+1)
        val f = (wrap(s)-a.s)/ds
        out.x = a.p.x + (b.p.x-a.p.x)*f + d*(a.nx + (b.nx-a.nx)*f)
        out.y = a.p.y + (b.p.y-a.p.y)*f + d*(a.ny + (b.ny-a.ny)*f)
        out.angle = a.heading + turn(b.heading-a.heading)*f
        return out
    }

    companion object {
        fun read(json: String): Circuit {
            val root = Json.parseToJsonElement(json).jsonObject
            fun JsonObject.n(key: String) = getValue(key).jsonPrimitive.double
            fun JsonElement.values() = jsonArray.map { it.jsonPrimitive.double }
            val length = root.n("length")
            val count = (length / root.n("spacing")).roundToInt()
            val ds = length/count
            val knots = root.getValue("knots").jsonArray.map { it.values() }
            val passing = root.getValue("passing").jsonArray.map { it.values() }
            require(count in 200..20000 && knots.size>=4 && knots.all { it.size==6 && it[3]>=10 })
            val pit = root.getValue("pit").jsonObject.run {
                Pit(n("entry"),n("exit"),n("box"),n("offset"),n("blend"))
            }
            fun k(i: Int) = knots[Math.floorMod(i, knots.size)]
            fun chord(a: List<Double>, b: List<Double>) = hypot(a[0]-b[0], a[1]-b[1])
            val points = ArrayList<DoubleArray>()
            val dist = ArrayList<Double>()
            var total = 0.0
            for (i in 0..knots.size) {
                val a = k(i-1); val b = k(i); val c = k(i+1); val d = k(i+2)
                val size = chord(b,c)
                val steps = ceil(size).toInt()
                require(steps>0)
                for (j in 0 until (if (i==knots.size) 1 else steps)) {
                    val t = j.toDouble()/steps
                    val p = DoubleArray(6) { m ->
                        val u = (c[m]-a[m])*size/(chord(a,b)+size)
                        val v = (d[m]-b[m])*size/(size+chord(c,d))
                        b[m]+(c[m]-b[m])*t*t*(3-2*t)+u*t*(1-t)*(1-t)-v*t*t*(1-t)
                    }
                    points.lastOrNull()?.let { total += hypot(p[0]-it[0], p[1]-it[1]) }
                    points.add(p)
                    dist.add(total)
                }
            }
            var cursor = 0
            val samples = List(count) { i ->
                val target = i.toDouble()/count*total
                while (dist[cursor+1]<target) cursor++
                val f = (target-dist[cursor])/(dist[cursor+1]-dist[cursor])
                fun value(j: Int) = points[cursor][j]*(1-f)+points[cursor+1][j]*f
                Point(value(0)*length/total,value(1)*length/total,value(2),value(3),value(4),value(5))
            }
            fun p(i: Int) = samples[Math.floorMod(i,count)]
            fun angle(i: Int) = atan2(p(i+1).y-p(i-1).y,p(i+1).x-p(i-1).x)
            fun curve(i: Int) = turn(angle(i+2)-angle(i-2))/(4*ds)
            val sections = List(count) { i ->
                val s = i*ds
                val bend = curve(i)
                val line = (bend*150 - (curve(i-22)+curve(i+22))*60)
                Section(p(i),s,angle(i),bend,(p(i+1).z-p(i-1).z)/(2*ds),
                    tanh(line)*(p(i).width/2-2.1)*0.78,
                    passing.any { s in it[0]..it[1] || s-length in it[0]..it[1] })
            }
            return Circuit(root.getValue("id").jsonPrimitive.content,length,sections,pit,
                root.getValue("sectors").values(), root.n("startOffset"),root.getValue("turnStations").values())
        }
    }
}
