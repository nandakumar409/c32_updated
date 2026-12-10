package com.classroom32.app

import android.os.Bundle
import android.view.WindowManager
import androidx.activity.compose.setContent
import androidx.fragment.app.FragmentActivity
import com.classroom32.app.ui.AppRoot
import com.classroom32.app.ui.Classroom32Theme

class MainActivity : FragmentActivity() {
    private val container: AppContainer get() = (application as C32App).container

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        applyPreviewSetting()
        setContent {
            Classroom32Theme {
                AppRoot(container, this)
            }
        }
    }

    override fun onStart() {
        super.onStart()
        container.lock.onForeground()
        container.resumeCount += 1
    }

    override fun onStop() {
        container.lock.onBackground()
        super.onStop()
    }

    /** Hides content in the recent-apps preview and blocks screenshots while on. It is not absolute protection. */
    fun applyPreviewSetting() {
        if (container.settings.hidePreviews) {
            window.setFlags(WindowManager.LayoutParams.FLAG_SECURE, WindowManager.LayoutParams.FLAG_SECURE)
        } else {
            window.clearFlags(WindowManager.LayoutParams.FLAG_SECURE)
        }
    }
}
