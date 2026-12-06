package com.quantumslate.dashboard.data.media

import android.service.notification.NotificationListenerService
import dagger.hilt.android.AndroidEntryPoint
import javax.inject.Inject

/**
 * Exists so the user can grant QuantumSlate "Notification access".
 *
 * Android only lets an app list other apps' media sessions if it holds an enabled notification
 * listener; there is no narrower permission. This service reads no notifications and stores
 * nothing — it only tells [NowPlayingRepository] when access is granted or withdrawn, so the
 * dashboard updates the moment the user flips the switch.
 */
@AndroidEntryPoint
class MediaNotificationListener : NotificationListenerService() {

    @Inject lateinit var nowPlayingRepository: NowPlayingRepository

    override fun onListenerConnected() {
        super.onListenerConnected()
        nowPlayingRepository.refresh()
    }

    override fun onListenerDisconnected() {
        super.onListenerDisconnected()
        nowPlayingRepository.refresh()
    }
}
