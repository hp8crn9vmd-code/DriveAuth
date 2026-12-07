// SPDX-License-Identifier: AGPL-3.0-or-later
package app.driveauth.car

import android.annotation.SuppressLint
import android.app.Activity
import android.app.ActivityOptions
import android.content.ComponentName
import android.content.Intent
import android.content.pm.ApplicationInfo
import android.graphics.Color
import android.graphics.drawable.Drawable
import android.os.Bundle
import android.view.Gravity
import android.view.MotionEvent
import android.view.View
import android.view.ViewGroup
import android.widget.BaseAdapter
import android.widget.FrameLayout
import android.widget.GridView
import android.widget.ImageView
import android.widget.LinearLayout
import android.widget.TextView
import app.driveauth.R
import app.driveauth.Status
import app.driveauth.car.LauncherLayout.DockEdge
import app.driveauth.car.LauncherLayout.RightPane
import java.text.DateFormat
import java.util.Date

/**
 * The car launcher on the car desktop: a dock, a status strip and a home screen with two app windows (or one
 * window and the music widget), plus an all-apps page. Apps in windows run on their own displays.
 */
class CarLauncherActivity : Activity() {
    private class App(val label: CharSequence, val icon: Drawable, val component: ComponentName, val category: Int)

    private enum class Filter(val label: String, val categories: Set<Int>?) {
        ALL("All", null),
        NAVIGATION("Navigation", setOf(ApplicationInfo.CATEGORY_MAPS)),
        MUSIC("Music", setOf(ApplicationInfo.CATEGORY_AUDIO, ApplicationInfo.CATEGORY_VIDEO)),
        COMMUNICATION("Communication", setOf(ApplicationInfo.CATEGORY_SOCIAL, ApplicationInfo.CATEGORY_NEWS)),
    }

    private lateinit var prefs: LauncherPrefs
    private var apps: List<App> = emptyList()
    private var filter = Filter.ALL
    /** 0 when the all-apps page opens apps full screen, otherwise the window being chosen for. */
    private var pickingFor = 0

    private lateinit var clock: TextView
    private lateinit var date: TextView
    private lateinit var facts: TextView
    private lateinit var home: LinearLayout
    private lateinit var appsPage: LinearLayout
    private lateinit var appsTitle: TextView
    private lateinit var grid: GridView
    private lateinit var filterRow: LinearLayout
    private lateinit var pane1: LinearLayout
    private lateinit var pane2: LinearLayout
    private lateinit var rightSide: FrameLayout
    private lateinit var window1: AppWindowView
    private lateinit var window2: AppWindowView
    private lateinit var label1: TextView
    private lateinit var label2: TextView
    private lateinit var music: MusicWidget
    private lateinit var splitButton: View

