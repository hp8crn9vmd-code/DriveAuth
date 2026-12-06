// SPDX-License-Identifier: AGPL-3.0-or-later
package app.driveauth.car

import android.app.Activity
import android.app.ActivityOptions
import android.content.Intent
import android.content.pm.ResolveInfo
import android.graphics.Color
import android.graphics.drawable.Drawable
import android.os.Bundle
import android.text.TextUtils
import android.view.Gravity
import android.view.View
import android.view.ViewGroup
import android.widget.BaseAdapter
import android.widget.GridView
import android.widget.ImageView
import android.widget.LinearLayout
import android.widget.TextView
import app.driveauth.Status
import java.text.DateFormat
import java.util.Date

/**
 * Home of the car desktop: a clock and every launchable app on the phone. Apps open on the same car display.
 * First version; the full launcher (dock, split windows, widgets) is milestone 4.
 */
class CarLauncherActivity : Activity() {
    private class App(val label: CharSequence, val icon: Drawable, val intent: Intent)

    private lateinit var clock: TextView
    private val tick = object : Runnable {
        override fun run() {
            clock.text = DateFormat.getTimeInstance(DateFormat.SHORT).format(Date())
            clock.postDelayed(this, 1000)
        }
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        val metrics = resources.displayMetrics
        val pad = (metrics.heightPixels / 30).coerceAtLeast(12)
        clock = TextView(this).apply {
            setTextColor(Color.WHITE)
            textSize = 32f
            setPadding(pad, pad / 2, pad, pad / 2)
        }
        val apps = loadApps()
        val cell = (metrics.heightPixels / 4).coerceIn(96, 320)
        val grid = GridView(this).apply {
            numColumns = GridView.AUTO_FIT
            columnWidth = cell
            stretchMode = GridView.STRETCH_SPACING_UNIFORM
            verticalSpacing = pad / 2
            setPadding(pad, 0, pad, pad)
            adapter = object : BaseAdapter() {
                override fun getCount() = apps.size
                override fun getItem(position: Int) = apps[position]
                override fun getItemId(position: Int) = position.toLong()
                override fun getView(position: Int, convertView: View?, parent: ViewGroup?): View {
                    val app = apps[position]
                    val icon = ImageView(this@CarLauncherActivity).apply { setImageDrawable(app.icon) }
                    val label = TextView(this@CarLauncherActivity).apply {
                        text = app.label
                        setTextColor(Color.WHITE)
                        textSize = 14f
                        gravity = Gravity.CENTER
                        maxLines = 1
                        ellipsize = TextUtils.TruncateAt.END
                    }
                    return LinearLayout(this@CarLauncherActivity).apply {
                        orientation = LinearLayout.VERTICAL
                        gravity = Gravity.CENTER
                        isFocusable = false
                        addView(icon, LinearLayout.LayoutParams(cell * 6 / 10, cell * 6 / 10))
                        addView(label)
                    }
                }
            }
            setOnItemClickListener { _, _, position, _ -> open(apps[position]) }
        }
        setContentView(LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setBackgroundColor(Color.rgb(12, 18, 28))
            addView(clock)
            addView(grid, LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, 0, 1f))
        })
    }

    override fun onStart() {
        super.onStart()
        tick.run()
    }

    override fun onStop() {
        clock.removeCallbacks(tick)
        super.onStop()
    }

    @Deprecated("Home stays on the car display")
    override fun onBackPressed() = Unit

    private fun loadApps(): List<App> {
        val pm = packageManager
        val query = Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_LAUNCHER)
        return pm.queryIntentActivities(query, 0)
            .filter { it.activityInfo.packageName != packageName }
            .map { r: ResolveInfo ->
                App(
                    r.loadLabel(pm), r.loadIcon(pm),
                    Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_LAUNCHER)
                        .setClassName(r.activityInfo.packageName, r.activityInfo.name),
                )
            }
            .sortedBy { it.label.toString().lowercase() }
    }

    private fun open(app: App) {
        val id = display?.displayId ?: return
        val options = ActivityOptions.makeBasic().setLaunchDisplayId(id)
        try {
            startActivity(app.intent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK), options.toBundle())
        } catch (e: Exception) {
            Status.log("Could not open ${app.label}: ${e.message}")
        }
    }
}
