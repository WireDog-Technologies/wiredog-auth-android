package com.wiredog.authenticator.demo

import androidx.compose.runtime.Composable
import com.wiredog.authenticator.app.App
import com.wiredog.authenticator.app.AppModel
import com.wiredog.authenticator.app.Router

/** Release builds have no sample data. The debug source set holds the real one. */
object Demo {
    const val showsCamera = false

    @Composable
    fun Camera(instruction: String) {}

    fun makeModel(app: App, screen: String): AppModel = AppModel.real(app)
    fun open(screen: String, model: AppModel, router: Router) {}
}
