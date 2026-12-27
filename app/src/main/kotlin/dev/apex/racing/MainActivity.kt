package dev.apex.racing

import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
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
import dev.apex.sim.Race

private val palette=darkColorScheme(
    background=Color(BG), surface=Color(SHEET), surfaceVariant=Color(FIELD),
    primary=Color(RED), secondary=Color(BLUE), onPrimary=Color.White,
    onSurface=Color.White,onSurfaceVariant=Color(MUTE)
)
private val tile=RoundedCornerShape(14.dp)

class MainActivity:ComponentActivity() {
    private lateinit var game:Game
    private var race by mutableStateOf<Race?>(null)
    override fun onCreate(savedInstanceState:Bundle?) {
        super.onCreate(savedInstanceState)
        game=Game(this)
        setContent {
            MaterialTheme(colorScheme=palette) {
                Surface(color=Color(BG),modifier=Modifier.fillMaxSize()) {
                    val current=race
                    Column(Modifier.safeDrawingPadding().widthIn(max=640.dp).padding(horizontal=16.dp)) {
                        Brand()
                        if(current!=null && current.finished) {
                            Results(current,game) { game.clear(); race=null }
                        } else {
                            Weekend(game,current) { resume -> game.launch(this@MainActivity,resume) }
                        }
                    }
                }
            }
        }
    }
    override fun onResume() {super.onResume();race=game.saved()}
}

@Composable
private fun Brand() {
    Row(Modifier.fillMaxWidth().padding(vertical=12.dp),verticalAlignment=Alignment.CenterVertically) {
        Text(stringResource(R.string.brand),fontStyle=FontStyle.Italic,
            fontWeight=FontWeight.Black,fontSize=28.sp,color=Color(RED))
        Spacer(Modifier.width(10.dp))
        Text(stringResource(R.string.subbrand),fontWeight=FontWeight.Bold,
            letterSpacing=1.6.sp,fontSize=11.sp,color=Color(MUTE))
        Spacer(Modifier.weight(1f))
        Text("2026",color=Color.White,fontWeight=FontWeight.Black)
    }
}

