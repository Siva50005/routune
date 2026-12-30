package com.routune.app.presentation.onboarding

import android.Manifest
import android.content.Intent
import android.net.Uri
import android.os.Build
import android.provider.Settings
import androidx.activity.compose.BackHandler
import androidx.activity.compose.LocalActivity
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.animateDpAsState
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInHorizontally
import androidx.compose.animation.slideOutHorizontally
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawingPadding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.PathMeasure
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import androidx.core.app.ActivityCompat
import androidx.hilt.lifecycle.viewmodel.compose.hiltViewModel
import androidx.lifecycle.compose.LifecycleResumeEffect
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.routune.app.R
import com.routune.app.maps.drawRoute
import com.routune.app.presentation.components.IconDisc
import com.routune.app.presentation.components.PrimaryButton
import com.routune.app.presentation.components.RoundIconButton
import com.routune.app.presentation.components.RoutuneTextField
import com.routune.app.presentation.components.SecondaryButton
import com.routune.app.presentation.connections.Connections
import com.routune.app.presentation.connections.ConnectionsViewModel
import com.routune.app.presentation.connections.LocationAccess
import com.routune.app.presentation.theme.LocalPalette
import com.routune.app.presentation.theme.LocalReduceMotion
import com.routune.app.presentation.theme.Space

enum class OnboardingStep { WELCOME, LOCATION, NOTIFICATIONS, MUSIC, NAME }

@Composable
fun OnboardingRoute(onDone: () -> Unit, viewModel: ConnectionsViewModel = hiltViewModel()) {
    val state by viewModel.uiState.collectAsStateWithLifecycle()
    val context = LocalContext.current
    val activity = LocalActivity.current
    LifecycleResumeEffect(Unit) {
        viewModel.refresh()
        onPauseOrDispose { }
    }
    val askLocation = rememberLauncherForActivityResult(ActivityResultContracts.RequestMultiplePermissions()) {
        viewModel.locationAsked()
    }
    val askNotifications = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) {
        viewModel.notificationsAsked()
    }

    fun mayAsk(wasAsked: Boolean, permission: String) =
        !wasAsked || activity != null && ActivityCompat.shouldShowRequestPermissionRationale(activity, permission)

    fun appSettings() = context.startActivity(
        Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS, Uri.fromParts("package", context.packageName, null)),
    )

    OnboardingScreen(
        connections = state.connections,
        locationAsked = state.locationAsked,
        onLocation = {
            if (mayAsk(state.locationAsked, Manifest.permission.ACCESS_FINE_LOCATION)) {
                askLocation.launch(
                    arrayOf(Manifest.permission.ACCESS_FINE_LOCATION, Manifest.permission.ACCESS_COARSE_LOCATION),
                )
            } else {
                appSettings()
            }
        },
        onNotifications = {
            if (Build.VERSION.SDK_INT < Build.VERSION_CODES.TIRAMISU) return@OnboardingScreen
            if (mayAsk(state.notificationsAsked, Manifest.permission.POST_NOTIFICATIONS)) {
                askNotifications.launch(Manifest.permission.POST_NOTIFICATIONS)
            } else {
                appSettings()
            }
        },
        onMusic = { context.startActivity(viewModel.musicAccessIntent()) },
        onFinish = { name ->
            viewModel.finishOnboarding(name)
            onDone()
        },
    )
}

