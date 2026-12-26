package br.com.socontatos

import android.telecom.Call
import android.telecom.CallScreeningService

class CallBlockerService : CallScreeningService() {

    override fun onScreenCall(callDetails: Call.Details) {
        try {
            if (callDetails.callDirection != Call.Details.DIRECTION_INCOMING) {
                allowCall(callDetails)
                return
            }

            if (!Prefs.isCallBlockingEnabled(this) ||
                Prefs.isTemporarilyPaused(this) ||
                !ContactsHelper.hasContactsPermission(this)
            ) {
                allowCall(callDetails)
                return
            }

            val rawNumber = callDetails.handle?.schemeSpecificPart?.trim().orEmpty()

            if (rawNumber.isEmpty()) {
                if (Prefs.isPrivateCallBlockingEnabled(this)) {
                    blockCall(callDetails, "Número privado/oculto")
                } else {
                    allowCall(callDetails)
                }
                return
            }

            if (Prefs.isWhitelisted(this, rawNumber) ||
                ContactsHelper.isNumberInContacts(this, rawNumber)
            ) {
                allowCall(callDetails)
            } else {
                blockCall(callDetails, rawNumber)
            }
        } catch (_: Throwable) {
            allowCall(callDetails)
        }
    }

    private fun allowCall(callDetails: Call.Details) {
        val response = CallResponse.Builder()
            .setDisallowCall(false)
            .setRejectCall(false)
            .setSilenceCall(false)
            .build()
        respondToCall(callDetails, response)
    }

    private fun blockCall(callDetails: Call.Details, label: String) {
        Prefs.addBlockedLog(this, "Chamada bloqueada", label)
        val response = CallResponse.Builder()
            .setDisallowCall(true)
            .setRejectCall(true)
            .setSilenceCall(true)
            .setSkipNotification(true)
            .setSkipCallLog(false)
            .build()
        respondToCall(callDetails, response)
    }
}
