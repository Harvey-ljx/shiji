package com.harvey.shiji

import android.app.Application
import com.harvey.shiji.capture.Notifier
import com.harvey.shiji.data.Repo
import com.harvey.shiji.data.Settings

class ShijiApp : Application() {
    override fun onCreate() {
        super.onCreate()
        Repo.init(this)
        Settings.init(this)
        Notifier.ensureChannels(this)
    }
}
