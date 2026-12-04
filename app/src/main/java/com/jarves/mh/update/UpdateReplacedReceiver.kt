package com.jarves.mh.update

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent

/** Best effort only: newer Android versions may require opening Kage from the launcher. */
class UpdateReplacedReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) {
        if (intent.action == Intent.ACTION_MY_PACKAGE_REPLACED) UpdateCoordinator.replaced(context)
    }
}
