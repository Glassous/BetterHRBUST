package com.glassous.betterhrbust.core.ui.theme

import com.glassous.betterhrbust.core.datastore.InterfacePalette
import com.materialkolor.hct.Hct
import com.materialkolor.scheme.DynamicScheme
import com.materialkolor.scheme.SchemeMonochrome
import com.materialkolor.scheme.SchemeTonalSpot

/** Let MaterialKolor generate the complete M3 token set, not just a primary button tint. */
internal fun InterfacePalette.generateScheme(dark: Boolean): DynamicScheme? = when (this) {
    InterfacePalette.DEFAULT -> null // Keep the hand-tuned shipping scheme byte-for-byte.
    InterfacePalette.GRAPHITE -> SchemeMonochrome(Hct.fromInt(sample), dark, 0.0)
    else -> SchemeTonalSpot(Hct.fromInt(sample), dark, 0.0)
}
