package com.solagotchi

import android.app.*
import android.app.job.*
import android.appwidget.*
import android.content.*
import android.content.pm.PackageManager
import android.net.Uri
import android.os.Build
import android.widget.RemoteViews
import android.view.View
import kotlinx.coroutines.*
import java.text.SimpleDateFormat
import java.util.*

fun timeText(t:Long):String = if(t==0L)"—" else SimpleDateFormat("HH:mm",Locale.getDefault()).format(Date(t))
private const val FLAGS=PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT
private fun Context.widgetIds(): IntArray {
    val manager=AppWidgetManager.getInstance(this)
    return manager.getAppWidgetIds(ComponentName(this,GardenWidget::class.java)) +
        manager.getAppWidgetIds(ComponentName(this,PipWidget::class.java))
}
private fun Context.openApp()=PendingIntent.getActivity(this,0,Intent(this,MainActivity::class.java),FLAGS)
private val widgetRefresh=java.util.concurrent.atomic.AtomicInteger()
fun refreshWidget(ctx:Context):Job?{
    val ids=ctx.widgetIds()
    if(ids.isEmpty())return null
    val p=ctx.pet()
    val mood=if("feed" in p.done)Mood.SUN else Mood.BREEZE
    val ru=ctx.russian
    val now=System.currentTimeMillis()
    val fed=now-ctx.prefs.getLong("widgetFed",0) in 0..2500
    val privateMode=true
    val app=ctx.applicationContext
    val manager=AppWidgetManager.getInstance(app)
    val seq=widgetRefresh.incrementAndGet()
    return CoroutineScope(Dispatchers.Default).launch {
        val card=postcard(Calendar.getInstance().get(Calendar.HOUR_OF_DAY),p.done,fed,mood,privateMode)
        val pictures=mutableMapOf<Postcard,android.graphics.Bitmap>()
        val quote=WidgetQuote("","",emptyList(),false,false)
        val layouts=mutableMapOf<Boolean,RemoteViews>()
        val config=app.resources.configuration
        val landscape=config.orientation==android.content.res.Configuration.ORIENTATION_LANDSCAPE
        for(id in ids) {
            if(seq!=widgetRefresh.get()) return@launch
            val opts=manager.getAppWidgetOptions(id)
            val width=opts.getInt(if (landscape) AppWidgetManager.OPTION_APPWIDGET_MAX_WIDTH
                else AppWidgetManager.OPTION_APPWIDGET_MIN_WIDTH)
            val height=opts.getInt(if (landscape) AppWidgetManager.OPTION_APPWIDGET_MIN_HEIGHT
                else AppWidgetManager.OPTION_APPWIDGET_MAX_HEIGHT)
            val compact=manager.getAppWidgetInfo(id)?.provider?.className==PipWidget::class.java.name || compactGarden(width,height,config.fontScale)
            val view=layouts.getOrPut(compact) {
                val scene=widgetScene(card,mood,compact,privateMode)
                val portrait=pictures.getOrPut(scene) {scene.paint(app.resources)}
                widgetViews(app,p,ru,compact,privateMode,scene,portrait,quote,now)
            }
            if(seq==widgetRefresh.get()) manager.updateAppWidget(id,view)
        }
    }
}
internal fun widgetViews(app:Context,p:Pet,ru:Boolean,compact:Boolean,privateMode:Boolean,
    card:Postcard,portrait:android.graphics.Bitmap,quote:WidgetQuote,now:Long,preview:Boolean=false): RemoteViews =
    RemoteViews(app.packageName,if(compact) R.layout.garden_compact else R.layout.garden).apply {
        val stage=Growth.at(p.xp)
        val age=stage.title(ru)
        setImageViewBitmap(R.id.face,portrait)
        val satisfied="feed" in p.done
        val action=if(satisfied) "Open Zecagotchi" else "Feed ${p.name}"
        setContentDescription(R.id.face,"${card.description}. $action.")
        if(!preview) {
            setOnClickPendingIntent(R.id.widget,app.openApp())
            setOnClickPendingIntent(R.id.face,if(satisfied) app.openApp() else PendingIntent.getBroadcast(app,1,
                Intent(app,GardenWidget::class.java).setAction("feed"),FLAGS))
        }
        if(!compact) {
            setImageViewBitmap(R.id.scenery,card.backdrop())
            setTextViewText(R.id.value,p.name+" · "+age)
            setTextViewText(R.id.time,if(!satisfied) "Tap to feed" else "${IslandLog.read(app.prefs).count} / 3 friends")
            setViewVisibility(R.id.growth,View.VISIBLE)
            setViewVisibility(R.id.progress,View.VISIBLE)
            setTextViewText(R.id.growth, stage.next?.let { "${p.xp} / ${it.xp} XP" } ?: "${p.xp} XP")
            setProgressBar(R.id.progress, 100, (stage.progress(p.xp) * 100).toInt(), false)

        }
    }

