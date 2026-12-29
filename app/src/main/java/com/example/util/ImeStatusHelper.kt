package com.example.util

import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.provider.Settings
import android.view.inputmethod.InputMethodManager
import com.example.ime.VKeyInputMethodService

data class ImeActivationStatus(
    val isEnabled: Boolean = false,
    val isDefault: Boolean = false,
) {
    val completedSteps: Int
        get() = (if (isEnabled) 1 else 0) + (if (isDefault) 1 else 0)
    val isReady: Boolean
        get() = isEnabled && isDefault
}

object ImeStatusHelper {

    fun getStatus(context: Context): ImeActivationStatus {
        val imm = context.getSystemService(Context.INPUT_METHOD_SERVICE) as? InputMethodManager
            ?: return ImeActivationStatus()

        val expectedComponent = ComponentName(context, VKeyInputMethodService::class.java)
        val expectedId = expectedComponent.flattenToShortString()
        val expectedFullId = expectedComponent.flattenToString()

        val isEnabled = imm.enabledInputMethodList.any { info ->
            info.packageName == context.packageName &&
                info.serviceName == VKeyInputMethodService::class.java.name
        }

        val currentDefault = runCatching {
            Settings.Secure.getString(
                context.contentResolver,
                Settings.Secure.DEFAULT_INPUT_METHOD,
            )
        }.getOrNull().orEmpty()

        val isDefault = currentDefault == expectedId ||
            currentDefault == expectedFullId ||
            currentDefault.startsWith("${context.packageName}/")

        return ImeActivationStatus(
            isEnabled = isEnabled,
            isDefault = isDefault,
        )
    }

    fun openInputMethodSettings(context: Context): Boolean {
        return runCatching {
            val intent = Intent(Settings.ACTION_INPUT_METHOD_SETTINGS).apply {
                addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            }
            context.startActivity(intent)
            true
        }.getOrDefault(false)
    }

    fun showInputMethodPicker(context: Context): Boolean {
        val imm = context.getSystemService(Context.INPUT_METHOD_SERVICE) as? InputMethodManager
            ?: return false
        return runCatching {
            imm.showInputMethodPicker()
            true
        }.getOrDefault(false)
    }
}
