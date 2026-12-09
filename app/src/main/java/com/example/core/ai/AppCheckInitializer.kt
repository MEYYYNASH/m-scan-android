package com.example.core.ai

import android.content.Context
import android.content.Intent
import android.os.Build
import android.util.Log
import com.example.BuildConfig
import com.google.firebase.FirebaseApp
import com.google.firebase.appcheck.FirebaseAppCheck
import com.google.firebase.appcheck.debug.DebugAppCheckProviderFactory
import com.google.firebase.appcheck.recaptcha.RecaptchaAppCheckProviderFactory

private const val TAG = "AppCheckInit"

// App Check contract keys defined by the Firebase SDK and runtime harness.
private const val DEBUG_TOKEN_EXTRA = "FIREBASE_APPCHECK_DEBUG_TOKEN"
private const val DEBUG_STORE_PREFIX = "com.google.firebase.appcheck.debug.store."
private const val DEBUG_SECRET_KEY = "com.google.firebase.appcheck.debug.DEBUG_SECRET"
private const val RECAPTCHA_SITE_KEY_RES = "recaptcha_site_key"
private const val APPCHECK_STATE_PREFS = "com.meyastra.mscan.appcheck_state"
private const val HARNESS_TOKEN_VERIFIED_KEY = "harness_token_verified"

private const val APPCHECK_TOKEN_STORE_PREFIX = "com.google.firebase.appcheck.store."
private const val LAST_PROVIDER_CHOICE_KEY = "last_provider_choice"

internal enum class AppCheckProviderChoice {
    DEBUG,
    RECAPTCHA,
    UNAVAILABLE
}

/**
 * Configures FirebaseApp and Firebase App Check before any UI, ViewModel, or Firebase AI Logic call.
 * Must be called in MainActivity.onCreate() right after super.onCreate(savedInstanceState).
 */
fun configureAppCheck(context: Context, intent: Intent?) {
    try {
        val app = if (FirebaseApp.getApps(context).isEmpty()) {
            FirebaseApp.initializeApp(context)
        } else {
            FirebaseApp.getInstance()
        }
        if (app == null) {
            Log.e(TAG, "FirebaseApp.initializeApp returned null — ensure app/google-services.json is bundled.")
            return
        }

        val siteKey = resolveRecaptchaSiteKey(context)
        val choice = resolveAndPrepareAppCheckProvider(
            context = context,
            persistenceKey = app.persistenceKey,
            intent = intent,
            isDebugBuild = BuildConfig.DEBUG,
            isEmulator = isProbablyEmulator(),
            siteKey = siteKey
        )

        val appCheck = FirebaseAppCheck.getInstance()
        appCheck.setTokenAutoRefreshEnabled(true)

        when (choice) {
            AppCheckProviderChoice.DEBUG -> {
                appCheck.installAppCheckProviderFactory(
                    DebugAppCheckProviderFactory.getInstance()
                )
                Log.d(TAG, "DebugAppCheckProviderFactory installed.")
            }
            AppCheckProviderChoice.RECAPTCHA -> {
                if (!siteKey.isNullOrBlank()) {
                    appCheck.installAppCheckProviderFactory(
                        RecaptchaAppCheckProviderFactory.getInstance(siteKey)
                    )
                    Log.d(TAG, "RecaptchaAppCheckProviderFactory installed.")
                }
            }
            AppCheckProviderChoice.UNAVAILABLE -> {
                Log.e(TAG, "recaptcha_site_key string resource is missing or blank.")
            }
        }
    } catch (e: Exception) {
        Log.e(TAG, "Failed to initialize Firebase App Check", e)
    }
}

