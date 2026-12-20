package com.techwin.statushd

import android.Manifest
import android.os.Build
import com.techwin.statushd.feature.status.MediaAccessState
import com.techwin.statushd.feature.status.MediaPermissionPolicy
import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class MediaPermissionPolicyTest {

    @Test
    fun requiredPermissions_branchByApiLevel() {
        assertArrayEquals(
            arrayOf(Manifest.permission.READ_EXTERNAL_STORAGE),
            MediaPermissionPolicy.requiredPermissions(sdkInt = Build.VERSION_CODES.S_V2)
        )
        assertArrayEquals(
            arrayOf(
                Manifest.permission.READ_MEDIA_IMAGES,
                Manifest.permission.READ_MEDIA_VIDEO
            ),
            MediaPermissionPolicy.requiredPermissions(sdkInt = Build.VERSION_CODES.TIRAMISU)
        )
        assertArrayEquals(
            arrayOf(
                Manifest.permission.READ_MEDIA_IMAGES,
                Manifest.permission.READ_MEDIA_VIDEO,
                Manifest.permission.READ_MEDIA_VISUAL_USER_SELECTED
            ),
            MediaPermissionPolicy.requiredPermissions(sdkInt = Build.VERSION_CODES.UPSIDE_DOWN_CAKE)
        )
    }

    @Test
    fun evaluateAccessState_api34HandlesFullPartialAndDenied() {
        val full = MediaPermissionPolicy.evaluateAccessState(sdkInt = Build.VERSION_CODES.UPSIDE_DOWN_CAKE) { perm ->
            perm == Manifest.permission.READ_MEDIA_IMAGES || perm == Manifest.permission.READ_MEDIA_VISUAL_USER_SELECTED
        }
        assertEquals(MediaAccessState.GRANTED, full)
        assertTrue(MediaPermissionPolicy.hasAnyMediaAccess(full))

        val partial = MediaPermissionPolicy.evaluateAccessState(sdkInt = Build.VERSION_CODES.UPSIDE_DOWN_CAKE) { perm ->
            perm == Manifest.permission.READ_MEDIA_VISUAL_USER_SELECTED
        }
        assertEquals(MediaAccessState.PARTIAL, partial)
        assertTrue(MediaPermissionPolicy.hasAnyMediaAccess(partial))

        val denied = MediaPermissionPolicy.evaluateAccessState(sdkInt = Build.VERSION_CODES.UPSIDE_DOWN_CAKE) { false }
        assertEquals(MediaAccessState.DENIED, denied)
        assertFalse(MediaPermissionPolicy.hasAnyMediaAccess(denied))
    }

    @Test
    fun evaluateAccessState_api33AndLegacyBranchCorrectly() {
        assertEquals(
            MediaAccessState.GRANTED,
            MediaPermissionPolicy.evaluateAccessState(sdkInt = Build.VERSION_CODES.TIRAMISU) {
                it == Manifest.permission.READ_MEDIA_VIDEO
            }
        )
        assertEquals(
            MediaAccessState.DENIED,
            MediaPermissionPolicy.evaluateAccessState(sdkInt = Build.VERSION_CODES.TIRAMISU) { false }
        )
        assertEquals(
            MediaAccessState.GRANTED,
            MediaPermissionPolicy.evaluateAccessState(sdkInt = Build.VERSION_CODES.Q) {
                it == Manifest.permission.READ_EXTERNAL_STORAGE
            }
        )
        assertEquals(
            MediaAccessState.DENIED,
            MediaPermissionPolicy.evaluateAccessState(sdkInt = Build.VERSION_CODES.Q) { false }
        )
    }

    @Test
    fun isScopedStorageEnforced_matchesAndroid10AndAbove() {
        assertFalse(MediaPermissionPolicy.isScopedStorageEnforced(sdkInt = Build.VERSION_CODES.P))
        assertTrue(MediaPermissionPolicy.isScopedStorageEnforced(sdkInt = Build.VERSION_CODES.Q))
        assertTrue(MediaPermissionPolicy.isScopedStorageEnforced(sdkInt = Build.VERSION_CODES.UPSIDE_DOWN_CAKE))
    }
}
