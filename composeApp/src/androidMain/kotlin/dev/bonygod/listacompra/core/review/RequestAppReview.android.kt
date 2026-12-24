package dev.bonygod.listacompra.core.review

import android.app.Activity
import com.google.android.play.core.ktx.launchReview
import com.google.android.play.core.ktx.requestReview
import com.google.android.play.core.review.ReviewManagerFactory
import dev.bonygod.listacompra.appContext
import kotlinx.coroutines.CancellationException
import java.lang.ref.WeakReference

// @Volatile porque requestAppReview() es suspend: hoy se llama desde viewModelScope
// (Main.immediate, mismo hilo que onCreate), pero nada garantiza que siga siendo así.
@Volatile
private var activityActual: WeakReference<Activity>? = null

// launchReviewFlow exige una Activity; appContext no lo es.
internal fun registrarActivityParaResena(activity: Activity) {
    activityActual = WeakReference(activity)
}

// Se desregistra por identidad: si onCreate de la Activity nueva corriese antes del
// onDestroy de la vieja, un borrado incondicional dejaría sin Activity a la nueva.
internal fun desregistrarActivityParaResena(activity: Activity) {
    if (activityActual?.get() === activity) activityActual = null
}

actual suspend fun requestAppReview() {
    try {
        val activity = activityActual?.get() ?: return
        // La WeakReference puede devolver una Activity ya destruida que el GC aún no
        // ha recogido (rotación mientras la corrutina espera a requestReview()).
        if (activity.isFinishing || activity.isDestroyed) return
        val manager = ReviewManagerFactory.create(appContext)
        val info = manager.requestReview()
        manager.launchReview(activity, info)
    } catch (e: CancellationException) {
        throw e
    } catch (e: Exception) {
        // Cosmético: un fallo aquí no puede afectar a la pantalla.
    }
}
