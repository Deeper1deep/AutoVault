package com.deeper.autovault.update

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent

/** Where PackageInstaller reports how an install is going. */
class InstallStatusReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) = Updater.onInstallStatus(context, intent)
}
