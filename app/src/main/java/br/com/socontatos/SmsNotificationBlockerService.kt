package br.com.socontatos

import android.app.Notification
import android.app.Person
import android.net.Uri
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.provider.Telephony
import android.service.notification.NotificationListenerService
import android.service.notification.StatusBarNotification

class SmsNotificationBlockerService : NotificationListenerService() {

    companion object {
        private val NEVER_BLOCK_PACKAGES = setOf(
            "com.whatsapp",
            "com.whatsapp.w4b",
            "org.telegram.messenger",
            "org.telegram.messenger.web",
            "com.instagram.android",
            "com.facebook.orca",
            "com.facebook.katana",
            "org.thoughtcrime.securesms",
            "com.discord",
            "com.Slack"
        )

        private val KNOWN_SMS_PACKAGES = setOf(
            "com.google.android.apps.messaging",
            "com.samsung.android.messaging",
            "com.android.mms",
            "com.miui.mms",
            "com.motorola.messaging",
            "com.asus.message",
            "com.oneplus.mms",
            "com.sonyericsson.conversations",
            "com.lge.message"
        )

        private val SELF_NAMES = setOf("eu", "me", "você", "voce", "you")

        private val IGNORED_CATEGORIES = setOf(
            Notification.CATEGORY_SERVICE,
            Notification.CATEGORY_PROGRESS,
            Notification.CATEGORY_SYSTEM,
            Notification.CATEGORY_STATUS
        )
    }

    private val mainHandler = Handler(Looper.getMainLooper())
    private val sweepRunnable = Runnable { sweepActiveSmsNotifications() }

    override fun onListenerConnected() {
        super.onListenerConnected()
        scheduleSweep(150L)
    }

    override fun onNotificationPosted(sbn: StatusBarNotification?) {
        val notificationSbn = sbn ?: return
        handleStatusBarNotification(notificationSbn, scheduleFollowUp = true)
    }

    private fun handleStatusBarNotification(
        notificationSbn: StatusBarNotification,
        scheduleFollowUp: Boolean
    ) {
        try {
            val pkg = notificationSbn.packageName ?: return
            if (pkg == packageName) return
            if (!isSmsAppPackage(pkg)) return

            if (!Prefs.isSmsBlockingEnabled(this) ||
                Prefs.isTemporarilyPaused(this) ||
                !ContactsHelper.hasContactsPermission(this)
            ) {
                return
            }

            val notification = notificationSbn.notification ?: return
            if ((notification.flags and Notification.FLAG_ONGOING_EVENT) != 0) return

            if ((notification.flags and Notification.FLAG_GROUP_SUMMARY) != 0) {
                cleanupEmptySummaryNotifications(pkg, "")
                if (scheduleFollowUp) scheduleSweep(200L)
                return
            }

            val category = notification.category.orEmpty()
            if (IGNORED_CATEGORIES.contains(category)) return

            val extras = notification.extras ?: return
            val hasMessageContent = category == Notification.CATEGORY_MESSAGE ||
                extras.containsKey(Notification.EXTRA_MESSAGES) ||
                extras.containsKey(Notification.EXTRA_TEXT) ||
                extras.containsKey(Notification.EXTRA_BIG_TEXT)

            if (!hasMessageContent) return

            val title = extractPrimarySenderLabel(notification, extras)
            if (isSenderAllowed(title, extras)) return

            // Non-contact SMS notification: cancel/dismiss immediately
            cancelNotification(notificationSbn.key)
            cleanupEmptySummaryNotifications(pkg, notificationSbn.key)
            Prefs.addBlockedLog(this, "SMS silenciado", title.ifEmpty { "Número desconhecido" })

            if (scheduleFollowUp) {
                scheduleSweep(200L)
            }
        } catch (_: Throwable) {
            // Never crash background listener on unexpected OEM notification formats
        }
    }

    private fun scheduleSweep(delayMs: Long) {
        mainHandler.removeCallbacks(sweepRunnable)
        mainHandler.postDelayed(sweepRunnable, delayMs)
    }

    private fun sweepActiveSmsNotifications() {
        try {
            if (!Prefs.isSmsBlockingEnabled(this) ||
                Prefs.isTemporarilyPaused(this) ||
                !ContactsHelper.hasContactsPermission(this)
            ) {
                return
            }

            val list = activeNotifications ?: return
            val smsPackages = mutableSetOf<String>()

            for (item in list) {
                val pkg = item.packageName ?: continue
                if (!isSmsAppPackage(pkg)) continue
                smsPackages.add(pkg)
                val flags = item.notification?.flags ?: 0
                if ((flags and Notification.FLAG_GROUP_SUMMARY) == 0) {
                    handleStatusBarNotification(item, scheduleFollowUp = false)
                }
            }

            for (pkg in smsPackages) {
                cleanupEmptySummaryNotifications(pkg, "")
            }
        } catch (_: Throwable) {
            // Ignore sweep errors
        }
    }

