package ai.saniou.coreui.v2.platform

actual fun threadPrimaryModifierLabel(): String {
    val os = System.getProperty("os.name").orEmpty().lowercase()
    return if (os.contains("mac") || os.contains("darwin")) "⌘" else "Ctrl"
}
