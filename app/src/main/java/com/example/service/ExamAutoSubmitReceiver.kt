package com.example.service

import android.app.AlarmManager
import android.app.PendingIntent
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.os.Build
import android.util.Log
import com.example.data.local.ActiveExamEntity
import com.example.data.local.AppDatabase
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch

private const val TAG = "ExamAutoSubmit"
private const val ACTION_AUTO_SUBMIT = "com.example.ACTION_EXAM_AUTO_SUBMIT"
private const val REQUEST_CODE_AUTO_SUBMIT = 4109

object ExamAlarmScheduler {
    fun scheduleExamEndAlarm(context: Context, triggerAtWallTimeMs: Long) {
        val alarmManager = context.getSystemService(Context.ALARM_SERVICE) as? AlarmManager ?: return
        val pendingIntent = buildPendingIntent(context)
        val safeTrigger = maxOf(System.currentTimeMillis() + 1_000L, triggerAtWallTimeMs)

        try {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
                if (alarmManager.canScheduleExactAlarms()) {
                    alarmManager.setExactAndAllowWhileIdle(
                        AlarmManager.RTC_WAKEUP,
                        safeTrigger,
                        pendingIntent
                    )
                } else {
                    alarmManager.setAndAllowWhileIdle(
                        AlarmManager.RTC_WAKEUP,
                        safeTrigger,
                        pendingIntent
                    )
                }
            } else {
                alarmManager.setExactAndAllowWhileIdle(
                    AlarmManager.RTC_WAKEUP,
                    safeTrigger,
                    pendingIntent
                )
            }
        } catch (e: SecurityException) {
            Log.w(TAG, "Exact alarm permission unavailable; falling back to inexact allow-while-idle alarm", e)
            alarmManager.setAndAllowWhileIdle(
                AlarmManager.RTC_WAKEUP,
                safeTrigger,
                pendingIntent
            )
        }
    }

    fun cancelExamEndAlarm(context: Context) {
        val alarmManager = context.getSystemService(Context.ALARM_SERVICE) as? AlarmManager ?: return
        alarmManager.cancel(buildPendingIntent(context))
    }

    private fun buildPendingIntent(context: Context): PendingIntent {
        val intent = Intent(context, ExamAutoSubmitReceiver::class.java).apply {
            action = ACTION_AUTO_SUBMIT
        }
        return PendingIntent.getBroadcast(
            context,
            REQUEST_CODE_AUTO_SUBMIT,
            intent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )
    }
}

class ExamAutoSubmitReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) {
        if (intent.action != ACTION_AUTO_SUBMIT) return
        val pendingResult = goAsync()
        val appContext = context.applicationContext
        CoroutineScope(Dispatchers.IO).launch {
            try {
                val dao = AppDatabase.getInstance(appContext).activeExamDao()
                val active = dao.getActiveExam()
                if (active != null && active.phase == ActiveExamEntity.PHASE_OMR_EXAM && !active.isPaused) {
                    dao.markPhase(
                        phase = ActiveExamEntity.PHASE_EVALUATION_WAITING,
                        pendingAutoSubmit = true
                    )
                    Log.i(TAG, "Exam timer expired while app closed; marked for auto-submit.")
                }
            } catch (e: Exception) {
                Log.e(TAG, "Failed to persist auto-submit state", e)
            } finally {
                pendingResult.finish()
            }
        }
    }
}
