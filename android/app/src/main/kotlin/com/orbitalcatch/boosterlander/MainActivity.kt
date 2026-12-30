package com.orbitalcatch.boosterlander

import android.os.Bundle
import android.view.View
import android.widget.FrameLayout
import androidx.activity.ComponentActivity
import androidx.activity.addCallback
import androidx.core.view.isVisible
import androidx.core.view.ViewCompat
import androidx.core.view.WindowCompat
import androidx.core.view.WindowInsetsCompat
import androidx.core.view.WindowInsetsControllerCompat

class MainActivity : ComponentActivity() {
    private lateinit var gameView: GameCanvasView
    private lateinit var menu: LaunchMenu
    private lateinit var deck: FlightDeck

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        L.init(this)
        WindowCompat.setDecorFitsSystemWindows(window, false)
        val controller = WindowInsetsControllerCompat(window, window.decorView)
        controller.hide(WindowInsetsCompat.Type.systemBars())
        controller.systemBarsBehavior =
            WindowInsetsControllerCompat.BEHAVIOR_SHOW_TRANSIENT_BARS_BY_SWIPE

        gameView = GameCanvasView(this, ::showMenu).apply {
            visibility = View.GONE
            keepScreenOn = true
        }
        val fly:(Int,Boolean)->Unit = { mission, demo ->
            deck.visibility = View.GONE
            menu.visibility = View.GONE
            gameView.visibility = View.VISIBLE
            gameView.play(mission, demo)
            gameView.requestFocus()
        }
        menu = LaunchMenu(this,gameView,{ tab, index -> deck.open(tab,index) },fly)
        deck = FlightDeck(this,gameView,::closeDeck,fly).apply { visibility=View.GONE }
        // Keep the game in landscape even in portrait and split-screen windows.
        // Rotating the whole content view also rotates native touch coordinates.
        val content = FrameLayout(this).apply {
            addView(gameView)
            addView(menu)
            addView(deck)
        }
        val root = object: FrameLayout(this) {
            override fun onMeasure(w:Int,h:Int) {
                val wide=MeasureSpec.getSize(w)
                val tall=MeasureSpec.getSize(h)
                setMeasuredDimension(wide,tall)
                if(wide<tall) content.measure(h,w) else content.measure(w,h)
            }
            override fun onLayout(changed:Boolean,l:Int,t:Int,r:Int,b:Int) {
                val x=(width-content.measuredWidth)/2
                val y=(height-content.measuredHeight)/2
                content.layout(x,y,x+content.measuredWidth,y+content.measuredHeight)
                content.rotation=if(width<height) 90f else 0f
            }
        }
        root.addView(content)
        setContentView(root)
        menu.requestFocus()
        var lastLeft = -1
        var lastRight = -1
        fun applyCutout(insets: WindowInsetsCompat) {
            val cut = insets.getInsets(WindowInsetsCompat.Type.displayCutout())
            val portrait=root.height>root.width
            val left=if(portrait) cut.top else cut.left
            val right=if(portrait) cut.bottom else cut.right
            if (lastLeft==left && lastRight==right) return
            lastLeft=left
            lastRight=right
            gameView.setSafeHorizontalInsets(left.toFloat(),right.toFloat())
            menu.setInsets(left,right)
            deck.insets(left,right)
        }
        root.addOnLayoutChangeListener { view, _, _, _, _, _, _, _, _ ->
            ViewCompat.getRootWindowInsets(view)?.let(::applyCutout)
        }
        ViewCompat.setOnApplyWindowInsetsListener(root) { _, insets ->
            applyCutout(insets)
            insets
        }
        onBackPressedDispatcher.addCallback(this) {
            if (gameView.isVisible) {
                if (!gameView.exitReplay()) showMenu()
            } else if(deck.isVisible) deck.back()
            else if (!menu.closeHelp()) finish()
        }
    }

    private fun closeDeck() {
        deck.visibility=View.GONE
        menu.requestFocus()
    }

    private fun showMenu() {
        gameView.onPauseView()
        gameView.visibility = View.GONE
        menu.open()
        menu.visibility = View.VISIBLE
        menu.requestFocus()
        if(gameView.openCompanyDashboard) {
            gameView.openCompanyDashboard=false
            menu.showCompany()
        }
    }

    override fun onPause() {
        // An interrupted landing stays frozen until the player explicitly resumes it.
        if (gameView.isVisible) {
            if (gameView.companySession) gameView.onPauseView(abandon=false)
            else if (gameView.atReport) gameView.onPauseView() else showMenu()
        }
        super.onPause()
    }

    override fun onResume() {
        super.onResume()
        if (gameView.isVisible) {
            if(gameView.companySession) gameView.resumeCompany() else gameView.resumeReport()
        }
    }

    override fun onDestroy() {
        gameView.onDestroyView()
        super.onDestroy()
    }
}
