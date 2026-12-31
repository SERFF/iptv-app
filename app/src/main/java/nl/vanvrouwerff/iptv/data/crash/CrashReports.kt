package nl.vanvrouwerff.iptv.data.crash

import android.content.Context
import io.sentry.SentryOptions
import io.sentry.android.core.SentryAndroid
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.launch
import nl.vanvrouwerff.iptv.BuildConfig
import nl.vanvrouwerff.iptv.data.settings.SourceConfig

/** Sends crashes and hangs to the project behind LENTRY_DSN; without a DSN it does nothing. */
object CrashReports {

    fun start(context: Context, source: Flow<SourceConfig?>, scope: CoroutineScope) {
        if (BuildConfig.LENTRY_DSN.isBlank()) return
        val scrubber = CrashScrubber()
        SentryAndroid.init(context) { options ->
            options.dsn = BuildConfig.LENTRY_DSN
            options.environment = BuildConfig.BUILD_TYPE
            options.isSendDefaultPii = false
            options.isAttachServerName = false
            options.isAttachScreenshot = false
            options.isAttachViewHierarchy = false
            // Only crashes and hangs: no usage counts, taps, system events or request logs.
            options.isEnableAutoSessionTracking = false
            options.isEnableUserInteractionBreadcrumbs = false
            options.isEnableSystemEventBreadcrumbs = false
            options.isEnableNetworkEventBreadcrumbs = false
            // A report that cannot be cleaned is not sent.
            options.beforeSend = SentryOptions.BeforeSendCallback { event, _ ->
                runCatching { scrubber.event(event) }.getOrNull()
            }
            options.beforeBreadcrumb = SentryOptions.BeforeBreadcrumbCallback { crumb, _ ->
                runCatching { scrubber.breadcrumb(crumb) }.getOrNull()
            }
        }
        scope.launch { source.collect(scrubber::protect) }
    }
}
