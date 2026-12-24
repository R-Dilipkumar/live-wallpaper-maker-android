package io.github.rdilipkumar.livewallpapermaker.ui

/** An enum name as people would write it: "FADE_BLACK" becomes "Fade black". */
internal fun nice(name: String) = name.lowercase().replace('_', ' ').replaceFirstChar { it.uppercase() }
