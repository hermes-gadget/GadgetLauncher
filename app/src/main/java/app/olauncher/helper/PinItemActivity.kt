package app.olauncher.helper

import android.appwidget.AppWidgetHost
import android.appwidget.AppWidgetManager
import android.appwidget.AppWidgetProviderInfo
import android.content.Intent
import android.content.pm.LauncherApps
import android.os.Build
import android.os.Bundle
import android.os.Process
import androidx.activity.result.contract.ActivityResultContracts
import androidx.annotation.RequiresApi
import androidx.appcompat.app.AlertDialog
import androidx.appcompat.app.AppCompatActivity
import app.olauncher.R
import app.olauncher.data.Prefs
import app.olauncher.ui.HOME_STACK
import app.olauncher.ui.STACK_CAPACITY
import app.olauncher.ui.WIDGET_HOST_ID
import app.olauncher.ui.saveStack
import app.olauncher.ui.stackIds

class PinItemActivity : AppCompatActivity() {
    private val host by lazy { AppWidgetHost(this, WIDGET_HOST_ID) }
    private val manager by lazy { AppWidgetManager.getInstance(this) }
    private var pending = AppWidgetManager.INVALID_APPWIDGET_ID
    private val bind = registerForActivityResult(ActivityResultContracts.StartActivityForResult()) {
        if (it.resultCode == RESULT_OK && Build.VERSION.SDK_INT >= 26) completeWidget()
        else finish()
    }

    @RequiresApi(26)
    private fun request() = runCatching {
        getSystemService(LauncherApps::class.java).getPinItemRequest(intent)?.takeIf { it.isValid }
    }.getOrNull()

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        if (Build.VERSION.SDK_INT < 26) return finish()
        pending = savedInstanceState?.getInt("pending") ?: AppWidgetManager.INVALID_APPWIDGET_ID
        val request = request() ?: return reject(R.string.invalid_pin_request)
        if (pending > 0) return // The system will deliver the outstanding binding result.
        when (request.requestType) {
            LauncherApps.PinItemRequest.REQUEST_TYPE_SHORTCUT -> {
                val shortcut = request.shortcutInfo ?: return reject(R.string.invalid_shortcut)
                confirm("Pin ${shortcut.shortLabel} in the app list?") {
                    val ok = runCatching { request.accept() }.getOrDefault(false)
                    showToast(if (ok) R.string.shortcut_pinned else R.string.shortcut_pin_failed)
                    finish()
                }
            }
            LauncherApps.PinItemRequest.REQUEST_TYPE_APPWIDGET -> {
                val info = request.getAppWidgetProviderInfo(this) ?: return reject(R.string.invalid_pin_request)
                if (!eligible(info)) return reject(R.string.invalid_pin_request)
                if (full()) return reject(R.string.widget_stack_full)
                confirm("Add ${info.loadLabel(packageManager)} to the home widget stack?") { bindWidget(info) }
            }
            else -> reject(R.string.pin_action_not_supported)
        }
    }

    override fun onSaveInstanceState(outState: Bundle) {
        outState.putInt("pending", pending)
        super.onSaveInstanceState(outState)
    }

    override fun onDestroy() {
        if (isFinishing && pending > 0) runCatching { host.deleteAppWidgetId(pending) }
        super.onDestroy()
    }

    private fun reject(message: Int) {
        showToast(message)
        finish()
    }

    private fun confirm(title: String, action: () -> Unit) {
        AlertDialog.Builder(this).setTitle(title)
            .setPositiveButton("Add") { _, _ -> action() }
            .setNegativeButton(android.R.string.cancel) { _, _ -> finish() }
            .setOnCancelListener { finish() }.show()
    }

    private fun eligible(info: AppWidgetProviderInfo) =
        info.profile == Process.myUserHandle() &&
            "${info.provider.packageName}|${info.profile}" !in Prefs(this).hiddenApps

    private fun full() = stackIds(HOME_STACK).count { it > 0 } >= STACK_CAPACITY

    @RequiresApi(26)
    private fun bindWidget(info: AppWidgetProviderInfo) {
        pending = runCatching { host.allocateAppWidgetId() }.getOrNull()?.takeIf { it > 0 }
            ?: return reject(R.string.invalid_pin_request)
        if (runCatching { manager.bindAppWidgetIdIfAllowed(pending, info.provider) }.getOrDefault(false)) {
            completeWidget()
            return
        }
        runCatching {
            bind.launch(Intent(AppWidgetManager.ACTION_APPWIDGET_BIND)
                .putExtra(AppWidgetManager.EXTRA_APPWIDGET_ID, pending)
                .putExtra(AppWidgetManager.EXTRA_APPWIDGET_PROVIDER, info.provider))
        }.onFailure { reject(R.string.invalid_pin_request) }
    }

    // For requestPinAppWidget the provider does its own setup via its success callback.
    @RequiresApi(26)
    private fun completeWidget() {
        val id = pending
        val request = request() ?: return reject(R.string.invalid_pin_request)
        if (full()) return reject(R.string.widget_stack_full)
        val accepted = runCatching {
            val info = manager.getAppWidgetInfo(id)
            info != null && eligible(info) && info.provider == request.getAppWidgetProviderInfo(this)?.provider &&
                request.accept(Bundle().apply { putInt(AppWidgetManager.EXTRA_APPWIDGET_ID, id) })
        }.getOrDefault(false)
        if (!accepted) return reject(R.string.invalid_pin_request)
        saveStack(HOME_STACK, stackIds(HOME_STACK) + id, id)
        pending = AppWidgetManager.INVALID_APPWIDGET_ID
        finish()
    }
}
