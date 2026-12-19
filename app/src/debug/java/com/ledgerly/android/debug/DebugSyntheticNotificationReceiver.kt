package com.ledgerly.android.debug

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import dagger.hilt.android.AndroidEntryPoint
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import javax.inject.Inject

/**
 * Debug-only [BroadcastReceiver] allowing adb shell to trigger synthetic test notifications
 * or clean up synthetic test data without touching production UI.
 */
@AndroidEntryPoint
class DebugSyntheticNotificationReceiver : BroadcastReceiver() {

    @Inject
    lateinit var generator: DebugSyntheticNotificationGenerator

    override fun onReceive(context: Context, intent: Intent) {
        when (intent.action) {
            ACTION_SYNTHETIC_NOTIFY -> {
                val scenarioName = intent.getStringExtra(EXTRA_SCENARIO) ?: "ALL"
                val suffix = intent.getStringExtra(EXTRA_SUFFIX)
                    ?: System.currentTimeMillis().toString()
                if (scenarioName.equals("ALL", ignoreCase = true)) {
                    generator.postAllScenarios(suffix)
                } else {
                    val scenario = SyntheticScenario.entries.firstOrNull {
                        it.name.equals(scenarioName, ignoreCase = true)
                    } ?: return
                    generator.postScenario(scenario, suffix)
                }
            }

            ACTION_SYNTHETIC_CLEANUP -> {
                val pendingResult = goAsync()
                CoroutineScope(Dispatchers.IO).launch {
                    try {
                        generator.cleanupSyntheticData()
                    } finally {
                        pendingResult.finish()
                    }
                }
            }
        }
    }

    companion object {
        const val ACTION_SYNTHETIC_NOTIFY = "com.ledgerly.android.debug.SYNTHETIC_NOTIFY"
        const val ACTION_SYNTHETIC_CLEANUP = "com.ledgerly.android.debug.SYNTHETIC_CLEANUP"
        const val EXTRA_SCENARIO = "scenario"
        const val EXTRA_SUFFIX = "suffix"
    }
}
