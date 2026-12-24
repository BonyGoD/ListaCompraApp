package dev.bonygod.listacompra.core.review

import platform.Foundation.NSNotificationCenter

// Con espacio de nombres: NotificationCenter es compartido con Firebase, AdMob y
// GoogleSignIn dentro del mismo proceso, y "AppReviewRequested" a secas colisiona facil.
private const val REVIEW_REQUESTED_NOTIFICATION = "dev.bonygod.listacompra.AppReviewRequested"

// La petición con escena (requestReview(in:)) la hace Swift: ver iOSApp.swift.
actual suspend fun requestAppReview() {
    NSNotificationCenter.defaultCenter.postNotificationName(
        REVIEW_REQUESTED_NOTIFICATION,
        `object` = null
    )
}
