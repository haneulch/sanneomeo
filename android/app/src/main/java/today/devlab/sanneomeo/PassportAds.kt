package today.devlab.sanneomeo

import android.content.Context
import android.util.Log
import androidx.activity.ComponentActivity
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.lifecycleScope
import com.google.android.libraries.ads.mobile.sdk.MobileAds
import com.google.android.libraries.ads.mobile.sdk.common.AdRequest
import com.google.android.libraries.ads.mobile.sdk.common.RequestConfiguration
import com.google.android.libraries.ads.mobile.sdk.common.PreloadConfiguration
import com.google.android.libraries.ads.mobile.sdk.initialization.InitializationConfig
import com.google.android.libraries.ads.mobile.sdk.interstitial.InterstitialAdPreloader
import com.google.android.ump.ConsentInformation
import com.google.android.ump.ConsentRequestParameters
import com.google.android.ump.UserMessagingPlatform
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

class PassportAds(private val activity: ComponentActivity) {
    private val consent = UserMessagingPlatform.getConsentInformation(activity)
    private val prefs = activity.getSharedPreferences("passport_ads", Context.MODE_PRIVATE)
    private val unitId = BuildConfig.PASSPORT_AD_UNIT
    private var prepareJob: Job? = null
    private var preloading = false
    private var closed = false
    var privacyOptionsRequired by mutableStateOf(false)
        private set

    fun requestConsent() {
        consent.requestConsentInfoUpdate(
            activity,
            ConsentRequestParameters.Builder().build(),
            {
                if (!closed && !activity.isFinishing) {
                    UserMessagingPlatform.loadAndShowConsentFormIfRequired(activity) { refresh() }
                }
            },
            { error ->
                Log.i("PassportAds", "Consent update unavailable: ${error.errorCode}")
                refresh()
            },
        )
    }

    fun showPrivacyOptions() {
        stopPreloading()
        UserMessagingPlatform.showPrivacyOptionsForm(activity) { refresh() }
    }

    private fun refresh() {
        if (closed || activity.isFinishing) return
        privacyOptionsRequired = consent.privacyOptionsRequirementStatus ==
            ConsentInformation.PrivacyOptionsRequirementStatus.REQUIRED
        if (!consent.canRequestAds()) {
            stopPreloading()
            return
        }
        if (preloading || prepareJob?.isActive == true) return
        prepareJob = activity.lifecycleScope.launch {
            withContext(Dispatchers.IO) { initializeSdk(activity.applicationContext) }
            if (consent.canRequestAds() && !activity.isFinishing) {
                val request = AdRequest.Builder(unitId).build()
                preloading = InterstitialAdPreloader.start(unitId, PreloadConfiguration(request))
            }
        }
    }

    fun onPassportEntry() {
        val count = (prefs.getInt("entries", 0) + 1) % 5
        prefs.edit().putInt("entries", count).apply()
        if (count == 0 && preloading && consent.canRequestAds() &&
            activity.lifecycle.currentState.isAtLeast(Lifecycle.State.RESUMED)) {
            InterstitialAdPreloader.pollAd(unitId)?.show(activity)
        }
    }

    private fun stopPreloading() {
        prepareJob?.cancel()
        if (preloading) InterstitialAdPreloader.destroy(unitId)
        preloading = false
    }

    fun close() {
        closed = true
        stopPreloading()
    }

    private companion object {
        @Synchronized
        fun initializeSdk(context: Context) {
            if (!MobileAds.isInitialized) {
                val appId = context.getString(R.string.admob_app_id)
                val requestConfig = RequestConfiguration.Builder()
                    .setCoarseLocationCollectionEnabled(false)
                    .build()
                val config = InitializationConfig.Builder(appId).setRequestConfiguration(requestConfig).build()
                MobileAds.initialize(context, config)
            }
        }
    }
}
