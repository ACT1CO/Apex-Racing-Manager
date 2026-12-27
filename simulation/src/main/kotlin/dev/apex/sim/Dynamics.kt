package dev.apex.sim

import kotlin.math.*

/** v²/R <= mechanical grip + aero coefficient * v². Propagate braking constraints backwards. */
class Dynamics(val track: Circuit) {
    val limit = DoubleArray(track.sections.size) { i ->
        val s = track[i]
        val k = abs(s.curvature)
        min(98.0, sqrt(18.9*s.p.grip/max(0.001, k*0.86 - 0.0058)))
    }
    init {
        for (i in 2*limit.size-1 downTo 0) {
            val j = i%limit.size
            val v = limit[(j+1)%limit.size]
            val braking = 22.0 + 0.0024*v*v + 9.81*track[j].slope
            limit[j] = min(limit[j],sqrt(v*v+2*braking*track.ds))
        }
    }

    fun target(s: Double): Double {
        val i = track.index(s)
        val f = (track.wrap(s)-track[i].s)/track.ds
        return limit[i]*(1-f)+limit[(i+1)%limit.size]*f
    }

    fun speed(c: Car, lead: Car?, distance: Double, dt: Double): Double {
        val section = track.at(c.s)
        val wake = if (lead==null) 0.0 else
            (1-distance/64.0).coerceIn(0.0,1.0)*(1-abs(c.d-lead.d)/4.0).coerceIn(0.0,1.0)
        val v = c.v
        val mass = 770.0+c.fuel
        val st=c.strategy
        val power=when {
            !st.enabled -> 1.0
            c.fuel<=0 -> 0.34
            st.lift -> 0.75
            else -> st.fuelMode.power+st.bonus
        }
        val drive = power* (790000 + 3700*(c.driver.power-90)) / max(30.0,v)
        val drag = 0.84*v*v*(1-0.18*wake)
        val acc = min(13.9*min(1.05,power)+0.0012*v*v, (drive-drag)/mass)-9.81*section.slope
        val pace = 1.0 + (c.driver.skill-92)*0.0019 + c.form
        val grip = (1-0.022*wake-0.003*abs(c.d-section.ideal)) * pace * st.grip
        val top = 94.2+(c.driver.power-90)*0.28 + 3.8*wake + c.form*80 + (power-1)*23 + (st.grip-1)*39
        var goal = min(top,target(c.s+v*dt+1.5)*grip)
        if (lead!=null && abs(lead.d-c.d)<3.05) {
            val clear = max(0.0,distance-11.2)
            goal = min(goal, lead.v + clear*0.72)
        }
        val brake = 27.0 + v*v*0.0029
        return max(0.0, v+(goal-v).coerceIn(-brake*dt,acc*dt))
    }
}

enum class Action { LINE, CHASE, PASS_LEFT, PASS_RIGHT, SIDE_BY_SIDE, YIELD }

object Decisions {
    fun steer(c: Car, lead: Car?, ahead: Double, track: Circuit, dt: Double): Double {
        val section = track.at(c.s)
        val bound = section.p.width/2-1.6
        var target = track.at(c.s+min(18.0,c.v*0.24)).ideal
        c.action = Action.LINE
        if (lead != null) {
            c.action = Action.CHASE
            if (ahead<10.7) {
                target = c.d
                c.action = Action.SIDE_BY_SIDE
            } else if (ahead<42 && (!c.strategy.lift && (section.passing || c.v-lead.v>1.8 || c.commit>0))) {
                if (c.commit<=0) {
                    c.side = when {
                        lead.d>1.1 -> -1
                        lead.d< -1.1 -> 1
                        abs(c.d-lead.d)>1.0 -> if(c.d>lead.d) 1 else -1
                        else -> if (track.at(c.s+90).curvature>=0) 1 else -1
                    }
                    c.commit = 1.7
                }
                target = lead.d + 3.65*c.side
                if (abs(target)>bound && abs(c.d-lead.d)<2.9) {
                    c.side = -c.side
                    target = lead.d + 3.65*c.side
                }
                c.action = if (c.side<0) Action.PASS_LEFT else Action.PASS_RIGHT
            }
        }
        c.commit = max(0.0,c.commit-dt)
        val maxMove = min(4.0,c.v*0.126)*dt
        return c.d + ((target.coerceIn(-bound,bound)-c.d)*dt*2.7).coerceIn(-maxMove,maxMove)
    }
}
