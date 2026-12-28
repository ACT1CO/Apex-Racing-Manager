package dev.apex.racing

import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.compose.runtime.*
import androidx.compose.animation.animateColorAsState
import androidx.compose.foundation.*
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.*
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.activity.compose.BackHandler
import androidx.compose.ui.text.style.TextAlign

private val palette=darkColorScheme(
    background=Color(BG), surface=Color(SHEET), surfaceVariant=Color(FIELD),
    primary=Color(RED), secondary=Color(BLUE), onPrimary=Color.White,
    onSurface=Color.White,onSurfaceVariant=Color(MUTE)
)
private val tile=RoundedCornerShape(14.dp)

class MainActivity:ComponentActivity() {
    private lateinit var director:Director
    private var revision by mutableIntStateOf(0)
    override fun onCreate(savedInstanceState:Bundle?) {
        super.onCreate(savedInstanceState)
        director=Director(this,savedInstanceState){revision++}
        setContent {
            val model=remember(revision){director.view()}
            val canGoBack=model.page!=Page.HOME && (model.page!=Page.PICK || director.game.cup!=null)
            BackHandler(enabled=canGoBack){director.back()}
            MaterialTheme(colorScheme=palette) {
                Surface(color=Color(BG),modifier=Modifier.fillMaxSize()) {
                    Box(Modifier.safeDrawingPadding(),contentAlignment=Alignment.TopCenter) {
                        Column(Modifier.widthIn(max=640.dp).fillMaxHeight().padding(horizontal=13.dp)) {
                            Row(Modifier.fillMaxWidth().height(50.dp),verticalAlignment=Alignment.CenterVertically) {
                                if(canGoBack && model.page!=Page.AUTO)
                                    TextButton({director.back()}){Text("‹",color=Color.White,fontSize=24.sp)}
                                Text(stringResource(R.string.brand),fontStyle=FontStyle.Italic,
                                    fontWeight=FontWeight.Black,fontSize=25.sp,color=Color(RED))
                                Spacer(Modifier.width(10.dp))
                                Text(stringResource(R.string.subbrand),fontWeight=FontWeight.Bold,
                                    letterSpacing=1.2.sp,fontSize=11.sp,color=Color(MUTE),modifier=Modifier.weight(1f))
                                Text("2026",color=Color.White,fontWeight=FontWeight.Black)
                            }
                            key(model.page) {
                                LazyColumn(modifier=Modifier.weight(1f).fillMaxWidth(),
                                    contentPadding=PaddingValues(vertical=10.dp),
                                    verticalArrangement=Arrangement.spacedBy(9.dp)) {
                                    items(model.content){b->
                                        val d=b.poster
                                        if(d!=null) AndroidView(factory={Poster(director.game)},update={it.driver=d;it.panel=b.panel},
                                            modifier=Modifier.fillMaxWidth().height(201.dp))
                                        else Cards(b.cells)
                                    }
                                    if(model.page==Page.AUTO)item {LinearProgressIndicator(Modifier.fillMaxWidth())}
                                }
                            }
                            model.next?.let{Cards(listOf(it));Spacer(Modifier.height(6.dp))}
                            if(model.nav.isNotEmpty())Cards(model.nav)
                            Spacer(Modifier.height(6.dp))
                        }
                    }
                }
            }
        }
    }
    override fun onResume(){super.onResume();director.resume()}
    override fun onSaveInstanceState(outState:Bundle){director.store(outState);super.onSaveInstanceState(outState)}
    override fun onDestroy(){director.dispose();super.onDestroy()}
}
@Composable
private fun Cards(cells:List<Cell>) {
    Row(Modifier.fillMaxWidth().height(IntrinsicSize.Min),horizontalArrangement=Arrangement.spacedBy(5.dp)) {
        for(c in cells) {
            val fill by animateColorAsState(Color(c.fill),label="tile")
            val small=cells.size>=3
            val center=small || c.weight==1f && (cells.size==2 || c.action!=null && c.detail.isEmpty())
            val act=c.action
            val mod=Modifier.weight(c.weight).fillMaxHeight().heightIn(min=if(c.fill==BG)20.dp else 48.dp)
            val text:@Composable ()->Unit={
                Column(Modifier.fillMaxWidth().padding(horizontal=if(small)4.dp else 11.dp,
                    vertical=if(c.fill==BG)3.dp else 11.dp),verticalArrangement=Arrangement.Center,
                    horizontalAlignment=if(center)Alignment.CenterHorizontally else Alignment.Start) {
                    if(c.title.isNotEmpty()) Text(c.title,fontWeight=FontWeight.Bold,color=Color(c.color),
                        fontSize=c.size.sp,lineHeight=(c.size+4).sp,textAlign=if(center)TextAlign.Center else TextAlign.Start)
                    if(c.detail.isNotEmpty())Text(c.detail,color=Color(0xffb5c2d4),fontSize=13.sp,lineHeight=18.sp,
                        textAlign=if(center)TextAlign.Center else TextAlign.Start)
                }
            }
            if(act==null)Surface(modifier=mod,shape=tile,color=fill,content=text)
            else Surface(onClick=act,modifier=mod,shape=tile,color=fill,content=text)
        }
    }
}
