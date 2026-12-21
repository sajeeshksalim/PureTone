package com.sajeesh.puretone

import android.app.Application
import com.sajeesh.puretone.eq.EqStore
import com.sajeesh.puretone.welcome.WelcomeStore
import com.sajeesh.puretone.carsound.Looks
import com.sajeesh.puretone.carsound.Store

class PureToneApp : Application() {
    override fun onCreate() {
        super.onCreate()
        EqStore.init(this)
        WelcomeStore.init(this)
        Store.init(this)
        Looks.now = Looks.byName(Store.settings.value.theme)
    }
}
