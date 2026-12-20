package com.techwin.statushd.feature.status

import android.Manifest
import android.annotation.SuppressLint
import android.content.Context
import android.content.pm.PackageManager
import android.os.Build
import androidx.core.content.ContextCompat

enum class MediaAccessState {
    GRANTED,
    PARTIAL,
    DENIED
}

@SuppressLint("InlinedApi")
object MediaPermissionPolicy {

    fun requiredPermissions(sdkInt: Int = Build.VERSION.SDK_INT): Array<String> {
        return when {
            sdkInt >= Build.VERSION_CODES.UPSIDE_DOWN_CAKE -> arrayOf(
                Manifest.permission.READ_MEDIA_IMAGES,
                Manifest.permission.READ_MEDIA_VIDEO,
                Manifest.permission.READ_MEDIA_VISUAL_USER_SELECTED
            )
            sdkInt >= Build.VERSION_CODES.TIRAMISU -> arrayOf(
                Manifest.permission.READ_MEDIA_IMAGES,
                Manifest.permission.READ_MEDIA_VIDEO
            )
            else -> arrayOf(
                Manifest.permission.READ_EXTERNAL_STORAGE
            )
        }
    }

    fun evaluateAccessState(
        sdkInt: Int = Build.VERSION.SDK_INT,
        isGranted: (String) -> Boolean
    ): MediaAccessState {
        return when {
            sdkInt >= Build.VERSION_CODES.UPSIDE_DOWN_CAKE -> {
                val images = isGranted(Manifest.permission.READ_MEDIA_IMAGES)
                val video = isGranted(Manifest.permission.READ_MEDIA_VIDEO)
                val partial = isGranted(Manifest.permission.READ_MEDIA_VISUAL_USER_SELECTED)
                when {
                    images || video -> MediaAccessState.GRANTED
                    partial -> MediaAccessState.PARTIAL
                    else -> MediaAccessState.DENIED
                }
            }
            sdkInt >= Build.VERSION_CODES.TIRAMISU -> {
                val images = isGranted(Manifest.permission.READ_MEDIA_IMAGES)
                val video = isGranted(Manifest.permission.READ_MEDIA_VIDEO)
                if (images || video) MediaAccessState.GRANTED else MediaAccessState.DENIED
            }
            else -> {
                if (isGranted(Manifest.permission.READ_EXTERNAL_STORAGE)) {
                    MediaAccessState.GRANTED
                } else {
                    MediaAccessState.DENIED
                }
            }
        }
    }

    fun checkAccessState(context: Context, sdkInt: Int = Build.VERSION.SDK_INT): MediaAccessState {
        return evaluateAccessState(sdkInt) { permission ->
            ContextCompat.checkSelfPermission(context, permission) == PackageManager.PERMISSION_GRANTED
        }
    }

    fun hasAnyMediaAccess(state: MediaAccessState): Boolean {
        return state == MediaAccessState.GRANTED || state == MediaAccessState.PARTIAL
    }

    fun isScopedStorageEnforced(sdkInt: Int = Build.VERSION.SDK_INT): Boolean {
        return sdkInt >= Build.VERSION_CODES.Q
    }
}
