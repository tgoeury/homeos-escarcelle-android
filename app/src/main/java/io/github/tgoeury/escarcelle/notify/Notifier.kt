package io.github.tgoeury.escarcelle.notify

import android.Manifest
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.os.Build
import androidx.core.app.NotificationCompat
import androidx.core.app.NotificationManagerCompat
import androidx.core.content.ContextCompat
import io.github.tgoeury.escarcelle.MainActivity
import io.github.tgoeury.escarcelle.R
import io.github.tgoeury.escarcelle.core.LimitState
import io.github.tgoeury.escarcelle.core.Money
import io.github.tgoeury.escarcelle.core.PeriodType
import io.github.tgoeury.escarcelle.core.Periods
import io.github.tgoeury.escarcelle.data.Repository
import io.github.tgoeury.escarcelle.data.prefs.Prefs
import io.github.tgoeury.escarcelle.ui.BudgetCalc
import io.github.tgoeury.escarcelle.ui.Lookups
import io.github.tgoeury.escarcelle.ui.goals.goalViews
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import java.time.DayOfWeek
import java.time.LocalDate
import java.time.LocalTime
import java.time.temporal.ChronoUnit

/**
 * Notifications calculées sur le téléphone (ADR-020) : alertes de budget, objectifs, résumé
 * hebdomadaire. Appelé après chaque synchro du worker, y compris serveur injoignable.
 */
class Notifier(private val context: Context, private val repo: Repository, private val prefs: Prefs) {
    private val alerts = "alerts"
    private val summary = "summary"

    private fun channels() {
        if (Build.VERSION.SDK_INT < 26) return
        val manager = context.getSystemService(NotificationManager::class.java)
        manager.createNotificationChannel(NotificationChannel(alerts, context.getString(R.string.notif_channel_alerts), NotificationManager.IMPORTANCE_DEFAULT))
        manager.createNotificationChannel(NotificationChannel(summary, context.getString(R.string.notif_channel_summary), NotificationManager.IMPORTANCE_LOW))
    }

    private fun allowed(): Boolean = Build.VERSION.SDK_INT < 33 ||
        ContextCompat.checkSelfPermission(context, Manifest.permission.POST_NOTIFICATIONS) == PackageManager.PERMISSION_GRANTED

    /** Calculs concurrents (saisie + worker) : un seul à la fois, sinon une alerte partirait deux fois. */
    private val lock = Mutex()

    suspend fun check(today: LocalDate = LocalDate.now(), now: LocalTime = LocalTime.now()) = lock.withLock { checkLocked(today, now) }

    private suspend fun checkLocked(today: LocalDate, now: LocalTime) {
        val settings = prefs.current()
        if (!settings.onboarded || !allowed()) return
        channels()
        val lookups = Lookups(repo.household.first(), repo.persons.first(), repo.lines.first(), repo.accounts.first(), settings)
        val calc = BudgetCalc(lookups, repo.operations.first(), repo.limits.first(), today)
        val language = context.resources.configuration.locales[0].language
        fun money(c: Long) = Money.format(c, language, lookups.household.currency, showCents = false)
        val sent = prefs.sentNotifications()
        val fresh = mutableListOf<String>()
        fun send(key: String, channel: String, title: String, text: String) {
            if (key in sent || key in fresh) return
            fresh += key
            post(key.hashCode(), channel, title, text)
        }

        if (settings.notifyBudget) {
            calc.limits.filter { it.personId == null && it.period != PeriodType.CUSTOM }.forEach { limit ->
                val st = calc.status(limit, today)
                if (st.state == LimitState.OK) return@forEach
                val name = limit.lineId?.let { lookups.line(it)?.data?.name } ?: context.getString(R.string.limit_global)
                val text = if (st.state == LimitState.EXCEEDED) {
                    context.getString(R.string.notif_budget_exceeded, money(-st.remaining))
                } else {
                    context.getString(R.string.notif_budget_warning, (st.consumed * 100 / st.amount.coerceAtLeast(1)).toInt(), money(st.remaining))
                }
                send("b:${limit.id}:${st.window.start}:${st.state.wire}", alerts, name, text)
            }
        }
        if (settings.notifyGoals) {
            goalViews(repo.goals.first(), repo.goalEntries.first(), repo.operations.first(), today).filter { !it.goal.data.archived }.forEach { v ->
                val g = v.goal.data
                if (v.progress.reached) {
                    send("g:${v.goal.id}:reached", alerts, g.name, context.getString(R.string.notif_goal_reached, money(g.target)))
                } else if (g.deadline != null) {
                    val days = ChronoUnit.DAYS.between(today, LocalDate.parse(g.deadline))
                    if (days in 0..lookups.household.goalWarningDays.toLong()) {
                        send("g:${v.goal.id}:near:${g.deadline}", alerts, g.name, context.getString(R.string.notif_goal_near, days, money(v.progress.remaining)))
                    }
                }
            }
        }
        val sunday = weeklySummaryDay(today, now)
        if (settings.notifyWeekly && sunday != null) {
            val week = Periods.windowFor(PeriodType.WEEK, sunday)
            val month = Periods.windowFor(PeriodType.MONTH, sunday)
            val envelope = calc.monthlyEnvelope(sunday)
            val text = context.getString(R.string.notif_weekly_text, money(calc.consumption(week)), money(calc.consumption(month))) +
                (envelope?.let { (spent, limit) -> " " + context.getString(R.string.notif_weekly_budget, (spent * 100 / limit.coerceAtLeast(1)).toInt()) } ?: "")
            send("w:${week.start}", summary, context.getString(R.string.notif_weekly_title), text)
        }
        if (fresh.isNotEmpty()) prefs.markNotified(fresh)
    }

    /**
     * Dimanche dont le résumé est dû : le jour même à partir de 19 h, ou en rattrapage le lundi.
     * Le worker périodique peut être différé par la mise en veille du téléphone : limité au seul
     * dimanche soir, le résumé était perdu si aucun passage n'avait lieu avant minuit.
     */
    private fun weeklySummaryDay(today: LocalDate, now: LocalTime): LocalDate? = when {
        today.dayOfWeek == DayOfWeek.SUNDAY && now.hour >= 19 -> today
        today.dayOfWeek == DayOfWeek.MONDAY -> today.minusDays(1)
        else -> null
    }

    @android.annotation.SuppressLint("MissingPermission")
    private fun post(id: Int, channel: String, title: String, text: String) {
        val intent = PendingIntent.getActivity(
            context, 0, Intent(context, MainActivity::class.java).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP),
            PendingIntent.FLAG_IMMUTABLE,
        )
        val notification = NotificationCompat.Builder(context, channel)
            .setSmallIcon(R.drawable.ph_wallet)
            .setContentTitle(title)
            .setContentText(text)
            .setStyle(NotificationCompat.BigTextStyle().bigText(text))
            .setContentIntent(intent)
            .setAutoCancel(true)
            .build()
        NotificationManagerCompat.from(context).notify(id, notification)
    }
}
