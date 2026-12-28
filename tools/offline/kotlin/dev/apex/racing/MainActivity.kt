package dev.apex.racing

import android.app.Activity
import android.content.res.ColorStateList
import android.graphics.Typeface
import android.graphics.drawable.*
import android.os.Bundle
import android.util.TypedValue
import android.view.*
import android.widget.*
import kotlin.math.*

/** Compact native adapter for offline installations of the shared office screens. */
class MainActivity:Activity() {
    private lateinit var director:Director
    private lateinit var scroll:ScrollView
    private var page:Page?=null
    private fun px(v:Int)=(v*resources.displayMetrics.density).roundToInt()
    private fun panel(color:Int)=GradientDrawable().apply{setColor(color);cornerRadius=px(13).toFloat()}
    private fun line(vertical:Boolean=false)=LinearLayout(this).apply{
        orientation=if(vertical)LinearLayout.VERTICAL else LinearLayout.HORIZONTAL
        gravity=if(vertical)Gravity.CENTER_HORIZONTAL else Gravity.CENTER_VERTICAL
    }
    private fun text(value:String,size:Int,color:Int,strong:Boolean=false)=TextView(this).apply {
        text=value;textSize=size.toFloat();setTextColor(color)
        typeface=Typeface.create(if(strong)"sans-serif" else "sans-serif-medium",if(strong)Typeface.BOLD else Typeface.NORMAL)
        includeFontPadding=false;setLineSpacing(px(2).toFloat(),1.03f)
    }
    private fun LinearLayout.fill(v:View,h:Int=-2,weight:Float=1f,pad:Int=2) {
        addView(v,LinearLayout.LayoutParams(0,if(h<0)h else px(h),weight).apply{setMargins(px(pad),0,px(pad),0)})
    }
    private fun tile(c:Cell,center:Boolean,small:Boolean):View {
        val plain=c.fill==BG
        val compact=small || c.title=="‹" || c.title=="›"
        val box=line(true)
        box.gravity=Gravity.CENTER_VERTICAL or if(center)Gravity.CENTER_HORIZONTAL else Gravity.START
        val side=when{compact->4;plain->3;center->7;else->13}
        val vert=when{plain->3;compact->7;else->12}
        box.setPadding(px(side),px(vert),px(side),px(vert))
        box.minimumHeight=px(if(plain)20 else if(c.fill==RED)54 else 47)
        if(c.title.isNotEmpty()) {
            val main=text(c.title,c.size,c.color,true)
            if(center) main.gravity=Gravity.CENTER
            if(compact || center && c.detail.isEmpty() || c.title.length<21 && !plain) {
                main.isSingleLine=true
                main.setAutoSizeTextTypeUniformWithConfiguration(10,c.size,1,TypedValue.COMPLEX_UNIT_SP)
                box.addView(main,-1,px(c.size+7))
            } else box.addView(main,-1,-2)
        }
        if(c.detail.isNotEmpty()) {
            val sub=text(c.detail,if(center)12 else 14,if(plain)0xffbac4d7.toInt() else 0xffacb7ca.toInt())
            if(center)sub.gravity=Gravity.CENTER
            if(c.title.isNotEmpty())sub.setPadding(0,px(5),0,0)
            box.addView(sub,-1,-2)
        }
        val act=c.action
        box.background=if(act!=null)RippleDrawable(ColorStateList.valueOf(0x33ffffff),panel(c.fill),null) else panel(c.fill)
        if(act!=null){box.isFocusable=true;box.setOnClickListener{act()}}
        return box
    }
    private fun strip(cells:List<Cell>,nav:Boolean=false)=line().apply{
        for(c in cells) {
            val center=nav || cells.size>=3 || c.fill==RED || cells.size==2 && c.weight==1f || c.action!=null && c.detail.isEmpty()
            fill(tile(c,center,nav || cells.size>=4),-1,c.weight,if(nav)1 else 3)
        }
    }
    private fun render() {
        val office=director.view()
        val keep=if(page==office.page)scroll.scrollY else 0
        val animate=page!=office.page
        page=office.page
        val root=line(true).apply {setPadding(px(10),px(2),px(10),px(6))}
        val brand=line().apply{
            setPadding(px(5),0,px(5),0)
            if(office.page!=Page.HOME && (office.page!=Page.PICK || director.game.cup!=null) && office.page!=Page.AUTO)
                fill(tile(Cell("‹",size=24){director.back()},true,true),39,0.6f)
            fill(text(getString(R.string.brand),25,RED,true).apply{
                typeface=Typeface.create("sans-serif-black",Typeface.BOLD_ITALIC);gravity=Gravity.CENTER_VERTICAL
                setAutoSizeTextTypeUniformWithConfiguration(14,25,1,TypedValue.COMPLEX_UNIT_SP);isSingleLine=true
            },44,1.3f)
            fill(text(getString(R.string.subbrand),11,MUTE,true).apply{
                gravity=Gravity.CENTER_VERTICAL;letterSpacing=0.1f
                setAutoSizeTextTypeUniformWithConfiguration(8,11,1,TypedValue.COMPLEX_UNIT_SP);isSingleLine=true
            },40,2.4f)
            fill(text("2026",14,WHITE,true).apply{gravity=Gravity.CENTER},40,0.96f)
        }
        root.addView(brand,-1,px(48))
        val body=line(true).apply {setPadding(0,0,0,px(15))}
        for(b in office.content) {
            val d=b.poster
            val v=if(d!=null)Poster(director.game).apply{driver=d;panel=b.panel} else strip(b.cells)
            body.addView(v,LinearLayout.LayoutParams(-1,if(d!=null)px(201) else -2).apply{
                topMargin=px(if(b.cells.size==1 && b.cells[0].fill==BG)6 else 9)
            })
        }
        if(office.page==Page.AUTO)body.addView(ProgressBar(this))
        scroll=ScrollView(this).apply{addView(body);isVerticalScrollBarEnabled=false}
        root.addView(scroll,LinearLayout.LayoutParams(-1,0,1f))
        office.next?.let{root.addView(strip(listOf(it)),LinearLayout.LayoutParams(-1,-2).apply{topMargin=px(6)})}
        if(office.nav.isNotEmpty())root.addView(strip(office.nav,true),LinearLayout.LayoutParams(-1,-2).apply{topMargin=px(7)})
        val column=FrameLayout(this)
        val width=if(resources.displayMetrics.widthPixels>px(670))px(660) else -1
        column.addView(root,FrameLayout.LayoutParams(width,-1,Gravity.CENTER_HORIZONTAL))
        content(column)
        if(keep!=0)scroll.post {scroll.scrollTo(0,keep)}
        if(animate){body.alpha=0.35f;body.animate().alpha(1f).setDuration(155).start()}
    }
    override fun onCreate(state:Bundle?) {
        super.onCreate(state)
        director=Director(this,state,::render)
        render()
    }
    override fun onResume(){super.onResume();director.resume()}
    override fun onSaveInstanceState(out:Bundle){director.store(out);super.onSaveInstanceState(out)}
    override fun onDestroy(){director.dispose();super.onDestroy()}
    @Suppress("DEPRECATION")
    @Deprecated("Android navigation")
    override fun onBackPressed(){if(!director.back())super.onBackPressed()}
}
