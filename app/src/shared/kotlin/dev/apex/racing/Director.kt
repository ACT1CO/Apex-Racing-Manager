package dev.apex.racing

import android.app.*
import android.os.Bundle
import android.widget.Toast
import dev.apex.sim.*
import kotlinx.coroutines.*
import kotlin.math.*

enum class Page { HOME, SHOP, CALENDAR, TABLE, MORE, PICK, QUICK, PLAN, GRID, RESULTS, GUIDE, PRACTICE, AUTO, BASE }
data class Cell(val title:String,val detail:String="",val color:Int=WHITE,val fill:Int=FIELD,
                val size:Int=15,val weight:Float=1f,val action:(()->Unit)?=null)
data class Band(val cells:List<Cell> = emptyList(),val poster:Driver?=null,val panel:Int=0)
data class Office(val page:Page,val content:List<Band>,val nav:List<Cell>,val next:Cell?)
val GOLD=0xffffb020.toInt()
val ACTIVE=0xff143346.toInt()

/** One screen model shared by the Compose and offline clients. No race state in views. */
class Director(private val a:Activity,state:Bundle?,val refresh:()->Unit) {
    val game=Game(a)
    private val job=CoroutineScope(SupervisorJob()+Dispatchers.Default)
    private val cup get()=game.cup!!
    private val base get()=game.grid
    private var page=state?.getString("page")?.let{Page.valueOf(it)}
        ?:if(game.cup==null)Page.PICK else Page.HOME
    private var candidate=state?.getInt("candidate")?:game.team
    private var quickTeam=state?.getInt("quickTeam")?:game.team
    private var pilot=state?.getInt("pilot")?:0
    private var teams=state?.getBoolean("teams")?:true
    private var awaiting=false
    private var busy=false
    private var quick=false
    private var saved:Race?=null
    private val bands=mutableListOf<Band>()
    private var next:Cell?=null
    private fun s(id:Int,vararg p:Any)=if(p.isEmpty())a.getString(id) else a.getString(id,*p)
    private fun names(id:Int)=game.names(id)
    private fun cash(v:Int)=s(R.string.money,v/1000.0)
    private fun point(v:Int)=s(R.string.points,v)
    fun store(out:Bundle) {
        out.putString("page",(if(busy)Page.HOME else page).name)
        out.putInt("pilot",pilot);out.putBoolean("teams",teams);out.putInt("candidate",candidate)
        out.putInt("quickTeam",quickTeam);out.putBoolean("quick",quick)
        out.putBoolean("awaiting",awaiting)
    }
    init {
        quick=state?.getBoolean("quick")?:false
        awaiting=state?.getBoolean("awaiting")?:false
        if(page==Page.AUTO)page=Page.HOME
        load()
        if(game.cup!=null && game.prefs.getInt("lesson",-1)==-1)
            game.prefs.edit().putInt("lesson",cup.season*10+cup.index).apply()
    }
    private fun load() {
        game.career=game.cup!=null && page!=Page.QUICK && page!=Page.PICK && !(page==Page.RESULTS && quick)
        game.team=if(game.career)cup.team else game.prefs.getInt("team",2)
        saved=game.saved()
    }
    fun resume() {
        if(!awaiting)return
        awaiting=false
        page=if(quick)Page.QUICK else Page.HOME
        load()
        if(saved?.finished==true)page=Page.RESULTS
        refresh()
    }
    fun dispose(){job.cancel()}
    private fun go(target:Page) {
        page=target
        if(target!=Page.RESULTS)quick=target==Page.QUICK
        load()
        refresh()
    }
    fun back():Boolean {
        if(busy)return true
        if(page==Page.HOME || page==Page.PICK && game.cup==null)return false
        if(page==Page.RESULTS)go(if(quick)Page.QUICK else Page.HOME)
        else if(page==Page.BASE)go(Page.SHOP)
        else go(if(game.cup==null)Page.PICK else Page.HOME)
        return true
    }
    private fun confirm(title:String,detail:String,ok:Int,act:()->Unit) {
        AlertDialog.Builder(a).setTitle(title).setMessage(detail).setPositiveButton(ok){_,_->act()}
            .setNegativeButton(R.string.cancel,null).show()
    }
    private fun row(vararg c:Cell){bands.add(Band(c.toList()))}
    private fun title(value:String){row(Cell(value,fill=BG,size=25))}
    private fun label(id:Int){row(Cell(s(id),color=MUTE,fill=BG,size=13))}
    private fun hint(id:Int){row(Cell("",s(id),fill=BG))}
    private fun button(id:Int,act:()->Unit){row(Cell(s(id),color=BLUE,action=act))}
    private fun action(value:String,act:()->Unit){next=Cell(value,fill=RED,size=17,action=act)}
    private fun select(value:String,selected:Boolean,act:()->Unit)=
        Cell(value,color=if(selected)BLUE else WHITE,fill=if(selected)ACTIVE else FIELD,size=14,action=act)
    private fun stat(v:String,key:Int,color:Int=WHITE)=Cell(v,s(key),color,SHEET,19)
    private fun poster(d:Driver){bands.add(Band(poster=d))}
    private fun launch(r:Race) {
        if(awaiting)return
        awaiting=true;game.launch(a,r)
    }
    private fun calculate() {
        confirm(s(R.string.confirm_auto),s(R.string.auto_hint),R.string.auto) {
            val r=saved?:cup.start(game.track)
            game.save(r)
            page=Page.AUTO;busy=true;refresh()
            job.launch {
                val ok=runCatching {
                    while(!r.finished && r.elapsed<1800) {
                        if(r.ticks%100L==0L)ensureActive()
                        r.step()
                    }
                    check(r.finished)
                }.isSuccess
                ensureActive()
                a.runOnUiThread {
                    if(!a.isDestroyed && !a.isFinishing) {
                        busy=false
                        if(ok){game.save(r);go(Page.RESULTS)}
                        else {Toast.makeText(a,R.string.radio_error,Toast.LENGTH_LONG).show();go(Page.HOME)}
                    }
                }
            }
        }
    }
    fun view():Office {
        bands.clear();next=null
        when(page) {
            Page.PICK -> pick(false)
            Page.QUICK -> pick(true)
            Page.HOME -> home()
            Page.PLAN -> plan()
            Page.GRID -> grid()
            Page.SHOP -> garage()
            Page.BASE -> facilities()
            Page.PRACTICE -> practice()
            Page.CALENDAR -> calendar()
            Page.TABLE -> table()
            Page.RESULTS -> results()
            Page.MORE -> more()
            Page.GUIDE -> {
                title(s(R.string.how_to))
                if(game.cup!=null)row(Cell("Включить обучение","Показывать подсказки до конца текущего этапа",BLUE,ACTIVE){
                    game.prefs.edit().putBoolean("coach",true).putInt("lesson",if(cup.complete)(cup.season+1)*10 else cup.season*10+cup.index).apply();go(Page.HOME)
                })
                row(Cell("База и исследования","Первый уровень доступен сразу. Для следующих постройте профильное здание и накопите 2, 4 или 6 очков исследований. Каждое здание приносит 1 ОИ за этап."))
                names(R.array.guide).forEach {row(Cell("",it,fill=SHEET))}
            }
            Page.AUTO -> {title(s(R.string.working));poster(cup.pair[0]);hint(R.string.busy)}
        }
        val nav=if(page in listOf(Page.PICK,Page.QUICK,Page.AUTO,Page.RESULTS) || game.cup==null)
            emptyList() else names(R.array.tabs).mapIndexed { i,text->
                val tab=Page.entries[i]
                Cell(text,color=if(page==tab)BLUE else MUTE,fill=if(page==tab)ACTIVE else SHEET,size=12){go(tab)}
            }
        return Office(page,bands.toList(),nav,next)
    }

