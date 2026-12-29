package io.github.jpbaking.smsgateway.companion.ui

import android.content.ActivityNotFoundException
import android.content.Context
import android.content.Intent
import android.net.Uri
import android.widget.Toast
import io.github.jpbaking.smsgateway.companion.BuildConfig

/**
 * A page of the user guide in `docs/`, e.g. `"companion.md#set-up"`, on GitHub. A release build
 * links to its own tag, so the page describes the version that is installed.
 */
fun docsUrl(page: String): String =
    "https://github.com/jpbaking/sms-gateway-android/blob/${BuildConfig.DOCS_REF}/docs/$page"

/** Opens [url] in the browser, or says so if there's no browser to open it in. */
fun openUrl(context: Context, url: String) {
    try {
        context.startActivity(Intent(Intent.ACTION_VIEW, Uri.parse(url)))
    } catch (e: ActivityNotFoundException) {
        Toast.makeText(context, "No browser found to open $url", Toast.LENGTH_LONG).show()
    }
}

/** Opens [docsUrl] for [page] in the browser, or says so if there's no browser to open it in. */
fun openHelp(context: Context, page: String) = openUrl(context, docsUrl(page))
