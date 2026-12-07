package ai.saniou.thread

import ai.saniou.thread.data.di.dataModule
import ai.saniou.thread.db.Database
import ai.saniou.thread.di.appModule
import ai.saniou.thread.domain.di.domainModule
import org.kodein.di.DI
import org.kodein.di.bindConstant
import org.kodein.di.bindSingleton

/**
 * The application dependency graph.
 *
 * Thread 2.0 is the only UI, so the graph holds the domain/data modules plus the
 * cross-surface platform bindings; the legacy forum/reader/feed ViewModel modules
 * were deleted with the v1 shell.
 */
fun createAppDi(databaseOverride: Database? = null) = DI {
    import(domainModule)
    import(dataModule)
    import(appModule)
    // The update checker needs the installed version, which is the same constant the About
    // page shows (guarded against gradle.properties drift by SettingsBuildInfoV2Test).
    bindConstant<String>(tag = "appVersion") {
        ai.saniou.thread.v2.settings.ThreadBuildInfoV2.VERSION
    }
    if (databaseOverride != null) {
        bindSingleton<Database>(overrides = true) { databaseOverride }
    }
}
