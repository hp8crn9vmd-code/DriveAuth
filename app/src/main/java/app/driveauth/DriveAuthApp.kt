// SPDX-License-Identifier: AGPL-3.0-or-later
package app.driveauth

import android.app.Application

class DriveAuthApp : Application() {
    override fun onCreate() {
        super.onCreate()
        CrashLog.install(this)
    }
}
