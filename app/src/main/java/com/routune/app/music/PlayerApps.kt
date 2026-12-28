package com.routune.app.music

import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import com.routune.app.domain.model.ProviderId
import dagger.hilt.android.qualifiers.ApplicationContext
import javax.inject.Inject

/** The player apps on this phone. The manifest names both packages, or Android would hide them. */
class PlayerApps @Inject constructor(@ApplicationContext private val context: Context) {
    fun isInstalled(provider: ProviderId): Boolean {
        val name = provider.packageName ?: return false
        return try {
            context.packageManager.getPackageInfo(name, 0)
            true
        } catch (e: PackageManager.NameNotFoundException) {
            false
        }
    }

    fun openIntent(provider: ProviderId): Intent? =
        provider.packageName?.let { context.packageManager.getLaunchIntentForPackage(it) }
}
