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
import kotlinx.coroutines.*
import kotlin.random.Random

/** One short-lived job per broadcast. Never replay a possibly submitted command. */
class VehicleActionJob : JobService() {
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main)
    private val running = mutableMapOf<Int, Job>()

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
        running[params.jobId] = scope.launch {
            try {
                withContext(Dispatchers.IO) {
                    PreWarmReceiver().execute(applicationContext, intent)
                }
            } catch (cancelled: CancellationException) {
                throw cancelled
            } catch (_: Exception) {
                interrupted(this@VehicleActionJob)
            } finally {
                if (isActive) {
                    running.remove(params.jobId)
                    params.completeWork(item)
                    jobFinished(params, false)
                }
            }
        }
        return true
    }

    override fun onStopJob(params: JobParameters): Boolean {
        running.remove(params.jobId)?.cancel()
        interrupted(this)
        return false
    }

    override fun onDestroy() {
        scope.cancel()
        super.onDestroy()
    }

    companion object {
        private const val QUEUED = "org.opengenesis.queued"

        private fun interrupted(context: Context) {
            runCatching {
                PreWarmNotifications.post(context, "Vehicle update interrupted",
                    "Check vehicle status before trying again.")
            }
        }

        internal fun enqueue(context: Context, intent: Intent) {
            val result = runCatching {
                val job = JobInfo.Builder(Random.nextInt(Int.MAX_VALUE),
                    ComponentName(context, VehicleActionJob::class.java))
                    .setRequiredNetworkType(JobInfo.NETWORK_TYPE_ANY)
                    .setOverrideDeadline(0)
                    .build()
                val work = Intent(intent).putExtra(QUEUED, SystemClock.elapsedRealtime())
                context.getSystemService(JobScheduler::class.java).enqueue(job, JobWorkItem(work))
            }
            if (result.getOrNull() != JobScheduler.RESULT_SUCCESS) interrupted(context)
        }
    }
}
