package com.cairn.app.telephony

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent

/** Answer / decline / end actions from the call notification. Not exported. */
class CallActionReceiver : BroadcastReceiver() {

    override fun onReceive(context: Context, intent: Intent?) {
        // Missed-call notification actions work with no live call.
        when (intent?.action) {
            ACTION_CLEAR_MISSED -> {
                MissedCallNotifier.clear(context)
                return
            }
            ACTION_CALLBACK -> {
                val number = intent.getStringExtra(EXTRA_NUMBER)
                MissedCallNotifier.clear(context)
                if (!number.isNullOrBlank()) {
                    CallActions.placeCall(context, number)
                }
                return
            }
        }
        val primary = CallManager.primary() ?: return
        when (intent?.action) {
            ACTION_ANSWER -> {
                CallManager.answer(primary.call)
                runCatching {
                    context.startActivity(
                        Intent(context, InCallActivity::class.java).addFlags(
                            Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_SINGLE_TOP
                        )
                    )
                }
            }
            ACTION_DECLINE, ACTION_END -> CallManager.declineOrEnd(primary.call)
        }
    }

    companion object {
        const val ACTION_ANSWER = "com.cairn.app.action.ANSWER_CALL"
        const val ACTION_DECLINE = "com.cairn.app.action.DECLINE_CALL"
        const val ACTION_END = "com.cairn.app.action.END_CALL"
        const val ACTION_CALLBACK = "com.cairn.app.action.CALL_BACK_MISSED"
        const val ACTION_CLEAR_MISSED = "com.cairn.app.action.CLEAR_MISSED"
        const val EXTRA_NUMBER = "extra_number"
    }
}