@Composable
fun OnboardingScreen(
    connections: Connections,
    locationAsked: Boolean,
    onLocation: () -> Unit,
    onNotifications: () -> Unit,
    onMusic: () -> Unit,
    onFinish: (String) -> Unit,
    modifier: Modifier = Modifier,
) {
    // Before Android 13 notifications need no permission, so there is nothing to ask.
    val steps = remember {
        OnboardingStep.entries.filter {
            it != OnboardingStep.NOTIFICATIONS || Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU
        }
    }
    var step by rememberSaveable { mutableStateOf(OnboardingStep.WELCOME) }
    var name by rememberSaveable { mutableStateOf("") }
    val index = steps.indexOf(step)
    fun next() {
        step = steps[index + 1]
    }

    fun previous() {
        step = steps[index - 1]
    }
    BackHandler(enabled = index > 0, onBack = ::previous)

    Column(modifier.fillMaxSize().safeDrawingPadding(), horizontalAlignment = Alignment.CenterHorizontally) {
        Row(
            Modifier.fillMaxWidth().height(56.dp).padding(horizontal = Space.s),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            if (index > 0) RoundIconButton(R.drawable.ic_arrow_back, stringResource(R.string.action_back), ::previous)
        }
        AnimatedContent(
            step,
            Modifier.weight(1f).widthIn(max = 520.dp),
            transitionSpec = {
                val forward = if (targetState > initialState) 1 else -1
                (slideInHorizontally { it / 4 * forward } + fadeIn()) togetherWith
                    (slideOutHorizontally { -it / 4 * forward } + fadeOut())
            },
            label = "step",
        ) { shown ->
            when (shown) {
                OnboardingStep.WELCOME -> Welcome(::next)
                OnboardingStep.LOCATION -> LocationStep(connections, locationAsked, onLocation, ::next)
                OnboardingStep.NOTIFICATIONS -> Step(
                    R.drawable.ic_notifications, R.string.onboarding_notifications, R.string.onboarding_notifications_text,
                    connections.notifications, R.string.onboarding_notifications_allow, onNotifications, ::next,
                )
                OnboardingStep.MUSIC -> Step(
                    R.drawable.ic_headphones, R.string.onboarding_music, R.string.onboarding_music_text,
                    connections.musicAccess, R.string.access_turn_on, onMusic, ::next,
                ) {
                    Promise(R.string.promise_not_read)
                    Promise(R.string.promise_players_only)
                    Promise(R.string.promise_switch_off)
                }
                OnboardingStep.NAME -> NameStep(name, { name = it }, { onFinish(name) })
            }
        }
        Dots(steps.size, index)
    }
}

