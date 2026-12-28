package br.com.socontatos

import android.Manifest
import android.content.Context
import android.content.pm.PackageManager
import android.net.Uri
import android.provider.ContactsContract
import androidx.core.content.ContextCompat

object ContactsHelper {

    private val CARRIER_CODES = setOf("012", "014", "015", "021", "031", "041", "043")

    fun hasContactsPermission(context: Context): Boolean {
        return ContextCompat.checkSelfPermission(
            context,
            Manifest.permission.READ_CONTACTS
        ) == PackageManager.PERMISSION_GRANTED
    }

    /**
     * Normalizes Brazilian phone numbers into (dddOrNull, localDigits) so numbers saved
     * with or without +55, trunk 0, or carrier codes (015, 021, etc.) match reliably.
     */
    fun normalizeBrPhone(raw: String): Pair<String?, String>? {
        var digits = raw.filter { it.isDigit() }
        if (digits.length < 8) return null

        if ((digits.length == 13 || digits.length == 14) && CARRIER_CODES.contains(digits.take(3))) {
            digits = digits.substring(3)
        }
        if ((digits.length == 12 || digits.length == 13) && digits.startsWith("55")) {
            digits = digits.substring(2)
        }
        if ((digits.length == 11 || digits.length == 12) && digits.startsWith("0")) {
            digits = digits.substring(1)
        }

        return when (digits.length) {
            10, 11 -> Pair(digits.substring(0, 2), digits.substring(2))
            8, 9 -> Pair(null, digits)
            else -> Pair(null, digits.takeLast(9))
        }
    }

    fun numbersMatch(a: String, b: String): Boolean {
        val digitsA = a.filter { it.isDigit() }
        val digitsB = b.filter { it.isDigit() }
        if (digitsA.isEmpty() || digitsB.isEmpty()) return false

        // Short codes (3 to 7 digits, like 28594 or 4004) must match exact digit length!
        // Never allow a 5-digit SMS shortcode to suffix-match an 11-digit contact phone number.
        if (digitsA.length < 8 || digitsB.length < 8) {
            return digitsA == digitsB && digitsA.length >= 3
        }

        val normA = normalizeBrPhone(a) ?: return false
        val normB = normalizeBrPhone(b) ?: return false

        val dddA = normA.first
        val dddB = normB.first
        val localA = normA.second
        val localB = normB.second

        if (dddA != null && dddB != null && dddA != dddB) {
            return false
        }

        if (localA.length == localB.length) {
            return localA == localB
        }

        // Handle legacy 8-digit mobile numbers saved before Brazil's 9th digit addition
        val nineDigit = if (localA.length == 9) localA else if (localB.length == 9) localB else return false
        val eightDigit = if (localA.length == 8) localA else if (localB.length == 8) localB else return false

        val firstOfEight = eightDigit.firstOrNull() ?: return false
        val isMobileRange = firstOfEight in '6'..'9'
        return isMobileRange && nineDigit.startsWith("9") && nineDigit.substring(1) == eightDigit
    }

    fun isNumberInContacts(context: Context, rawNumber: String?): Boolean {
        val target = rawNumber?.trim().orEmpty()
        if (target.isEmpty()) return false

        val digits = target.filter { it.isDigit() }
        if (digits.length < 3) return false

        // Safety fallback: never block calls/SMS if Contacts permission hasn't been granted yet
        if (!hasContactsPermission(context)) return true

        // Only use PhoneLookup for full phone numbers (>= 8 digits), AND always verify with numbersMatch
        // because Android's PhoneLookup suffix index returns false positives for 4-6 digit SMS shortcodes!
        if (digits.length >= 8) {
            if (queryPhoneLookupVerified(context, target)) return true
            if (digits != target && queryPhoneLookupVerified(context, digits)) return true
        }

        // Direct Phone table check (handles both exact shortcodes saved by user and normalized BR numbers)
        return try {
            val projection = arrayOf(ContactsContract.CommonDataKinds.Phone.NUMBER)
            context.contentResolver.query(
                ContactsContract.CommonDataKinds.Phone.CONTENT_URI,
                projection,
                null,
                null,
                null
            )?.use { cursor ->
                val idx = cursor.getColumnIndex(ContactsContract.CommonDataKinds.Phone.NUMBER)
                while (cursor.moveToNext()) {
                    val saved = if (idx >= 0) cursor.getString(idx) else null
                    if (!saved.isNullOrBlank() && numbersMatch(target, saved)) {
                        return true
                    }
                }
                false
            } ?: false
        } catch (_: Throwable) {
            false
        }
    }

    private fun queryPhoneLookupVerified(context: Context, number: String): Boolean {
        return try {
            val uri = Uri.withAppendedPath(
                ContactsContract.PhoneLookup.CONTENT_FILTER_URI,
                Uri.encode(number)
            )
            context.contentResolver.query(
                uri,
                arrayOf(ContactsContract.PhoneLookup.NUMBER),
                null,
                null,
                null
            )?.use { cursor ->
                val idx = cursor.getColumnIndex(ContactsContract.PhoneLookup.NUMBER)
                while (cursor.moveToNext()) {
                    val stored = if (idx >= 0) cursor.getString(idx) else null
                    if (!stored.isNullOrBlank() && numbersMatch(number, stored)) {
                        return true
                    }
                }
                false
            } ?: false
        } catch (_: Throwable) {
            false
        }
    }

    fun isValidSavedContactUri(context: Context, uriString: String?): Boolean {
        val raw = uriString?.trim().orEmpty()
        if (!raw.startsWith("content://com.android.contacts")) return false
        // Ignore the device owner's self-profile URI ("Eu" in MessagingStyle)
        if (raw.contains("/profile")) return false

        if (!hasContactsPermission(context)) return true

        return try {
            val uri = Uri.parse(raw)
            context.contentResolver.query(
                uri,
                arrayOf(ContactsContract.Contacts._ID),
                null,
                null,
                null
            )?.use { cursor ->
                cursor.moveToFirst()
            } ?: false
        } catch (_: Throwable) {
            false
        }
    }

    fun isNameInContacts(context: Context, displayName: String?): Boolean {
        val cleanName = displayName?.trim().orEmpty()
        if (cleanName.isEmpty()) return false

        if (!hasContactsPermission(context)) return true

        return try {
            val projection = arrayOf(ContactsContract.Contacts.DISPLAY_NAME_PRIMARY)
            val selection = "LOWER(${ContactsContract.Contacts.DISPLAY_NAME_PRIMARY}) = LOWER(?)"
            val args = arrayOf(cleanName)
            context.contentResolver.query(
                ContactsContract.Contacts.CONTENT_URI,
                projection,
                selection,
                args,
                null
            )?.use { cursor ->
                cursor.moveToFirst()
            } ?: false
        } catch (_: Throwable) {
            false
        }
    }
}
