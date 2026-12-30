package com.orbitalcatch.boosterlander

import android.app.Activity
import android.app.Instrumentation
import android.content.Intent
import android.content.pm.ApplicationInfo
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.os.Bundle
import android.view.View
import android.util.Log

/**
 * TEST APK ONLY. Supplies a synthetic terminal result, not a piloted landing.
 * The actual GameCanvasView company result callback, HUD and ledger are exercised.
 */
class CompanySuccessFixture : Instrumentation() {
    override fun onCreate(arguments: Bundle?) {
        super.onCreate(arguments)
        start()
    }

    private fun field(instance: Any, name: String) =
        instance.javaClass.getDeclaredField(name).apply { isAccessible=true }

    private fun invoke(instance: Any, name: String) =
        instance.javaClass.getDeclaredMethod(name).apply { isAccessible=true }.invoke(instance)

    override fun onStart() {
        val result=Bundle()
        try {
            check(targetContext.applicationInfo.flags and ApplicationInfo.FLAG_DEBUGGABLE != 0) {
                "The synthetic fixture is restricted to the disposable debug app"
            }
            val activity=startActivitySync(Intent().setClassName(targetContext.packageName,
                "com.orbitalcatch.boosterlander.MainActivity").addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
            waitForIdleSync()
            var failure: Throwable?=null
            runOnMainSync {
                try {
                    val game=field(activity,"gameView").get(activity) as GameCanvasView
                    val menu=field(activity,"menu").get(activity) as View
                    val company=field(game,"company").get(game)!!
                    val begin=company.javaClass.getDeclaredMethod("begin",Boolean::class.javaPrimitiveType!!).apply { isAccessible=true }
                    val id=(begin.invoke(company,false) as Number).toLong()
                    check(id==1L) { "Expected clean synthetic company" }
                    val prefs=targetContext.getSharedPreferences("orbital_catch_prefs",0)
                    val began=prefs.getString("company_career_v1",null)!!.substringBefore(";").split(",").map(String::toLong)
                    check(began[0]==370L && began[1]==1200L && began[6]==1L)
                    field(game,"requestCompany").setLong(game,id)
                    val w=menu.width
                    val h=menu.height
                    check(w>0 && h>0)
                    menu.visibility=View.GONE
                    game.visibility=View.VISIBLE
                    game.measure(View.MeasureSpec.makeMeasureSpec(w,View.MeasureSpec.EXACTLY),View.MeasureSpec.makeMeasureSpec(h,View.MeasureSpec.EXACTLY))
                    game.layout(0,0,w,h)
                    game.play(0,false)
                    // The source of this result is deliberately synthetic. No
                    // autopilot, real flight strategy, or simulated piloting claim.
                    val buf=field(game,"buf").get(game) as FloatArray
                    buf[0]=2f
                    buf[50]=700f
                    buf[FlightData.ASSISTED]=0f
                    buf[FlightData.CAUSE]=0f
                    // Freeze frame updates while checking the real HUD/report.
                    field(game,"paused").setBoolean(game,true)
                    invoke(game,"completeFlight")
                    val settled=prefs.getString("company_career_v1",null)!!
                    val values=settled.substringBefore(";").split(",").map(String::toLong)
                    check(values[0]==515L && values[1]==1465L && values[2]==1L &&
                        values[3]==1L && values[6]==0L && values[7]==1L &&
                        values[8]==115L && values[9]==265L && values[11]==58L) { "Unexpected settlement: $values" }
                    val award=field(game,"award").get(game) as String
                    check(award.contains("+115k") && award.contains("+265k")) { award }
                    // Re-enter the callback with the same observed result:
                    // no additional credit or story advancement is allowed.
                    invoke(game,"completeFlight")
                    check(prefs.getString("company_career_v1",null)==settled)
                    check(game.width>0 && game.height>0) { "Game view was not laid out" }
                    val image=Bitmap.createBitmap(game.width,game.height,Bitmap.Config.ARGB_8888)
                    val canvas=Canvas(image)
                    game.draw(canvas)
                    check(Color.alpha(image.getPixel(game.width/2,game.height/2))>0)
                    val paint=Paint(Paint.ANTI_ALIAS_FLAG).apply { color=Color.BLACK }
                    canvas.drawRect(0f,0f,game.width.toFloat(),42f,paint)
                    paint.color=Color.YELLOW
                    paint.textSize=18f
                    val label="SIMULATED RESULT FIXTURE - NOT A MANUAL WIN"
                    if(paint.measureText(label)>game.width-12) paint.textSize *= (game.width-12)/paint.measureText(label)
                    canvas.drawText(label,6f,27f,paint)
                    targetContext.openFileOutput("company-simulated-success.png",0).use {
                        check(image.compress(Bitmap.CompressFormat.PNG,100,it))
                    }
                    image.recycle()
                    field(game,"active").setBoolean(game,false)
                    result.putString("fixture","PASS synthetic terminal success; game callback/HUD/ledger/duplicate")
                    result.putString("award",award)
                    Log.i("CompanyFixture","SIMULATED_RESULT_PASS cash=515 cap=1465 chapter=2 wins=1 rep=58")
                } catch(t: Throwable) {
                    failure=t
                }
            }
            failure?.let { throw it }
            finish(Activity.RESULT_OK,result)
        } catch(t: Throwable) {
            Log.e("CompanyFixture","SIMULATED_RESULT_FAIL",t)
            result.putString("fixture","FAIL: "+t.stackTraceToString())
            finish(Activity.RESULT_CANCELED,result)
        }
    }
}
