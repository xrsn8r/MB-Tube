package app.materialbox.tube.data

import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.app.job.JobInfo
import android.app.job.JobParameters
import android.app.job.JobScheduler
import android.app.job.JobService
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.graphics.Bitmap
import androidx.core.app.NotificationCompat
import androidx.core.net.toUri
import app.materialbox.tube.MainActivity
import app.materialbox.tube.R
import app.materialbox.tube.TubeApp
import app.materialbox.common.attempt
import coil3.SingletonImageLoader
import coil3.request.ImageRequest
import coil3.request.allowHardware
import coil3.toBitmap
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.launch
import kotlinx.coroutines.withTimeoutOrNull
import kotlinx.serialization.Serializable

/** Channels someone turned on, and those that are off although all of them are on. */
@Serializable data class Bells(val on: Set<String> = emptySet(), val off: Set<String> = emptySet())

/** Tells about new videos. Android starts the check about once an hour, when there's a connection and enough battery. */
class NewVideos(private val context: Context, private val prefs: Prefs, private val subscriptions: Subscriptions, private val bells: Kept<Bells>, private val community: Community, scope: CoroutineScope) {
    private val said get() = context.getSystemService(NotificationManager::class.java)
    /** Whose videos are told about. */
    val wanted = combine(prefs.choices, bells.state, subscriptions.all) { c, b, all -> wanted(c.notify, b, all) }.distinctUntilChanged()

    init { scope.launch { combine(wanted, prefs.choices) { w, _ -> w.isNotEmpty() }.distinctUntilChanged().collect(::plan) } }

    private fun plan(on: Boolean) {
        val jobs = context.getSystemService(JobScheduler::class.java)
        if (!on) return jobs.cancel(JOB)
        // Planning it again would start the hour over.
        if (jobs.getPendingJob(JOB) == null) jobs.schedule(JobInfo.Builder(JOB, ComponentName(context, NewVideosJob::class.java)).setPeriodic(3_600_000L).setRequiredNetworkType(JobInfo.NETWORK_TYPE_ANY).setRequiresBatteryNotLow(true).setPersisted(true).build())
    }

    /** The first bell turns notifications on. */
    fun ring(id: String, on: Boolean) {
        bells.change { if (on) Bells(it.on + id, it.off - id) else Bells(it.on - id, it.off + id) }
        if (on && prefs.choices.value.notify == Notify.OFF) prefs.change { copy(notify = Notify.PICKED) }
    }

    suspend fun check() {
        val w = wanted(prefs.choices.value.notify, bells.state.value, subscriptions.all.value); if (w.isEmpty() || !said.areNotificationsEnabled()) return
        val new = subscriptions.look(w).take(MOST); if (new.isEmpty()) return
        val names = subscriptions.all.value.associate { it.id to it.title }
        said.createNotificationChannel(NotificationChannel(CHANNEL, "New videos", NotificationManager.IMPORTANCE_DEFAULT))
        for (v in new.asReversed()) said.notify(v.video, NOTIFICATION, one(v, names[v.channel]))
        if (new.size > 1) said.notify(NOTIFICATION, base().setContentTitle("${new.size} new videos").setGroupSummary(true).build())
    }

    private fun base() = NotificationCompat.Builder(context, CHANNEL).setSmallIcon(R.drawable.ic_notification).setGroup(CHANNEL).setAutoCancel(true).setCategory(NotificationCompat.CATEGORY_SOCIAL)
        .setContentIntent(PendingIntent.getActivity(context, 0, Intent(context, MainActivity::class.java), PendingIntent.FLAG_IMMUTABLE))

    private suspend fun one(v: Item, from: String?) = base().run {
        val c = prefs.choices.value; val better = if (c.titles || c.pictures) withTimeoutOrNull(5_000) { attempt { community.find(v.video!!) }.getOrNull() } else null
        val title = better?.title?.takeIf { c.titles } ?: v.title
        setContentTitle(from ?: v.line()?.substringBefore(" \u00b7 ") ?: "New video").setContentText(title); v.published?.let { setWhen(it).setShowWhen(true) }
        setContentIntent(PendingIntent.getActivity(context, 0, Intent(Intent.ACTION_VIEW, "https://www.youtube.com/watch?v=${v.video}".toUri(), context, MainActivity::class.java), PendingIntent.FLAG_IMMUTABLE))
        val image = better?.image?.takeIf { c.pictures }?.let { picture(it) } ?: v.image?.let { picture(it) }
        if (image != null) setLargeIcon(image).setStyle(NotificationCompat.BigPictureStyle().bigPicture(image).bigLargeIcon(null as Bitmap?).setSummaryText(title)) else setStyle(NotificationCompat.BigTextStyle().bigText(title))
        build()
    }

    private suspend fun picture(url: String): Bitmap? = withTimeoutOrNull(8_000) { attempt { SingletonImageLoader.get(context).execute(ImageRequest.Builder(context).data(url).size(720, 405).allowHardware(false).build()).image?.toBitmap() }.getOrNull() }

    companion object {
        private const val JOB = 72; private const val NOTIFICATION = 73; private const val CHANNEL = "new"
        /** Enough to be useful after a day without a connection, and not a wall. */
        private const val MOST = 8

        fun wanted(how: Notify, b: Bells, all: List<Channel>): Set<String> = all.filter { it.known && rings(how, b, it.id) }.mapTo(HashSet()) { it.id }
        fun rings(how: Notify, b: Bells, id: String) = when (how) { Notify.OFF -> false; Notify.PICKED -> id in b.on; Notify.ALL -> id !in b.off }
    }
}

class NewVideosJob : JobService() {
    private var job: Job? = null
    override fun onStartJob(p: JobParameters): Boolean {
        val container = (application as TubeApp).container
        // Whoever has the app open sees them there.
        if (container.front) return false
        job = container.scope.launch { attempt { container.newVideos.check() }; jobFinished(p, false) }
        return true
    }
    override fun onStopJob(p: JobParameters): Boolean { job?.cancel(); return false }
}