    @Suppress("DEPRECATION")
    private fun extractPrimarySenderLabel(notification: Notification, extras: Bundle): String {
        val msgBundles = extras.getParcelableArray(Notification.EXTRA_MESSAGES)
        if (!msgBundles.isNullOrEmpty()) {
            val latestBundle = msgBundles.lastOrNull() as? Bundle
            if (latestBundle != null) {
                val person = latestBundle.getParcelable<Person>("sender_person")
                val pName = person?.name?.toString()?.trim().orEmpty()
                if (pName.isNotEmpty() && !isSelfLabel(pName)) return pName

                val senderText = latestBundle.getCharSequence("sender")?.toString()?.trim().orEmpty()
                if (senderText.isNotEmpty() && !isSelfLabel(senderText)) return senderText
            }
        }

        val convTitle = extras.getCharSequence(Notification.EXTRA_CONVERSATION_TITLE)?.toString()?.trim().orEmpty()
        if (convTitle.isNotEmpty()) return convTitle

        val stdTitle = extras.getCharSequence(Notification.EXTRA_TITLE)?.toString()?.trim().orEmpty()
        if (stdTitle.isNotEmpty()) return stdTitle

        val ticker = notification.tickerText?.toString()?.trim().orEmpty()
        if (ticker.contains(":")) {
            return ticker.substringBefore(":").trim()
        }
        return ""
    }

    private fun isSelfLabel(label: String): Boolean {
        return SELF_NAMES.contains(label.trim().lowercase())
    }

    @Suppress("DEPRECATION")
    private fun isSenderAllowed(title: String, extras: Bundle): Boolean {
        if (title.isNotEmpty() && Prefs.isWhitelisted(this, title)) return true

        val selfPerson = extras.getParcelable<Person>(Notification.EXTRA_MESSAGING_PERSON)

        // 1. Check Person objects attached to the latest incoming message & notification
        for (person in extractIncomingPeople(extras, selfPerson)) {
            val uri = person.uri.orEmpty()
            if (uri.startsWith("content://com.android.contacts")) {
                if (ContactsHelper.isValidSavedContactUri(this, uri)) {
                    return true
                }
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
            if (personName.isNotEmpty() && !isSelfLabel(personName)) {
                if (Prefs.isWhitelisted(this, personName) ||
                    ContactsHelper.isNumberInContacts(this, personName) ||
                    ContactsHelper.isNameInContacts(this, personName)
                ) {
                    return true
                }
            }
        }

        // 2. Check latest MessagingStyle sender text
        val latestSender = extractLatestMessagingSenderText(extras)
        if (latestSender.isNotEmpty() && !isSelfLabel(latestSender)) {
            if (Prefs.isWhitelisted(this, latestSender) ||
                ContactsHelper.isNumberInContacts(this, latestSender) ||
                ContactsHelper.isNameInContacts(this, latestSender)
            ) {
                return true
            }
        }

        // 3. Check notification title (phone number or contact display name)
        if (title.isNotEmpty() && !isSelfLabel(title)) {
            if (ContactsHelper.isNumberInContacts(this, title)) return true
            if (ContactsHelper.isNameInContacts(this, title)) return true
        }

        return false
    }

    @Suppress("DEPRECATION")
    private fun extractIncomingPeople(extras: Bundle, selfPerson: Person?): List<Person> {
        val result = mutableListOf<Person>()

        // Only inspect the LATEST message in EXTRA_MESSAGES so an earlier user reply ("SAIR")
        // in the same thread doesn't whitelist a spam shortcode thread
        val msgBundles = extras.getParcelableArray(Notification.EXTRA_MESSAGES)
        if (!msgBundles.isNullOrEmpty()) {
            val latestBundle = msgBundles.lastOrNull() as? Bundle
            val person = latestBundle?.getParcelable<Person>("sender_person")
            if (person != null && !isSameAsSelf(person, selfPerson)) {
                result.add(person)
            }
        }

        val list = extras.getParcelableArrayList<Person>(Notification.EXTRA_PEOPLE_LIST)
        if (list != null) {
            for (person in list) {
                if (!isSameAsSelf(person, selfPerson)) {
                    result.add(person)
                }
            }
        }
        return result
    }

    private fun isSameAsSelf(person: Person, selfPerson: Person?): Boolean {
        val uri = person.uri.orEmpty()
        if (uri.contains("/profile")) return true

        val pName = person.name?.toString()?.trim().orEmpty()
        if (pName.isNotEmpty() && isSelfLabel(pName)) return true

        if (selfPerson != null) {
            val selfUri = selfPerson.uri.orEmpty()
            if (selfUri.isNotEmpty() && selfUri == uri) return true
            val selfName = selfPerson.name?.toString()?.trim().orEmpty()
            if (selfName.isNotEmpty() && selfName.equals(pName, ignoreCase = true)) return true
            val selfKey = selfPerson.key.orEmpty()
            if (selfKey.isNotEmpty() && selfKey == person.key.orEmpty()) return true
        }
        return false
    }

    @Suppress("DEPRECATION")
    private fun extractLatestMessagingSenderText(extras: Bundle): String {
        val msgBundles = extras.getParcelableArray(Notification.EXTRA_MESSAGES) ?: return ""
        val latestBundle = msgBundles.lastOrNull() as? Bundle ?: return ""
        return latestBundle.getCharSequence("sender")?.toString()?.trim().orEmpty()
    }

    private fun isSmsAppPackage(pkg: String): Boolean {
        if (NEVER_BLOCK_PACKAGES.contains(pkg)) return false

        val defaultSms = try {
            Telephony.Sms.getDefaultSmsPackage(this)
        } catch (_: Throwable) {
            null
        }
        if (!defaultSms.isNullOrBlank() && pkg == defaultSms) return true
        return KNOWN_SMS_PACKAGES.contains(pkg)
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
