package com.routune.app.music

import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.os.Build
import android.provider.Settings
import android.service.notification.NotificationListenerService
import androidx.core.app.NotificationManagerCompat
import dagger.hilt.android.AndroidEntryPoint
import dagger.hilt.android.qualifiers.ApplicationContext
import javax.inject.Inject
import javax.inject.Singleton
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow

/**
 * Exists only because Android lets an enabled notification listener see which players are active.
 * It overrides no callback that delivers a notification: Routune never reads them.
 */
@AndroidEntryPoint
class SessionAccessService : NotificationListenerService() {
    @Inject lateinit var access: MusicAccess

    override fun onListenerConnected() = access.refresh()

    override fun onListenerDisconnected() {
        access.refresh()
        if (access.granted.value) requestRebind(ComponentName(this, SessionAccessService::class.java))
    }
}

/** Whether the user has turned on notification access. */
interface MusicPermission {
    val granted: StateFlow<Boolean>

    /** Android doesn't announce the change, so ask again whenever the app comes back to the front. */
    fun refresh()
}

@Singleton
class MusicAccess @Inject constructor(@ApplicationContext private val context: Context) : MusicPermission {
    private val state = MutableStateFlow(read())
    override val granted: StateFlow<Boolean> = state.asStateFlow()

    override fun refresh() {
        state.value = read()
    }

    fun settingsIntent(): Intent {
        val component = ComponentName(context, SessionAccessService::class.java)
        val direct = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
            Intent(Settings.ACTION_NOTIFICATION_LISTENER_DETAIL_SETTINGS)
                .putExtra(Settings.EXTRA_NOTIFICATION_LISTENER_COMPONENT_NAME, component.flattenToString())
                .takeIf { it.resolveActivity(context.packageManager) != null }
        } else {
            null
        }
        return direct ?: Intent(Settings.ACTION_NOTIFICATION_LISTENER_SETTINGS)
    }

    private fun read() = context.packageName in NotificationManagerCompat.getEnabledListenerPackages(context)
}
