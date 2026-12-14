package com.sajeesh.puretone

import android.app.Application
import com.sajeesh.puretone.eq.EqStore
import com.sajeesh.puretone.welcome.WelcomeStore

class PureToneApp : Application() {
    override fun onCreate() {
        super.onCreate()
        EqStore.init(this)
        WelcomeStore.init(this)
    }
}
