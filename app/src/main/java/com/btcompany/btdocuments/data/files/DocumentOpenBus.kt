package com.btcompany.btdocuments.data.files

import java.io.Serializable

/**
 * A document the app has been asked to open (from Recents/Reading taps or an
 * ACTION_VIEW intent from the system "Open with…" menu).
 *
 * Passed through an in-memory bus instead of nav-route arguments so arbitrary
 * content URIs never need percent-encoding through the navigation graph.
 */
data class OpenRequest(
    val uri: String,
    val title: String? = null,
    /** MIME hint from the launching intent; format is resolved fully in the viewer VM. */
    val mime: String? = null,
) : Serializable

class DocumentOpenBus {
    private var pending: OpenRequest? = null

    @Synchronized
    fun submit(request: OpenRequest) {
        pending = request
    }

    @Synchronized
    fun consume(): OpenRequest? {
        val current = pending
        pending = null
        return current
    }
}
