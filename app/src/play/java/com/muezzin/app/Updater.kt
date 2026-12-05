package com.muezzin.app

import android.content.ActivityNotFoundException
import android.content.Context
import android.content.Intent
import android.net.Uri
import androidx.activity.result.ActivityResultLauncher
import androidx.activity.result.IntentSenderRequest
import com.google.android.play.core.appupdate.AppUpdateInfo
import com.google.android.play.core.appupdate.AppUpdateManagerFactory
import com.google.android.play.core.appupdate.AppUpdateOptions
import com.google.android.play.core.install.model.AppUpdateType
import com.google.android.play.core.install.model.UpdateAvailability
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow

/**
 * Google Play build: updates come only from Google Play, through Play In-App Updates (immediate flow).
 * Nothing is downloaded or installed by the app itself; if Play can't run the flow, the user is sent to the app's Play listing.
 * Same public surface the shared UI uses as the GitHub build's Updater: [pending], [openRequest], [start].
 */
object Updater {
    /** A newer version Google Play offers; [version] is derived from the versionCode with the same rule as the build workflow. */
    data class Newer(val code: Int) {
        val version: String get() = versionFor(code)
    }

    sealed interface State {
        data object Idle : State
        data object Checking : State
        data object UpToDate : State
        data class Available(val code: Int) : State
        /** An update started earlier is still being installed by Play; tapping resumes it. */
        data object InProgress : State
        /** Play can't answer (no Play Store, not installed from Play, offline…): the listing button is the way to update. */
        data object Unavailable : State
    }

    private val _state = MutableStateFlow<State>(State.Idle)
    val state: StateFlow<State> = _state

    private val _pending = MutableStateFlow<Newer?>(null)
    val pending: StateFlow<Newer?> = _pending

    /** Kept for the shared UI (the GitHub build's update notification sets it); the Play build posts no update notifications. */
    val openRequest = MutableStateFlow(false)

    private val immediate get() = AppUpdateOptions.defaultOptions(AppUpdateType.IMMEDIATE)

    fun currentCode(ctx: Context): Int =
        runCatching { ctx.packageManager.getPackageInfo(ctx.packageName, 0).longVersionCode.toInt() }.getOrDefault(0)

    /** Called when the app opens: asks Play (a local call to the Play Store app) whether a newer version exists, for the badge. */
    fun start(ctx: Context) = check(ctx)

    fun check(ctx: Context) {
        if (_state.value is State.Checking) return
        _state.value = State.Checking
        runCatching {
            AppUpdateManagerFactory.create(ctx.applicationContext).appUpdateInfo
                .addOnSuccessListener { apply(it) }
                .addOnFailureListener { unavailable() }
        }.onFailure { unavailable() }
    }

    private fun apply(info: AppUpdateInfo) {
        when (info.updateAvailability()) {
            UpdateAvailability.UPDATE_AVAILABLE -> {
                val code = info.availableVersionCode()
                _pending.value = Newer(code)
                _state.value = State.Available(code)
            }
            UpdateAvailability.DEVELOPER_TRIGGERED_UPDATE_IN_PROGRESS -> _state.value = State.InProgress
            UpdateAvailability.UPDATE_NOT_AVAILABLE -> { _pending.value = null; _state.value = State.UpToDate }
            else -> unavailable()
        }
    }

    private fun unavailable() { _state.value = State.Unavailable }

    /**
     * Starts (or resumes) Play's full-screen update. An AppUpdateInfo can start only one flow, so a fresh one is fetched here.
     * Falls back to the Play listing whenever the in-app flow can't run.
     */
    fun update(ctx: Context, launcher: ActivityResultLauncher<IntentSenderRequest>) {
        val app = ctx.applicationContext
        runCatching {
            val mgr = AppUpdateManagerFactory.create(app)
            mgr.appUpdateInfo
                .addOnSuccessListener { info ->
                    val resumable = info.updateAvailability() == UpdateAvailability.DEVELOPER_TRIGGERED_UPDATE_IN_PROGRESS
                    val offered = info.updateAvailability() == UpdateAvailability.UPDATE_AVAILABLE && info.isUpdateTypeAllowed(immediate)
                    val started = (resumable || offered) &&
                        runCatching { mgr.startUpdateFlowForResult(info, launcher, immediate) }.getOrDefault(false)
                    if (!started) openListing(ctx)
                }
                .addOnFailureListener { openListing(ctx) }
        }.onFailure { openListing(ctx) }
    }

    /** Opens the app's page in the Play Store app, or on the web if the Play Store isn't there. */
    fun openListing(ctx: Context) {
        val id = ctx.packageName
        try {
            ctx.startActivity(Intent(Intent.ACTION_VIEW, Uri.parse("market://details?id=$id"))
                .setPackage("com.android.vending").addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
        } catch (_: ActivityNotFoundException) {
            runCatching {
                ctx.startActivity(Intent(Intent.ACTION_VIEW, Uri.parse("https://play.google.com/store/apps/details?id=$id"))
                    .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
            }
        }
    }

    internal fun reset() { _state.value = State.Idle }

    /** 57 -> 1.0.57, 10100 -> 1.1.0: the inverse of the build workflow's versionCode rule (see Changelog.codeFor). */
    internal fun versionFor(code: Int): String =
        if (code < 10000) "1.0.$code" else "${code / 10000}.${code / 100 % 100}.${code % 100}"
}
