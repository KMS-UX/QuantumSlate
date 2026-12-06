package com.quantumslate.dashboard.ui.theme

import androidx.compose.ui.graphics.Color


// Minimalist Theme Colors
val MinimalistBackground = Color(0xFFFFFFFF)
val MinimalistSurface = Color(0xFFF5F5F5)
val MinimalistPrimary = Color(0xFF000000)
val MinimalistOnPrimary = Color(0xFFFFFFFF)
val MinimalistOnBackground = Color(0xFF1A1A1A)

// Dark Minimalist Theme Colors
val DarkMinimalistBackground = Color(0xFF000000)
val DarkMinimalistSurface = Color(0xFF1A1A1A)
val DarkMinimalistPrimary = Color(0xFFFFFFFF)
val DarkMinimalistOnPrimary = Color(0xFF000000)
val DarkMinimalistOnBackground = Color(0xFFE0E0E0)

// Retro Newspaper Theme Colors
val RetroBackground = Color(0xFFF4E4BC)
val RetroSurface = Color(0xFFE8D4A0)
val RetroPrimary = Color(0xFF3B2F2F)
val RetroAccent = Color(0xFF8B4513)
val RetroOnBackground = Color(0xFF2C2416)

// Data Dense Theme Colors
val DataDenseBackground = Color(0xFFFAFAFA)
val DataDenseSurface = Color(0xFFFFFFFF)
val DataDensePrimary = Color(0xFF1976D2)
val DataDenseSecondary = Color(0xFF388E3C)
val DataDenseWarning = Color(0xFFF57C00)
val DataDenseError = Color(0xFFD32F2F)

// ==================== QuantumEffect Theme Colors ====================
//
// Ported verbatim from the Quantum Effect Design System's `tokens/colors.css`
// (project 2d830ed5-c3ae-4368-91f3-19902e2737a7) so this mode matches the game's
// own palette rather than an invented approximation.

// Base surfaces — near-black blue-violet void
val QeVoid0 = Color(0xFF04060D)
val QeVoid1 = Color(0xFF070B16)
val QeVoid2 = Color(0xFF0B1020)
val QeVoid3 = Color(0xFF101729)
val QeVoid4 = Color(0xFF161F36)

// Foreground
val QeFg1 = Color(0xFFE8ECF4)
val QeFg2 = Color(0xFF9AA6BD)
val QeFg3 = Color(0xFF5D6A85)

// Accents
val QeQuantumPurple = Color(0xFFA855F7)
val QeTeal = Color(0xFF2DD4CF)
val QeElectricBlue = Color(0xFF4F83F7)
val QeAtomGold = Color(0xFFF0B429)
val QeAlertRed = Color(0xFFE5484D)
val QeSuccessGreen = Color(0xFF7EDE4E)
val QeEmberOrange = Color(0xFFF07F2E)

// Borders
val QeBorderPanel = Color(0xFF1D2740)
val QeBorderBright = Color(0xFF2E3D63)

// Stat bars
val QeBarTrack = Color(0xFF0A0E1A)
val QeBarHp = Color(0xFFE5484D)
val QeBarHpHi = Color(0xFFFF7A45)
val QeBarEp = Color(0xFF2B5CD9)
val QeBarEpHi = Color(0xFF38C8F0)
val QeBarXp = Color(0xFFC78A12)
val QeBarXpHi = Color(0xFFF0B429)

// ==================== Cosmic Theme Colors ====================
//
// An observatory at night rather than a spacecraft HUD: warm off-white type on deep indigo,
// with a single amber accent standing in for red-light working illumination. Deliberately
// distinct from QuantumEffect, which occupies the same dark end of the range but is cooler,
// higher-contrast and pixel-styled.

val CosmicNight0 = Color(0xFF080A18)
val CosmicNight1 = Color(0xFF0E1224)
val CosmicNight2 = Color(0xFF161B33)
val CosmicNight3 = Color(0xFF222A46)

val CosmicStarlight = Color(0xFFF2EFE6)
val CosmicStarlightDim = Color(0xFFA7A899)

val CosmicAmber = Color(0xFFE8A33D)
val CosmicViolet = Color(0xFF7C6BC4)
val CosmicCyan = Color(0xFF5BC0BE)
val CosmicRust = Color(0xFFC65D3B)
