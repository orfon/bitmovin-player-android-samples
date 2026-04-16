package com.bitmovin.player.samples.ads.bitmovin

import android.os.Build
import android.os.Bundle
import android.widget.LinearLayout
import androidx.activity.enableEdgeToEdge
import androidx.annotation.RequiresApi
import androidx.appcompat.app.AppCompatActivity
import androidx.core.view.ViewCompat
import androidx.core.view.WindowCompat
import androidx.core.view.WindowInsetsCompat
import androidx.core.view.updatePadding
import com.bitmovin.analytics.api.AnalyticsConfig
import com.bitmovin.player.PlayerView
import com.bitmovin.player.api.PlaybackConfig
import com.bitmovin.player.api.Player
import com.bitmovin.player.api.PlayerConfig
import com.bitmovin.player.api.advertising.AdItem
import com.bitmovin.player.api.advertising.AdSource
import com.bitmovin.player.api.advertising.AdSourceType
import com.bitmovin.player.api.advertising.AdvertisingConfig
import com.bitmovin.player.api.analytics.AnalyticsPlayerConfig
import com.bitmovin.player.api.network.HttpRequestType
import com.bitmovin.player.api.network.HttpResponse
import com.bitmovin.player.api.network.NetworkConfig
import com.bitmovin.player.api.network.PreprocessHttpResponseCallback
import com.bitmovin.player.api.source.SourceConfig
import com.bitmovin.player.api.ui.PlayerViewConfig
import com.bitmovin.player.api.ui.UiConfig
import com.bitmovin.player.samples.ads.bitmovin.databinding.ActivityMainBinding
import java.util.concurrent.CompletableFuture
import java.util.concurrent.Executors
import java.util.concurrent.TimeUnit

private const val BITMOVIN_AD = "https://cdn.bitmovin.com/content/player/advertising/bitmovin-ad.xml"
private const val NO_RESPONSE_AD = "https://this-url-doesnt-exist/ad.xml"
// These are Sample Tags from https://developers.google.com/interactive-media-ads/docs/sdks/android/tags
private const val SINGLE_REDIRECT_LINEAR_AD = "https://pubads.g.doubleclick.net/gampad/ads?iu=/21775744923/external/single_ad_samples&sz=640x480&cust_params=sample_ct%3Dredirectlinear&ciu_szs=300x250%2C728x90&gdfp_req=1&output=vast&unviewed_position_start=1&env=vp&impl=s&correlator="
// long ad (30 seconds)
private const val SINGLE_SKIPPABLE_INLINE_AD = "https://ad13.adfarm1.adition.com/banner?wpt=X&ts=1772705073174&sid=4723750&p[ressort:fus,tcf-enabledpurposes:notwendige-fnwhv28z-cookies-select-basic-ads-create_ads_profile-select_personalized_ads-measure_ad_performance-measure_content_performance-market_research-improve_products-use_limited_data_to_select_content-,viewport:full,platform:web,user-agent:mozilla-5-0-x11-ubuntu-linux-x86-64-rv-147-0-gecko-20100101-firefox-147-0,test:lang,ctype:12,z1:true,sitepage:sportnewsroom-orf-at,stype:vod,scat:sport,scatid:1178,spro:fussball-oefb-cup,sproid:13886325,episodeid:14313994,duration:405364,advertisingtags:]&gdpr_consent=CQf7GgAQf7GgAAHABBENCSFgAPPgAAAAAACYIzwIQADAAVAAyACCAE4AUAAsABkADSAIoAjQBNAE4APwAgQBCACoAGqAQgAiYBFgCcAF1AMUAfYBGoCWgFfgLaAXmAxkBjYDLAHNAOqAjOBgkAEBggBBKADAAEF_xQAGAAIL_lIAMAAQX_IQAYAAgv-MAAwABBf8dABgACC_4SADAAEF_y0AGAAIL_gA.IIzwJAADAAVAAyACCAE4AUAAsABkADSAIgAjQBNAE4APwAgQBCACoAGqAQgAiYBFgCcAF1AMCAYoA-wCCQEagJaAV-AtoBeYDBAGMgMbAZYA5oB1QEZw.fnwAAAAAAAAA&gdpr=1&shb=1&userid=7379154839932896486"
private const val POST_ROLL_VMAP = "https://pubads.g.doubleclick.net/gampad/ads?iu=/21775744923/external/vmap_ad_samples&sz=640x480&cust_params=sample_ar%3Dpostonly&ciu_szs=300x250&gdfp_req=1&ad_rule=1&output=vmap&unviewed_position_start=1&env=vp&correlator="