    private fun pick(single:Boolean) {
        val existing=saved
        if(single && existing!=null) {
            row(Cell(if(existing.finished)s(R.string.show_results) else s(R.string.continue_run,existing.lap,existing.laps),
                game.pair().first().team,BLUE,ACTIVE,17) {
                if(existing.finished)go(Page.RESULTS) else launch(existing)
            })
        }
        val id=if(single) quickTeam else candidate
        val drivers=base.filter{it.teamId==id}
        val leader=drivers.first()
        title(s(if(single)R.string.quick else R.string.cup_title))
        if(!single)hint(R.string.cup_intro)
        poster(leader)
        label(R.string.choose_team)
        fun shift(n:Int) {
            if(single) quickTeam=(id+n+11)%11 else candidate=(id+n+11)%11
            refresh()
        }
        row(Cell("‹",size=26,weight=0.52f){shift(-1)},
            Cell(leader.team,color=leader.color,fill=SHEET,size=19,weight=2.7f),
            Cell("›",size=26,weight=0.52f){shift(1)})
        row(*drivers.map{Cell(it.name,"#${it.number}",it.color,SHEET)}.toTypedArray())
        if(single) {
            row(select(s(R.string.short_race),game.laps==3){game.laps=3;refresh()},
                select(s(R.string.long_race),game.laps==44){game.laps=44;refresh()})
            hint(R.string.quick_hint)
            action(s(R.string.go)){
                fun start(){game.team=id;launch(Race(game.track,base,game.laps,System.nanoTime()))}
                if(existing==null)start() else confirm(s(R.string.confirm),s(R.string.save_notice),R.string.go,::start)
            }
            button(R.string.back_home){back()}
        } else {
            row(Cell(s(R.string.goal,Cup(base,id,0).goal),color=GREEN,fill=SHEET))
            action(s(R.string.pick,leader.team)){
                game.cup=Cup(base,id,System.nanoTime());game.career=true;game.team=id
                game.prefs.edit().putInt("lesson",10).apply()
                game.store(true);go(Page.HOME)
            }
            if(game.cup!=null)button(R.string.cancel_edit){back()}
            else if(existing!=null)button(if(existing.finished)R.string.show_results else R.string.resume){
                quick=true;if(existing.finished)go(Page.RESULTS) else launch(existing)
            }
            button(R.string.quick_label){go(Page.QUICK)}
        }
    }

