package dev.apex.racing

import com.badlogic.gdx.ApplicationAdapter
import com.badlogic.gdx.Gdx
import com.badlogic.gdx.assets.AssetManager
import com.badlogic.gdx.assets.loaders.TextureLoader
import com.badlogic.gdx.graphics.*
import com.badlogic.gdx.graphics.g2d.SpriteBatch
import com.badlogic.gdx.graphics.g2d.TextureAtlas
import com.badlogic.gdx.graphics.glutils.ShaderProgram
import com.badlogic.gdx.math.Matrix4
import com.badlogic.gdx.utils.viewport.ScreenViewport
import dev.apex.scene.Parts
import dev.apex.scene.drawCars
import dev.apex.sim.Circuit
import kotlin.math.*

/** World-space triangle strips. Shared edge samples prevent gaps between strips. */
private class Strip(track:Circuit, first:Int, last:Int, val pit:Boolean=false) {
    val mesh:Mesh
    private var left=Float.MAX_VALUE
    private var right=-Float.MAX_VALUE
    private var top=Float.MAX_VALUE
    private var bottom=-Float.MAX_VALUE
    init {
        val n=(last-first+1)*2
        val data=FloatArray(n*7)
        var at=0
        for(i in first..last) {
            val a=track[i]
            val s=i*track.ds
            val apron=if(pit && abs(s-track.pit.stall(5))<=86)2.75 else 0.0
            val offset=if(pit) track.pit.lateral(s)+sign(track.pit.offset)*apron else 0.0
            val x=(a.p.x+offset*a.nx).toFloat()
            val y=(a.p.y+offset*a.ny).toFloat()
            left=min(left,x);right=max(right,x)
            top=min(top,y);bottom=max(bottom,y)
            val b=if(pit) 4f+apron.toFloat() else a.p.width.toFloat()/2
            for(sign in -1..1 step 2){
                data[at++]=x;data[at++]=y
                data[at++]=(sign*a.nx).toFloat();data[at++]=(sign*a.ny).toFloat()
                data[at++]=b
                data[at++]=sign*b/12
                data[at++]=(s/12).toFloat()
            }
        }
        mesh=Mesh(true,n,0,
            VertexAttribute(VertexAttributes.Usage.Position,2,"a_position"),
            VertexAttribute(VertexAttributes.Usage.Generic,3,"a_side"),
            VertexAttribute(VertexAttributes.Usage.TextureCoordinates,2,"a_uv"))
        mesh.setVertices(data)
    }
    fun visible(cam:OrthographicCamera,margin:Float):Boolean {
        val dx=cam.viewportWidth*cam.zoom/2+margin
        val dy=cam.viewportHeight*cam.zoom/2+margin
        return left<cam.position.x+dx && right>cam.position.x-dx &&
            top<cam.position.y+dy && bottom>cam.position.y-dy
    }
}

class CircuitRenderer(private val session:Session): ApplicationAdapter(),Parts {
    private val camera=OrthographicCamera()
    private val viewport=ScreenViewport(camera)
    private val pixels=Matrix4()
    private lateinit var batch:SpriteBatch
    private lateinit var manager:AssetManager
    private lateinit var road:Texture
    private lateinit var atlas:TextureAtlas
    private lateinit var shader:ShaderProgram
    private val strips=ArrayList<Strip>()
    private lateinit var regions:Array<TextureAtlas.AtlasRegion>
    private var ready=false

