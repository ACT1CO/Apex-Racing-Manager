package dev.apex.racing

import android.app.*
import android.graphics.Typeface
import android.graphics.drawable.GradientDrawable
import android.os.Bundle
import android.view.*
import android.widget.*
import dev.apex.sim.*
import kotlin.math.roundToInt

class MainActivity:Activity() {
    private lateinit var game:Game
    private fun px(v:Int)=(v*resources.displayMetrics.density).roundToInt()
    private fun panel(color:Int)=GradientDrawable().apply{setColor(color);cornerRadius=px(12).toFloat()}
    private fun row()=LinearLayout(this).apply{orientation=LinearLayout.HORIZONTAL;gravity=Gravity.CENTER_VERTICAL}
    private fun text(value:String,size:Int=14,color:Int=WHITE,strong:Boolean=false)=TextView(this).apply {
        text=value;textSize=size.toFloat();setTextColor(color);gravity=Gravity.CENTER_VERTICAL
        typeface=Typeface.create("sans-serif-medium",if(strong) Typeface.BOLD else Typeface.NORMAL)
        setSingleLine(true);setAutoSizeTextTypeUniformWithConfiguration(9,size,1,android.util.TypedValue.COMPLEX_UNIT_SP)
    }
    private fun LinearLayout.fill(view:View,height:Int=48,weight:Float=1f) {
        addView(view,LinearLayout.LayoutParams(0,px(height),weight).apply{setMargins(px(2),0,px(2),0)})
    }
    private fun action(title:String,color:Int=FIELD,click:()->Unit)=text(title,16,WHITE,true).apply{
        gravity=Gravity.CENTER;background=panel(color);isClickable=true;isFocusable=true
        setOnClickListener{click()}
    }
    override fun onCreate(state:Bundle?){super.onCreate(state);game=Game(this)}
    override fun onResume(){super.onResume();menu()}

    private fun menu(){
        val saved=game.saved()
        val col=LinearLayout(this).apply{
            orientation=LinearLayout.VERTICAL
            setPadding(px(16),px(8),px(16),px(20))
        }
        fun item(view:View,height:Int,gap:Int=10){
            col.addView(view,LinearLayout.LayoutParams(-1,px(height)).apply{topMargin=px(gap)})
        }
        item(row().apply{
            fill(text("APEX",27,RED,true).apply{typeface=Typeface.create("sans-serif-black",Typeface.BOLD_ITALIC)},44,1f)
            fill(text(getString(R.string.subbrand),12,MUTE,true),40,1.65f)
            fill(action(getString(R.string.frames,game.fps)){game.fps=90-game.fps;menu()},36,0.85f)
        },48,0)
        if(saved?.finished==true) {
            item(text(getString(R.string.summary),28,WHITE,true),38)
            item(text(getString(R.string.event)+"  ·  "+getString(R.string.lap,saved.lap,saved.laps),14,MUTE),24)
            item(action(getString(R.string.new_event),RED){game.clear();menu()},49)
            fun line(rank:String,name:String,lap:String,time:String,color:Int)=row().apply {
                fill(text(rank,13,color,true),38,0.42f)
                fill(text(name,14,color,true),42,1.72f)
                fill(text(lap,12,MUTE),38,1.25f)
                fill(text(time,13,WHITE),38,1.41f)
            }
            item(line("",getString(R.string.pilot),getString(R.string.best),getString(R.string.time),MUTE),40)
            for(c in saved.order) {
                item(line(c.rank.toString(),c.driver.name,stamp(c.best),resultText(saved,c,this),c.driver.color).apply{
                    if(c.driver.teamId==game.team)background=panel(FIELD)
                },43,1)
            }
        } else {
            item(Poster(game),216)
            if(saved!=null) item(action(getString(R.string.resume)+"   ·   "+getString(R.string.lap,saved.lap,saved.laps),RED){
                game.launch(this,true)
            },52)
            item(text(getString(R.string.team),14,MUTE),21,16)
            val pair=game.pair()
            item(row().apply {
                fill(action("‹"){game.team=(game.team+10)%11;menu()},52,0.5f)
                fill(text(pair.first().team,21,pair.first().color,true).apply{gravity=Gravity.CENTER},52,2.4f)
                fill(action("›"){game.team=(game.team+1)%11;menu()},52,0.5f)
            },54,4)
            item(row().apply {
                for(d in pair)fill(text("#${d.number}  ${d.name}",15).apply{background=panel(SHEET);gravity=Gravity.CENTER},42)
            },44,4)
            item(text(getString(R.string.distance),14,MUTE),22,14)
            item(row().apply {
                fill(action(getString(R.string.short_race),if(game.laps==3)0xff215778.toInt() else FIELD){game.laps=3;menu()})
                fill(action(getString(R.string.long_race),if(game.laps==44)0xff215778.toInt() else FIELD){game.laps=44;menu()})
            },49,4)
            item(action(getString(R.string.go),if(saved==null)RED else FIELD) {
                if(saved==null)game.launch(this,false)
                else AlertDialog.Builder(this).setTitle(R.string.confirm).setPositiveButton(R.string.go){_,_->game.launch(this,false)}
                    .setNegativeButton(R.string.cancel,null).show()
            },56,16)
            item(text(getString(R.string.note),11,MUTE).apply {gravity=Gravity.CENTER},25,9)
        }
        content(ScrollView(this).apply{addView(col);isFillViewport=true})
    }
}
