package com.harvey.shiji

import android.Manifest
import android.app.ActivityManager
import android.content.Intent
import android.os.Build
import android.os.Bundle
import android.widget.Toast
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.runtime.mutableStateOf
import androidx.lifecycle.lifecycleScope
import com.harvey.shiji.capture.CapturePipeline
import com.harvey.shiji.capture.KeepAliveService
import com.harvey.shiji.capture.Notifier
import com.harvey.shiji.capture.Permissions
import com.harvey.shiji.capture.ShellGrant
import com.harvey.shiji.data.Settings
import com.harvey.shiji.data.Source
import com.harvey.shiji.ui.AppRoot
import com.harvey.shiji.ui.ShijiTheme
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch

class MainActivity : ComponentActivity() {

    private val requestedScreen = mutableStateOf<String?>(null)
    private var grantTried = false

    private val notifPermission = registerForActivityResult(
        ActivityResultContracts.RequestPermission()
    ) { }

    override fun onCreate(savedInstanceState: Bundle?) {
        enableEdgeToEdge()
        super.onCreate(savedInstanceState)
        Notifier.ensureChannels(this)

        requestedScreen.value = intent?.getStringExtra("screen")
        handleShare(intent)

        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU &&
            !Permissions.hasPostNotifications(this)
        ) {
            notifPermission.launch(Manifest.permission.POST_NOTIFICATIONS)
        }

        if (Settings.keepAlive) KeepAliveService.start(this)

        setContent {
            ShijiTheme {
                AppRoot(
                    requestedScreen = requestedScreen.value,
                    onScreenConsumed = { requestedScreen.value = null }
                )
            }
        }
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        setIntent(intent)
        requestedScreen.value = intent.getStringExtra("screen")
        handleShare(intent)
    }

    override fun onResume() {
        super.onResume()
        updateRecentTaskVisibility(Settings.hideRecentTask)
        if (Settings.keepAlive) KeepAliveService.start(this)
        if (!grantTried) {
            grantTried = true
            ShellGrant.applyQuietly(this)
        }
    }

    fun updateRecentTaskVisibility(hidden: Boolean): Boolean = runCatching {
        val tasks = getSystemService(ActivityManager::class.java).appTasks
        if (tasks.isEmpty()) return@runCatching false
        tasks.forEach { it.setExcludeFromRecents(hidden) }
        true
    }.getOrDefault(false)

    /** 其他应用「分享文本到拾记」：作为第三条识别通道。 */
    private fun handleShare(intent: Intent?) {
        if (intent == null) return
        if (intent.action != Intent.ACTION_SEND) return
        if (intent.type?.startsWith("text/") != true) return
        val text = intent.getStringExtra(Intent.EXTRA_TEXT)?.trim().orEmpty()
        if (text.isBlank()) return
        intent.action = null

        lifecycleScope.launch(Dispatchers.IO) {
            val outcome = CapturePipeline.handle(text, "share", Source.SHARE)
            launch(Dispatchers.Main) {
                Toast.makeText(
                    this@MainActivity,
                    if (outcome.inserted) outcome.reason else "未识别为交易：${outcome.reason}",
                    Toast.LENGTH_SHORT
                ).show()
            }
        }
    }
}
