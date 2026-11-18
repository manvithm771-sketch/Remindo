package com.pixel.callreminderprototype

import android.net.Uri
import android.os.Bundle
import android.telecom.Connection
import android.telecom.ConnectionRequest
import android.telecom.ConnectionService
import android.telecom.DisconnectCause
import android.telecom.PhoneAccount
import android.telecom.TelecomManager
import android.telecom.PhoneAccountHandle
import android.util.Log

class ReminderConnectionService : ConnectionService() {
    companion object {
        const val EXTRA_REMINDER_TITLE = "extra_reminder_title"
        private const val TAG = "ReminderTelecomTest"
    }

    override fun onCreateIncomingConnection(
        connectionManagerPhoneAccount: PhoneAccountHandle,
        request: ConnectionRequest
    ): Connection {
        val title = request.extras?.getString(EXTRA_REMINDER_TITLE) ?: "Reminder"
        Log.i(TAG, "Telecom requested incoming connection: $title")

        return object : Connection() {
            init {
                setAddress(
                    Uri.fromParts(PhoneAccount.SCHEME_TEL, "0000000000", null),
                    TelecomManager.PRESENTATION_ALLOWED
                )
                setCallerDisplayName(title, TelecomManager.PRESENTATION_ALLOWED)
                setRinging()
            }

            override fun onAnswer() {
                Log.i(TAG, "User answered reminder call")
                setActive()
            }

            override fun onReject() {
                Log.i(TAG, "User declined reminder call")
                setDisconnected(DisconnectCause(DisconnectCause.REJECTED))
                destroy()
            }

            override fun onDisconnect() {
                Log.i(TAG, "Reminder call disconnected")
                setDisconnected(DisconnectCause(DisconnectCause.LOCAL))
                destroy()
            }
        }
    }

    override fun onCreateIncomingConnectionFailed(
        connectionManagerPhoneAccount: PhoneAccountHandle,
        request: ConnectionRequest
    ) {
        Log.e(TAG, "Android Telecom rejected the incoming-call request")
        super.onCreateIncomingConnectionFailed(connectionManagerPhoneAccount, request)
    }
}
