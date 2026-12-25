package com.exory.keyvault

import android.content.Context
import android.content.pm.PackageManager
import android.os.Build
import java.security.MessageDigest

/** SHA-256 fingerprints of an installed app's signing certificates; empty if they cannot be read. */
@Suppress("DEPRECATION")
fun signingCerts(ctx: Context, pkg: String): Set<String> = try {
    val pm = ctx.packageManager
    val signatures = if (Build.VERSION.SDK_INT >= 28) {
        pm.getPackageInfo(pkg, PackageManager.GET_SIGNING_CERTIFICATES).signingInfo?.let {
            if (it.hasMultipleSigners()) it.apkContentsSigners else it.signingCertificateHistory
        }
    } else {
        pm.getPackageInfo(pkg, PackageManager.GET_SIGNATURES).signatures
    }
    signatures.orEmpty().map { signature ->
        MessageDigest.getInstance("SHA-256").digest(signature.toByteArray()).joinToString("") { "%02X".format(it) }
    }.toSet()
} catch (e: Exception) {
    emptySet()
}
