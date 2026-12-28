package dev.apex.sim

import java.io.*
import java.util.Random
import kotlin.math.*

enum class Round(val file:String) {
    SPA("spa"), BUDAPEST("hungary"), ZANDVOORT("netherlands"),
    MONZA("italy"), INTERLAGOS("brazil"), YAS("uae")
}
enum class Setup(val power:Int,val corner:Int) {
    LOW(8,-4), BALANCED(0,0), HIGH(-8,4)
}
enum class Upgrade(val cost:Int) {
    ENGINE(1600), AERO(1600), TYRES(1150), CREW(850), FIRST(1000), SECOND(1000)
}
enum class Facility(val cost:Int) {
    DYNO(1000), TUNNEL(1200), LAB(900), ACADEMY(800)
}
data class RoundResult(val order:List<Int>, val earned:Int, val sponsor:Int, val award:Int)
data class Projection(val first:Int,val last:Int,val pitLoss:Double,val total:Double,val rejoins:Int)

/** Cash units are thousands of euros. The order of driver ids stays tied to the sprite atlas. */
class Cup(val base:List<Driver>,val team:Int,val seed:Long) {
    companion object {
        const val LAPS=6
        private val awards=listOf(25,18,15,12,10,8,6,4,2,1)
        fun points(rank:Int)=awards.getOrNull(rank-1)?:0
        fun restore(base:List<Driver>,data:ByteArray):Cup {
            val r=DataInputStream(ByteArrayInputStream(data))
            require(r.readUTF()=="APEX-CUP1")
            val c=Cup(base,r.readInt(),r.readLong())
            with(c) {
                season=r.readInt();cash=r.readInt();setup=Setup.entries[r.readInt()];sponsor=r.readInt();worked=r.readBoolean()
                levels.indices.forEach { levels[it]=r.readInt() }
                plans.indices.forEach { plans[it]=Plan.read(r) }
                if(r.readBoolean()) times=List(base.size){r.readDouble()}
                repeat(r.readInt().also {require(it in 0..Round.entries.size)}) {
                    val order=List(base.size){r.readInt()}
                    require(order.sorted()==base.indices.toList())
                    history.add(RoundResult(order,r.readInt(),r.readInt(),r.readInt()))
                }
                if(r.available()>0) {
                    research=r.readInt();construction=r.readInt()
                    built.indices.forEach {built[it]=r.readBoolean()}
                    require(construction in -1..built.lastIndex && research>=0)
                }
                require(cash>=0 && season>=1 && levels.all{it in 0..4} && sponsor in 0..1)
            }
            require(r.available()==0)
            return c
        }
    }
    val pair=base.filter{it.teamId==team}.also { require(it.size==2) }
    val history=mutableListOf<RoundResult>()
    val index get()=history.size
    val complete get()=index==Round.entries.size
    val event get()=Round.entries[min(index,Round.entries.lastIndex)]
    val raceSeed get()=seed+season*10007L+index
    var season=1
        private set
    var cash=2600
        private set
    var sponsor=0
        private set
    var setup=Setup.BALANCED
        private set
    fun tune(option:Setup) {
        require(times==null && !complete)
        setup=option
    }
    var worked=false
        private set
    var times:List<Double>?=null
        private set
    val levels=IntArray(Upgrade.entries.size)
    val plans=mutableListOf(Plan(),Plan(Rubber.MEDIUM,3,Rubber.MEDIUM))
    private val strength=pair.first().power
    private val tier=when {strength>=96 -> 0;strength>=94 -> 1;strength>=89 -> 2;strength>=86 -> 3;else -> 4}
    val goal get()=max(1,listOf(2,3,6,8,10)[tier]-(season-1).coerceAtMost(5))
    val target get()=targetFor(sponsor)
    fun targetFor(id:Int)=max(1,listOf(3,5,10,13,16)[tier] - id*2-min(season-1,4))
    fun guaranteeFor(id:Int)=if(id==0) 1050 else 470
    fun bonusFor(id:Int)=if(id==0) 450 else 1610
    val bonus get()=bonusFor(sponsor)
    val seasonReward get()=if(!complete)0 else if(won)3000 else 1000
    val canDevelop get()=times==null && !worked && !complete
    val built=BooleanArray(Facility.entries.size)
    var construction=-1
        private set
    var research=0
        private set
    val yieldPerRace get()=1+built.count{it}
    fun site(u:Upgrade)=Facility.entries[min(3,u.ordinal)]
    fun needs(u:Upgrade)=levels[u.ordinal]*2
    fun unlocked(u:Upgrade)=levels[u.ordinal]==0 || built[site(u).ordinal]
    fun build(f:Facility):Boolean {
        if(times!=null || complete || construction>=0 || built[f.ordinal] || cash<f.cost)return false
        cash-=f.cost
        construction=f.ordinal
        return true
    }
    fun price(u:Upgrade)=u.cost+levels[u.ordinal]*330
    fun buy(u:Upgrade):Boolean {
        if(!canDevelop || !unlocked(u) || research<needs(u) || levels[u.ordinal]>=4 || cash<price(u))return false
        research-=needs(u);cash-=price(u);levels[u.ordinal]++;worked=true
        return true
    }
    fun contract(id:Int) {
        require(id in 0..1 && times==null && !complete)
        sponsor=id
    }
    fun field(tuning:Setup=setup)=base.map { d->
        if(d.teamId==team) d.copy(power=d.power+levels[0]*4+tuning.power,
            skill=d.skill+tuning.corner+levels[1]*3+levels[4+pair.indexOf(d)]*4)
        else d.copy(power=d.power+min(season-1,5),skill=d.skill+min(season-1,5))
    }
    fun qualifiesAt(t:Circuit)=!complete && t.id.substringBefore('-')==event.file
    /** One independent flying lap per car. No traffic or assigned lap times. */
    fun qualify(t:Circuit) {
        require(qualifiesAt(t) && times==null)
        val dyn=Dynamics(t)
        val jitter=Random(raceSeed)
        times=field().map { d -> flyingLap(t,dyn,d,(jitter.nextDouble()-0.5)*0.024) }
    }
    /** Equal fuel and conditions for both pilots across all wing settings. */
    fun practice(t:Circuit):List<List<Double>> {
        require(qualifiesAt(t) && times==null)
        val dyn=Dynamics(t)
        return Setup.entries.map { setting ->
            field(setting).filter{it.teamId==team}.map{flyingLap(t,dyn,it,0.0)}
        }
    }
    private fun flyingLap(t:Circuit,dyn:Dynamics,d:Driver,form:Double):Double {
        val c=Car(d,0.0,1)
        c.s=0.0;c.d=t.at(0.0).ideal;c.v=min(91.0,dyn.target(0.0))
        c.form=form
        var time=0.0
        while(c.s<t.length) {
            val v=dyn.speed(c,null,70.0,0.05)
            val ds=(c.v+v)*0.025
            c.d=Decisions.steer(c,null,70.0,t,0.05)
            time+=0.05*min(1.0,(t.length-c.s)/max(0.00001,ds))
            c.s+=ds;c.v=v
            check(time<400)
        }
        return time
    }
    val startingOrder get()=base.indices.sortedBy { times!![it] }
    fun projection(i:Int,t:Circuit):Projection {
        val plan=plans[i]
        val elapsed=times!![pair[i].id]
        fun wear(laps:Int,type:Rubber)=laps*(1.0-levels[2]*0.06)/type.life
        fun stint(laps:Int,type:Rubber):Double {
            val used=wear(laps,type)
            return laps*elapsed*(1-0.64*(type.grip-1)+0.006*used+max(0.0,used-0.83)*0.029)
        }
        val loss=(t.pit.exit-t.pit.entry)*(1/22.2-elapsed/t.length)+4.8-0.32*levels[3]
        val rank=startingOrder.indexOf(pair[i].id)+1
        val total=stint(plan.stop,plan.start)+stint(LAPS-plan.stop,plan.next)+loss+5
        return Projection((wear(plan.stop,plan.start)*100).roundToInt(),
            (wear(LAPS-plan.stop,plan.next)*100).roundToInt(),loss,total,
            min(22,rank+(loss/(1.6+0.65*plan.stop)).roundToInt()))
    }
    fun start(t:Circuit):Race {
        require(qualifiesAt(t) && times!=null)
        val race=Race(t,field(),LAPS,raceSeed)
        race.objective=target
        race.startGrid(startingOrder)
        val random=Random(raceSeed)
        for(c in race.cars) {
            val i=pair.indexOfFirst { it.id==c.driver.id }
            val strat=c.strategy
            val plan=if(i>=0)plans[i] else when(random.nextInt(4)) {
                0 -> Plan()
                1 -> Plan(Rubber.HARD,4,Rubber.SOFT)
                2 -> Plan(Rubber.MEDIUM,3,Rubber.HARD)
                else -> Plan(Rubber.MEDIUM,3,Rubber.MEDIUM)
            }
            strat.configure(plan,i>=0,c.rank)
            c.fuel=10.12
            if(i>=0) {strat.preservation=levels[2];strat.crew=levels[3]}
        }
        return race
    }
    fun driverPoints(id:Int)=history.sumOf { points(it.order.indexOf(id)+1) }
    fun teamPoints(id:Int)=base.filter{it.teamId==id}.sumOf{driverPoints(it.id)}
    fun table(teams:Boolean):List<Int> {
        val ids=if(teams) (0..10) else base.indices
        val counts=ids.map { id ->history.flatMap { h ->
            h.order.indices.filter { (if(teams)base[h.order[it]].teamId else h.order[it])==id }
        }.sorted() }
        val scores=ids.map { if(teams)teamPoints(it) else driverPoints(it) }
        return ids.sortedWith { a,b ->
            var diff=scores[b]-scores[a]
            if(diff==0) for(i in counts[a].indices) {
                diff=counts[a][i]-counts[b][i]
                if(diff!=0)break
            }
            diff
        }
    }
    val position get()=table(true).indexOf(team)+1
    val won get()=complete && position<=goal
    fun report(r:Race):RoundResult {
        require(qualifiesAt(r.track) && r.finished && times!=null && r.seed==raceSeed && r.laps==LAPS)
        val pos=r.order.map{it.driver.id}
        val own=pair.map{pos.indexOf(it.id)+1}
        val earned=own.sumOf{points(it)}
        val payment=guaranteeFor(sponsor)+if(own.min()<=target)bonus else 0
        val reward=earned*32
        return RoundResult(pos,earned,payment,reward)
    }
    fun settle(r:Race):RoundResult {
        val result=report(r)
        cash+=result.sponsor+result.award
        if(construction>=0) {built[construction]=true;construction=-1}
        research+=yieldPerRace
        history.add(result)
        times=null;worked=false;setup=Setup.BALANCED
        cash+=seasonReward
        return result
    }
    fun nextSeason() {
        require(complete)
        history.clear();season++
    }
    fun save():ByteArray {
        val buf=ByteArrayOutputStream()
        DataOutputStream(buf).use { out->
            out.writeUTF("APEX-CUP1");out.writeInt(team);out.writeLong(seed)
            out.writeInt(season);out.writeInt(cash);out.writeInt(setup.ordinal);out.writeInt(sponsor);out.writeBoolean(worked)
            levels.forEach(out::writeInt);plans.forEach{it.write(out)}
            out.writeBoolean(times!=null);times?.forEach(out::writeDouble)
            out.writeInt(index)
            history.forEach { h->
                h.order.forEach(out::writeInt)
                out.writeInt(h.earned);out.writeInt(h.sponsor);out.writeInt(h.award)
            }
            out.writeInt(research);out.writeInt(construction);built.forEach(out::writeBoolean)
        }
        return buf.toByteArray()
    }
}