    private val tick = object : Runnable {
        override fun run() {
            val now = Date()
            clock.text = DateFormat.getTimeInstance(DateFormat.SHORT).format(now)
            date.text = android.text.format.DateFormat.format("EEE d MMM", now)
            facts.text = DesktopScreen.current?.summary ?: ""
            clock.postDelayed(this, 1000)
        }
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        prefs = LauncherPrefs(this)
        apps = loadApps()
        if (prefs.window(1) == null) {
            apps.firstOrNull { it.category == ApplicationInfo.CATEGORY_MAPS }?.let { prefs.setWindow(1, it.component) }
        }

        val dock = buildDock()
        val main = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            val p = dp(12)
            setPadding(p, dp(8), p, p)
            addView(buildStatusStrip(), LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, dp(44)))
            addView(FrameLayout(this@CarLauncherActivity).apply {
                addView(buildHome())
                addView(buildAppsPage())
            }, LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, 0, 1f).apply { topMargin = dp(8) })
        }
        val root = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            setBackgroundColor(Ui.BG)
            val dockParams = LinearLayout.LayoutParams(dp(76), ViewGroup.LayoutParams.MATCH_PARENT)
            val mainParams = LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.MATCH_PARENT, 1f)
            if (prefs.dockEdge == DockEdge.RIGHT) {
                addView(main, mainParams)
                addView(dock, dockParams)
            } else {
                addView(dock, dockParams)
                addView(main, mainParams)
            }
        }
        setContentView(root)
        showHome()
    }

    private fun dp(v: Number) = Ui.dp(this, v)

    // --- Dock and status strip ---

    private fun buildDock(): View {
        val col = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            gravity = Gravity.CENTER_HORIZONTAL
            setBackgroundColor(Ui.SURFACE)
            setPadding(0, dp(12), 0, dp(12))
        }
        fun add(button: View) = col.addView(button, LinearLayout.LayoutParams(dp(52), dp(52)).apply { bottomMargin = dp(8) })
        add(dockButton(R.drawable.ic_home, "Home") { showHome() })
        add(dockButton(R.drawable.ic_apps, "All apps") { showApps(0) })
        splitButton = dockButton(R.drawable.ic_split, "Second window or music") { toggleRightPane() }
        add(splitButton)
        add(dockButton(R.drawable.ic_swap, "Swap windows") { swapWindows() })
        col.addView(View(this), LinearLayout.LayoutParams(1, 0, 1f))
        col.addView(
            Ui.iconButton(this, R.drawable.ic_mic, "Voice assistant", 52, Ui.ACCENT, Ui.ON_ACCENT, 26).apply {
                setOnClickListener { voice() }
            },
            LinearLayout.LayoutParams(dp(52), dp(52)),
        )
        return col
    }

    private fun dockButton(icon: Int, description: String, action: () -> Unit) =
        Ui.iconButton(this, icon, description, 52).apply { setOnClickListener { action() } }

    private fun buildStatusStrip(): View {
        clock = Ui.text(this, "", 24f, bold = true)
        date = Ui.text(this, "", 13f, Ui.MUTED)
        facts = Ui.text(this, "", 12f, Ui.MUTED)
        val dot = View(this).apply { background = Ui.shape(this@CarLauncherActivity, Ui.OK, 4) }
        return LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            addView(clock)
            addView(date, LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f).apply { marginStart = dp(10) })
            addView(dot, LinearLayout.LayoutParams(dp(8), dp(8)).apply { marginEnd = dp(6) })
            addView(Ui.text(this@CarLauncherActivity, "CarLife · USB", 12f, Ui.MUTED))
            addView(facts, LinearLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT).apply { marginStart = dp(12) })
        }
    }

    // --- Home: windows and music ---

    @SuppressLint("ClickableViewAccessibility")
    private fun buildHome(): View {
        window1 = AppWindowView(this, "Window 1") { showApps(1) }
        window2 = AppWindowView(this, "Window 2") { showApps(2) }
        label1 = Ui.text(this, "", 13f, Ui.MUTED)
        label2 = Ui.text(this, "", 13f, Ui.MUTED)
        pane1 = pane(label1, window1, 1)
        pane2 = pane(label2, window2, 2)
        music = MusicWidget(this) { pkg -> openFullScreen(packageManager.getLaunchIntentForPackage(pkg)) }
        rightSide = FrameLayout(this).apply {
            addView(music)
            addView(pane2)
        }
        val handle = FrameLayout(this).apply {
            contentDescription = "Drag to resize the windows"
            addView(View(this@CarLauncherActivity).apply { background = Ui.shape(this@CarLauncherActivity, Ui.RAISED, 3) },
                FrameLayout.LayoutParams(dp(5), dp(48), Gravity.CENTER))
        }
        home = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            addView(pane1, LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.MATCH_PARENT, prefs.split))
            addView(handle, LinearLayout.LayoutParams(dp(16), ViewGroup.LayoutParams.MATCH_PARENT))
            addView(rightSide, LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.MATCH_PARENT, 1f - prefs.split))
        }
        handle.setOnTouchListener { v, ev ->
            val split = LauncherLayout.splitForHandle(v.left + ev.x, home.width, v.width)
            applySplit(split)
            if (ev.actionMasked == MotionEvent.ACTION_UP) prefs.split = split
            true
        }
        window1.app = prefs.window(1)
        window2.app = prefs.window(2)
        refreshLabels()
        applyRightPane()
        return home
    }

    private fun pane(label: TextView, window: AppWindowView, slot: Int) = LinearLayout(this).apply {
        orientation = LinearLayout.VERTICAL
        val header = LinearLayout(this@CarLauncherActivity).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            addView(label, LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f))
            addView(Ui.pill(this@CarLauncherActivity, "Change", filled = false).apply { setOnClickListener { showApps(slot) } })
        }
        addView(header, LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, dp(44)))
        addView(window, LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, 0, 1f).apply { topMargin = dp(4) })
    }

    private fun applySplit(split: Float) {
        (pane1.layoutParams as LinearLayout.LayoutParams).weight = split
        (rightSide.layoutParams as LinearLayout.LayoutParams).weight = 1f - split
        home.requestLayout()
    }

    private fun applyRightPane() {
        val window = prefs.rightPane == RightPane.WINDOW
        pane2.visibility = if (window) View.VISIBLE else View.GONE
        music.visibility = if (window) View.GONE else View.VISIBLE
        splitButton.contentDescription = if (window) "Show music" else "Show a second window"
    }

    private fun toggleRightPane() {
        prefs.rightPane = prefs.rightPane.toggled()
        applyRightPane()
        showHome()
    }

    private fun swapWindows() {
        val (a, b) = LauncherLayout.swap(prefs.window(1) to prefs.window(2))
        prefs.setWindow(1, a)
        prefs.setWindow(2, b)
        window1.app = a
        window2.app = b
        refreshLabels()
        showHome()
    }

    private fun refreshLabels() {
        label1.text = "Window 1 · ${labelOf(prefs.window(1)) ?: "empty"}"
        label2.text = "Window 2 · ${labelOf(prefs.window(2)) ?: "empty"}"
    }

    private fun labelOf(c: ComponentName?): CharSequence? = c?.let { cn -> apps.firstOrNull { it.component == cn }?.label ?: cn.packageName }

    // --- All apps ---

    private fun buildAppsPage(): View {
        appsTitle = Ui.text(this, "All apps", 22f, bold = true)
        filterRow = LinearLayout(this).apply { orientation = LinearLayout.HORIZONTAL }
        for (f in Filter.entries) {
            filterRow.addView(Ui.pill(this, f.label, f == filter).apply {
                setOnClickListener {
                    filter = f
                    refreshFilters()
                }
            }, LinearLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, dp(40)).apply { marginStart = dp(8) })
        }
        val header = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            addView(appsTitle, LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f))
            addView(filterRow)
        }
        grid = GridView(this).apply {
            numColumns = 6
            stretchMode = GridView.STRETCH_COLUMN_WIDTH
            horizontalSpacing = dp(10)
            verticalSpacing = dp(10)
            selector = Ui.shape(this@CarLauncherActivity, Color.TRANSPARENT, 16)
            setOnItemClickListener { _, _, position, _ -> chosen(visibleApps()[position]) }
        }
        appsPage = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            addView(header, LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, dp(48)))
            addView(grid, LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, 0, 1f).apply { topMargin = dp(10) })
        }
        refreshFilters()
        return appsPage
    }

    private fun visibleApps(): List<App> = filter.categories?.let { set -> apps.filter { it.category in set } } ?: apps

    private fun refreshFilters() {
        for (i in 0 until filterRow.childCount) {
            val pill = filterRow.getChildAt(i) as TextView
            val on = Filter.entries[i] == filter
            pill.background = if (on) Ui.shape(this, Ui.ACCENT, 20) else Ui.shape(this, Ui.SURFACE, 20, outline = true)
            pill.setTextColor(if (on) Ui.ON_ACCENT else Ui.TEXT)
        }
        val list = visibleApps()
        grid.adapter = object : BaseAdapter() {
            override fun getCount() = list.size
            override fun getItem(position: Int) = list[position]
            override fun getItemId(position: Int) = position.toLong()
            override fun getView(position: Int, convertView: View?, parent: ViewGroup?): View {
                val app = list[position]
                return LinearLayout(this@CarLauncherActivity).apply {
                    orientation = LinearLayout.VERTICAL
                    gravity = Gravity.CENTER
                    background = Ui.card(this@CarLauncherActivity)
                    minimumHeight = dp(104)
                    addView(ImageView(this@CarLauncherActivity).apply { setImageDrawable(app.icon) }, LinearLayout.LayoutParams(dp(48), dp(48)))
                    addView(Ui.text(this@CarLauncherActivity, app.label, 13f).apply {
                        gravity = Gravity.CENTER
                        setPadding(dp(6), dp(8), dp(6), 0)
                    })
                }
            }
        }
    }

    private fun chosen(app: App) {
        val slot = pickingFor
        if (slot == 0) {
            openFullScreen(Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_LAUNCHER).setComponent(app.component))
            return
        }
        if (!LauncherLayout.canAssign(slot, app.component, prefs.window(1) to prefs.window(2))) {
            Status.log("${app.label} is already in the other window.")
            appsTitle.text = "${app.label} is already in the other window"
            return
        }
        prefs.setWindow(slot, app.component)
        if (slot == 1) window1.app = app.component else window2.app = app.component
        if (slot == 2 && prefs.rightPane != RightPane.WINDOW) {
            prefs.rightPane = RightPane.WINDOW
            applyRightPane()
        }
        refreshLabels()
        showHome()
    }

    private fun showHome() {
        pickingFor = 0
        home.visibility = View.VISIBLE
        appsPage.visibility = View.GONE
    }

    private fun showApps(slot: Int) {
        pickingFor = slot
        appsTitle.text = if (slot == 0) "All apps" else "Choose an app for Window $slot"
        home.visibility = View.GONE
        appsPage.visibility = View.VISIBLE
    }

    // --- Opening apps ---

    private fun openFullScreen(intent: Intent?) {
        val id = display?.displayId ?: return
        if (intent == null) return
        try {
            startActivity(intent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK), ActivityOptions.makeBasic().setLaunchDisplayId(id).toBundle())
        } catch (e: Exception) {
            Status.log("Could not open the app: ${e.message}")
        }
    }

    private fun voice() {
        val voice = Intent(Intent.ACTION_VOICE_COMMAND)
        val intent = if (voice.resolveActivity(packageManager) != null) voice else Intent(Intent.ACTION_ASSIST)
        openFullScreen(intent)
    }

    private fun loadApps(): List<App> {
        val pm = packageManager
        val query = Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_LAUNCHER)
        return pm.queryIntentActivities(query, 0)
            .filter { it.activityInfo.packageName != packageName }
            .map {
                App(
                    it.loadLabel(pm), it.loadIcon(pm),
                    ComponentName(it.activityInfo.packageName, it.activityInfo.name),
                    it.activityInfo.applicationInfo.category,
                )
            }
            .sortedBy { it.label.toString().lowercase() }
    }

    override fun onStart() {
        super.onStart()
        tick.run()
        music.start()
    }

    override fun onStop() {
        clock.removeCallbacks(tick)
        music.stop()
        super.onStop()
    }

    override fun onDestroy() {
        window1.close()
        window2.close()
        super.onDestroy()
    }

    @Deprecated("Home stays on the car display")
    override fun onBackPressed() {
        if (appsPage.visibility == View.VISIBLE) showHome()
    }
}
