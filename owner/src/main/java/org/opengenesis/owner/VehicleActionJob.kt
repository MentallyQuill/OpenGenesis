package org.opengenesis.owner

import android.app.job.JobInfo
import android.app.job.JobParameters
import android.app.job.JobScheduler
import android.app.job.JobService
import android.app.job.JobWorkItem
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.os.SystemClock
import java.util.concurrent.atomic.AtomicBoolean
import kotlinx.coroutines.*
import kotlin.random.Random

/** One short-lived job per broadcast. Never replay a possibly submitted command. */
class VehicleActionJob : JobService() {
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main)
    private class Work(val vehicle: String, val stopped: AtomicBoolean = AtomicBoolean())
    private val running = mutableMapOf<Int, Work>()

    override fun onStartJob(params: JobParameters): Boolean {
        val item = params.dequeueWork() ?: return false
        val intent = item.intent ?: return false
        val age = SystemClock.elapsedRealtime() - intent.getLongExtra(QUEUED, -60_000L)
        // Timers and schedules enforce their own window against the original alarm.
        val scheduled = intent.action == PreWarmScheduler.ACTION_TIMER ||
            intent.action == PreWarmScheduler.ACTION_SCHEDULE
        if (item.deliveryCount > 1 || (!scheduled && age !in 0L..60_000L)) {
            params.completeWork(item)
            interrupted(this)
            return false
        }
        val work = Work(intent.data?.host ?: return false)
        if (!GarageBook(this).access(work.vehicle).acceptsWork(intent.getStringExtra(GENERATION))) {
            params.completeWork(item)
            return false
        }
        running[params.jobId] = work
        active.add(work)
        scope.launch {
            try {
                withContext(Dispatchers.IO) {
                    if (!work.stopped.get()) PreWarmReceiver().execute(applicationContext, intent, work.stopped)
                }
            } catch (cancelled: CancellationException) {
                throw cancelled
            } catch (_: Exception) {
                if (!work.stopped.get()) interrupted(this@VehicleActionJob)
            } finally {
                active.remove(work)
                if (isActive && running[params.jobId] === work) {
                    running.remove(params.jobId)
                    params.completeWork(item)
                    jobFinished(params, false)
                }
            }
        }
        return true
    }

    override fun onStopJob(params: JobParameters): Boolean {
        running.remove(params.jobId)?.stopped?.set(true)
        interrupted(this)
        return false
    }

    override fun onDestroy() {
        running.values.forEach { it.stopped.set(true) }
        active.removeAll(running.values.toSet())
        running.clear()
        scope.cancel()
        super.onDestroy()
    }

    companion object {
        // JobService callbacks and garage changes run on the main thread. Only the
        // atomic flag crosses into the blocking Python transport on an IO thread.
        private val active = mutableSetOf<Work>()
        internal fun hasActiveWork() = active.isNotEmpty()

        internal fun stopForVehicle(key: String) {
            active.filter { it.vehicle == key }.forEach { it.stopped.set(true) }
        }

        private const val GENERATION = "org.opengenesis.generation"
        private const val QUEUED = "org.opengenesis.queued"

        private fun interrupted(context: Context) {
            runCatching {
                PreWarmNotifications.post(context, "Vehicle update interrupted",
                    "Check vehicle status before trying again.")
            }
        }

        internal fun enqueue(context: Context, intent: Intent) {
            val access = GarageBook(context).access(intent.data?.host ?: return)
            if (!access.active) return
            val result = runCatching {
                val job = JobInfo.Builder(Random.nextInt(Int.MAX_VALUE),
                    ComponentName(context, VehicleActionJob::class.java))
                    .setRequiredNetworkType(JobInfo.NETWORK_TYPE_ANY)
                    .setOverrideDeadline(0)
                    .build()
                val work = Intent(intent).putExtra(QUEUED, SystemClock.elapsedRealtime())
                    .putExtra(GENERATION, access.generation)
                context.getSystemService(JobScheduler::class.java).enqueue(job, JobWorkItem(work))
            }
            if (result.getOrNull() != JobScheduler.RESULT_SUCCESS) interrupted(context)
        }
    }
}
