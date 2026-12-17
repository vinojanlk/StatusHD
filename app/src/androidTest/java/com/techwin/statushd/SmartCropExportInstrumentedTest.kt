package com.techwin.statushd

import android.app.Application
import android.net.Uri
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import java.io.File
import androidx.core.content.FileProvider
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import java.io.FileOutputStream
import androidx.exifinterface.media.ExifInterface

@RunWith(AndroidJUnit4::class)
class SmartCropExportInstrumentedTest {

    private val context = ApplicationProvider.getApplicationContext<Application>()
    private val processor = PhotoProcessor(context)

    private fun createTestImageWithOrientation(orientation: Int, width: Int, height: Int): Uri {
        val file = File(context.cacheDir, "test_image_${System.nanoTime()}.jpg")
        val bitmap = Bitmap.createBitmap(width, height, Bitmap.Config.ARGB_8888)
        val canvas = Canvas(bitmap)
        canvas.drawColor(Color.RED)

        FileOutputStream(file).use { out ->
            bitmap.compress(Bitmap.CompressFormat.JPEG, 100, out)
        }

        val exif = ExifInterface(file.absolutePath)
        exif.setAttribute(ExifInterface.TAG_ORIENTATION, orientation.toString())
        exif.saveAttributes()

        return Uri.fromFile(file)
    }

    @Test
    fun testExportWithValidCrop_writesToMediaStore() {
        runBlocking {
            // Create 2000x2000 image
            val sourceUri = createTestImageWithOrientation(ExifInterface.ORIENTATION_NORMAL, 2000, 2000)

            // 1:1 crop, 50% size in center => 1000x1000 output
            val cropRect = CropRect(0.25, 0.25, 0.75, 0.75)

            val result = processor.preparePhoto(sourceUri, PhotoQualityMode.STATUS_HD, PhotoDestination.Single, cropRect)
            assertTrue(result is PhotoProcessingResult.Success)
            val success = result as PhotoProcessingResult.Success

            assertEquals(1000, success.outputWidth)
            assertEquals(1000, success.outputHeight)

            // Verify media store
            val cursor = context.contentResolver.query(success.outputUri, null, null, null, null)
            assertNotNull(cursor)
            assertTrue(cursor!!.moveToFirst())
            cursor.close()

            // Cleanup
            context.contentResolver.delete(success.outputUri, null, null)
        }
    }

    @Test
    fun testExportWithExifOrientation_cropsCorrectlyInPreviewSpace() {
        runBlocking {
            // Create 2000x1000 image but with 90 degree rotation => logically 1000x2000
            val sourceUri = createTestImageWithOrientation(ExifInterface.ORIENTATION_ROTATE_90, 2000, 1000)

            // Crop top half (in logical space, y from 0 to 0.5) => 1000x1000
            val cropRect = CropRect(0.0, 0.0, 1.0, 0.5)

            val result = processor.preparePhoto(sourceUri, PhotoQualityMode.STATUS_HD, PhotoDestination.Single, cropRect)
            assertTrue(result is PhotoProcessingResult.Success)
            val success = result as PhotoProcessingResult.Success

            // 1000x1000
            assertEquals(1000, success.outputWidth)
            assertEquals(1000, success.outputHeight)

            context.contentResolver.delete(success.outputUri, null, null)
        }
    }
}
