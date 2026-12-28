package com.routune.app.presentation

import android.app.Application
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.test.junit4.createComposeRule
import com.routune.app.domain.model.ThemeMode
import com.routune.app.presentation.components.Backdrop
import com.routune.app.presentation.theme.LocalReduceMotion
import com.routune.app.presentation.theme.RoutuneTheme
import org.junit.Rule
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

/** Shows real screens with made-up state, without the app around them. */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(application = Application::class, qualifiers = "w400dp-h860dp-xhdpi")
abstract class ScreenTest {
    @get:Rule val compose = createComposeRule()

    protected fun text(id: Int, vararg arguments: Any): String =
        RuntimeEnvironment.getApplication().getString(id, *arguments)

    protected fun show(theme: ThemeMode = ThemeMode.DARK, reduceMotion: Boolean = true, content: @Composable () -> Unit) {
        compose.setContent {
            RoutuneTheme(theme) { CompositionLocalProvider(LocalReduceMotion provides reduceMotion) { Backdrop(content = { content() }) } }
        }
    }
}
