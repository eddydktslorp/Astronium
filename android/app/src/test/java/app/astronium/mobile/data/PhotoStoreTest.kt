package app.astronium.mobile.data

import android.graphics.Bitmap
import android.media.ExifInterface
import org.junit.Assert.assertEquals
import org.junit.Assert.assertSame
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [36])
class PhotoStoreTest {
    @Test
    fun exifQuarterTurnSwapsTheBitmapDimensions() {
        val source = Bitmap.createBitmap(40, 20, Bitmap.Config.ARGB_8888)
        val rotated = PhotoStore.applyOrientation(
            source,
            ExifInterface.ORIENTATION_ROTATE_90
        )
        assertEquals(20, rotated.width)
        assertEquals(40, rotated.height)
    }

    @Test
    fun normalOrientationKeepsTheSameBitmap() {
        val source = Bitmap.createBitmap(24, 12, Bitmap.Config.ARGB_8888)
        val normal = PhotoStore.applyOrientation(
            source,
            ExifInterface.ORIENTATION_NORMAL
        )
        assertSame(source, normal)
    }
}
