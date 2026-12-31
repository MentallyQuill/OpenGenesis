package org.opengenesis.owner

import android.app.Activity
import android.app.KeyguardManager
import android.appwidget.AppWidgetManager
import android.content.Context
import android.content.Intent
import android.hardware.biometrics.BiometricManager
import android.hardware.biometrics.BiometricPrompt
import android.os.Build
import android.os.Bundle
import android.os.CancellationSignal
import android.os.SystemClock
import org.opengenesis.core.OwnerAccess
import android.view.WindowManager
import android.widget.Toast
import androidx.annotation.RequiresApi
import org.opengenesis.core.WidgetApproval

internal const val EXTRA_APPROVAL = "org.opengenesis.owner.WIDGET_APPROVAL"
internal val widgetApprovals = WidgetApproval()

internal fun Context.securelyUnlocked(): Boolean {
    val guard = getSystemService(KeyguardManager::class.java)
    return guard.isDeviceSecure && !guard.isDeviceLocked && !guard.isKeyguardLocked
}

@RequiresApi(30)
internal fun Context.strongBiometricAvailable() =
    getSystemService(BiometricManager::class.java)
        .canAuthenticate(BiometricManager.Authenticators.BIOMETRIC_STRONG) == BiometricManager.BIOMETRIC_SUCCESS

@RequiresApi(30)
internal fun BiometricPrompt.Builder.requireStrongBiometric(context: Context, cancel: () -> Unit) =
    setAllowedAuthenticators(BiometricManager.Authenticators.BIOMETRIC_STRONG)
        .setConfirmationRequired(true)
        .setNegativeButton("Cancel", context.mainExecutor) { _, _ -> cancel() }

/** The launcher receives only a prompt intent. A successful prompt approves one private broadcast. */
class WidgetCommandActivity : Activity() {
    private var active: CancellationSignal? = null
    private val timeout = Runnable { dismiss() }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        if (savedInstanceState != null || intent.action != PreWarmScheduler.ACTION_WIDGET_COMMAND) finish()
    }

    override fun onResume() {
        super.onResume()
        if (isFinishing || active != null) return
        if (!securelyUnlocked()) return dismiss()
        if (Build.VERSION.SDK_INT < 30 || !strongBiometricAvailable()) {
            Toast.makeText(this, "Widget commands require Android 11 and an enrolled strong biometric.", Toast.LENGTH_LONG).show()
            return dismiss()
        }
        val car = intent.data?.host ?: return dismiss()
        val widget = intent.getIntExtra(AppWidgetManager.EXTRA_APPWIDGET_ID, AppWidgetManager.INVALID_APPWIDGET_ID)
        val command = intent.getStringExtra(PreWarmScheduler.EXTRA_CMD) ?: return dismiss()
        val title = when (command) {
            "LOCK" -> "Lock doors"
            "CLIMATE_TOGGLE" -> "Toggle climate"
            "WARMUP_PRESET" -> "Start warm-up"
            else -> return dismiss()
        }
        val book = GarageBook(this)
        if (widget == AppWidgetManager.INVALID_APPWIDGET_ID || car !in book.keys() ||
            book.widget(widget) != car || book.conflict(car) || !Vault(CarContext(this, car)).backgroundReady) return dismiss()

        val generation = book.access(car).generation
        val signal = CancellationSignal()
        active = signal
        val deadline = SystemClock.elapsedRealtime() + 60_000L
        window.decorView.postDelayed(timeout, 60_000L)
        try {
            BiometricPrompt.Builder(this).setTitle(title).setSubtitle(book.commandLabel(car) ?: "Open Genesis")
                .requireStrongBiometric(this, ::dismiss).build()
                .authenticate(signal, mainExecutor, object : BiometricPrompt.AuthenticationCallback() {
                    override fun onAuthenticationSucceeded(result: BiometricPrompt.AuthenticationResult) {
                        if (active !== signal || isFinishing) return
                        active = null
                        val now = SystemClock.elapsedRealtime()
                        val biometric = result.authenticationType == BiometricPrompt.AUTHENTICATION_RESULT_TYPE_BIOMETRIC
                        if (OwnerAccess.acceptsBiometric(securelyUnlocked(), biometric, now, deadline) &&
                            book.widget(widget) == car && book.access(car).acceptsWork(generation) && !book.conflict(car)) {
                            val approved = Intent(this@WidgetCommandActivity, PreWarmReceiver::class.java)
                                .setAction(PreWarmScheduler.ACTION_WIDGET_COMMAND)
                                .setData(intent.data)
                                .putExtra(AppWidgetManager.EXTRA_APPWIDGET_ID, widget)
                                .putExtra(PreWarmScheduler.EXTRA_CMD, command)
                                .putExtra(EXTRA_APPROVAL, widgetApprovals.issue(car, widget, command, now))
                            sendBroadcast(approved)
                        }
                        dismiss()
                    }

                    override fun onAuthenticationError(code: Int, message: CharSequence) {
                        if (active === signal) dismiss()
                    }
                })
        } catch (_: RuntimeException) {
            dismiss()
        }
    }

    private fun dismiss() {
        window.decorView.removeCallbacks(timeout)
        val signal = active
        active = null
        signal?.cancel()
        finish()
    }

    override fun onStop() {
        dismiss()
        super.onStop()
    }
}
