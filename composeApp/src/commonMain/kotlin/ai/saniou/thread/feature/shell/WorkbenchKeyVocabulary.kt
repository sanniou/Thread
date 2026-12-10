package ai.saniou.thread.feature.shell

import androidx.compose.ui.input.key.Key

/**
 * The persistable key vocabulary. Names, not platform key codes: the same spec
 * resolves to the same physical key on macOS, Windows and Linux.
 */
internal val workbenchKeyNames: List<Pair<Key, String>> = buildList {
    add(Key.Zero to "0")
    add(Key.One to "1")
    add(Key.Two to "2")
    add(Key.Three to "3")
    add(Key.Four to "4")
    add(Key.Five to "5")
    add(Key.Six to "6")
    add(Key.Seven to "7")
    add(Key.Eight to "8")
    add(Key.Nine to "9")
    listOf(
        Key.A to "A", Key.B to "B", Key.C to "C", Key.D to "D", Key.E to "E",
        Key.F to "F", Key.G to "G", Key.H to "H", Key.I to "I", Key.J to "J",
        Key.K to "K", Key.L to "L", Key.M to "M", Key.N to "N", Key.O to "O",
        Key.P to "P", Key.Q to "Q", Key.R to "R", Key.S to "S", Key.T to "T",
        Key.U to "U", Key.V to "V", Key.W to "W", Key.X to "X", Key.Y to "Y",
        Key.Z to "Z",
    ).forEach { add(it) }
    listOf(
        Key.Comma to ",", Key.Period to ".", Key.Slash to "/", Key.Backslash to "\\",
        Key.Minus to "-", Key.Equals to "=", Key.LeftBracket to "[",
        Key.RightBracket to "]", Key.Semicolon to ";", Key.Apostrophe to "'",
        Key.Grave to "`", Key.Spacebar to "Space", Key.Tab to "Tab",
        Key.Escape to "Esc", Key.Delete to "Del", Key.Backspace to "Backspace",
        Key.MoveHome to "Home", Key.MoveEnd to "End",
        Key.PageUp to "PageUp", Key.PageDown to "PageDown",
        Key.DirectionUp to "Up", Key.DirectionDown to "Down",
        Key.DirectionLeft to "Left", Key.DirectionRight to "Right",
        // The hardware/media back key is a default chord; it stays decodable even
        // though the capture sheet will rarely see it on desktop.
        Key.Back to "Back",
    ).forEach { add(it) }
    listOf(
        Key.F1 to "F1", Key.F2 to "F2", Key.F3 to "F3", Key.F4 to "F4",
        Key.F5 to "F5", Key.F6 to "F6", Key.F7 to "F7", Key.F8 to "F8",
        Key.F9 to "F9", Key.F10 to "F10", Key.F11 to "F11", Key.F12 to "F12",
    ).forEach { add(it) }
}