internal fun resolveAndPrepareAppCheckProvider(
    context: Context,
    persistenceKey: String,
    intent: Intent?,
    isDebugBuild: Boolean,
    isEmulator: Boolean,
    siteKey: String?
): AppCheckProviderChoice {
    val statePrefs = context.getSharedPreferences(
        APPCHECK_STATE_PREFS,
        Context.MODE_PRIVATE
    )
    val tokenStorePrefs = context.getSharedPreferences(
        "$APPCHECK_TOKEN_STORE_PREFIX$persistenceKey",
        Context.MODE_PRIVATE
    )

    fun finalizeChoice(choice: AppCheckProviderChoice): AppCheckProviderChoice {
        val previous = statePrefs.getString(LAST_PROVIDER_CHOICE_KEY, null)
        if (previous != choice.name) {
            // Clear any poisoned/cached App Check token from an earlier provider or failed run.
            tokenStorePrefs.edit().clear().commit()
            statePrefs.edit().putString(LAST_PROVIDER_CHOICE_KEY, choice.name).commit()
        }
        return choice
    }

    if (!isDebugBuild) {
        val choice = if (!siteKey.isNullOrBlank()) {
            AppCheckProviderChoice.RECAPTCHA
        } else {
            AppCheckProviderChoice.UNAVAILABLE
        }
        return finalizeChoice(choice)
    }

    val debugPrefs = context.getSharedPreferences(
        "$DEBUG_STORE_PREFIX$persistenceKey",
        Context.MODE_PRIVATE
    )
    val debugToken = intent?.getStringExtra(DEBUG_TOKEN_EXTRA)?.trim()

    if (!debugToken.isNullOrEmpty()) {
        // CRITICAL: Synchronous commit() is required before DebugAppCheckProviderFactory reads it.
        debugPrefs.edit()
            .putString(DEBUG_SECRET_KEY, debugToken)
            .commit()
        statePrefs.edit()
            .putBoolean(HARNESS_TOKEN_VERIFIED_KEY, true)
            .commit()
        Log.d(TAG, "App Check debug secret configured from launch Intent extra.")
        return finalizeChoice(AppCheckProviderChoice.DEBUG)
    }

    val hasVerifiedHarnessToken = statePrefs.getBoolean(HARNESS_TOKEN_VERIFIED_KEY, false) &&
        !debugPrefs.getString(DEBUG_SECRET_KEY, null).isNullOrEmpty()

    if (!hasVerifiedHarnessToken && !isEmulator && !siteKey.isNullOrBlank()) {
        // Firebase SDK's DebugAppCheckProvider auto-generates an unregistered random UUID on
        // first run. Clear any stale auto-generated secret so physical devices running debug/preview
        // APKs outside a test harness use reCAPTCHA Enterprise attestation instead of failing 403.
        if (debugPrefs.contains(DEBUG_SECRET_KEY)) {
            debugPrefs.edit()
                .remove(DEBUG_SECRET_KEY)
                .commit()
        }
        Log.d(TAG, "Physical device debug preview without harness token: selecting reCAPTCHA Enterprise.")
        return finalizeChoice(AppCheckProviderChoice.RECAPTCHA)
    }

    Log.w(TAG, "Using DebugAppCheckProviderFactory (emulator=$isEmulator, harnessToken=$hasVerifiedHarnessToken).")
    return finalizeChoice(AppCheckProviderChoice.DEBUG)
}

private fun resolveRecaptchaSiteKey(context: Context): String? {
    val resId = context.resources.getIdentifier(
        RECAPTCHA_SITE_KEY_RES,
        "string",
        context.packageName
    )
    if (resId == 0) return null
    return context.getString(resId).trim().takeIf { it.isNotEmpty() }
}

private fun isProbablyEmulator(): Boolean {
    return Build.FINGERPRINT.startsWith("generic") ||
        Build.FINGERPRINT.startsWith("unknown") ||
        Build.MODEL.contains("google_sdk") ||
        Build.MODEL.contains("Emulator") ||
        Build.MODEL.contains("Android SDK built for x86") ||
        Build.MANUFACTURER.contains("Genymotion") ||
        Build.PRODUCT.contains("sdk_gphone") ||
        Build.PRODUCT.contains("emulator") ||
        Build.HARDWARE.contains("goldfish") ||
        Build.HARDWARE.contains("ranchu")
}
