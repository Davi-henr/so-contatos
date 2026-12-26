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
        return localA.takeLast(8) == localB.takeLast(8)
    }

    fun isNumberInContacts(context: Context, rawNumber: String?): Boolean {
        val target = rawNumber?.trim().orEmpty()
        if (target.isEmpty()) return false

        val digits = target.filter { it.isDigit() }
        if (digits.length < 3) return false

        // Safety fallback: never block calls/SMS if Contacts permission hasn't been granted yet
        if (!hasContactsPermission(context)) return true

        if (queryPhoneLookup(context, target)) return true
        if (digits != target && queryPhoneLookup(context, digits)) return true

        if (digits.length >= 8) {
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

        return false
    }

    private fun queryPhoneLookup(context: Context, number: String): Boolean {
        return try {
            val uri = Uri.withAppendedPath(
                ContactsContract.PhoneLookup.CONTENT_FILTER_URI,
                Uri.encode(number)
            )
            context.contentResolver.query(
                uri,
                arrayOf(ContactsContract.PhoneLookup._ID),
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
