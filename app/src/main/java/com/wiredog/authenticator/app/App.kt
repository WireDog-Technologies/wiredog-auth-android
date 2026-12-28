package com.wiredog.authenticator.app

import android.app.Application
import com.wiredog.authenticator.demo.Demo
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.MainScope

/** The app's state lives here, so it survives the screen being rebuilt. */
class App : Application() {
    val scope: CoroutineScope = MainScope()
    private var created: AppModel? = null
    val router by lazy { Router(scope) }

    /** Made on first use, so AutoFill alone doesn't build the app's model. */
    fun model(demo: String? = null): AppModel =
        created ?: (demo?.let { Demo.makeModel(this, it) } ?: AppModel.real(this)).also { created = it }

    /** Demo mode starts again from fresh sample data. */
    fun resetForDemo() {
        created = null
        router.reset()
        router.locked = false
    }
}
