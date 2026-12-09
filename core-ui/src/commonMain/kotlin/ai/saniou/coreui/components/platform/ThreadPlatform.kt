package ai.saniou.coreui.components.platform

/**
 * The platform's primary shortcut modifier glyph: `⌘` on Apple platforms and
 * `Ctrl` elsewhere (spec §4.3 fixes the old hard-coded `⌘` labels).
 */
expect fun threadPrimaryModifierLabel(): String