/** Draw the actual launcher layout for the read-only gallery. Never attach its PendingIntents. */
internal suspend fun widgetSample(
    context:Context,pet:Pet,ru:Boolean,compact:Boolean,hidden:Boolean,card:Postcard,quote:WidgetQuote,
    width:Int=if(compact)158 else 326,height:Int=158
): android.graphics.Bitmap {
    val views=withContext(Dispatchers.Default) {
        val face=card.paint(context.resources)
        widgetViews(context,pet,ru,compact,hidden,card,face,quote,System.currentTimeMillis(),preview=true)
    }
    return withContext(Dispatchers.Main.immediate) {
        val density=context.resources.displayMetrics.density
        val w=(width*density).toInt()
        val h=(height*density).toInt()
        val target=views.apply(context,android.widget.FrameLayout(context))
        target.measure(View.MeasureSpec.makeMeasureSpec(w,View.MeasureSpec.EXACTLY),
            View.MeasureSpec.makeMeasureSpec(h,View.MeasureSpec.EXACTLY))
        target.layout(0,0,w,h)
        val out=android.graphics.Bitmap.createBitmap(w,h,android.graphics.Bitmap.Config.ARGB_8888)
        val canvas=android.graphics.Canvas(out)
        val corner=26f*density
        canvas.clipPath(android.graphics.Path().apply {
            addRoundRect(0f,0f,w.toFloat(),h.toFloat(),corner,corner,android.graphics.Path.Direction.CW)
        })
        target.draw(canvas)
        out
    }
}

class PipWidget:GardenWidget()

open class GardenWidget:AppWidgetProvider(){
    override fun onReceive(context:Context,intent:Intent){
        if(intent.action=="feed"){
            val now = System.currentTimeMillis()
            if (now - context.prefs.getLong("widgetFed",0) in 0..700) return
            context.prefs.edit().putLong("widgetFed",now).apply()
            context.save(context.pet().earn("feed").copy(fed=now))
            val pending=goAsync()
            val app=context.applicationContext
            CoroutineScope(Dispatchers.Main).launch {
                try {refreshWidget(app)?.join();delay(2700);refreshWidget(app)?.join()}
                finally {pending.finish()}
            }
        } else super.onReceive(context,intent)
    }
    override fun onAppWidgetOptionsChanged(context: Context, manager: AppWidgetManager,
        appWidgetId: Int, newOptions: android.os.Bundle) {
        onUpdate(context,manager,intArrayOf(appWidgetId))
    }
    override fun onUpdate(context:Context,manager:AppWidgetManager,ids:IntArray){
        schedule(context)
        val pending=goAsync()
        val app=context.applicationContext
        CoroutineScope(Dispatchers.Main).launch {
            try {refreshWidget(app)?.join()} finally {pending.finish()}
        }
    }
    override fun onDisabled(context:Context){schedule(context)}
}
fun schedule(context:Context){
    val jobs=context.getSystemService(JobScheduler::class.java)
    if(context.widgetIds().isEmpty() && !context.prefs.getBoolean("alerts",false)){jobs.cancel(341);return}
    if(jobs.getPendingJob(341)==null) jobs.schedule(JobInfo.Builder(341,ComponentName(context,WeatherJob::class.java))
        .setPeriodic(30*60*1000L).setPersisted(true).build())
}
class WeatherJob:JobService(){
    private var job:Job?=null
    override fun onStartJob(params:JobParameters):Boolean{
        job=CoroutineScope(Dispatchers.Main).launch {
            try {
                refreshWidget(this@WeatherJob)?.join()
                val today=java.time.LocalDate.now().toString()
                if (prefs.getBoolean("alerts",false) && prefs.getString("park.reminder",null)!=today &&
                    Calendar.getInstance().get(Calendar.HOUR_OF_DAY) in 17..20 && "feed" !in pet().done &&
                    (Build.VERSION.SDK_INT<33 || checkSelfPermission(android.Manifest.permission.POST_NOTIFICATIONS)==PackageManager.PERMISSION_GRANTED)) {
                    prefs.edit().putString("park.reminder",today).apply()
                    val nm=getSystemService(NotificationManager::class.java)
                    nm.createNotificationChannel(NotificationChannel("weather","Zecagotchi",NotificationManager.IMPORTANCE_DEFAULT))
                    val text="Time for a snack and an island adventure!"
                    nm.notify(221,Notification.Builder(this@WeatherJob,"weather").setSmallIcon(R.drawable.star)
                        .setContentTitle(pet().name+" · Zecagotchi").setContentText(text).setContentIntent(openApp()).setAutoCancel(true).build())
                }
            }catch(e:CancellationException){throw e}
            catch(_:Exception){refreshWidget(this@WeatherJob)?.join()}
            finally { if(isActive)jobFinished(params,false) }
        }
        return true
    }
    override fun onStopJob(params:JobParameters):Boolean{job?.cancel();return true}
}