@Composable
private fun Choice(caption:String,selected:Boolean,onClick:()->Unit) {
    val tint by animateColorAsState(if(selected) Color(0xff174358) else Color(FIELD),label="choice")
    Surface(onClick=onClick,color=tint,shape=tile) {
        Box(Modifier.fillMaxWidth().height(48.dp),contentAlignment=Alignment.Center) {
            Text(caption,color=if(selected)Color(BLUE) else Color.White,fontWeight=FontWeight.Bold)
        }
    }
}
@Composable
private fun Weekend(game:Game, saved:Race?, launch:(Boolean)->Unit) {
    var team by rememberSaveable {mutableIntStateOf(game.team)}
    var laps by rememberSaveable {mutableIntStateOf(game.laps)}
    var fps by rememberSaveable {mutableIntStateOf(game.fps)}
    var confirm by remember {mutableStateOf(false)}
    val drivers=remember(team){game.grid.filter {it.teamId==team}}
    val leader=drivers.first()
    fun enter(resume:Boolean) {
        game.fps=fps
        if(!resume){game.team=team;game.laps=laps}
        launch(resume)
    }
    Column(Modifier.verticalScroll(rememberScrollState()).padding(bottom=18.dp),
        verticalArrangement=Arrangement.spacedBy(12.dp)) {
        AndroidView(factory={Poster(game)},update={it.driver=leader},
            modifier=Modifier.fillMaxWidth().height(218.dp))
        if(saved!=null) {
            Button(onClick={enter(true)},shape=tile,modifier=Modifier.fillMaxWidth().height(52.dp)){
                Text(stringResource(R.string.resume)+"   ·   "+stringResource(R.string.lap,saved.lap,saved.laps))
            }
        }
        Text(stringResource(R.string.team),color=Color(MUTE),fontSize=13.sp)
        Card(shape=tile,colors=CardDefaults.cardColors(containerColor=Color(SHEET))) {
            Row(Modifier.fillMaxWidth(),verticalAlignment=Alignment.CenterVertically,horizontalArrangement=Arrangement.SpaceBetween){
                TextButton(onClick={team=(team+10)%11}){Text("‹",color=Color.White,fontSize=26.sp)}
                Text(leader.team,fontWeight=FontWeight.Black,fontSize=20.sp,color=Color(leader.color))
                TextButton(onClick={team=(team+1)%11}){Text("›",color=Color.White,fontSize=26.sp)}
            }
            Row(Modifier.fillMaxWidth().padding(bottom=14.dp),horizontalArrangement=Arrangement.SpaceEvenly) {
                drivers.forEach { Text("#${it.number}  ${it.name}",fontSize=14.sp,fontWeight=FontWeight.Medium) }
            }
        }
        Text(stringResource(R.string.distance),color=Color(MUTE),fontSize=13.sp)
        Row(horizontalArrangement=Arrangement.spacedBy(8.dp)){
            Box(Modifier.weight(1f)){Choice(stringResource(R.string.short_race),laps==3){laps=3}}
            Box(Modifier.weight(1f)){Choice(stringResource(R.string.long_race),laps==44){laps=44}}
        }
        Button(onClick={if(saved!=null)confirm=true else enter(false)},
            colors=ButtonDefaults.buttonColors(containerColor=if(saved==null) Color(RED) else Color(FIELD)),
            shape=tile,modifier=Modifier.fillMaxWidth().height(54.dp)) {
            Text(stringResource(R.string.go),fontSize=17.sp,fontWeight=FontWeight.Bold)
        }
        Row(verticalAlignment=Alignment.CenterVertically) {
            Text(stringResource(R.string.note),modifier=Modifier.weight(1f),fontSize=11.sp,
                lineHeight=14.sp,color=Color(MUTE))
            TextButton(onClick={fps=90-fps}){Text(stringResource(R.string.frames,fps),color=Color(BLUE))}
        }
    }
    if(confirm) AlertDialog(
        onDismissRequest={confirm=false},
        title={Text(stringResource(R.string.confirm))},
        confirmButton={TextButton(onClick={confirm=false;enter(false)}){Text(stringResource(R.string.go))}},
        dismissButton={TextButton(onClick={confirm=false}){Text(stringResource(R.string.cancel))}}
    )
}

@Composable
private fun ColumnScope.Results(race:Race,game:Game,again:()->Unit) {
    Text(stringResource(R.string.summary),fontSize=27.sp,fontWeight=FontWeight.Black)
    Text(stringResource(R.string.event)+"  ·  "+stringResource(R.string.lap,race.lap,race.laps),color=Color(MUTE))
    Row(Modifier.fillMaxWidth().padding(vertical=12.dp),horizontalArrangement=Arrangement.SpaceBetween) {
        Text(stringResource(R.string.pilot),fontSize=12.sp,color=Color(MUTE))
        Text(stringResource(R.string.best)+"     "+stringResource(R.string.time),fontSize=12.sp,color=Color(MUTE))
    }
    LazyColumn(Modifier.weight(1f),verticalArrangement=Arrangement.spacedBy(5.dp)) {
        items(race.order,key={it.driver.number}) { c ->
            val driver=c.driver
            val selected=game.prefs.getInt("team",2)==driver.teamId
            Row(Modifier.fillMaxWidth().background(if(selected)Color(FIELD) else Color(SHEET),tile)
                .padding(horizontal=10.dp,vertical=10.dp),verticalAlignment=Alignment.CenterVertically) {
                Text(c.rank.toString(),Modifier.width(27.dp),fontWeight=FontWeight.Black)
                Column(Modifier.weight(1f)) {
                    Text(driver.name,fontSize=14.sp,color=Color(driver.color),fontWeight=FontWeight.Bold)
                    Text(driver.team,fontSize=10.sp,color=Color(MUTE))
                }
                Text(stamp(c.best),Modifier.width(83.dp),fontSize=12.sp,color=Color(MUTE))
                Text(resultText(race,c,game.context),fontSize=13.sp,fontWeight=FontWeight.Medium)
            }
        }
    }
    Button(onClick=again,shape=tile,modifier=Modifier.fillMaxWidth().padding(vertical=10.dp)){
        Text(stringResource(R.string.new_event))
    }
}