class MainActivity : AppCompatActivity() {
    private lateinit var playerView: PlayerView
    private lateinit var binding: ActivityMainBinding

    @RequiresApi(Build.VERSION_CODES.N)
    override fun onCreate(savedInstanceState: Bundle?) {
        enableEdgeToEdge()
        super.onCreate(savedInstanceState)
        binding = ActivityMainBinding.inflate(layoutInflater)
        setContentView(binding.root)

        ViewCompat.setOnApplyWindowInsetsListener(binding.root) { view, windowInsets ->
            val insets = windowInsets.getInsets(WindowInsetsCompat.Type.systemBars())
            view.updatePadding(insets.left, insets.top, insets.right, insets.bottom)
            WindowInsetsCompat.CONSUMED
        }
        WindowCompat.getInsetsController(window, window.decorView).apply {
            isAppearanceLightStatusBars = true
            isAppearanceLightNavigationBars = true
        }

        // Create AdSources
        val bitmovinAd = AdSource(AdSourceType.Bitmovin, BITMOVIN_AD)
        val noResponseAd = AdSource(AdSourceType.Bitmovin, NO_RESPONSE_AD)
        val redirectLinearAd = AdSource(AdSourceType.Bitmovin, SINGLE_REDIRECT_LINEAR_AD)
        val skippableInlineAd = AdSource(AdSourceType.Bitmovin, SINGLE_SKIPPABLE_INLINE_AD)
        val postRollVmap = AdSource(AdSourceType.Bitmovin, POST_ROLL_VMAP)

        // Set up a pre-roll ad
        val preRoll = AdItem("pre", skippableInlineAd)

        // Set up a mid-roll waterfalling ad at 10% of the content duration
        // NOTE: AdItems containing more than one AdSource, will be executed as waterfalling ad
        val midRoll = AdItem("10%", noResponseAd, bitmovinAd)

        // Set up a post-roll ad
        val postRoll = AdItem("post", redirectLinearAd)

        // Set up a VMAP ad
        val vmapAd = AdItem("pre", postRollVmap)

        // Add the AdItems to the AdvertisingConfig
        val advertisingConfig = AdvertisingConfig(preRoll)

        val executor = Executors.newSingleThreadScheduledExecutor()

        // fake delayed media requests
        val networkConfig = NetworkConfig(
            preprocessHttpResponseCallback = PreprocessHttpResponseCallback { type, response ->

                // Delay Media-Requests only, leave other requests untouched
                val shouldDelay = listOf(
                    HttpRequestType.MediaVideo,
                    HttpRequestType.MediaAudio,
                    HttpRequestType.ManifestDash
                ).contains(type)

                if (!shouldDelay) {
                    // return immediately
                    return@PreprocessHttpResponseCallback CompletableFuture.completedFuture(response)
                }

                // return delayed
                val future = CompletableFuture<HttpResponse>()
                executor.schedule({
                    future.complete(response)
                }, 1, TimeUnit.SECONDS)

                future
            }
        )

        // Create a new PlayerConfig containing the advertising config. Ads in the AdvertisingConfig will be scheduled automatically.
        val playerConfig = PlayerConfig(
            advertisingConfig = advertisingConfig,
            networkConfig = networkConfig,
            playbackConfig = PlaybackConfig(isAutoplayEnabled = true)
        )

        // Create new Player with our PlayerConfig
        val analyticsKey = "{ANALYTICS_LICENSE_KEY}"
        val player = Player(
            this,
            playerConfig,
            AnalyticsPlayerConfig.Enabled(AnalyticsConfig(analyticsKey)),
        )

        val viewConfig = PlayerViewConfig()

        playerView = PlayerView(this, player, viewConfig).apply {
            layoutParams = LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT,
                LinearLayout.LayoutParams.MATCH_PARENT
            )
        }
        playerView.keepScreenOn = true
        player.load(SourceConfig.fromUrl("https://vod-ww.mdn.ors.at/cms-worldwide_nas/_definst_/nas/cms-worldwide/online/2026/03/20/2026-03-20_1212_in_02_80-Jahre-orange_____14316291__o__5367493346__s16057637.smil/manifest.mpd"))

        // Add PlayerView to the layout
        binding.root.addView(playerView, 0)
    }

    override fun onStart() {
        super.onStart()
        playerView.onStart()
    }

    override fun onResume() {
        super.onResume()
        playerView.onResume()
    }

    override fun onPause() {
        playerView.onPause()
        super.onPause()
    }

    override fun onStop() {
        playerView.onStop()
        super.onStop()
    }

    override fun onDestroy() {
        playerView.onDestroy()
        super.onDestroy()
    }
}
