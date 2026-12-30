package com.orbitalcatch.boosterlander

import android.app.Activity
import android.app.Instrumentation
import android.content.Intent
import android.content.pm.ApplicationInfo
import android.graphics.*
import android.os.Bundle
import android.os.SystemClock
import android.view.*
import android.view.accessibility.AccessibilityNodeInfo
import android.widget.TextView
import android.util.Log
import java.util.concurrent.CountDownLatch
import java.util.concurrent.TimeUnit

/** Disposable test APK: recorded arcade controls through the actual game view.
 * Fixed frame pacing makes the recorded script reproducible. No result injection,
 * no autopilot, no changes to game source or native state. Not a human touch test.
 */
class CompanyScriptedWin : Instrumentation() {
    override fun onCreate(arguments: Bundle?) { super.onCreate(arguments); start() }
    private fun field(o:Any,n:String)=o.javaClass.getDeclaredField(n).apply{isAccessible=true}
    private fun method(o:Any,n:String,vararg p:Class<*>)=o.javaClass.getDeclaredMethod(n,*p).apply{isAccessible=true}
    private fun findText(v:View,s:String):View? {
        if(v is TextView && v.text.toString()==s) return v
        if(v is ViewGroup) for(i in 0 until v.childCount) findText(v.getChildAt(i),s)?.let{return it}
        return null
    }
    private fun clickAccessibility(label:String) {
        val end=SystemClock.uptimeMillis()+15000
        while(SystemClock.uptimeMillis()<end) {
            val root=uiAutomation.rootInActiveWindow
            val nodes=root?.findAccessibilityNodeInfosByText(label).orEmpty()
            val node=nodes.firstOrNull{it.text?.toString()?.trim()?.equals(label,ignoreCase=true)==true && it.isEnabled}
            if(root?.findAccessibilityNodeInfosByText("Viewing full screen")?.isNotEmpty()==true) {
                root.findAccessibilityNodeInfosByText("Got it").firstOrNull{it.isEnabled}?.performAction(AccessibilityNodeInfo.ACTION_CLICK)
            }
            if(node!=null && node.performAction(AccessibilityNodeInfo.ACTION_CLICK)) return
            if(node!=null && node.parent?.performAction(AccessibilityNodeInfo.ACTION_CLICK)==true) return
            Log.d("CompanyFixture","Dialog probe: "+root?.className+" "+nodes.map{it.text})
            SystemClock.sleep(100)
        }
        error("Missing clickable label: "+label)
    }
    override fun onStart() {
        val result=Bundle()
        try {
            check(targetContext.applicationInfo.flags and ApplicationInfo.FLAG_DEBUGGABLE !=0)
            val activity=startActivitySync(Intent().setClassName(targetContext.packageName,
                "com.orbitalcatch.boosterlander.MainActivity").addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
            waitForIdleSync()
            val done=CountDownLatch(1)
            var failure:Throwable?=null
            runOnMainSync {
                val game=field(activity,"gameView").get(activity) as GameCanvasView
                val menu=field(activity,"menu").get(activity) as View
                val observer=game.viewTreeObserver
                observer.addOnPreDrawListener(object:ViewTreeObserver.OnPreDrawListener {
                    override fun onPreDraw():Boolean {
                        if(game.visibility!=View.VISIBLE || game.width<=1 || game.height<=1) return true
                        game.viewTreeObserver.removeOnPreDrawListener(this)
                        try {
                            // The real menu and real positive dialog button have already
                            // launched this contract. Only observe native packed results.
                            val prefs=targetContext.getSharedPreferences("orbital_catch_prefs",0)
                            val started=prefs.getString("company_career_v1",null)!!.substringBefore(";").split(",").map{it.toLong()}
                            check(started[0]==370L && started[1]==1200L && started[6]==1L)
                            val buf=field(game,"buf").get(game) as FloatArray
                            check(buf[0]==1f && buf[FlightData.TIME]==0f)
                            val hud=field(game,"hud").get(game)!!
                            val throttle=field(hud,"throttle").get(hud) as RectF
                            val unit=field(hud,"unit").getFloat(hud)
                            val step=method(game,"advanceFlightTime",Float::class.javaPrimitiveType!!)
                            val now=SystemClock.uptimeMillis()
                            // Feed an existing, checked-in arcade replay through actual input handlers.
                            var tick=0
                            while(tick<2880 && buf[0]==1f) {
                                when(tick) {
                                    60 -> {
                                        val x=throttle.centerX()*unit
                                        val y=(throttle.bottom-throttle.height()*.35f)*unit
                                        for(action in intArrayOf(MotionEvent.ACTION_DOWN,MotionEvent.ACTION_UP)) {
                                            val e=MotionEvent.obtain(now,now,action,x,y,0)
                                            check(game.onTouchEvent(e)); e.recycle()
                                        }
                                    }
                                    120 -> check(game.onKeyDown(KeyEvent.KEYCODE_DPAD_RIGHT,null))
                                    216 -> check(game.onKeyUp(KeyEvent.KEYCODE_DPAD_RIGHT,null))
                                    600 -> check(game.onKeyDown(KeyEvent.KEYCODE_SPACE,null))
                                    696 -> check(game.onKeyUp(KeyEvent.KEYCODE_SPACE,null))
                                }
                                step.invoke(game,1f/120f)
                                tick++
                            }
                            check(game.atReport && buf[0].toInt()!=4 &&
                                buf[FlightData.ASSISTED]==0f && buf[50].toInt()>=700) {
                                "Actual native result: phase="+buf[0]+" score="+buf[50]+" assisted="+buf[FlightData.ASSISTED]+" ticks="+tick
                            }
                            val settled=prefs.getString("company_career_v1",null)!!
                            val v=settled.substringBefore(";").split(",").map{it.toLong()}
                            check(v[0]==515L && v[1]==1465L && v[2]==1L && v[3]==1L && v[6]==0L && v[7]==1L &&
                                v[8]==115L && v[9]==265L && v[11]==58L) {v.toString()}
                            val award=field(game,"award").get(game) as String
                            check(award.contains("+115k") && award.contains("+265k")) {award}
                            // Reenter result callback to guard once-only settlement.
                            method(game,"completeFlight").invoke(game)
                            check(prefs.getString("company_career_v1",null)==settled)
                            val image=Bitmap.createBitmap(game.width,game.height,Bitmap.Config.ARGB_8888)
                            val canvas=Canvas(image)
                            game.draw(canvas)
                            val paint=Paint(Paint.ANTI_ALIAS_FLAG).apply{color=Color.BLACK}
                            canvas.drawRect(0f,0f,game.width.toFloat(),42f,paint)
                            paint.color=Color.YELLOW; paint.textSize=18f
                            val label="SCRIPTED ARCADE INPUT WIN - NOT HUMAN TOUCH"
                            if(paint.measureText(label)>game.width-12) paint.textSize*=(game.width-12)/paint.measureText(label)
                            canvas.drawText(label,6f,27f,paint)
                            targetContext.openFileOutput("company-scripted-win.png",0).use{check(image.compress(Bitmap.CompressFormat.PNG,100,it))}
                            image.recycle()
                            result.putString("fixture","PASS scripted arcade input win; actual native outcome/HUD/ledger/duplicate")
                            result.putInt("nativeScore",buf[50].toInt())
                            result.putString("award",award)
                            Log.i("CompanyFixture","SCRIPTED_WIN_PASS score="+buf[50]+" cash=515 cap=1465 chapter=2 rep=58")
                        } catch(t:Throwable){failure=t}
                        finally {done.countDown()}
                        return false
                    }
                })
                check(findText(menu,"COMPANY CAREER")!!.performClick())
            }
            clickAccessibility("Fly contract")
            check(done.await(25,TimeUnit.SECONDS)) {"Game launch or predraw timed out"}
            failure?.let{throw it}
            finish(Activity.RESULT_OK,result)
        } catch(t:Throwable) {
            Log.e("CompanyFixture","SCRIPTED_WIN_FAIL",t)
            result.putString("fixture","FAIL: "+t.stackTraceToString())
            finish(Activity.RESULT_CANCELED,result)
        }
    }
}
