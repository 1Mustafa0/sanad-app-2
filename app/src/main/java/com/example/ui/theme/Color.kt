package com.example.ui.theme

import androidx.compose.ui.graphics.Color

// Refined Sanad Brand Palette — Midnight Sapphire, Luminous Sky & Warm Pearl
val SanadForest = Color(0xFF1E3A8A)       // Primary Royal Sapphire
val SanadForestDeep = Color(0xFF0F172A)   // Deep Midnight Navy for Hero Headers
val SanadForestNight = Color(0xFF090E1A)  // Obsidian Night Background (Dark Mode)
val SanadCream = Color(0xFFF6F8FC)        // Crisp Pearl Alabaster (Light Mode Canvas)
val SanadCreamCard = Color(0xFFFFFFFF)    // Pure Ivory-White Elevated Card
val SanadCreamMuted = Color(0xFFE8EEF7)   // Soft Mist Slate Container
val SanadSage = Color(0xFF38BDF8)         // Luminous Sky Blue Accent
val SanadMint = Color(0xFFDBEAFE)         // Soft Sky-Periwinkle Container

// Semantic Accents
val AmberWarning = Color(0xFFD97706)
val AmberContainer = Color(0xFFFEF3C7)
val OnAmberContainer = Color(0xFF78350F)

val CoralDanger = Color(0xFFDC2626)
val CoralContainer = Color(0xFFFEE2E2)
val OnCoralContainer = Color(0xFF7F1D1D)

// Light Surfaces (Airy Pearl + Royal Sapphire)
val SurfaceLight = SanadCream
val SurfaceContainerLight = SanadCreamMuted
val SurfaceCardLight = SanadCreamCard
val OnSurfaceLight = Color(0xFF0F172A)
val OnSurfaceVariantLight = Color(0xFF475569)

// Dark Surfaces (Calm Midnight Navy)
val SurfaceDark = SanadForestNight
val SurfaceContainerDark = Color(0xFF162033)
val SurfaceCardDark = Color(0xFF1B2740)
val OnSurfaceDark = Color(0xFFF1F5F9)
val OnSurfaceVariantDark = Color(0xFF94A3B8)

// Palette Aliases kept for internal module consistency
val EmeraldDeep = SanadForestDeep
val EmeraldPrimary = SanadForest
val EmeraldBright = SanadSage
val MintGlow = SanadSage
val MintContainer = SanadMint
val OnMintContainer = SanadForestDeep
val TealSecondary = Color(0xFF0284C7)
val TealContainer = Color(0xFFE0F2FE)
val OnTealContainer = Color(0xFF0C4A6E)
