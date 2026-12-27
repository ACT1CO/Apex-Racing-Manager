package dev.apex.scene

import org.junit.Test
import org.junit.Assert.*
import dev.apex.sim.*
import java.io.File

class SceneTest {
    val track=Circuit.read(File("assets/tracks/spa.json").readText())
    val grid=Driver.grid(File("assets/grid.json").readText())
    @Test fun camera() {
        val f=Frame(track,grid)
        val cam=f.camera
        cam.resize(1080,1800,3f)
        val wx=cam.x+50.0; val wy=cam.y+40.0
        val px=cam.px(wx); val py=cam.py(wy)
        cam.zoom(8f,px,py)
        assertEquals(px,cam.px(wx),0.01f)
        assertEquals(py,cam.py(wy),0.01f)
        f.sample(Race(track,grid),1.0)
        cam.select(2,f)
        assertEquals(cam.w/2,cam.px(f.poses[2].x),0.01f)
        cam.pan(200f,300f)
        assertFalse(cam.follow)
        cam.reset()
        assertTrue(cam.overview)
    }
    @Test fun renderingIsReadOnly() {
        val race=Race(track,grid)
        val f=Frame(track,grid)
        val trails=Trails(22)
        repeat(401){race.step(); trails.append(race)}
        val before=race.save()
        f.sample(race,0.5)
        f.camera.resize(900,1700,2f)
        f.camera.select(0,f)
        var calls=0
        drawCars(f,object:Parts {
            override fun draw(id:Int,x:Float,y:Float,length:Float,width:Float,rotation:Float,opacity:Float){calls++}
        })
        assertTrue(calls>=6)
        assertEquals(320,trails.size)
        assertArrayEquals(before,race.save())
    }
}