@Composable
private fun Welcome(onNext: () -> Unit) {
    Column(Modifier.fillMaxSize().padding(horizontal = Space.xl)) {
        RouteArt(Modifier.fillMaxWidth().weight(1f))
        Text(
            stringResource(R.string.app_name),
            Modifier.semantics { heading() },
            style = MaterialTheme.typography.displayLarge,
        )
        Spacer(Modifier.height(Space.s))
        Text(
            stringResource(R.string.tagline),
            style = MaterialTheme.typography.headlineSmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
        Spacer(Modifier.height(Space.l))
        Text(stringResource(R.string.onboarding_welcome_text), style = MaterialTheme.typography.bodyLarge)
        Spacer(Modifier.height(Space.xl))
        PrimaryButton(stringResource(R.string.action_get_started), onNext, Modifier.fillMaxWidth())
        Spacer(Modifier.height(Space.l))
    }
}

/** A line that draws itself past four songs: the whole idea in one picture. */
@Composable
private fun RouteArt(modifier: Modifier = Modifier) {
    val palette = LocalPalette.current
    val still = LocalReduceMotion.current
    val progress = remember { Animatable(if (still) 1f else 0f) }
    LaunchedEffect(Unit) {
        if (!still) progress.animateTo(1f, tween(2_600, delayMillis = 300))
    }
    Canvas(modifier) {
        val w = size.width
        val h = size.height
        val whole = Path().apply {
            moveTo(w * 0.08f, h * 0.82f)
            cubicTo(w * 0.45f, h * 0.95f, w * 0.15f, h * 0.45f, w * 0.48f, h * 0.52f)
            cubicTo(w * 0.85f, h * 0.60f, w * 0.55f, h * 0.18f, w * 0.92f, h * 0.20f)
        }
        val measure = PathMeasure().apply { setPath(whole, false) }
        val drawn = Path()
        measure.getSegment(0f, measure.length * progress.value, drawn, true)
        drawRoute(listOf(drawn to null), palette, width = 6.dp.toPx())
        listOf(0f, 0.34f, 0.66f, 1f).forEach { stop ->
            if (progress.value < stop) return@forEach
            val at: Offset = measure.getPosition(measure.length * stop)
            val grown = ((progress.value - stop) * 8f).coerceIn(if (stop == 1f) 1f else 0f, 1f)
            drawCircle(palette.markerBorder, 13.dp.toPx() * grown, at)
            drawCircle(palette.actionStart, 8.dp.toPx() * grown, at)
        }
    }
}

@Composable
private fun LocationStep(connections: Connections, wasAsked: Boolean, onAllow: () -> Unit, onNext: () -> Unit) {
    val action = when {
        connections.location == LocationAccess.APPROXIMATE -> R.string.action_allow_precise
        wasAsked && connections.location == LocationAccess.NONE -> R.string.onboarding_location_again
        else -> R.string.onboarding_location_allow
    }
    Step(
        R.drawable.ic_location, R.string.onboarding_location, R.string.onboarding_location_text,
        connections.location == LocationAccess.PRECISE, action, onAllow, onNext,
    ) {
        if (connections.location == LocationAccess.APPROXIMATE) {
            Text(
                stringResource(R.string.location_approximate_text),
                style = MaterialTheme.typography.bodyMedium,
                color = LocalPalette.current.warm,
            )
        }
        Promise(R.string.promise_only_recording)
        Promise(R.string.promise_stays_here)
        Promise(R.string.promise_no_background)
    }
}

@Composable
private fun Step(
    icon: Int,
    title: Int,
    text: Int,
    isDone: Boolean,
    action: Int,
    onAction: () -> Unit,
    onNext: () -> Unit,
    extra: @Composable ColumnScope.() -> Unit = {},
) {
    Column(Modifier.fillMaxSize().padding(horizontal = Space.xl)) {
        Column(
            Modifier.weight(1f).verticalScroll(rememberScrollState()).padding(vertical = Space.xl),
            verticalArrangement = Arrangement.spacedBy(Space.l),
        ) {
            IconDisc(
                if (isDone) R.drawable.ic_check else icon, size = 76.dp,
                tint = if (isDone) LocalPalette.current.success else MaterialTheme.colorScheme.primary,
            )
            Text(stringResource(title), Modifier.semantics { heading() }, style = MaterialTheme.typography.displaySmall)
            Text(
                stringResource(text),
                style = MaterialTheme.typography.bodyLarge,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
            extra()
        }
        if (isDone) {
            PrimaryButton(stringResource(R.string.action_continue), onNext, Modifier.fillMaxWidth())
        } else {
            PrimaryButton(stringResource(action), onAction, Modifier.fillMaxWidth())
            Spacer(Modifier.height(Space.s))
            SecondaryButton(stringResource(R.string.action_not_now), onNext, Modifier.fillMaxWidth())
        }
        Spacer(Modifier.height(Space.l))
    }
}

@Composable
private fun Promise(text: Int) {
    Row(horizontalArrangement = Arrangement.spacedBy(Space.m)) {
        Icon(
            painterResource(R.drawable.ic_check_circle), null, Modifier.size(20.dp), tint = LocalPalette.current.success,
        )
        Text(stringResource(text), style = MaterialTheme.typography.bodyMedium)
    }
}

@Composable
private fun NameStep(name: String, onName: (String) -> Unit, onFinish: () -> Unit) {
    Column(Modifier.fillMaxSize().padding(horizontal = Space.xl)) {
        Column(
            Modifier.weight(1f).verticalScroll(rememberScrollState()).padding(vertical = Space.xl),
            verticalArrangement = Arrangement.spacedBy(Space.l),
        ) {
            IconDisc(R.drawable.ic_person, size = 76.dp)
            Text(
                stringResource(R.string.onboarding_name), Modifier.semantics { heading() },
                style = MaterialTheme.typography.displaySmall,
            )
            Text(
                stringResource(R.string.onboarding_name_text),
                style = MaterialTheme.typography.bodyLarge,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
            RoutuneTextField(name, onName, stringResource(R.string.settings_name), onDone = onFinish)
        }
        PrimaryButton(stringResource(R.string.onboarding_finish), onFinish, Modifier.fillMaxWidth())
        Spacer(Modifier.height(Space.l))
    }
}

@Composable
private fun Dots(count: Int, current: Int) {
    Row(Modifier.heightIn(min = 28.dp), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
        repeat(count) { i ->
            val width by animateDpAsState(if (i == current) 22.dp else 7.dp, label = "dot")
            Box(
                Modifier.width(width).height(7.dp).background(
                    if (i == current) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.outlineVariant,
                    CircleShape,
                ),
            )
        }
    }
}