    private fun stats() {
        val c=cup
        row(stat(cash(c.cash),R.string.balance,GREEN),
            stat(point(c.teamPoints(c.team)),R.string.score),
            stat(if(c.index==0)"—" else "P${c.position}",R.string.rank,BLUE))
    }
    private fun home() {
        val c=cup
        val d=c.pair.first()
        val r=saved
        row(Cell(d.team,s(R.string.season,c.season,min(6,c.index+1)),d.color,BG,24))
        stats()
        if(c.complete) {
            title(s(if(c.won)R.string.cup_win else R.string.cup_loss))
            row(Cell(s(R.string.goal,c.goal),s(R.string.season_bonus,c.position,cash(c.seasonReward)),GREEN,SHEET))
            button(R.string.standings){go(Page.TABLE)}
            hint(R.string.new_hint)
            action(s(R.string.new_season,c.season+1)) {c.nextSeason();game.store();go(Page.HOME)}
        } else {
            if(c.times==null && c.canDevelop)coach(1,"Первый уикенд","Ваша цель — финишировать хотя бы одной машиной в топ-${c.target}. Зайдите в гараж. Там можно усилить обе машины и начать стройку.")
            poster(d)
            row(Cell("База команды   →",if(c.construction>=0)"Строится • "+sites[c.construction] else "${c.built.count{it}} из 4 зданий   /   ${c.research} ОИ",BLUE,ACTIVE){go(Page.BASE)})
            row(Cell(s(R.string.team_goal,c.target),s(R.string.bonus,c.target,cash(c.bonus)),GOLD,SHEET,18))
            if(r!=null) {
                if(r.finished)action(s(R.string.race_done)){go(Page.RESULTS)}
                else {
                    action(s(R.string.continue_run,r.lap,r.laps)){launch(r)}
                    button(R.string.auto){calculate()}
                    hint(R.string.race_explain)
                }
            } else if(c.times!=null) {
                gridPair()
                action(s(R.string.to_plan)){go(Page.PLAN)}
                button(R.string.back_to_grid){go(Page.GRID)}
            } else {
                if(c.canDevelop) {
                    if(c.index==0)hint(R.string.first_hint) else hint(R.string.cup_tip)
                    action(s(R.string.to_garage)){go(Page.SHOP)}
                    row(Cell(s(R.string.qualify),s(R.string.qualify_hint),BLUE){qualify()})
                } else {
                    hint(R.string.done_work)
                    row(Cell(s(R.string.practice_link),s(R.string.practice_hint,names(R.array.wings)[c.setup.ordinal]),BLUE,ACTIVE){
                        go(Page.PRACTICE)
                    })
                    action(s(R.string.qualify)){qualify()}
                }
                partners()
            }
            row(Cell(s(R.string.goal,c.goal),color=MUTE,fill=BG,size=14))
        }
        if(c.history.isNotEmpty()) {
            val h=c.history.last()
            row(Cell(s(R.string.last_result,names(R.array.events)[c.index-1],h.earned),
                s(R.string.last_detail,d.code,h.order.indexOf(d.id)+1,c.pair[1].code,h.order.indexOf(c.pair[1].id)+1),
                WHITE,SHEET,17){go(Page.CALENDAR)})
            row(Cell(s(R.string.receipt,cash(h.sponsor+h.award)),color=GREEN,fill=BG,size=14))
        }
    }
    private fun partners() {
        label(R.string.partners)
        hint(R.string.sponsor_hint)
        val c=cup
        row(*names(R.array.contracts).mapIndexed {i,v->
            val chosen=c.sponsor==i
            Cell(if(chosen)s(R.string.contract_selected,v) else v,
                s(R.string.fixed_pay,cash(c.guaranteeFor(i)),cash(c.bonusFor(i)),
                    c.targetFor(i)),if(chosen)BLUE else WHITE,if(chosen)ACTIVE else SHEET,15) {
                c.contract(i);game.store();refresh()
            }
        }.toTypedArray())
    }
    private fun qualify() {
        if(cup.times==null) {cup.qualify(game.track);game.store()}
        go(Page.GRID)
    }
    private val sites=listOf("Моторный стенд","Аэротруба","Лаборатория шин","Академия команды")
    private val branches=listOf("Двигатель","Аэродинамика","Подвеска","Механики и оба пилота")
    private fun coach(step:Int,heading:String,detail:String) {
        if(game.prefs.getBoolean("coach",true) && game.prefs.getInt("lesson",cup.season*10+cup.index)==cup.season*10+cup.index)
            row(Cell("$step / 6    $heading",detail+"\nНажмите здесь, чтобы скрыть обучение.",BLUE,ACTIVE,16){
                game.prefs.edit().putBoolean("coach",false).apply();refresh()
            })
    }
    private fun facilities() {
        val c=cup
        title("База команды")
        stats()
        bands.add(Band(poster=c.pair.first(),panel=2))
        row(Cell("Исследования   •   ${c.research} ОИ",
            "За этап даётся 1 очко исследований и ещё по 1 за каждое здание. Стройка завершится после гонки. До квалификации можно заказать одно здание и одно улучшение.",GREEN,SHEET))
        for(f in Facility.entries) {
            val i=f.ordinal
            val state=when {
                c.built[i]->"Работает"
                c.construction==i->"Строится"
                c.complete || c.times!=null->"После этапа"
                c.construction>=0->"Бригада занята"
                c.cash<f.cost->"Не хватает "+cash(f.cost-c.cash)
                else->"Строить  •  "+cash(f.cost)
            }
            val ready=!c.built[i] && c.construction<0 && !c.complete && c.times==null && c.cash>=f.cost
            val buy:(()->Unit)?=if(!ready)null else ({
                confirm(sites[i],"Строительство обойдётся в ${cash(f.cost)}. Останется ${cash(c.cash-f.cost)}.",android.R.string.ok){
                    if(c.build(f)){game.store();refresh()}
                }
            })
            row(Cell("0${i+1}   "+sites[i],branches[i]+"  •  уровни 2–4",WHITE,SHEET,16,1.55f,buy),
                Cell(state,if(c.built[i])"+1 ОИ / этап" else if(ready)"До конца этапа" else cash(f.cost),if(ready)BLUE else if(c.built[i])GREEN else GOLD,if(ready)ACTIVE else SHEET,13,1f,buy))
        }
        action("В гараж   →"){go(Page.SHOP)}
    }
    private fun garage() {
        val c=cup
        title(s(R.string.garage))
        stats()
        bands.add(Band(poster=c.pair.first(),panel=1))
        row(Cell("База   /   ${c.built.count{it}} из 4    →",if(c.construction>=0)"Строится • "+sites[c.construction] else "Строительство и исследования",BLUE,ACTIVE,16,1.6f){go(Page.BASE)},
            Cell("${c.research} ОИ","+${c.yieldPerRace} / этап",GREEN,SHEET){go(Page.BASE)})
        if(c.canDevelop)coach(2,"Подготовьте машину","Если бюджет позволяет, улучшите двигатель и постройте моторный стенд. Затем откройте практику.")
        hint(when{c.canDevelop->R.string.garage_rule;c.times!=null || c.complete->R.string.garage_lock;else->R.string.done_work})
        if(!c.complete && saved==null) {
            if(c.times==null)action(s(R.string.qualify)){qualify()}
            else action(s(R.string.to_plan)){go(Page.PLAN)}
        }
        if(!c.complete && c.times==null) {
            row(Cell(s(R.string.practice_link),s(R.string.practice_hint,names(R.array.wings)[c.setup.ordinal]),BLUE,ACTIVE){
                go(Page.PRACTICE)
            })
        }
        
        val drivers=c.field().filter{it.teamId==c.team}
        val effects=names(R.array.effects)
        for(u in Upgrade.entries) {
            val i=u.ordinal
            if(i==4) {
                label(R.string.crew_title)
                row(*drivers.map{Cell(it.name,s(R.string.rating,it.skill,it.power),it.color,SHEET)}.toTypedArray())
            }
            val level=c.levels[i]
            val name=names(R.array.upgrades)[i]+if(i>=4)"   /   "+drivers[i-4].name else ""
            val cost=c.price(u)
            val ok=c.canDevelop && level<4 && cost<=c.cash && c.unlocked(u) && c.research>=c.needs(u)
            val price=when{
                level==4->s(R.string.maxed)
                !c.canDevelop->s(R.string.level,level)
                !c.unlocked(u)->sites[c.site(u).ordinal]+" →"
                c.research<c.needs(u)->"Нужно ${c.needs(u)} ОИ"
                c.cash<cost->s(R.string.short_cash,cash(cost-c.cash))
                else->cash(cost)
            }
            fun metric(n:Int)=when(i) {
                0->"+${4*n} мощн."
                1->"+${3*n} повороты"
                2->"−${6*n}% износ"
                3->"%.2f с".format(3.15-0.32*n)
                else->"+${4*n} темп"
            }
            val change=if(level<4)"${metric(level)}  →  ${metric(level+1)}" else metric(level)
            val purchase:(()->Unit)?=if(!c.unlocked(u) && level<4 && c.canDevelop)({go(Page.BASE)}) else if(!ok)null else ({
                confirm(s(R.string.buy_title,name,cash(cost)),change+"\n"+s(R.string.left_over,cash(c.cash-cost))+"\nОстанется ОИ • ${c.research-c.needs(u)}",R.string.buy) {
                    if(c.buy(u)) {game.store();refresh()}
                }
            })
            val progress="▰".repeat(level)+"▱".repeat(4-level)
            row(Cell(name,progress+"   "+change+"\n"+effects[i],WHITE,SHEET,16,2.1f,purchase),
                Cell(price,if(level in 1..3) "Ур. $level • ${c.needs(u)} ОИ" else s(R.string.level,level),if(ok)BLUE else MUTE,if(ok)ACTIVE else SHEET,14,1f,purchase))
        }
    }

