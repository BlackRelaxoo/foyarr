package io.github.blackrelaxoo.foyarr.update

import android.annotation.SuppressLint
import android.content.Context
import android.content.pm.PackageInfo
import android.content.pm.PackageManager
import java.io.File

/**
 * Whether [apk] is Foyarr and signed with the key of the installed app. Android's installer refuses
 * anything else as well; looking first means that such a file is never handed to it.
 *
 * The old `GET_SIGNATURES` on purpose: with `GET_SIGNING_CERTIFICATES` several Android versions leave
 * the signature of a file empty, and Android 7.1 does not know it. Both sides are read the same way.
 */
@SuppressLint("PackageManagerGetSignatures")
@Suppress("DEPRECATION")
internal fun isSignedLikeThisApp(context: Context, apk: File): Boolean {
    val packages = context.packageManager
    val update = packages.getPackageArchiveInfo(apk.path, PackageManager.GET_SIGNATURES) ?: return false
    val installed = packages.getPackageInfo(context.packageName, PackageManager.GET_SIGNATURES)
    val keys = installed.keys()
    return update.packageName == installed.packageName && keys.isNotEmpty() && update.keys() == keys
}

@Suppress("DEPRECATION")
private fun PackageInfo.keys(): Set<String> = signatures.orEmpty().map { it.toCharsString() }.toSet()
