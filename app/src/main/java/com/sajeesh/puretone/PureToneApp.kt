package com.sajeesh.puretone

import android.app.Application
import com.sajeesh.puretone.eq.EqStore

class PureToneApp : Application() {
    override fun onCreate() {
        super.onCreate()
        EqStore.init(this)
    }
}