    override fun create() {
        batch=SpriteBatch()
        manager=AssetManager()
        manager.load("cars.atlas",TextureAtlas::class.java)
        manager.load("asphalt.png",Texture::class.java,TextureLoader.TextureParameter().apply{
            genMipMaps=true
            minFilter=Texture.TextureFilter.MipMapLinearLinear
            magFilter=Texture.TextureFilter.Linear
            wrapU=Texture.TextureWrap.Repeat
            wrapV=Texture.TextureWrap.Repeat
        })
        shader=ShaderProgram("""
            attribute vec2 a_position;
            attribute vec3 a_side;
            attribute vec2 a_uv;
            uniform mat4 u_camera;
            uniform vec2 u_size;
            varying vec2 uv;
            void main() {
                vec2 p = a_position + a_side.xy * (max(a_side.z,u_size.x)+u_size.y);
                gl_Position = u_camera * vec4(p,0.0,1.0);
                uv = a_uv;
            }
        """.trimIndent(),"""
            #ifdef GL_ES
            precision mediump float;
            #endif
            varying vec2 uv;
            uniform sampler2D u_texture;
            uniform vec4 u_tint;
            void main(){
                vec3 rgb = mix(u_tint.rgb,texture2D(u_texture,uv).rgb,u_tint.a);
                gl_FragColor = vec4(rgb,1.0);
            }
        """.trimIndent())
        check(shader.isCompiled){shader.log}
        val track=session.game.track
        for(i in track.sections.indices step 96)strips.add(Strip(track,i,min(i+96,track.sections.size)))
        strips.add(Strip(track, floor(track.pit.entry/track.ds).toInt(),ceil(track.pit.exit/track.ds).toInt(),true))
    }

    override fun resize(width:Int,height:Int) {
        viewport.update(width,height,false)
        camera.setToOrtho(true,width.toFloat(),height.toFloat())
        pixels.setToOrtho2D(0f,0f,width.toFloat(),height.toFloat())
    }

    override fun render() {
        val f=session.frame
        if(!ready) {
            if(!manager.update(6)){Gdx.graphics.requestRendering();return}
            atlas=manager.get("cars.atlas",TextureAtlas::class.java)
            road=manager.get("asphalt.png",Texture::class.java)
            regions=Array(23){i->atlas.findRegion(if(i==22)"tire" else "body$i")}
            ready=true
        }
        synchronized(f) {
            val c=f.camera
            if(c.w<2f || c.h<2f) return
            val overview=c.scale/c.density<0.44f
            if(overview)Gdx.gl.glClearColor(0.063f,0.106f,0.13f,1f)
            else Gdx.gl.glClearColor(0.157f,0.31f,0.251f,1f)
            Gdx.gl.glClear(GL20.GL_COLOR_BUFFER_BIT)
            camera.position.set(c.x,c.y,0f)
            camera.zoom=1f/c.scale
            camera.update()
            road.bind(0)
            shader.bind()
            shader.setUniformMatrix("u_camera",camera.combined)
            shader.setUniformi("u_texture",0)
            val half=if(overview)c.mapWidth/2 else 0f
            for(pass in 0..1) {
                val extra=if(pass==1)0f else if(overview)half*0.55f else 3.5f
                shader.setUniformf("u_size",half,extra)
                when {
                    overview && pass==0 -> shader.setUniformf("u_tint",0.04f,0.06f,0.09f,0f)
                    overview -> shader.setUniformf("u_tint",0.50f,0.55f,0.60f,0f)
                    pass==0 -> shader.setUniformf("u_tint",0.43f,0.49f,0.44f,0f)
                    else -> shader.setUniformf("u_tint",1f,1f,1f,1f)
                }
                for(strip in strips) {
                    if(strip.pit && overview)continue
                    if(strip.visible(camera,half+extra+12)) strip.mesh.render(shader,GL20.GL_TRIANGLE_STRIP)
                }
            }
            batch.projectionMatrix=pixels
            batch.begin()
            drawCars(f,this)
            batch.end()
        }
    }

    override fun draw(id:Int,x:Float,y:Float,length:Float,width:Float,rotation:Float,opacity:Float) {
        val region=regions[if(id == -1)22 else max(0,id)]
        val tint=if(id == -2)0f else 1f
        batch.setColor(tint,tint,tint,opacity)
        batch.draw(region,x-length/2,session.frame.camera.h-y-width/2,length/2,width/2,
            length,width,1f,1f,-rotation*57.29578f)
    }
    override fun dispose() {
        for(strip in strips) strip.mesh.dispose()
        strips.clear()
        manager.dispose();shader.dispose();batch.dispose()
    }
}
