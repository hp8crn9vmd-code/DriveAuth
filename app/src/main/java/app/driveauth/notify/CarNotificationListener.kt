// SPDX-License-Identifier: AGPL-3.0-or-later
package app.driveauth.notify

import android.content.ComponentName
import android.content.Context
import android.provider.Settings
import android.service.notification.NotificationListenerService

/**
 * Notification access. For now it only lets the car launcher read what is playing (media sessions);
 * the notification shade on the car screen comes with milestone 5.
 */
class CarNotificationListener : NotificationListenerService() {
    companion object {
        fun component(context: Context) = ComponentName(context, CarNotificationListener::class.java)

        fun allowed(context: Context): Boolean {
            val enabled = Settings.Secure.getString(context.contentResolver, "enabled_notification_listeners") ?: return false
            val me = component(context)
            return enabled.split(':').any { ComponentName.unflattenFromString(it) == me }
        }
    }
}
