package com.techwin.statushd.ui.theme

import androidx.compose.ui.graphics.Color

// FrameForge Dark Palette
val BgDark = Color(0xFF101418)
val BgSecondary = Color(0xFF151C21)
val SurfaceDark = Color(0xFF192126)
val SurfaceElevated = Color(0xFF222D33)
val PrimaryCyanDark = Color(0xFF55D9E8)
val PrimaryPressed = Color(0xFF3CC2D1)
val SecondaryAmberDark = Color(0xFFFFBF69)
val TextPrimary = Color(0xFFF4F7F8)
val TextSecondary = Color(0xFFAEBFC6)
val TextTertiary = Color(0xFF7D9199)
val OutlineDark = Color(0xFF40535B)
val OutlineVariantDark = Color(0xFF2E3D44)

// Dark mode container tokens (100% opaque to avoid shadow bleed)
val PrimaryContainerDark = Color(0xFF12363D)
val OnPrimaryContainerDark = Color(0xFFF4F7F8)
val SecondaryContainerDark = Color(0xFF382B19)
val OnSecondaryContainerDark = Color(0xFFFFE6C2)

// FrameForge Light Palette
val BgLight = Color(0xFFF5F8F9)
val SurfaceLight = Color(0xFFFFFFFF)
val SurfaceContainerLowLight = Color(0xFFFFFFFF)
val SurfaceElevatedLight = Color(0xFFE9F1F3)
val PrimaryCyanLight = Color(0xFF087E8B)
val PrimaryContainerLight = Color(0xFFD6F0F3)
val OnPrimaryContainerLight = Color(0xFF063B42)
val SecondaryAmberLight = Color(0xFFA96312)
val SecondaryContainerLight = Color(0xFFFCEAD2)
val OnSecondaryContainerLight = Color(0xFF5C3404)
val TextPrimaryLight = Color(0xFF152329)
val TextSecondaryLight = Color(0xFF52646B)
val OutlineLight = Color(0xFFA8BCC3)
val OutlineVariantLight = Color(0xFFCEDCE0)

// Preserved semantic error/success tokens
val ErrorRed = Color(0xFFFF6470)
val SuccessGreen = Color(0xFF37DE83)
val ErrorRedLight = Color(0xFFC62839)
val ErrorContainerLight = Color(0xFFFDE8EA)
val OnErrorContainerLight = Color(0xFF8C1523)

// Semantic privacy / shield tokens (strictly for metadata-stripped sharing)
val PrivacyShieldDark = Color(0xFF56D89A)
val PrivacyContainerDark = Color(0xFF103326)
val OnPrivacyContainerDark = Color(0xFFC8F7DF)
val PrivacyShieldLight = Color(0xFF0E7A4B)
val PrivacyContainerLight = Color(0xFFD5F2E3)
val OnPrivacyContainerLight = Color(0xFF063D25)

// Hairline border tokens (8-12% opacity)
val HairlineDark = Color(0x1FF4F7F8) // ~12% white on Obsidian canvas
val HairlineLight = Color(0x1A152329) // ~10% ink on Light canvas

// Legacy token aliases mapped to FrameForge palette for seamless component compatibility
val PrimaryGreen = PrimaryCyanDark
val AccentBlue = SecondaryAmberDark
val AccentWarm = SecondaryAmberDark
val PrimaryGreenLight = PrimaryCyanLight
val AccentBlueLight = SecondaryAmberLight
val AccentWarmLight = SecondaryAmberLight
