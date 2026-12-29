package io.github.greencz.pipflick.scan

import android.app.Activity
import com.google.mlkit.vision.barcode.common.Barcode
import com.google.mlkit.vision.codescanner.GmsBarcodeScannerOptions
import com.google.mlkit.vision.codescanner.GmsBarcodeScanning
import timber.log.Timber

/** Google's own screen for scanning a code. It needs no camera permission from this app. */
object CodeScanner {
    const val IS_AVAILABLE = true

    fun scan(activity: Activity, onFailure: () -> Unit, onText: (String) -> Unit) {
        val options = GmsBarcodeScannerOptions.Builder().setBarcodeFormats(Barcode.FORMAT_QR_CODE).enableAutoZoom().build()
        GmsBarcodeScanning.getClient(activity, options).startScan()
            .addOnSuccessListener { code -> code.rawValue?.let(onText) }
            .addOnFailureListener { error ->
                Timber.w(error, "The code scanner did not open")
                onFailure()
            }
    }
}
