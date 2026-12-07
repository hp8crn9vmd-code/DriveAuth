// SPDX-License-Identifier: AGPL-3.0-or-later
package app.driveauth.car

import android.content.ComponentName
import android.content.Context
import app.driveauth.car.LauncherLayout.DockEdge
import app.driveauth.car.LauncherLayout.RightPane

/** Car launcher settings, kept on the phone. */
class LauncherPrefs(context: Context) {
    private val p = context.getSharedPreferences("launcher", Context.MODE_PRIVATE)

    var dockEdge: DockEdge
        get() = DockEdge.parse(p.getString("dock_edge", null))
        set(v) = p.edit().putString("dock_edge", v.key).apply()

    var split: Float
        get() = LauncherLayout.clampSplit(p.getFloat("split", LauncherLayout.DEFAULT_SPLIT))
        set(v) = p.edit().putFloat("split", LauncherLayout.clampSplit(v)).apply()

    var rightPane: RightPane
        get() = RightPane.parse(p.getString("right_pane", null))
        set(v) = p.edit().putString("right_pane", v.key).apply()

    /** The app of window 1 or 2. */
    fun window(slot: Int): ComponentName? = p.getString("window$slot", null)?.let(ComponentName::unflattenFromString)

    fun setWindow(slot: Int, app: ComponentName?) = p.edit().putString("window$slot", app?.flattenToString()).apply()
}
