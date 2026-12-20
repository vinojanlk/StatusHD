package com.techwin.statushd

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class SmartCropGeometryTest {

    @Test
    fun `1 original full-image crop covers 0 to 1 and disables movement`() {
        val state = SmartCropGeometry.createInitialState(4000, 3000, CropAspectRatio.ORIGINAL)

        assertEquals(0.0, state.normalizedCrop.left, 1e-9)
        assertEquals(0.0, state.normalizedCrop.top, 1e-9)
        assertEquals(1.0, state.normalizedCrop.right, 1e-9)
        assertEquals(1.0, state.normalizedCrop.bottom, 1e-9)

        val availability = SmartCropGeometry.movementAvailability(state)
        assertFalse(availability.canMoveLeft)
        assertFalse(availability.canMoveRight)
        assertFalse(availability.canMoveUp)
        assertFalse(availability.canMoveDown)
        assertFalse(availability.canCenter)

        val moved = SmartCropGeometry.moveByNormalizedDelta(state, 0.25, -0.25)
        assertEquals(state.normalizedCrop, moved.normalizedCrop)
    }

    @Test
    fun `2 4000x3000 to centered 1_1 produces exact 3000x3000 crop`() {
        val state = SmartCropGeometry.createInitialState(4000, 3000, CropAspectRatio.SQUARE_1_1)

        assertEquals(0.125, state.normalizedCrop.left, 1e-9)
        assertEquals(0.0, state.normalizedCrop.top, 1e-9)
        assertEquals(0.875, state.normalizedCrop.right, 1e-9)
        assertEquals(1.0, state.normalizedCrop.bottom, 1e-9)

        val pixels = SmartCropGeometry.calculatePixelDimensions(state)
        assertEquals(500, pixels.left)
        assertEquals(0, pixels.top)
        assertEquals(3000, pixels.width)
        assertEquals(3000, pixels.height)
    }

    @Test
    fun `3 4000x3000 to centered 9_16 preserves 9_16 image-pixel aspect ratio`() {
        val state = SmartCropGeometry.createInitialState(4000, 3000, CropAspectRatio.PORTRAIT_9_16)
        val pixelWidth = state.normalizedCrop.width * 4000.0
        val pixelHeight = state.normalizedCrop.height * 3000.0

        assertEquals(9.0 / 16.0, pixelWidth / pixelHeight, 1e-6)
        assertEquals(0.0, state.normalizedCrop.top, 1e-9)
        assertEquals(1.0, state.normalizedCrop.bottom, 1e-9)
        assertEquals(1.0 - state.normalizedCrop.right, state.normalizedCrop.left, 1e-9)

        val pixels = SmartCropGeometry.calculatePixelDimensions(state)
        assertEquals(1688, pixels.width)
        assertEquals(3000, pixels.height)
    }

    @Test
    fun `4 4000x3000 to centered 4_5 produces exact 2400x3000 crop`() {
        val state = SmartCropGeometry.createInitialState(4000, 3000, CropAspectRatio.PORTRAIT_4_5)

        assertEquals(0.2, state.normalizedCrop.left, 1e-9)
        assertEquals(0.0, state.normalizedCrop.top, 1e-9)
        assertEquals(0.8, state.normalizedCrop.right, 1e-9)
        assertEquals(1.0, state.normalizedCrop.bottom, 1e-9)

        val pixels = SmartCropGeometry.calculatePixelDimensions(state)
        assertEquals(800, pixels.left)
        assertEquals(0, pixels.top)
        assertEquals(2400, pixels.width)
        assertEquals(3000, pixels.height)
    }

    @Test
    fun `5 portrait source centers tall and square crops vertically`() {
        val state11 = SmartCropGeometry.createInitialState(3000, 4000, CropAspectRatio.SQUARE_1_1)
        assertEquals(0.0, state11.normalizedCrop.left, 1e-9)
        assertEquals(1.0, state11.normalizedCrop.right, 1e-9)
        assertEquals(0.125, state11.normalizedCrop.top, 1e-9)
        assertEquals(0.875, state11.normalizedCrop.bottom, 1e-9)

        val pixels11 = SmartCropGeometry.calculatePixelDimensions(state11)
        assertEquals(3000, pixels11.width)
        assertEquals(3000, pixels11.height)
        assertEquals(0, pixels11.left)
        assertEquals(500, pixels11.top)

        val state916 = SmartCropGeometry.createInitialState(1080, 1920, CropAspectRatio.PORTRAIT_9_16)
        assertEquals(1080, SmartCropGeometry.calculatePixelDimensions(state916).width)
        assertEquals(1920, SmartCropGeometry.calculatePixelDimensions(state916).height)
    }

    @Test
    fun `6 square source fits portrait ratios horizontally and 1_1 full frame`() {
        val square = SmartCropGeometry.createInitialState(2000, 2000, CropAspectRatio.SQUARE_1_1)
        assertEquals(CropRect(0.0, 0.0, 1.0, 1.0), square.normalizedCrop)
        assertFalse(SmartCropGeometry.movementAvailability(square).canMoveLeft)
        assertFalse(SmartCropGeometry.movementAvailability(square).canMoveUp)

        val portrait45 = SmartCropGeometry.selectRatio(square, CropAspectRatio.PORTRAIT_4_5)
        val pixels45 = SmartCropGeometry.calculatePixelDimensions(portrait45)
        assertEquals(1600, pixels45.width)
        assertEquals(2000, pixels45.height)
        assertEquals(200, pixels45.left)
        assertEquals(0, pixels45.top)
    }

    @Test
    fun `7 extremely wide panorama produces valid bounded crop without overflow`() {
        val state = SmartCropGeometry.createInitialState(100_000, 10, CropAspectRatio.SQUARE_1_1)
        assertTrue(SmartCropGeometry.isWithinValidBounds(state.normalizedCrop))

        val pixels = SmartCropGeometry.calculatePixelDimensions(state)
        assertEquals(10, pixels.width)
        assertEquals(10, pixels.height)

        val large = SmartCropGeometry.createInitialState(100_000_000, 80_000_000, CropAspectRatio.PORTRAIT_9_16)
        assertTrue(SmartCropGeometry.isWithinValidBounds(large.normalizedCrop))
        val largePixels = SmartCropGeometry.calculatePixelDimensions(large)
        assertTrue(largePixels.width > 0)
        assertTrue(largePixels.height > 0)
    }

    @Test
    fun `8 extremely tall image produces valid bounded crop without overflow`() {
        val state = SmartCropGeometry.createInitialState(10, 100_000, CropAspectRatio.SQUARE_1_1)
        assertTrue(SmartCropGeometry.isWithinValidBounds(state.normalizedCrop))

        val pixels = SmartCropGeometry.calculatePixelDimensions(state)
        assertEquals(10, pixels.width)
        assertEquals(10, pixels.height)
    }

    @Test
    fun `9 one-pixel dimensions maintain valid non-zero bounds`() {
        for (ratio in CropAspectRatio.entries) {
            val state = SmartCropGeometry.createInitialState(1, 1, ratio)
            assertTrue("Bounds invalid for $ratio", SmartCropGeometry.isWithinValidBounds(state.normalizedCrop))
            val pixels = SmartCropGeometry.calculatePixelDimensions(state)
            assertEquals(1, pixels.width)
            assertEquals(1, pixels.height)
            assertEquals(0, pixels.left)
            assertEquals(0, pixels.top)
        }
    }

    @Test(expected = IllegalArgumentException::class)
    fun `10 zero width is rejected`() {
        SmartCropGeometry.createInitialState(0, 1080, CropAspectRatio.ORIGINAL)
    }

    @Test(expected = IllegalArgumentException::class)
    fun `11 zero height is rejected`() {
        SmartCropGeometry.createInitialState(1080, 0, CropAspectRatio.SQUARE_1_1)
    }

    @Test(expected = IllegalArgumentException::class)
    fun `12 negative dimensions are rejected`() {
        SmartCropGeometry.createInitialState(-100, 1080, CropAspectRatio.PORTRAIT_4_5)
    }

    @Test
    fun `13 normalized bounds stay within 0 to 1 across operations`() {
        var state = SmartCropGeometry.createInitialState(4000, 3000, CropAspectRatio.PORTRAIT_9_16)
        assertTrue(SmartCropGeometry.isWithinValidBounds(state.normalizedCrop))
        state = SmartCropGeometry.moveByNormalizedDelta(state, -5.0, -5.0)
        assertTrue(SmartCropGeometry.isWithinValidBounds(state.normalizedCrop))
        state = SmartCropGeometry.moveByNormalizedDelta(state, 10.0, 10.0)
        assertTrue(SmartCropGeometry.isWithinValidBounds(state.normalizedCrop))
    }

    @Test
    fun `14 aspect ratio preserved across repeated drags`() {
        var state = SmartCropGeometry.createInitialState(3200, 2400, CropAspectRatio.PORTRAIT_9_16)
        repeat(25) {
            state = SmartCropGeometry.moveByViewportDelta(
                current = state,
                deltaViewportXPx = 17.3f,
                deltaViewportYPx = -9.1f,
                fittedViewportWidthPx = 800f,
                fittedViewportHeightPx = 600f
            )
            val pixelWidth = state.normalizedCrop.width * state.sourceWidth
            val pixelHeight = state.normalizedCrop.height * state.sourceHeight
            assertEquals(9.0 / 16.0, pixelWidth / pixelHeight, 1e-6)
        }
    }

    @Test
    fun `15 horizontal drag shifts crop horizontally while preserving crop size`() {
        val initial = SmartCropGeometry.createInitialState(4000, 3000, CropAspectRatio.SQUARE_1_1)
        val moved = SmartCropGeometry.moveByViewportDelta(
            current = initial,
            deltaViewportXPx = 100f,
            deltaViewportYPx = 0f,
            fittedViewportWidthPx = 1000f,
            fittedViewportHeightPx = 750f
        )

        assertEquals(initial.normalizedCrop.width, moved.normalizedCrop.width, 1e-9)
        assertEquals(initial.normalizedCrop.height, moved.normalizedCrop.height, 1e-9)
        assertEquals(0.225, moved.normalizedCrop.left, 1e-9)
        assertEquals(0.975, moved.normalizedCrop.right, 1e-9)
    }

    @Test
    fun `16 vertical drag shifts crop vertically while preserving crop size`() {
        val initial = SmartCropGeometry.createInitialState(3000, 4000, CropAspectRatio.SQUARE_1_1)
        val moved = SmartCropGeometry.moveByViewportDelta(
            current = initial,
            deltaViewportXPx = 0f,
            deltaViewportYPx = -50f,
            fittedViewportWidthPx = 750f,
            fittedViewportHeightPx = 1000f
        )

        assertEquals(initial.normalizedCrop.width, moved.normalizedCrop.width, 1e-9)
        assertEquals(initial.normalizedCrop.height, moved.normalizedCrop.height, 1e-9)
        assertEquals(0.075, moved.normalizedCrop.top, 1e-9)
        assertEquals(0.825, moved.normalizedCrop.bottom, 1e-9)
    }

    @Test
    fun `17 left boundary clamp prevents escaping left edge`() {
        val initial = SmartCropGeometry.createInitialState(4000, 3000, CropAspectRatio.SQUARE_1_1)
        val clamped = SmartCropGeometry.moveByNormalizedDelta(initial, -0.9, 0.0)

        assertEquals(0.0, clamped.normalizedCrop.left, 1e-9)
        assertEquals(0.75, clamped.normalizedCrop.right, 1e-9)
        assertFalse(SmartCropGeometry.movementAvailability(clamped).canMoveLeft)
        assertTrue(SmartCropGeometry.movementAvailability(clamped).canMoveRight)
    }

    @Test
    fun `18 right boundary clamp prevents escaping right edge`() {
        val initial = SmartCropGeometry.createInitialState(4000, 3000, CropAspectRatio.SQUARE_1_1)
        val clamped = SmartCropGeometry.moveByNormalizedDelta(initial, 0.9, 0.0)

        assertEquals(0.25, clamped.normalizedCrop.left, 1e-9)
        assertEquals(1.0, clamped.normalizedCrop.right, 1e-9)
        assertTrue(SmartCropGeometry.movementAvailability(clamped).canMoveLeft)
        assertFalse(SmartCropGeometry.movementAvailability(clamped).canMoveRight)
    }

    @Test
    fun `19 top boundary clamp prevents escaping top edge`() {
        val initial = SmartCropGeometry.createInitialState(3000, 4000, CropAspectRatio.SQUARE_1_1)
        val clamped = SmartCropGeometry.moveByNormalizedDelta(initial, 0.0, -0.9)

        assertEquals(0.0, clamped.normalizedCrop.top, 1e-9)
        assertEquals(0.75, clamped.normalizedCrop.bottom, 1e-9)
        assertFalse(SmartCropGeometry.movementAvailability(clamped).canMoveUp)
        assertTrue(SmartCropGeometry.movementAvailability(clamped).canMoveDown)
    }

    @Test
    fun `20 bottom boundary clamp prevents escaping bottom edge`() {
        val initial = SmartCropGeometry.createInitialState(3000, 4000, CropAspectRatio.SQUARE_1_1)
        val clamped = SmartCropGeometry.moveByNormalizedDelta(initial, 0.0, 0.9)

        assertEquals(0.25, clamped.normalizedCrop.top, 1e-9)
        assertEquals(1.0, clamped.normalizedCrop.bottom, 1e-9)
        assertTrue(SmartCropGeometry.movementAvailability(clamped).canMoveUp)
        assertFalse(SmartCropGeometry.movementAvailability(clamped).canMoveDown)
    }

    @Test
    fun `21 reset to center restores centered crop for fixed ratio and full image for original`() {
        val initial = SmartCropGeometry.createInitialState(4000, 3000, CropAspectRatio.PORTRAIT_4_5)
        val moved = SmartCropGeometry.moveByNormalizedDelta(initial, 0.2, 0.0)
        assertTrue(SmartCropGeometry.movementAvailability(moved).canCenter)

        val reset = SmartCropGeometry.reset(moved)
        assertEquals(initial.normalizedCrop, reset.normalizedCrop)
        assertFalse(SmartCropGeometry.movementAvailability(reset).canCenter)

        val original = SmartCropGeometry.createInitialState(4000, 3000, CropAspectRatio.ORIGINAL)
        assertEquals(original.normalizedCrop, SmartCropGeometry.reset(original).normalizedCrop)
    }

    @Test
    fun `22 ratio switching recalculates centered crop for each selected ratio`() {
        var state = SmartCropGeometry.createInitialState(4000, 3000, CropAspectRatio.ORIGINAL)
        state = SmartCropGeometry.selectRatio(state, CropAspectRatio.PORTRAIT_9_16)
        assertEquals(CropAspectRatio.PORTRAIT_9_16, state.selectedRatio)
        state = SmartCropGeometry.moveByStep(state, CropMoveDirection.RIGHT)
        assertTrue(SmartCropGeometry.movementAvailability(state).canCenter)

        state = SmartCropGeometry.selectRatio(state, CropAspectRatio.SQUARE_1_1)
        assertEquals(CropAspectRatio.SQUARE_1_1, state.selectedRatio)
        assertEquals(0.125, state.normalizedCrop.left, 1e-9)
        assertEquals(0.875, state.normalizedCrop.right, 1e-9)

        state = SmartCropGeometry.selectRatio(state, CropAspectRatio.ORIGINAL)
        assertEquals(CropRect(0.0, 0.0, 1.0, 1.0), state.normalizedCrop)
    }

    @Test
    fun `23 no NaN or Infinity produced from invalid drag inputs`() {
        val initial = SmartCropGeometry.createInitialState(4000, 3000, CropAspectRatio.SQUARE_1_1)

        val nanNorm = SmartCropGeometry.moveByNormalizedDelta(initial, Double.NaN, Double.POSITIVE_INFINITY)
        assertEquals(initial.normalizedCrop, nanNorm.normalizedCrop)
        assertTrue(SmartCropGeometry.isWithinValidBounds(nanNorm.normalizedCrop))

        val nanViewport = SmartCropGeometry.moveByViewportDelta(
            current = initial,
            deltaViewportXPx = Float.NaN,
            deltaViewportYPx = Float.NEGATIVE_INFINITY,
            fittedViewportWidthPx = 0f,
            fittedViewportHeightPx = Float.NaN
        )
        assertEquals(initial.normalizedCrop, nanViewport.normalizedCrop)
        assertTrue(SmartCropGeometry.isWithinValidBounds(nanViewport.normalizedCrop))

        val fittedZero = SmartCropGeometry.calculateFittedImageRect(0f, 100f, 4000, 3000)
        assertEquals(0.0, fittedZero.width, 1e-9)
    }

    @Test
    fun `24 integer crop dimensions remain constant across valid drags and inside source bounds`() {
        var state = SmartCropGeometry.createInitialState(4000, 3000, CropAspectRatio.PORTRAIT_9_16)
        val initialPixels = SmartCropGeometry.calculatePixelDimensions(state)

        for (step in -10..10) {
            state = SmartCropGeometry.moveByNormalizedDelta(
                SmartCropGeometry.createInitialState(4000, 3000, CropAspectRatio.PORTRAIT_9_16),
                deltaNormalizedX = step * 0.05,
                deltaNormalizedY = 0.0
            )
            val pixels = SmartCropGeometry.calculatePixelDimensions(state)
            assertEquals(initialPixels.width, pixels.width)
            assertEquals(initialPixels.height, pixels.height)
            assertTrue(pixels.left >= 0)
            assertTrue(pixels.top >= 0)
            assertTrue(pixels.left + pixels.width <= 4000)
            assertTrue(pixels.top + pixels.height <= 3000)
        }
    }

    @Test
    fun `25 no URI or file path fields exist in smart crop geometry models`() {
        val allClasses = listOf(
            CropRect::class.java,
            CropAspectRatio::class.java,
            SmartCropState::class.java,
            CropPixelDimensions::class.java,
            CropMovementAvailability::class.java,
            SmartCropUiState::class.java
        )
        val fieldNames = allClasses.flatMap { cls -> cls.declaredFields.map { "${cls.simpleName}.${it.name}" } }
        assertFalse(fieldNames.any { it.contains("uri", ignoreCase = true) })
        assertFalse(fieldNames.any { it.contains("path", ignoreCase = true) })
        assertFalse(fieldNames.any { it.contains("bitmap", ignoreCase = true) })
    }

    @Test
    fun `26 configuration-friendly state preserves primitives and fitted image viewport maps letterbox accurately`() {
        val state = SmartCropGeometry.createInitialState(4000, 3000, CropAspectRatio.PORTRAIT_4_5)
        val moved = SmartCropGeometry.moveByStep(state, CropMoveDirection.LEFT)
        val restored = SmartCropState(
            sourceWidth = moved.sourceWidth,
            sourceHeight = moved.sourceHeight,
            selectedRatio = moved.selectedRatio,
            normalizedCrop = moved.normalizedCrop
        )
        assertEquals(moved, restored)

        // Portrait container (400 x 800) displaying 4:3 image (4000 x 3000) has top/bottom letterboxing
        val fitted = SmartCropGeometry.calculateFittedImageRect(
            containerWidthPx = 400f,
            containerHeightPx = 800f,
            imageWidth = 4000,
            imageHeight = 3000
        )
        assertEquals(0.0, fitted.left, 1e-6)
        assertEquals(400.0, fitted.width, 1e-6)
        assertEquals(300.0, fitted.height, 1e-6)
        assertEquals(250.0, fitted.top, 1e-6)
        assertEquals(550.0, fitted.bottom, 1e-6)
    }

    @Test
    fun `27 empty and inverted crop bounds are rejected and repaired by clampCrop`() {
        val empty = CropRect(0.5, 0.5, 0.5, 0.5)
        val inverted = CropRect(0.8, 0.7, 0.2, 0.3)
        assertFalse(SmartCropGeometry.isWithinValidBounds(empty))
        assertFalse(SmartCropGeometry.isWithinValidBounds(inverted))

        val repairedEmpty = SmartCropGeometry.clampCrop(4000, 3000, CropAspectRatio.SQUARE_1_1, empty)
        assertTrue(SmartCropGeometry.isWithinValidBounds(repairedEmpty))
        assertEquals(0.75, repairedEmpty.width, 1e-9)
        assertEquals(1.0, repairedEmpty.height, 1e-9)

        val repairedInverted = SmartCropGeometry.clampCrop(4000, 3000, CropAspectRatio.PORTRAIT_4_5, inverted)
        assertTrue(SmartCropGeometry.isWithinValidBounds(repairedInverted))
        assertEquals(0.6, repairedInverted.width, 1e-9)
        assertEquals(1.0, repairedInverted.height, 1e-9)
    }

    @Test
    fun `28 near-square large dimensions stay centered without edge drift`() {
        val state = SmartCropGeometry.createInitialState(1_000_001, 1_000_000, CropAspectRatio.SQUARE_1_1)
        val clamped = SmartCropGeometry.clampCrop(1_000_001, 1_000_000, CropAspectRatio.SQUARE_1_1, state.normalizedCrop)
        assertEquals(state.normalizedCrop.left, clamped.left, 1e-12)
        assertEquals(1.0 - clamped.right, clamped.left, 1e-12)
        assertTrue(SmartCropGeometry.isWithinValidBounds(clamped))
    }

    @Test
    fun `29 extreme and small resolutions never upscale across all ratios`() {
        val resolutions = listOf(
            320 to 240,
            500 to 500,
            100_000 to 1,
            1 to 100_000
        )
        for ((w, h) in resolutions) {
            for (ratio in CropAspectRatio.entries) {
                val state = SmartCropGeometry.createInitialState(w, h, ratio)
                assertTrue("Invalid bounds for ${w}x${h} ratio=$ratio", SmartCropGeometry.isWithinValidBounds(state.normalizedCrop))
                val pixels = SmartCropGeometry.calculatePixelDimensions(state)
                assertTrue("Width must be positive for ${w}x${h}", pixels.width >= 1)
                assertTrue("Height must be positive for ${w}x${h}", pixels.height >= 1)
                assertTrue("Must not upscale width for ${w}x${h}", pixels.width <= w)
                assertTrue("Must not upscale height for ${w}x${h}", pixels.height <= h)
                assertTrue("Crop right out of bounds for ${w}x${h}", pixels.left + pixels.width <= w)
                assertTrue("Crop bottom out of bounds for ${w}x${h}", pixels.top + pixels.height <= h)
            }
        }
    }

    @Test
    fun `30 repeated aspect ratio switching and viewport updates preserve invariants`() {
        var state = SmartCropGeometry.createInitialState(2400, 3200, CropAspectRatio.ORIGINAL)
        val ratios = CropAspectRatio.entries
        repeat(40) { step ->
            state = SmartCropGeometry.selectRatio(state, ratios[step % ratios.size])
            state = SmartCropGeometry.moveByViewportDelta(
                current = state,
                deltaViewportXPx = if (step % 2 == 0) 35f else -42f,
                deltaViewportYPx = if (step % 3 == 0) -28f else 19f,
                fittedViewportWidthPx = 600f,
                fittedViewportHeightPx = 800f
            )
            assertTrue(SmartCropGeometry.isWithinValidBounds(state.normalizedCrop))
            val pixels = SmartCropGeometry.calculatePixelDimensions(state)
            assertTrue(pixels.left >= 0 && pixels.top >= 0)
            assertTrue(pixels.width > 0 && pixels.height > 0)
            assertTrue(pixels.left + pixels.width <= state.sourceWidth)
            assertTrue(pixels.top + pixels.height <= state.sourceHeight)
        }
    }

    @Test
    fun `31 custom aspect ratio unlocks free handle dragging`() {
        var state = SmartCropGeometry.createInitialState(1000, 1000, CropAspectRatio.CUSTOM)
        val initialCrop = state.normalizedCrop

        // Drag top-left corner handle right and down
        state = SmartCropGeometry.resizeCropFrame(state, CropDragHandle.TOP_LEFT, 0.1, 0.2)
        assertEquals(CropAspectRatio.CUSTOM, state.selectedRatio)
        assertTrue(state.normalizedCrop.left > initialCrop.left)
        assertTrue(state.normalizedCrop.top > initialCrop.top)
        assertEquals(initialCrop.right, state.normalizedCrop.right, 1e-6)
        assertEquals(initialCrop.bottom, state.normalizedCrop.bottom, 1e-6)

        // Drag right edge handle right
        val beforeRightEdge = state.normalizedCrop
        state = SmartCropGeometry.resizeCropFrame(state, CropDragHandle.RIGHT_EDGE, 0.05, 0.0)
        assertEquals(CropAspectRatio.CUSTOM, state.selectedRatio)
        assertTrue(state.normalizedCrop.right > beforeRightEdge.right)
        assertEquals(beforeRightEdge.left, state.normalizedCrop.left, 1e-6)
    }

    @Test
    fun `32 manual handle dragging from preset ratio automatically switches ratio to CUSTOM`() {
        val initialPreset = SmartCropGeometry.createInitialState(3000, 4000, CropAspectRatio.SQUARE_1_1)
        assertEquals(CropAspectRatio.SQUARE_1_1, initialPreset.selectedRatio)

        // Drag bottom-right corner outwards
        val resized = SmartCropGeometry.resizeCropFrame(initialPreset, CropDragHandle.BOTTOM_RIGHT, -0.05, 0.05)
        assertEquals(CropAspectRatio.CUSTOM, resized.selectedRatio)
        assertTrue(resized.normalizedCrop.bottom > initialPreset.normalizedCrop.bottom)
    }

    @Test
    fun `33 pinch-zoom scales crop frame and automatically switches ratio to CUSTOM`() {
        val initial = SmartCropGeometry.createInitialState(2000, 1000, CropAspectRatio.SQUARE_1_1)
        val zoomedIn = SmartCropGeometry.zoomCropFrame(initial, 0.8)
        assertEquals(CropAspectRatio.CUSTOM, zoomedIn.selectedRatio)
        assertTrue(zoomedIn.normalizedCrop.width < initial.normalizedCrop.width)
        assertTrue(zoomedIn.normalizedCrop.height < initial.normalizedCrop.height)

        val zoomedOut = SmartCropGeometry.zoomCropFrame(zoomedIn, 1.25)
        assertEquals(CropAspectRatio.CUSTOM, zoomedOut.selectedRatio)
        assertTrue(zoomedOut.normalizedCrop.width > zoomedIn.normalizedCrop.width)
    }
}
