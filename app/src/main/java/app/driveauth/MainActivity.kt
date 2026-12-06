// SPDX-License-Identifier: AGPL-3.0-or-later
package app.driveauth

import android.app.Activity
import android.os.Bundle
import android.widget.TextView

class MainActivity : Activity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setContentView(TextView(this).apply {
            setText(R.string.status_idle)
            setPadding(48, 48, 48, 48)
        })
    }
}
