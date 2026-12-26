package br.com.socontatos

import android.app.Notification
import android.app.Person
import android.content.Intent
import android.net.Uri
import android.os.Bundle
import android.provider.Telephony
import android.service.notification.NotificationListenerService
import android.service.notification.StatusBarNotification

class SmsNotificationBlockerService : NotificationListenerService() {

    companion object {
        private val KNOWN_SMS_PACKAGES = setOf(
            "com.google.android.apps.messaging",
            "com.samsung.android.messaging",
            "com.android.mms",
            "com.miui.mms",
            "com.motorola.messaging",
            "com.asus.message",
            "com.oneplus.mms"
        )
    }

    override fun onNotificationPosted(sbn: StatusBarNotification?) {
        val notificationSbn = sbn ?: return
        try {
            val pkg = notificationSbn.packageName ?: return
            if (pkg == packageName) return

            if (!Prefs.isSmsBlockingEnabled(this) ||
                Prefs.isTemporarilyPaused(this) ||
                !ContactsHelper.hasContactsPermission(this)
            ) {
                return
            }

            if (!isSmsAppPackage(pkg)) return

            val notification = notificationSbn.notification ?: return
            if ((notification.flags and Notification.FLAG_ONGOING_EVENT) != 0) return
            if ((notification.flags and Notification.FLAG_GROUP_SUMMARY) != 0) return

            val extras = notification.extras ?: return
            val hasMessageContent = notification.category == Notification.CATEGORY_MESSAGE ||
                extras.containsKey(Notification.EXTRA_TEXT) ||
                extras.containsKey(Notification.EXTRA_BIG_TEXT) ||
                extras.containsKey(Notification.EXTRA_MESSAGES)

            if (!hasMessageContent) return

            val title = (
                extras.getCharSequence(Notification.EXTRA_CONVERSATION_TITLE)
                    ?: extras.getCharSequence(Notification.EXTRA_TITLE)
                )?.toString()?.trim().orEmpty()

            if (title.isEmpty()) return

            if (isSenderAllowed(title, extras)) return

            // Non-contact SMS notification: cancel/dismiss immediately
            cancelNotification(notificationSbn.key)
            cleanupEmptySummaryNotifications(pkg, notificationSbn.key)
            Prefs.addBlockedLog(this, "SMS silenciado", title)
        } catch (_: Throwable) {
            // Never crash background listener on unexpected OEM notification formats
        }
    }

    private fun isSenderAllowed(title: String, extras: Bundle): Boolean {
        if (Prefs.isWhitelisted(this, title)) return true

        // 1. Check Person objects attached to the notification
        for (person in extractPeople(extras)) {
            val uri = person.uri.orEmpty()
            if (uri.startsWith("content://com.android.contacts")) {
                return true
            }
            if (uri.startsWith("tel:")) {
                val telNumber = Uri.decode(uri.removePrefix("tel:")).trim()
                if (Prefs.isWhitelisted(this, telNumber) ||
                    ContactsHelper.isNumberInContacts(this, telNumber)
                ) {
                    return true
                }
            }
            val personName = person.name?.toString()?.trim().orEmpty()
            if (personName.isNotEmpty()) {
                if (Prefs.isWhitelisted(this, personName) ||
                    ContactsHelper.isNumberInContacts(this, personName) ||
                    ContactsHelper.isNameInContacts(this, personName)
                ) {
                    return true
                }
            }
        }

        // 2. Check MessagingStyle bundle senders
        for (senderText in extractMessagingSenders(extras)) {
            if (Prefs.isWhitelisted(this, senderText) ||
                ContactsHelper.isNumberInContacts(this, senderText) ||
                ContactsHelper.isNameInContacts(this, senderText)
            ) {
                return true
            }
        }

        // 3. Check notification title (phone number or contact display name)
        if (ContactsHelper.isNumberInContacts(this, title)) return true
        if (ContactsHelper.isNameInContacts(this, title)) return true

        return false
    }

    @Suppress("DEPRECATION")
    private fun extractPeople(extras: Bundle): List<Person> {
        val result = mutableListOf<Person>()
        val list = extras.getParcelableArrayList<Person>(Notification.EXTRA_PEOPLE_LIST)
        if (list != null) {
            result.addAll(list)
        }
        val msgBundles = extras.getParcelableArray(Notification.EXTRA_MESSAGES)
        if (msgBundles != null) {
            for (item in msgBundles) {
                val bundle = item as? Bundle ?: continue
                val person = bundle.getParcelable<Person>("sender_person")
                if (person != null) result.add(person)
            }
        }
        return result
    }

    @Suppress("DEPRECATION")
    private fun extractMessagingSenders(extras: Bundle): List<String> {
        val result = mutableListOf<String>()
        val msgBundles = extras.getParcelableArray(Notification.EXTRA_MESSAGES) ?: return result
        for (item in msgBundles) {
            val bundle = item as? Bundle ?: continue
            val sender = bundle.getCharSequence("sender")?.toString()?.trim().orEmpty()
            if (sender.isNotEmpty()) result.add(sender)
        }
        return result
    }

    private fun isSmsAppPackage(pkg: String): Boolean {
        val defaultSms = try {
            Telephony.Sms.getDefaultSmsPackage(this)
        } catch (_: Throwable) {
            null
        }
        if (!defaultSms.isNullOrBlank() && pkg == defaultSms) return true
        if (KNOWN_SMS_PACKAGES.contains(pkg)) return true

        return try {
            val intent = Intent(Intent.ACTION_SENDTO, Uri.parse("smsto:"))
            val resolved = packageManager.queryIntentActivities(intent, 0)
            resolved.any { it.activityInfo?.packageName == pkg }
        } catch (_: Throwable) {
            false
        }
    }

    private fun cleanupEmptySummaryNotifications(pkg: String, cancelledKey: String) {
        try {
            val remainingForPkg = activeNotifications?.filter {
                it.packageName == pkg && it.key != cancelledKey
            }.orEmpty()

            val hasNonSummary = remainingForPkg.any {
                (it.notification.flags and Notification.FLAG_GROUP_SUMMARY) == 0 &&
                    (it.notification.flags and Notification.FLAG_ONGOING_EVENT) == 0
            }

            if (!hasNonSummary) {
                remainingForPkg
                    .filter { (it.notification.flags and Notification.FLAG_GROUP_SUMMARY) != 0 }
                    .forEach { cancelNotification(it.key) }
            }
        } catch (_: Throwable) {
            // Ignore cleanup issues
        }
    }
}