    private fun practice() {
        val c=cup
        title(s(R.string.setup_title))
        coach(3,"Сравните крылья","Выберите вариант с лучшим средним временем. Квалификация закрепит настройки и определит места на старте.")
        hint(R.string.practice_intro)
        val runs=c.practice(game.track)
        val fastest=runs.minOf{it.average()}
        Setup.entries.forEachIndexed { i,k->
            val selected=k==c.setup
            val v=names(R.array.wings)[i]
            val t=runs[i]
            val diff=t.average()-fastest
            val gap=if(diff<0.00001)s(R.string.practice_mean,stamp(fastest)) else s(R.string.practice_gap,diff)
            val note=listOf(names(R.array.wing_desc)[i],
                "${c.pair[0].code}   ${stamp(t[0])}      ${c.pair[1].code}   ${stamp(t[1])}",gap).joinToString("\n")
            row(Cell(if(selected)s(R.string.active_setup,v)else v,note,if(selected)BLUE else WHITE,
                if(selected)ACTIVE else SHEET,17) {c.tune(k);game.store();refresh()})
        }
        hint(R.string.practice_note)
        action(s(R.string.practice_cta)){go(if(c.canDevelop)Page.SHOP else Page.HOME)}
    }
    private fun gridPair() {
        val c=cup
        val order=c.startingOrder
        row(*c.pair.mapIndexed{i,d->
            Cell(s(R.string.startpos,order.indexOf(d.id)+1,d.name),stamp(c.times!![d.id]),d.color,SHEET,16){
                pilot=i;go(Page.PLAN)
            }
        }.toTypedArray())
    }
    private fun grid() {
        title(s(R.string.qual_title))
        coach(4,"Стартовая решётка","Нажмите на своего пилота, чтобы выбрать шины и круг остановки. P1 стартует первым.")
        gridPair()
        hint(R.string.grid_hint)
        action(s(R.string.to_plan)){go(Page.PLAN)}
        val times=cup.times!!
        for((i,id) in cup.startingOrder.withIndex()) {
            val d=base[id]
            row(Cell("P${i+1}   ${d.name}",d.team,d.color,if(cup.team==d.teamId)ACTIVE else SHEET,15,2f),
                Cell(stamp(times[id]),fill=SHEET,size=14))
        }
    }
    private fun plan() {
        val c=cup
        val order=c.startingOrder
        val i=pilot
        val p=c.plans[i]
        fun update(new:Plan) { c.plans[i]=new;game.store();refresh() }
        title(s(R.string.strategy_title))
        row(*c.pair.mapIndexed { j,d->
            val pl=c.plans[j]
            Cell(s(R.string.startpos,order.indexOf(d.id)+1,d.name),
                "${pl.start.letter}   →   ${pl.stop}   →   ${pl.next.letter}",if(i==j)BLUE else WHITE,
                if(i==j)ACTIVE else FIELD,15){pilot=j;refresh()}
        }.toTypedArray())
        coach(5,"Разведите пит-стопы","Нажмите на имя для смены пилота. Оставьте первому S → 2 → H, второму M → 3 → M. В гонке нажмите на карточку пилота внизу, чтобы изменить темп или вызвать его в боксы.")
        val tyres=names(R.array.tires)
        label(R.string.tires1)
        row(*Rubber.entries.map{select(tyres[it.ordinal],p.start==it){update(p.copy(start=it))}}.toTypedArray())
        label(R.string.pitlap)
        row(*(1..5).map{select(it.toString(),p.stop==it){update(p.copy(stop=it))}}.toTypedArray())
        label(R.string.tires2)
        row(*Rubber.entries.map{select(tyres[it.ordinal],p.next==it){update(p.copy(next=it))}}.toTypedArray())
        val f=c.projection(i,game.track)
        row(Cell(s(R.string.projected,f.first,f.last),s(R.string.forecast,stamp(f.total),f.pitLoss,f.rejoins),
            if(max(f.first,f.last)>100)GOLD else GREEN,SHEET))
        if(p.stop==c.plans[1-i].stop)row(Cell(s(R.string.stack),color=GOLD,fill=SHEET,size=14))
        hint(R.string.race_explain)
        row(Cell("Борьба за P${c.target}   •   ${cash(c.bonus)}","Над карточками пилотов появятся кнопки атаки и защиты на 12 секунд. Они расходуют заряд и шины. Коснитесь панели с отрывом, чтобы сменить пилота.",BLUE,ACTIVE))
        row(Cell("Радио инженера","Перед остановкой сравните два круга. «Инженер» применит рекомендованный круг с выбранными шинами. При изменении тактики прогноз пересчитается.",WHITE,SHEET))
        hint(R.string.plan_help)
        button(R.string.auto){calculate()}
        button(R.string.back_to_grid){go(Page.GRID)}
        action(s(R.string.managed)){launch(c.start(game.track))}
    }
    private fun results() {
        val r=saved!!
        title(s(R.string.summary))
        val team=game.team
        val own=r.order.filter{it.driver.teamId==team}
        val career=game.career
        if(career) {
            val c=cup
            coach(6,"Получите выплату","Заберите деньги внизу экрана. Завершится стройка и начислятся очки исследований. На следующем этапе откройте гараж для новых разработок.")
            row(Cell("+${c.yieldPerRace+if(c.construction>=0)1 else 0} ОИ",if(c.construction>=0)"Откроется • "+sites[c.construction] else "Исследования за гонку",GREEN,SHEET))
            val hit=own.first().rank<=c.target
            val result=c.report(r)
            val income=result.sponsor
            val award=result.award
            row(Cell(s(if(hit)R.string.target_hit else R.string.target_miss),s(R.string.earned,cash(income),cash(award)),
                if(hit)GREEN else GOLD,SHEET,19))
            row(*own.map{Cell(it.driver.name,s(R.string.driver_summary,it.strategy.startRank,it.rank,Cup.points(it.rank)),
                it.driver.color,SHEET,16)}.toTypedArray())
            for(car in own) {
                val d=car.duel
                if(d.settled<0 || d.rival !in r.cars.indices)continue
                val rival=r.cars[d.rival]
                val swing=d.after-d.before
                val outcome=when {
                    d.before<0 && d.after>=0 -> "Обгон в боксах"
                    d.before>=0 && d.after<0 -> "Позиция потеряна"
                    swing>=0 -> "Выигрыш времени"
                    else -> "Потеря времени"
                }
                row(Cell("${car.driver.code} / ${rival.driver.code}   •   $outcome",
                    "Круг ${d.lap}  •  выезд P${d.exitRank}  •  пит-лейн %.1f с\nДо остановки %+.1f с  →  после обеих %+.1f с\nИзменение отрыва %+.1f с".format(d.exit-d.entry,d.before,d.after,swing),
                    if(swing>=0)GREEN else GOLD,SHEET,16))
                val tip=when {
                    d.waiting>0.2 -> "Ожидание %.1f с. Разведите остановки и проверьте очередь перед заездом.".format(d.waiting)
                    d.traffic -> "Выезд в плотный трафик. Сравните соседние круги по радио."
                    car.strategy.rubber<0.12 -> "Шины на пределе. Улучшите подвеску или выберите более жёсткий состав."
                    car.strategy.charge>0.45 && car.rank>c.target -> "Остался заряд. В следующий раз попробуйте атаку перед длинной прямой."
                    else -> "Бригада меняет шины за %.2f с. ".format(3.15-car.strategy.crew*0.32)+
                        if(car.strategy.crew<4)"Тренировка сэкономит 0,32 с." else "Достигнут максимальный уровень."
                }
                row(Cell("Инженер   /   ${car.driver.name}",tip,BLUE,ACTIVE,14))
            }
            action(s(R.string.take,cash(income+award))){
                if(!c.complete && c.times!=null && r.seed==c.raceSeed) {
                    c.settle(r);game.store(true);go(Page.HOME)
                }
            }
        } else action(s(R.string.new_event)){game.store(true);go(Page.QUICK)}
        row(Cell(s(R.string.podium,r.order.first().driver.name),s(R.string.leaderboard_time),WHITE,BG,16))
        r.order.forEach{car->
            val d=car.driver
            val fill=if(d.teamId==team) ACTIVE else SHEET
            row(Cell("P${car.rank}    ${d.name}",d.team,d.color,fill,15,1.6f),
                Cell(resultText(r,car,a),stamp(car.best),WHITE,fill,14))
        }
    }
    private fun calendar() {
        title(s(R.string.calendar_title))
        hint(R.string.cup_note)
        Round.entries.forEachIndexed { i,_->
            val h=cup.history.getOrNull(i)
            val date=names(R.array.dates)[i]
            val name=names(R.array.venues)[i]
            val label=if(h==null)names(R.array.events)[i] else s(R.string.journal,base[h.order.first()].name)
            val now=i==cup.index
            row(Cell("0${i+1}    $name","$date\n$label",if(now)BLUE else WHITE,if(now)ACTIVE else SHEET,16,2.1f),
                Cell(if(h!=null)point(h.earned) else s(if(now)R.string.next_round else R.string.scheduled),
                    color=if(h!=null)GREEN else MUTE,fill=SHEET,size=13))
        }
        action(s(R.string.back_cup)){go(Page.HOME)}
    }
    private fun table() {
        title(s(R.string.standings))
        row(select(s(R.string.teams),teams){teams=true;refresh()},select(s(R.string.drivers),!teams){teams=false;refresh()})
        if(cup.index==0) hint(R.string.no_scores) else {
            cup.table(teams).forEachIndexed { i,id->
                val d=if(teams) base.first{it.teamId==id} else base[id]
                val pts=if(teams)cup.teamPoints(id) else cup.driverPoints(id)
                val fill=if(d.teamId==cup.team)ACTIVE else SHEET
                row(Cell("P${i+1}    "+if(teams)d.team else d.name,if(teams)"" else d.team,d.color,fill,16,2.4f),
                    Cell(point(pts),color=if(pts==0)MUTE else WHITE,fill=fill,size=15))
            }
        }
        hint(R.string.scoring)
        hint(R.string.cash_rule)
    }
    private fun more() {
        title(s(R.string.more))
        button(R.string.how_to){go(Page.GUIDE)}
        button(R.string.quick_label){go(Page.QUICK)}
        row(Cell(s(if(game.radio)R.string.radio_on else R.string.radio_off),s(R.string.radio_hint),BLUE){
            game.radio=!game.radio;game.store();refresh()
        })
        row(Cell(s(R.string.frames,game.fps),color=BLUE){game.fps=90-game.fps;game.store();refresh()})
        button(R.string.reset) {
            confirm(s(R.string.reset_check),s(R.string.reset_desc),R.string.exit_cup){candidate=cup.team;go(Page.PICK)}
        }
        hint(R.string.offline_note)
    }
}
