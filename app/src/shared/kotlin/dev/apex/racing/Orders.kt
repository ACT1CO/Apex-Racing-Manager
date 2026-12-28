package dev.apex.racing

import android.app.Activity
import android.app.AlertDialog
import android.graphics.Typeface
import android.graphics.drawable.GradientDrawable
import android.util.TypedValue
import android.view.Gravity
import android.widget.*
import dev.apex.sim.*
import kotlin.math.*

/** The Session clock is paused for the lifetime of the dialog. */
class Orders(private val a:Activity,private val race:Race,private val car:Car,private val radio:Boolean) {
    private val st=car.strategy
    private var pace=st.pace
    private var energy=st.energy
    private var mixture=st.fuelMode
    private var lap=st.stop
    private var next=st.next
    private var lift=st.lift
    private val col=LinearLayout(a).apply {orientation=LinearLayout.VERTICAL}
    private fun px(v:Int)=(v*a.resources.displayMetrics.density).roundToInt()
    private fun s(id:Int,vararg p:Any)=a.getString(id,*p)
    private fun label(t:String,color:Int=MUTE,size:Int=13)=TextView(a).apply {
        text=t;textSize=size.toFloat();setTextColor(color)
        setPadding(px(3),px(9),px(3),px(6))
    }
    private fun choices(options:List<String>,selected:Int,action:(Int)->Unit) {
        val row=LinearLayout(a)
        options.forEachIndexed { i,title->
            val v=label(title,if(selected==i)BLUE else WHITE,14).apply {
                typeface=Typeface.DEFAULT_BOLD
                gravity=Gravity.CENTER;isSingleLine=true
                setAutoSizeTextTypeUniformWithConfiguration(9,14,1,TypedValue.COMPLEX_UNIT_SP)
                background=GradientDrawable().apply {
                    setColor(if(selected==i)0xff154056.toInt() else FIELD)
                    cornerRadius=px(9).toFloat()
                }
                setOnClickListener{action(i);render()}
            }
            row.addView(v,LinearLayout.LayoutParams(0,px(45),1f).apply{setMargins(px(2),px(2),px(2),px(2))})
        }
        col.addView(row)
    }
    private fun render() {
        col.removeAllViews()
        if(radio) col.addView(label(s(R.string.call_desc,st.stop),BLUE,15))
        col.addView(label(s(R.string.stint,st.tire.letter,(st.rubber*100).roundToInt(),
            st.temperature.roundToInt()),car.driver.color,19))
        if(st.onLane) col.addView(label(s(R.string.cmd_lane),GREEN))
        else if(st.stop==0)col.addView(label(s(R.string.cmd_done),GREEN))
        else {
            col.addView(label(s(R.string.cmd_pit,lap,next.letter),WHITE,16))
            val current=car.lap+1
            choices((current until race.laps).map{it.toString()},lap-current){lap=current+it}
            choices(a.resources.getStringArray(R.array.tires).toList(),next.ordinal){next=Rubber.entries[it]}
            if(current!=lap)choices(listOf(s(R.string.cmd_box)),-1){lap=current}
        }
        if(!st.onLane) {
            val lapsLeft=max(0.0,(if(lap>0)lap else race.laps)-car.s/race.track.length)
            val balance=st.rubber-lapsLeft*pace.wear*(1-0.06*st.preservation)/st.tire.life
            val advice=when {
                balance<0 -> "Шины могут закончиться раньше цели. Снизьте темп или заезжайте раньше."
                st.temperature>108 -> "Шины перегреты. Выберите мягкий темп."
                st.charge<0.18 -> "Мало энергии. Включите «Заряд» до следующей атаки."
                balance>0.25 && st.charge>0.4 -> "Есть запас резины и заряда. Попробуйте атаковать на прямой."
                else -> "Держите обычный темп. Оставьте заряд на обгон."
            }
            col.addView(label("Прогноз остатка шин • ${(balance*100).roundToInt()}%\n$advice",if(balance<0)GOLD else GREEN))
        }
        col.addView(label(s(R.string.cmd_pace)))
        choices(a.resources.getStringArray(R.array.pace_names).toList(),pace.ordinal){pace=Pace.entries[it]}
        col.addView(label(s(R.string.cmd_ers,(100*st.charge).roundToInt())))
        choices(a.resources.getStringArray(R.array.ers_names).toList(),energy.ordinal){energy=Energy.entries[it]}
        val margin=car.fuel-(race.laps-car.s/race.track.length)*1.6*mixture.use
        col.addView(label(s(R.string.cmd_fuel,car.fuel,margin),if(margin<0) RED else MUTE))
        choices(a.resources.getStringArray(R.array.fuel_names).toList(),mixture.ordinal){mixture=Mixture.entries[it]}
        col.addView(label(s(R.string.cmd_help)))
        choices(listOf(s(if(lift) R.string.cmd_fight else R.string.cmd_lift)),if(lift)0 else -1){lift=!lift}
        col.addView(label(s(R.string.cmd_wing)))
    }
    fun open(closed:()->Unit) {
        col.setPadding(px(14),px(6),px(14),px(8))
        col.setBackgroundColor(SHEET)
        render()
        AlertDialog.Builder(a).setTitle(if(radio)s(R.string.call_title,car.driver.name)
            else s(R.string.order_title,car.driver.name,car.rank))
            .setView(ScrollView(a).apply{addView(col)})
            .setPositiveButton(R.string.cmd_apply){_,_->
                st.pace=pace;st.energy=energy;st.fuelMode=mixture;st.lift=lift
                if(!st.onLane && lap>0) {
                    if(st.stop!=lap)st.request(lap,next) else st.next=next
                    if(car.s>(lap-0.31)*race.track.length)st.radio=true
                }
            }.setNegativeButton(R.string.cancel,null)
            .setOnDismissListener{closed()}.show()
    }
}
