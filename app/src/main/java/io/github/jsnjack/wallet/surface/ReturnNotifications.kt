package io.github.jsnjack.wallet.surface

import android.app.Notification
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.os.Bundle
import io.github.jsnjack.wallet.MainActivity
import io.github.jsnjack.wallet.R
import io.github.jsnjack.wallet.core.Card
import io.github.jsnjack.wallet.core.ReturnReminders
import io.github.jsnjack.wallet.store.AppSettings

internal fun returnLabelAge(context: Context, age: Int): String =
    if (age == 0) context.getString(R.string.return_label_age_today)
    else context.resources.getQuantityString(R.plurals.return_label_age, age, age)

/** Reconciles the visible batch separately from the durable delivery history. */
object ReturnNotifications {
    const val ACTION_OPEN = "io.github.jsnjack.wallet.action.SHOW_DROP_OFFS"
    private const val ID = 300_000
    private const val MEMBERS = "wallet.return.cards"
    private const val DEADLINES = "wallet.return.deadlines"
    private const val DAY = "wallet.return.day"

    fun update(
        context: Context,
        manager: NotificationManager,
        cards: List<Card>,
        schedule: ReturnReminders,
        settings: AppSettings,
        enabled: Boolean,
    ) {
        val active = manager.activeNotifications.filter { it.id == ID }
        if (!enabled) {
            active.forEach { manager.cancel(it.tag, ID) }
            return
        }

        val pending = cards.filter(schedule::isPending).associateBy { it.id }
        val posted = settings.postedReturnReminders
        val deadlineKeys = cards.mapNotNull { ReturnReminders.deadlineKey(it) }.toSet()
        val preserved = posted.intersect(deadlineKeys)
        // Previous versions posted individual deadline alerts with the card id as a tag.
        active.filter { it.tag != null }.forEach { old ->
            val card = pending[old.tag]
            if (card == null || ReturnReminders.deadlineKey(card) !in preserved) manager.cancel(old.tag, ID)
        }

        val muted = settings.mutedReturnReminders.value
        val slots = settings.returnReminderSlots
        val due = pending.values.mapNotNull { card ->
            schedule.due(card, card.id in muted, slots[card.id] ?: 0, preserved)?.let { card.id to it }
        }.toMap()
        val old = active.firstOrNull { it.tag == null }?.notification?.extras
        val oldMembers = old?.getStringArray(MEMBERS).orEmpty().toSet()
        val oldDeadlines = old?.getStringArray(DEADLINES).orEmpty().toSet()
        val retained = oldMembers.filterTo(mutableSetOf()) { id ->
            val card = pending[id]
            card != null && if (id in oldDeadlines) ReturnReminders.deadlineKey(card) in preserved else id !in muted
        }
        if (due.isEmpty()) {
            if (retained != oldMembers) {
                if (retained.isEmpty()) manager.cancel(ID)
                else post(context, manager, pending, retained, oldDeadlines.intersect(retained), schedule, old?.getString(DAY), quiet = true)
            }
            if (preserved != posted) settings.postedReturnReminders = preserved
            return
        }

        val today = schedule.today.toString()
        val members = if (old?.getString(DAY) == today) retained + due.keys else due.keys
        val deadlines = if (old?.getString(DAY) == today) oldDeadlines.intersect(retained).toMutableSet() else mutableSetOf()
        deadlines.addAll(due.filterValues { it.deadlineKey != null }.keys)
        post(context, manager, pending, members, deadlines, schedule, today, quiet = false)
        settings.postedReturnReminders = preserved + due.values.mapNotNull { it.deadlineKey }
        settings.recordReturnReminderSlots(due.mapNotNull { (id, event) -> event.repeatAge?.let { id to it } }.toMap())
    }

    private fun post(
        context: Context,
        manager: NotificationManager,
        pending: Map<String, Card>,
        members: Set<String>,
        deadlines: Set<String>,
        schedule: ReturnReminders,
        day: String?,
        quiet: Boolean,
    ) {
        val single = members.singleOrNull()?.let(pending::getValue)
        val title = if (single != null) {
            val deadlineTomorrow = single.id in deadlines && single.expires?.date == schedule.today.plusDays(1)
            context.getString(if (deadlineTomorrow) R.string.notify_return_title else R.string.notify_return_repeat_title)
        } else {
            context.resources.getQuantityString(R.plurals.notify_return_group_title, members.size, members.size)
        }
        val body = if (single != null) {
            context.getString(R.string.notify_return_text, returnLabelAge(context, schedule.ageDays(single)))
        } else {
            val oldest = members.maxOf { schedule.ageDays(pending.getValue(it)) }
            val ageText = if (oldest == 0) context.getString(R.string.notify_return_group_today)
            else context.resources.getQuantityString(R.plurals.notify_return_group_age, oldest, oldest)
            val dueTomorrow = deadlines.count { pending[it]?.expires?.date == schedule.today.plusDays(1) }
            if (dueTomorrow == 0) ageText
            else context.getString(R.string.notify_return_group_due_tomorrow, dueTomorrow, ageText)
        }
        val extras = Bundle().apply {
            putStringArray(MEMBERS, members.toTypedArray())
            putStringArray(DEADLINES, deadlines.toTypedArray())
            putString(DAY, day)
        }
        val alert = Notification.Builder(context, Notifier.CHANNEL_REMINDERS)
            .setSmallIcon(R.drawable.ic_notification)
            .setContentTitle(title)
            .setContentText(body)
            .setStyle(Notification.BigTextStyle().bigText(body))
            .setContentIntent(single?.let { Notifier.openCard(context, it.id) } ?: openDropOffs(context))
            .setAutoCancel(true)
            .setOnlyAlertOnce(quiet)
            .setCategory(Notification.CATEGORY_REMINDER)
            .addExtras(extras)
            .build()
        manager.notify(ID, alert)
    }

    private fun openDropOffs(context: Context): PendingIntent = PendingIntent.getActivity(
        context, ID, Intent(context, MainActivity::class.java).setAction(ACTION_OPEN).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK),
        PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT,
    )
}
