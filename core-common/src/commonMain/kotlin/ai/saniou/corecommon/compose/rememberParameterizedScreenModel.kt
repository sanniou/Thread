package ai.saniou.corecommon.compose

import androidx.compose.runtime.Composable
import cafe.adriel.voyager.core.model.ScreenModel
import cafe.adriel.voyager.core.model.rememberScreenModel
import cafe.adriel.voyager.core.screen.Screen
import org.kodein.di.compose.localDI
import org.kodein.di.direct
import org.kodein.di.factory

/**
 * Resolves a parameterized [ScreenModel] from the Kodein graph while keeping Voyager's
 * screen-model store identity.
 *
 * Voyager keys the store by `screen.key` (the screen class) and the [tag], so a parameterized
 * page must pass a stable, unique [tag] to get one ViewModel per route instance. The Kodein
 * binding, on the other hand, is the *untagged* `bindFactory<P, T>` in the module graph: this
 * helper calls it directly through `di.direct` instead of Voyager-Kodein's tagged lookup, which
 * would look for a binding named after the tag and fail with `DI$NotFoundException`.
 *
 * Construction stays identical to the pre-helper page code:
 * `rememberScreenModel(tag) { di.direct.factory<P, T>()(params()) }`. Pages therefore no longer
 * touch `localDI()` themselves and business dependencies remain resolved inside the factory.
 *
 * The receiver is the current [Screen] because Voyager 2.x exposes `rememberScreenModel` as a
 * `Screen` extension and has no `LocalScreen` composition local; call sites inside
 * `Screen.Content()` still read as `rememberParameterizedScreenModel(tag = ...) { params }`.
 *
 * @param tag stable route identity, byte-identical to the previous per-page tag.
 * @param params builds the factory parameter; invoked at most once per stored model.
 */
@Composable
inline fun <reified P : Any, reified T : ScreenModel> Screen.rememberParameterizedScreenModel(
    tag: String,
    noinline params: () -> P,
): T {
    val di = localDI()
    return rememberScreenModel(tag = tag) {
        di.direct.factory<P, T>()(params())
    }
}
