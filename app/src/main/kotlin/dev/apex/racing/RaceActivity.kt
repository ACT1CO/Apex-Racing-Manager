package dev.apex.racing

import android.os.Bundle
import com.badlogic.gdx.backends.android.AndroidApplication
import com.badlogic.gdx.backends.android.AndroidApplicationConfiguration

class RaceActivity : AndroidApplication() {
    private lateinit var session: Session

    override fun onCreate(savedInstanceState:Bundle?) {
        super.onCreate(savedInstanceState)
        session=Session(this,savedInstanceState)
        val config=AndroidApplicationConfiguration().apply {
            useAccelerometer=false
            useCompass=false
            disableAudio=true
        }
        val scene=initializeForView(CircuitRenderer(session),config)
        val hud=RaceBoard(session)
        content(scene,hud)
        graphics.isContinuousRendering=false
        hud.viewTreeObserver.addOnDrawListener { graphics.requestRendering() }
    }
    override fun onResume() {super.onResume();session.resume()}
    override fun onPause() {session.pause();super.onPause()}
    override fun onSaveInstanceState(outState:Bundle){session.store(outState);super.onSaveInstanceState(outState)}
    override fun onDestroy(){session.dispose();super.onDestroy()}
}
