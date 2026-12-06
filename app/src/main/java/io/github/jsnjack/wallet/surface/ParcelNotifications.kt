package io.github.jsnjack.wallet.surface

import android.app.Notification
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.os.Bundle
import android.text.format.DateUtils
import io.github.jsnjack.wallet.MainActivity
import io.github.jsnjack.wallet.R
import io.github.jsnjack.wallet.core.Card
import io.github.jsnjack.wallet.core.CardKind
import io.github.jsnjack.wallet.core.ParcelReminders
import io.github.jsnjack.wallet.core.Parcels
import io.github.jsnjack.wallet.store.AppSettings
import java.time.ZoneId

internal fun returnLabelAge(context: Context, age: Int): String =
    if (age == 0) context.getString(R.string.return_label_age_today)
    else context.resources.getQuantityString(R.plurals.return_label_age, age, age)

/** How long [card] has been waiting in Wallet: a return label's age, or how long a pickup has waited. */
internal fun parcelAge(context: Context, card: Card, age: Int): String = when {
    card.kind != CardKind.PARCEL_PICKUP -> returnLabelAge(context, age)
    age == 0 -> context.getString(R.string.pickup_age_today)
    else -> context.resources.getQuantityString(R.plurals.pickup_age, age, age)
}

/** Parcel reminders as one notification; reconciles the visible batch separately from the durable delivery history. */
object ParcelNotifications {
    const val ACTION_OPEN = "io.github.jsnjack.wallet.action.SHOW_DROP_OFFS"
    private const val ID = 300_000
    private const val MEMBERS = "wallet.return.cards"
    private const val DEADLINES = "wallet.return.deadlines"
    private const val DAY = "wallet.return.day"

    fun update(
        context: Context,
        manager: NotificationManager,
        cards: List<Card>,
        schedule: ParcelReminders,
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
        val deadlineKeys = cards.mapNotNull { ParcelReminders.deadlineKey(it) }.toSet()
        val preserved = posted.intersect(deadlineKeys)
        // Previous versions posted individual deadline alerts with the card id as a tag.
        active.filter { it.tag != null }.forEach { old ->
            val card = pending[old.tag]
            if (card == null || ParcelReminders.deadlineKey(card) !in preserved) manager.cancel(old.tag, ID)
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
            card != null && if (id in oldDeadlines) ParcelReminders.deadlineKey(card) in preserved else id !in muted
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
        schedule: ParcelReminders,
        day: String?,
        quiet: Boolean,
    ) {
        val single = members.singleOrNull()?.let(pending::getValue)
        val title = if (single != null) {
            val pickup = single.kind == CardKind.PARCEL_PICKUP
            val deadlineTomorrow = single.id in deadlines && single.expires?.date == schedule.today.plusDays(1)
            context.getString(
                when {
                    pickup && schedule.lastDay(single) -> R.string.notify_pickup_last_day_title
                    pickup && deadlineTomorrow -> R.string.notify_pickup_title
                    pickup -> R.string.notify_pickup_repeat_title
                    deadlineTomorrow -> R.string.notify_return_title
                    else -> R.string.notify_return_repeat_title
                },
            )
        } else {
            val pickups = members.count { pending.getValue(it).kind == CardKind.PARCEL_PICKUP }
            val plural = when (pickups) {
                0 -> R.plurals.notify_return_group_title
                members.size -> R.plurals.notify_pickup_group_title
                else -> R.plurals.notify_parcel_group_title
            }
            context.resources.getQuantityString(plural, members.size, members.size)
        }
        val body = if (single?.kind == CardKind.PARCEL_PICKUP) {
            context.getString(R.string.notify_pickup_text, pickupSummary(context, single))
        } else if (single != null) {
            context.getString(R.string.notify_return_text, returnLabelAge(context, schedule.ageDays(single)))
        } else {
            groupBody(context, members.map(pending::getValue), deadlines, schedule)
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

    // "Zalando · Primera Centrum · Pick up by Fri, 11 Dec": what to fetch, where, and by when.
    private fun pickupSummary(context: Context, card: Card): String = listOfNotNull(
        card.name,
        Parcels.pickupPoint(card.details) ?: Parcels.carrier(card.details),
        card.expires?.let { by ->
            val millis = by.date.atStartOfDay(ZoneId.systemDefault()).toInstant().toEpochMilli()
            val flags = DateUtils.FORMAT_SHOW_WEEKDAY or DateUtils.FORMAT_ABBREV_WEEKDAY or DateUtils.FORMAT_SHOW_DATE or
                DateUtils.FORMAT_ABBREV_MONTH or DateUtils.FORMAT_NO_YEAR
            context.getString(R.string.pickup_pick_up_by, DateUtils.formatDateTime(context, millis, flags))
        },
    ).joinToString(" · ")

    // The parcels' names, then what is pressing: how many to fetch and to bring, last days, deadlines tomorrow, the oldest label.
    private fun groupBody(context: Context, parcels: List<Card>, deadlines: Set<String>, schedule: ParcelReminders): String {
        val returns = parcels.filter { it.kind != CardKind.PARCEL_PICKUP }
        val pickups = parcels.size - returns.size
        val lastDays = parcels.count(schedule::lastDay)
        val dueTomorrow = deadlines.count { id -> parcels.firstOrNull { it.id == id }?.expires?.date == schedule.today.plusDays(1) }
        val oldest = returns.maxOfOrNull(schedule::ageDays)
        return listOfNotNull(
            parcels.joinToString(", ") { it.name } + ".",
            context.getString(R.string.notify_parcel_group_split, pickups, returns.size).takeIf { pickups > 0 && returns.isNotEmpty() },
            lastDays.takeIf { it > 0 }?.let { context.resources.getQuantityString(R.plurals.notify_pickup_group_last_day, it, it) },
            dueTomorrow.takeIf { it > 0 }?.let { context.getString(R.string.notify_return_group_due_tomorrow, it, "").trim() },
            oldest?.let {
                if (it == 0) context.getString(R.string.notify_return_group_today)
                else context.resources.getQuantityString(R.plurals.notify_return_group_age, it, it)
            },
        ).joinToString(" ")
    }

    private fun openDropOffs(context: Context): PendingIntent = PendingIntent.getActivity(
        context, ID, Intent(context, MainActivity::class.java).setAction(ACTION_OPEN).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK),
        PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT,
    )
}
