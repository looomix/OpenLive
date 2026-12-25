package io.github.looomix.openlive

import android.app.Application

class OpenLiveApp : Application() {

    lateinit var container: AppContainer
        private set

    override fun onCreate() {
        super.onCreate()
        container = AppContainer(this)
        container.startPresetSeeding()
    }
}