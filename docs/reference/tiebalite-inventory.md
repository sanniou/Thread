# TiebaLite 4.0-dev — Reference Inventory for Thread

**Reference snapshot:** `Thread/TiebaLite-4.0-dev` @ `a6a787ca` (`refactor: complete presentation architecture and test gates`), versionName `4.0.0-beta.1`, versionCode `390100` (`TiebaLite-4.0-dev/application.properties:1-5`), GPLv3 (`TiebaLite-4.0-dev/LICENSE`).
**Purpose of this file:** a build-from-paper inventory of everything TiebaLite does and shows, so Thread can reproduce capabilities/UI without reopening the reference.
**Reading convention:** all paths are repo-relative. `SRC` below always expands to `TiebaLite-4.0-dev/app/src/main/java/com/huanchengfly/tieba/post`.

At-a-glance:

| Dimension | Count | How counted |
|---|---|---|
| Gradle modules | 1 (`:app`) | `TiebaLite-4.0-dev/settings.gradle.kts:42-43` |
| Kotlin files / Java files | 360 / 108 | `find app/src/main/java -name '*.kt'` / `'*.java'` |
| Lines (kt+java) | 72,123 | `wc -l` |
| `@Composable` functions | 334 | `grep -rn '^@Composable'` |
| Navigation destinations | 30 | `grep -rn '^@Destination'` |
| `ITiebaApi` methods | 113 | `SRC/api/interfaces/ITiebaApi.kt` |
| Unique HTTP paths | 65 | 8 Retrofit interface files; 88 annotated declarations incl. overloads |
| Protobuf schemas | 302 `.proto` in 20 dirs | `app/src/main/protos` |
| String resources | 521 | `app/src/main/res/values/strings.xml` |
| LitePal tables | 7 | `app/src/main/assets/litepal.xml` |

---

## 1. Module graph, architecture, persistence

### 1.1 Gradle / build

| Item | Value | Source |
|---|---|---|
| Root project | `TiebaLite`, single module `:app` | `TiebaLite-4.0-dev/settings.gradle.kts:42-43` |
| Application id / namespace | `com.huanchengfly.tieba.post` | `TiebaLite-4.0-dev/app/build.gradle.kts:41` |
| SDK | compile 34, min 21, target 34 | `app/build.gradle.kts:39-44` |
| Kotlin / Compose compiler | Kotlin 1.9.22, Compose compiler 1.5.8, JVM 11 | `gradle/sweet-dependency/sweet-dependency-config.yaml:39`, `app/build.gradle.kts:96,107-110` |
| Compose | Material **2** (`compose.material`; material3 commented out) | `app/build.gradle.kts:218-230` |
| Protobuf | Square Wire (`wire { sourcePath { srcDir("src/main/protos") } }`) | `app/build.gradle.kts:27-34` |
| DI | Hilt 2.46.1, kapt + KSP, `@HiltAndroidApp`, `@HiltViewModel` | `app/build.gradle.kts:8-14` |
| Navigation | Compose Destinations (`compose.destinations.core` + KSP) + navigation-compose + Accompanist `BottomSheetNavigator` | `app/build.gradle.kts:200-208` |
| Images | Sketch (`sketch.compose`, gif, okhttp) + `zoomimage.compose.sketch`; Glide remains only for legacy widgets | `app/build.gradle.kts:208-217` |
| Other | Lottie, media3 (ExoPlayer), LitePal, Retrofit + wire converter, Gson, kotlinx.serialization, ucrop, matisse, ColorPicker (godaddy + jaredrummler), AppCenter | `app/build.gradle.kts:175-330` |
| Build caveat | Code calls `Clock.System.now()` in ~10 files **without** importing `kotlinx.datetime.Clock`; no kotlinx-datetime dependency is declared. A clean build needs `kotlinx-datetime` added/imported. | `SRC/api/retrofit/RetrofitTiebaApi.kt:66`, `SRC/utils/HistoryUtil.kt:62` |

### 1.2 Package map (all under `SRC`)

| Package | Responsibility | Representative files |
|---|---|---|
| `api/` | ITiebaApi facade, enums, constants, protobuf request builders | `api/interfaces/ITiebaApi.kt`, `api/interfaces/impls/MixedTiebaApiImpl.kt`, `api/Enums.kt`, `api/HttpConstant.kt`, `api/ProtobufRequest.kt` |
| `api/retrofit/` | 8 Retrofit interface files (Mini/New/Official/Web/Hybrid/Proto/Lite/Sofire), 9 client objects, interceptors, call adapters, signed-body helpers | `api/retrofit/RetrofitTiebaApi.kt`, `api/retrofit/interfaces/*.kt`, `api/retrofit/interceptors/*.kt` |
| `api/models/` | JSON DTOs (`*Bean`) + generated protobuf wrappers + `web/` DTOs | `api/models/*.kt`, `api/models/web/*` |
| `api/retrofit/body/` | custom multipart body with per-part access (needed to sort/sign) | `api/retrofit/body/MyMultipartBody.kt` |
| `arch/` | MVI base classes, immutable holder, global event bus, paging helpers | `arch/BaseViewModel.kt`, `arch/PartialChange.kt`, `arch/GlobalEvent.kt`, `arch/BaseComposeActivity.kt` |
| `repository/` | 4 thin repositories that adapt API flows and validate payloads | `repository/PbPageRepository.kt`, `FrsPageRepository.kt`, `PersonalizedRepository.kt`, `AddPostRepository.kt` |
| `ui/page/` | 30 Compose destinations + 25 ViewModels | see §3 |
| `ui/widgets/compose/` | design-system + composite widgets (toolbar, tabs, cards, dialogs, menus, video) | see §4 |
| `ui/common/` | theme (Material2 tokens + dynamic color), prefs DSL, window size classes, content renderers | `ui/common/theme/compose/Theme.kt`, `ui/common/prefs/*`, `ui/common/PbContentRender.kt` |
| `utils/` | accounts, prefs, history, blocks, theme, images, clipboard, shortcuts, signing | `utils/AccountUtil.kt`, `utils/AppPreferencesUtils.kt`, `utils/HistoryUtil.kt`, `utils/BlockManager.kt`, `utils/ThemeUtil.kt` |
| `models/database/` | LitePal entities | `models/database/*` |
| `services/`, `receivers/`, `activities/`, `fragments/`, `adapters/`, `components/` | background jobs, legacy Activities/Views and compatibility shims | `services/NotifyJobService.kt`, `services/OKSignService.kt` |

Legacy surface is small and mostly unused by Compose: `activities/BaseActivity.kt` (338), `activities/TranslucentThemeActivity.kt` (565), `fragments/BaseFragment.kt` (242), old adapters/dialogs. Treat them as reference for edge behavior, not as UI to port.

### 1.3 Entry points and process components

| Entry point | Role | Source |
|---|---|---|
| `App` (`@HiltAndroidApp`) | Init: `ClientUtils`, WebView data dir, `LitePal.initialize`, `AccountUtil.init`, `Config.init`, AppCenter (self-build only), icon, night-mode default, clipboard/oaid lifecycle callbacks, background `BlockManager.init` + `EmoticonManager.init` | `SRC/App.kt:60-112` |
| `MainActivityV2` | Single-activity host: splash, edge-to-edge, deep links, clipboard preview dialog, OK-sign battery dialog, image-picker/activity-result launchers, global `DestinationsNavHost` in `ModalBottomSheetLayout` | `SRC/MainActivityV2.kt:159,316-345,421-505` |
| `BaseComposeActivity` | Theme + `SystemUiController` transparent bars + `LocalAccountProvider` + `LocalWindowSizeClass` | `SRC/arch/BaseComposeActivity.kt:56-95` |
| `PhotoViewActivity` | Full-screen image pager (Parcelable `PhotoViewData`) | `SRC/ui/page/photoview/PhotoViewActivity.kt:106` |
| `EditProfileActivity` | Legacy View-based profile editor | `SRC/ui/page/user/edit/EditProfileActivity.kt:105` |
| `AppFontSizeActivity` | Font-scale slider/preview | `SRC/activities/AppFontSizeActivity.kt` |
| `TranslucentThemeActivity` | Background picker (crop/blur/alpha) | `SRC/activities/TranslucentThemeActivity.kt` |
| `OKSignActivity` | Transparent trampoline that starts `OKSignService` | `SRC/activities/OKSignActivity.java` |
| `NotifyJobService` | Periodic (30 min, persisted, network-any) message-count poll → notification channels + broadcast | `SRC/services/NotifyJobService.kt:23-120`, scheduled at `SRC/MainActivityV2.kt:300-310` |
| `OKSignService` | Foreground one-key sign with progress notification; official or web signer | `SRC/services/OKSignService.kt:39-260` |
| `OKSignTileService` | Quick-settings tile | `app/src/main/AndroidManifest.xml:246-256` |
| `BootCompleteSignReceiver`, `AutoSignAlarm` | Auto sign at user time | `SRC/receivers/*` |

Manifest specifics (`app/src/main/AndroidManifest.xml`):

- `tblite` scheme on `MainActivityV2` (line 154-160); `com.baidu.tieba://unidispatch` verified filter (161-175) mapped in `SRC/MainActivityV2.kt:234-260` (`/frs?kw=`, `/pb?tid=`).
- Launcher shortcuts: OK sign, `tblite://favorite`, `tblite://search`, `tblite://notifications/...` (`app/src/main/res/xml/shortcut_new.xml`).
- Activity aliases for 4 alternate icons (`MainActivity`, `MainActivityIconThemed`, `MainActivityIconInvert`, `MainActivityIconOld`).
- FileProvider `com.huanchengfly.tieba.post.share.FileProvider` for share images.
- `usesCleartextTraffic=true` (needed for `http://c.tieba.baidu.com`).

### 1.4 DI

Only one Hilt module exists:

- `TiebaApi` module provides `ITiebaApi` → `MixedTiebaApiImpl` as `@Singleton` (`SRC/api/TiebaApi.kt:11-17`).
- All ViewModels are `@HiltViewModel` with no-arg constructors (they call the singleton directly) and are obtained via `pageViewModel()` (`SRC/arch/Extensions.kt:147,177`), which delegates to `HiltViewModelFactory`.
- No repository interfaces/DI; repositories are Kotlin `object`s.
- Composition locals replace scoped DI: `LocalAccount`, `LocalNavigator`, `LocalDestination`, `LocalNavController`, `LocalSnackbarHostState`, `LocalNotificationCountFlow`, `LocalDevicePosture`, `LocalWindowSizeClass`, `LocalExtendedColors`.

### 1.5 State architecture (MVI-lite)

```
UI ──send(Intent)──▶ BaseViewModel._intentFlow
                         │ PartialChangeProducer.toPartialChangeFlow(intents)
                         ▼
                   PartialChange (reduce(oldState))
                         │ scan + distinctUntilChanged + flowOn(IO) + stateIn(Eagerly)
                         ▼
                    uiState: StateFlow<State> ──collectPartialAsState(prop)──▶ Compose
                         │ dispatchEvent(partialChange)
                         ▼
                    uiEventFlow: Flow<UiEvent> ──onEvent<T>──▶ snackbars/navigation
```

| Primitive | Contract | Source |
|---|---|---|
| `UiState`, `UiIntent`, `UiEvent` | empty marker interfaces | `SRC/arch/UiState.kt`, `UiIntent.kt`, `UiEvent.kt` |
| `PartialChange<State>` | `fun reduce(oldState: State): State` | `SRC/arch/PartialChange.kt:3-4` |
| `PartialChangeProducer` | intent flow → partial-change flow | `SRC/arch/BaseViewModel.kt:18-20` |
| `BaseViewModel` | exposes `uiState`, `uiEventFlow`, `send()`, `initialized` flag | `SRC/arch/BaseViewModel.kt:23-70` |
| `pageViewModel()` | Hilt-aware `viewModel()` with initial intents | `SRC/arch/Extensions.kt:147-190` |
| `collectPartialAsState(prop, initial)` | per-field subscription to avoid recomposing whole screen | `SRC/arch/Extensions.kt:48-67` |
| `onEvent<T>` | collect one-shot `UiEvent` in a `DisposableEffect` | `SRC/arch/Extensions.kt:70-90` |
| `GlobalEvent` bus | cross-screen events: `AccountSwitched`, `ScrollToTop`, `Refresh(key)`, `StartSelectImages`, `SelectedImages`, `ReplySuccess`, `StartActivityForResult`, `ActivityResult` | `SRC/arch/GlobalEvent.kt:20-60` |
| `ImmutableHolder<T>` | stable wrapper so Compose sees unchanged posts/threads as equal | `SRC/arch/ComposeHolder.kt` |
| `LazyLoad(loaded)` / `ProvideShouldLoad` | defer first intent until composition/visibility | `SRC/ui/widgets/compose/LazyLoad.kt:27-95` |

Every screen ViewModel follows the same file shape (see `ThreadViewModel.kt`): `UiIntent` sealed interface, `PartialChange` sealed classes each with `reduce`, `UiState` data class, `UiEvent` sealed interface, a `PartialChangeProducer` object, and `producePartialChange()` extension functions per intent.

### 1.6 Persistence

| Store | Details | Source |
|---|---|---|
| Preferences DataStore | file `app_preferences`; migrates legacy `settings` SharedPreferences and rewrites `dark_theme=="dark"` → `"grey_dark"` | `SRC/DataStore.kt:30-53` |
| Preference API | `AppPreferencesUtils` with ~80 typed delegates (DataStore-backed) | `SRC/utils/AppPreferencesUtils.kt:30-400` |
| Relational DB | LitePal `tblite` **version 37**; tables `Account`, `Draft`, `History`, `Block`, `TopForum`, `SearchHistory`, `SearchPostHistory` | `app/src/main/assets/litepal.xml` |
| Account row | uid, name, bduss, tbs, portrait, sToken, cookie, nameShow, intro, sex, stats, birthday, tiebaUid, zid, uuid | `SRC/models/database/Account.kt` |
| Draft | `hash` (forumId/threadId/postId/subPostId) + `content`; saved on text change, deleted after send | `SRC/models/database/Draft.java`, `SRC/ui/page/reply/ReplyPage.kt:201,271-293` |
| History | type (1 forum / 2 thread), data, timestamp, count, extras JSON, avatar, username; page size 100 | `SRC/models/database/History.kt`, `SRC/utils/HistoryUtil.kt:14-17` |
| Blocks | category 10 black / 11 white, type 0 keyword-list / 1 user; keywords stored JSON | `SRC/models/database/Block.kt:14-24` |
| Top forums | ordered forum shortcuts shown on Home | `SRC/models/database/TopForum.java` |
| Legacy SharedPreferences | `webview_info` used only by the unused JS bridge | `SRC/utils/TiebaLiteJavaScript.java:43-70` |
| Image cache | Sketch disk/memory cache; “clear picture cache” in Settings | `SRC/App.kt` (SketchFactory), `SRC/ui/page/settings/more/MoreSettingsPage.kt:120-135` |

### 1.7 HTTP stack

- Retrofit + OkHttp, 60 s read/connect/write, shared `ConnectionPool(32, 5 min)` (`SRC/api/retrofit/RetrofitTiebaApi.kt:60-76`).
- Two converter stacks: JSON (`kotlinx.serialization` lenient + Gson fallback) and protobuf (`WireConverterFactory`).
- Interceptor order (JSON): per-client headers → `DropInterceptor` → `FailureResponseInterceptor` → `ForceLoginInterceptor` → `SortAndSignInterceptor("tiebaclient!!!")` → `ConnectivityInterceptor` (`RetrofitTiebaApi.kt:363-388`).
- Protobuf adds `CookieInterceptor` (captures `BAIDUID`) and `ProtoFailureResponseInterceptor` (`RetrofitTiebaApi.kt:390-412`).
- Error model: `TiebaApiException(errorCode,errorMsg)` from JSON `error_code != 0`; `TiebaNotLoggedInException` when a `force_login` endpoint is called logged-out; `NoConnectivityException` on socket/timeout/SSL; local `EmptyDataException` in `PbPageRepository` for empty payloads (`SRC/api/retrofit/exception/*`, `SRC/repository/PbPageRepository.kt:12-18`).
- Retry semantics: no automatic retries; list screens expose per-item retry (snackbar action) and full reload (state screen).

---

## 2. API / transport inventory

### 2.1 Client matrix

| Client object | Base URL | UA / identity | Auth mechanism | Converter | Used for |
|---|---|---|---|---|---|
| `NEW_TIEBA_API` | `http://c.tieba.baidu.com/` | `bdtb for Android 8.2.2`, cuid, from `baidu_appstore`, v8.2.2 | `BDUSS` common param + `stParam` + sign | JSON | inbox counts, bookmarks, reply/at lists |
| `MINI_TIEBA_API` | `http://c.tieba.baidu.com/` | `bdtb for Android 7.2.0.0`, `from=1021636m`, `subapp_type=mini`, v7.2.0.0 | cookie `ka=open`, common params, `stParam`, sign | JSON | most JSON reads (personalized, forum page, thread page, profile, like/sign) |
| `OFFICIAL_TIEBA_API` | `http://c.tieba.baidu.com/` | `bdtb for Android 12.25.1.0`, full device params | common params + `stParam` + sign | JSON | write ops (post, delete, follow, store), v11 reads |
| `WEB_TIEBA_API` | `https://tieba.baidu.com/` | web UA `tieba/11.10.8.6 skin/default`, cuid/c3_aid | full browser cookie via `AddWebCookieInterceptor`; `client_user_token=uid` | JSON | web page HTML/JSON, login info, upload base64, web reply |
| `HYBRID_TIEBA_API` | `https://tieba.baidu.com/` | web UA `tieba/12.35.1.0`, `X-Requested-With: com.baidu.tieba`, sec-fetch headers | 14-key cookie string (CUID, TBBRAND, cuid_galaxy2, SP_FW_VER, SG_FW_VER, BDUSS, STOKEN, BAIDU_WISE_UID, USER_JUMP, BDUSS_BFESS, BAIDUID, BAIDUID_BFESS, mo_originid, BAIDUZID), `no_st_params`, `no_common_params` | JSON | search (forum/thread/user) |
| `OFFICIAL_PROTOBUF_TIEBA_API` | `https://tiebac.baidu.com/` | v11 UA + `x_bd_data_type: protobuf` | multipart body with `BDUSS`/`stoken` inside protobuf `common`, sign | protobuf | personalized, concern feed, hot list, topic list, forum recommend |
| `OFFICIAL_PROTOBUF_TIEBA_V12_API` | `https://tiebac.baidu.com/` | v12 UA `tieba/12.52.1.0` | protobuf `common` + optional `stoken` part | protobuf | forum page, thread list, thread page, floor, profile, search suggestions, forum detail/rules, user posts |
| `OFFICIAL_PROTOBUF_TIEBA_POST_API` | `https://tiebac.baidu.com/` | v12-post UA `tieba/12.35.1.0` | protobuf `common` with `tbs`, `BAIDUZID` cookie | protobuf | `addPost` (reply) only |
| `SOFIRE_API` | `https://sofire.baidu.com/` | `x6/200033/12.35.1.0/4.4.1.3` | AES-CBC body + skey (RC4) | kotlinx JSON | fetch `zid` for web cookies |
| `LiteApi` | `https://github.com/` + absolute URL | `System.getProperty("http.agent")` | none | Gson | wallpaper list, streaming download |

Sources: `SRC/api/retrofit/RetrofitTiebaApi.kt:83-361`, `SRC/api/LiteApi.kt`.

### 2.2 Auth, cookies, signing, anti-bot

| Concern | Behavior | Source |
|---|---|---|
| Login | WebView to `https://wappass.baidu.com/passport?login&u=https%3A%2F%2Ftieba.baidu.com%2Findex%2Ftbwise%2Fmine`; on reaching `tieba.baidu.com/index/tbwise/*`, reads `BDUSS`, `STOKEN`, `BAIDUID` cookies, fetches account, saves + switches | `SRC/ui/page/login/LoginPage.kt:72-78,240-320` |
| Account bootstrap | `AccountUtil.fetchAccountFlow` calls `myInfo`, `loginFlow`, `initNickNameFlow`, `getUserInfoFlow`, `profileFlow`; stores into LitePal `Account` | `SRC/utils/AccountUtil.kt:142-220` |
| Multi-account | LitePal rows + `switchAccount(id)`; broadcast `ACTION_SWITCH_ACCOUNT`; recomposition via `LocalAccount` | `SRC/utils/AccountUtil.kt:40-140` |
| Cookie assembly | JSON clients: `Cookie: ka=open`, protobuf: `ka=open; CUID=…; TBBRAND=…`; web: 14-key cookie incl. `BDUSS_BFESS`, `BAIDUID_BFESS`, `BAIDUZID`, `STOKEN` (`RetrofitTiebaApi.kt:120-148`) | `RetrofitTiebaApi.kt:190-225,254-300` |
| Web cookie injection | `AddWebCookieInterceptor` replaces `Cookie` with `AccountUtil.getCookie()` unless `add_cookie=false` | `SRC/api/retrofit/interceptors/AddWebCookieInterceptor.kt` |
| Sign | Sort form/query pairs, concatenate, append `"tiebaclient!!!"`, MD5 → `sign`; multipart: sort non-file parts, sign `name=value` concatenation, append before file parts | `SRC/api/retrofit/interceptors/SortAndSignInterceptor.kt:17-92` |
| `st` anti-bot params | Random `stTime` 100..850; unless in 100..120 emits `stErrorNums=1, stMethod, stMode, stTimesNum, stTime, stSize`; suppressed with header `no_st_params: true` | `SRC/api/retrofit/interceptors/StParamInterceptor.kt:13-110` |
| Device params | `cuid`, `cuid_galaxy2`, `c3_aid`, `oaid`, `_phone_imei`, `android_id`, `sample_id`, `event_day`, `active_timestamp`, `framework_ver`, `sdk_ver`, screen w/h/density | `SRC/api/ProtobufRequest.kt:60-215`, `RetrofitTiebaApi.kt:176-225` |
| `tbs` | Comes from protobuf `anti.tbs` on thread page or account `tbs`; sent for delete/follow/sign/store | `SRC/api/models/protos/Anti.proto`, `SRC/ui/page/thread/ThreadPage.kt:644` |
| `zid` | Fetched from Sofire (`/c/11/z/100/{appKey}/{ts}/{md5}`) using AES-CBC + RC4 skey; used in web cookies | `SRC/utils/SofireUtils.kt:37-100` |
| `BDUSS` in URL | `submitDislike` and some web endpoints place secrets in query; sign interceptor handles query signing when `BDUSS` present | `SortAndSignInterceptor.kt:26-41` |

### 2.3 JSON endpoints (all declared paths)

Each row = one operation; sync/async/Flow overloads are collapsed. The 8 interface files declare 88 annotated endpoints that normalize to 65 unique path strings (plus Sofire’s dynamic `@Url` and LiteApi’s absolute URLs).

#### 2.3.1 `MiniTiebaApi` (`SRC/api/retrofit/interfaces/MiniTiebaApi.kt`) — base `http://c.tieba.baidu.com/`

| # | Path | Purpose | Key params | Response | Caller |
|---|---|---|---|---|---|
| 1 | `POST /c/f/excellent/personalized` | personalized feed (15/page) | `load_type` 1 refresh/2 more, `pn`, `page_thread_count=15`, screen | `PersonalizedBean` | `PersonalizedViewModel:72,94` |
| 2 | `POST /c/c/agree/opAgree` | like/unlike a post or thread | `thread_id`, `post_id`, `op_type` 0/1, `obj_type` 1/3, `agree_type` 2, `tbs`, `stoken` | `AgreeBean` | `ThreadViewModel:411,435`, `ForumThreadListViewModel:191`, feeds |
| 3 | `POST /c/f/forum/forumrecommend` | followed forums (legacy) | `like_forum=1`, `recommend=0`, `topic=0` | `ForumRecommend` | `HomeViewModel` (legacy path) |
| 4 | `POST /c/f/frs/page` | forum thread list | `kw`, `pn`, `sort_type` 0/1, `cid`, `is_good`, `q_type=2`, `st_type=tb_forumlist`, `rn=20` | `ForumPageBean` | legacy only |
| 5 | `POST /c/f/pb/floor` | sub-posts (楼中楼) | `kz`, `pn`, `pid`, `spid`, `rn=20` | `SubFloorListBean` | legacy only |
| 6 | `POST /c/f/forum/like` | user's followed forums | `page_no`, `page_size=50`, `uid`, `friend_uid`, `is_guest` | `UserLikeForumBean` | legacy |
| 7 | `POST /c/u/feed/userpost` | user's threads/replies | `uid`, `pn`, `is_thread`, `rn=20`, `need_content=1` | `UserPostBean` | legacy |
| 8 | `POST /c/f/pb/picpage` | image album paging | `forum_id`, `kw`, `tid`, `pic_id`, `pic_index`, `obj_type`, `prev`/`next=10`, `not_see_lz`, `q_type=2` | `PicPageBean` | `PhotoViewViewModel` |
| 9 | `POST /c/u/user/profile` | user profile (JSON) | `uid`, `need_post_count=1` | `ProfileBean` | legacy |
| 10 | `POST /c/c/forum/unlike` | unfollow forum | `fid`, `kw`, `tbs` | `CommonResponse` | `ForumViewModel` |
| 11 | `POST /c/c/forum/like` | follow forum | `fid`, `kw`, `tbs` | `LikeForumResultBean` | `ForumViewModel` |
| 12 | `POST /c/c/forum/sign` | forum check-in | `kw`, `tbs` | `SignResultBean` | `ForumViewModel` |
| 13 | `POST /c/c/bawu/delthread` | delete/hide thread | `fid`, `word`, `z`, `tbs`, `src`, `is_vipdel`, `delete_my_post` | `CommonResponse` | legacy |
| 14 | `POST /c/c/bawu/delpost` | delete post | `fid`, `word`, `z`, `pid`, `tbs`, `isfloor`, `src`, `is_vipdel`, `delete_my_post` | `CommonResponse` | legacy |
| 15 | `POST /c/s/searchpost` | in-forum search | `word`, `kw`, `pn`, `rn=30`, `only_thread`, `sm` 1 time/2 relevance | `SearchPostBean` | legacy |
| 16 | `GET /mo/q/search/user` | search user | `word`, `_client_version=8.0.8.0`, `cuid_gid` | `SearchUserBean` | legacy |
| 17 | `POST /c/f/ueg/checkjubao` | report entry URL | `category=1`, `pid`, `stoken` | `CheckReportBean` | `TiebaUtil.reportPost` |

`personalizedAsync/Flow` and `disagree/disagreeFlow` are duplicate overloads of rows 1–2.

#### 2.3.2 `NewTiebaApi` (`.../NewTiebaApi.kt`) — base `http://c.tieba.baidu.com/`

| # | Path | Purpose | Params | Response | Caller |
|---|---|---|---|---|---|
| 18 | `POST /c/s/msg` | unread counts | `bookmark=1` | `MsgBean` | `NotifyJobService:63`, `MainActivityV2` badge |
| 19 | `POST /c/f/post/threadstore` | bookmarks | `rn`, `offset`, `user_id` | `ThreadStoreBean` | `ThreadStoreViewModel` |
| 20 | `POST /c/c/post/rmstore` | remove bookmark | `tid`, `tbs` | `CommonResponse` | legacy |
| 21 | `POST /c/c/post/addstore` | add bookmark (JSON data array) | `data`, `tbs` | `CommonResponse` | legacy |
| 22 | `POST /c/u/feed/replyme` | “replies to me” | `pn` | `MessageListBean` | `NotificationsListViewModel` |
| 23 | `POST /c/u/feed/atme` | “@ me” | `pn` | `MessageListBean` | same |
| 24 | `POST /c/u/feed/agreeme` | “likes me” | `pn` | `MessageListBean` | defined, **no screen** |

#### 2.3.3 `OfficialTiebaApi` (`.../OfficialTiebaApi.kt`) — base `http://c.tieba.baidu.com/`

| # | Path | Purpose | Key params | Response | Caller |
|---|---|---|---|---|---|
| 25 | `POST /c/f/pb/page` | thread content (JSON) | `kz`, `pn` or `pid`, `last`, `r` (desc), `lz`, `st_type`, `back`, `floor_rn=3`, `rn=30`, `with_floor=1`, header `thread_id` | `ThreadContentBean` | legacy |
| 26 | `POST /c/c/excellent/submitDislike` | “not interested” | `dislike` JSON, `dislike_from=homepage`, `stoken` | `CommonResponse` | `PersonalizedViewModel:116` |
| 27 | `POST /c/c/user/unfollow` | unfollow user | `portrait`, `tbs`, `stoken`, `from_type=2` | `CommonResponse` | `UserProfileViewModel` |
| 28 | `POST /c/c/user/follow` | follow user | same | `FollowBean` | `UserProfileViewModel` |
| 29 | `POST /c/f/forum/getforumlist` | all followed forums (v11) | `BDUSS`, `stoken`, `user_id` | `GetForumListBean` | `OKSignService` |
| 30 | `POST /c/c/forum/msign` | batch sign | `forum_ids` CSV, `tbs`, `stoken`, `user_id` | `MSignBean` | `TiebaUtil` / OK sign |
| 31 | `POST /c/s/initNickname` | resolve nickname after login | `BDUSS`, `stoken` | `InitNickNameBean` | `AccountUtil` |
| 32 | `POST /c/s/login` | validate login / get uid | `bdusstoken`, `stoken`, `user_id` | `LoginBean` | `AccountUtil` |
| 33 | `POST /c/u/user/profile` | self profile (v11) | `stoken`, `tbs`, `uid` | `Profile` | `AccountUtil` |
| 34 | `POST /c/c/profile/modify` | edit profile | `birthday_show_status`, `birthday_time`, `intro` (≤500), `sex` 1/2, `nick_name`, `stoken` | `CommonResponse` | `EditProfileViewModel` |
| 35 | `POST /c/c/img/portrait` | upload avatar (multipart `pic`) | part `_client_version=11.10.8.6`, file | `CommonResponse` | `EditProfileViewModel` |
| 36 | `POST /c/f/excellent/personalized` | personalized (v11 JSON) | same as #1 | `PersonalizedBean` | legacy |
| 37 | `POST /c/c/forum/sign` | sign with fid (v11) | `fid`, `kw`, `tbs` | `SignResultBean` | `ForumViewModel` |
| 38 | `POST /c/c/forum/unfavolike` | unfollow (v11) | `fid`, `kw`, `tbs`, `stoken` | `CommonResponse` | `ForumViewModel` |
| 39 | `POST /c/f/post/threadstore` | bookmarks (v11) | `rn`, `offset`, `user_id`, `stoken` | `ThreadStoreBean` | `ThreadStoreViewModel` |
| 40 | `POST /c/s/sync` | device/app sync (unused UI) | client id, screen, build fields, md5 constants | `Sync` | defined only |
| 41 | `POST /c/c/post/add` | reply via JSON form | `content`, `fid`, `kw`, `tbs`, `tid`, `quote_id`, `repostid`, `reply_uid`, `name_show`, … | `AddPostBean` | legacy |
| 42 | `POST /c/c/post/rmstore` | remove bookmark (v11) | `tid`, `fid`, `tbs`, `stoken`, `user_id` | `CommonResponse` | `ThreadViewModel:390` |
| 43 | `POST /c/c/post/addstore` | add bookmark (v11) | `data` JSON, `stoken` | `CommonResponse` | `ThreadViewModel:367` |
| 44 | `POST /c/c/agree/opAgree` | like (v11 full params) | `thread_id`, `post_id`, `op_type`, `obj_type`, `agree_type`, `tbs`, `stoken` | `AgreeBean` | defined, unused |
| 45 | `POST /c/s/uploadPicture` | chunked image upload | multipart: `alt=json`, `chunkNo`, `forum_name`, `groupId`, `height`, `isFinish`, `is_bjh`, `pic_water_type`, `resourceId`, `saveOrigin`, `size`, `small_flow_fname`, `width`, `chunk` | `UploadPictureResultBean` | `ImageUploader` |
| 46 | `POST /c/f/ueg/checkjubao` | report check | `category`, `pid`, `stoken` | `CheckReportBean` | `TiebaUtil.reportPost` |
| 47 | `POST /c/c/bawu/delthread` | delete/hide own thread | `fid`, `word`, `z`, `tbs`, `src`, `is_vipdel`, `delete_my_thread`, `is_frs_mask` | `CommonResponse` | `ThreadViewModel:476` |
| 48 | `POST /c/c/bawu/delpost` | delete own post | `fid`, `word`, `z`, `pid`, `isfloor`, `src`, `is_vipdel`, `delete_my_post`, `tbs` | `CommonResponse` | `ThreadViewModel`, `SubPostsViewModel` |
| 49 | `POST /c/f/forum/like` | followed forums of a user (flow) | `page_no`, `page_size=50`, `uid`, `friend_uid`, `is_guest` | `UserLikeForumBean` | `UserLikeForumViewModel` |
| 50 | `POST /c/f/pb/floor` | sub-posts (JSON) | as #5 | `SubFloorListBean` | legacy |

#### 2.3.4 `WebTiebaApi` (`.../WebTiebaApi.kt`) — base `https://tieba.baidu.com/`

| # | Path | Purpose | Params | Response | Caller |
|---|---|---|---|---|---|
| 51 | `GET /mg/o/getForumHome` | followed forums (web) | `st` 0 level/1 follow order, `pn`, `rn=20`, `eqid`, `refer` | `ForumHome` | `HomeViewModel` (fallback) |
| 52 | `GET /mg/o/profile` | self profile (web) | `format=json` | `web.Profile` | `AccountUtil` legacy |
| 53 | `GET /mo/q/hotMessage/main` | hot topic main | `topic_id`, `yuren_rand`, `topic_name`, `pmy_topic_ext` | `HotTopicMainBean` | **unused** |
| 54 | `GET /mo/q/hotMessage/forum` | hot topic forums | same | `HotTopicForumBean` | **unused** |
| 55 | `GET /mo/q/hotMessage/thread` | hot topic threads | + `page`, `num=30`, `forum_id` | `HotTopicThreadBean` | **unused** |
| 56 | `GET /mo/q/hotMessage` | hot topic detail | `topic_id`, `topic_name`, `fr=newwise` | `HotTopicBean` | **unused** |
| 57 | `GET /mo/q/hotMessage/list?fr=newwise` | topic ranking list | — | `HotMessageListBean` | **unused** (topic list uses protobuf #T4) |
| 58 | `GET /f` | forum page HTML/JSON | `kw`, `pn` (**offset**, not page), `sort_type`, `cid`, `lm=4` when cid, `fr=newwise` | `ForumBean` | legacy |
| 59 | `GET /mo/q/newmoindex?need_user=1` | my info | header `cookie` | `MyInfoBean` | `AccountUtil` |
| 60 | `GET /mo/q/search/forum` | search forums | `word` | `SearchForumBean` | legacy |
| 61 | `GET /mo/q/search/thread` | search threads | `word`, `pn`, `st` 0 old/1 new/2 relevance, `tt` 1 only-thread/2 all, `ct=2` | `SearchThreadBean` | legacy |
| 62 | `POST /mo/q/cooluploadpic` | base64 image upload | field `pic` (base64), `?type=ajax&r=random` | `WebUploadPicBean` | legacy |
| 63 | `POST /mo/q/apubpost` | web reply | `co`, `_t`, `tag=11`, `upload_img_info`, `fid`, `src=1`, `word`, `tbs`, `z`, `lp=6026`, `nick_name`, `pid`, `lzl_id`, `floor`, `_BSK`, header `Referer` | `WebReplyResultBean` | legacy |

#### 2.3.5 `AppHybridTiebaApi` (`.../AppHybridTiebaApi.kt`) — base `https://tieba.baidu.com/`

| # | Path | Purpose | Params | Response | Caller |
|---|---|---|---|---|---|
| 64 | `GET /mo/q/search/forum` | search forums (hybrid) | `word`; header `Referer` = hybrid search URL | `SearchForumBean` | `SearchForumViewModel` |
| 65 | `GET /mo/q/search/thread` | search threads (hybrid) | `word`, `pn`, `st`, `tt=1`, `rn`, `fname`, `ct`, `is_use_zonghe=1`, `cv` | `SearchThreadBean` | `SearchThreadViewModel`, `ForumSearchPostViewModel` |
| 66 | `GET /mo/q/search/user` | search users (hybrid) | `word` | `SearchUserBean` | `SearchUserViewModel` |
| 67 | `GET /mo/q/newtopic/topicDetail` | topic detail | `topic_id`, `topic_name`, `is_new`, `is_share=1`, `pn`, `rn=10`, `offset`, `derivative_to_pic_id` | `TopicDetailBean` | **unused** |

Headers for 64–66: `no_st_params: true`, `no_common_params: BDUSS,STOKEN`.

#### 2.3.6 `OfficialProtobufTiebaApi` (`.../OfficialProtobufTiebaApi.kt`) — base `https://tiebac.baidu.com/`

Body = multipart `data` part (protobuf) + `_client_version` (v11 only) + `stoken` (except floor). `cmd` is in the query string. Response is Wire-decoded.

| # | Path + cmd | Purpose | Request message (key fields) | Response | Caller |
|---|---|---|---|---|---|
| T1 | `POST /c/f/excellent/personalized?cmd=309264` | personalized feed | `CommonRequest`, `app_pos`, `load_type`, `pn`, `page_thread_count=11`, `q_type=1`, screen | `PersonalizedResponse` | `PersonalizedViewModel:70,92` |
| T2 | `POST /c/f/concern/userlike?cmd=309474` | following feed | `pageTag`, `lastRequestUnix`, `followType=1`, `loadType` | `UserLikeResponse` | `ConcernViewModel:59,72` |
| T3 | `POST /c/f/forum/hotThreadList?cmd=309661` | hot thread list per tab | `tabCode`, `tabId=1` | `HotThreadListResponse` | `HotViewModel:54,66` |
| T4 | `POST /c/f/recommend/topicList?cmd=309289` | topic rankings | `call_from=newbang`, `list_type=all`, `need_tab_list=0`, `fid=0` | `TopicListResponse` | `HotTopicListViewModel:43` |
| T5 | `POST /c/f/forum/forumrecommend?cmd=303011` | followed forums | `like_forum=1`, `recommend=1`, `sort_type` 0/1, `topic=0` | `ForumRecommendResponse` | `HomeViewModel:75` |
| T6 | `POST /c/f/frs/page?cmd=301001` | forum page (v12) | `kw` URL-encoded, `pn`, `load_type`, `sort_type`, `cid`, `is_good`, `rn=90`, `rn_need=30`, `q_type=2`, `st_type=recom_flist`, `with_group=1`, header `forum_name` | `FrsPageResponse` | `ForumThreadListViewModel` |
| T7 | `POST /c/f/frs/threadlist?cmd=301002` | forum page by thread ids | `forum_id`, `forum_name`, `pn`, `thread_ids` CSV, `sort_type`, `user_id` | `ThreadListResponse` | `ForumThreadListViewModel` (load more/gap fill) |
| T8 | `POST /c/u/user/profile?cmd=303012&format=protobuf` | user profile | `friend_uid`, `is_guest`, `need_post_count=1`, `rn=20`, `has_plist=1`, `uid` (self) | `ProfileResponse` | `UserProfileViewModel` |
| T9 | `POST /c/f/pb/page?cmd=302001&format=protobuf` | thread page | `kz`, `pid`, `pn`, `r`, `lz`, `forum_id`, `mark`, `last_pid`, `back`, `rn=15`, `floor_rn=4`, `with_floor=1`, `st_type` | `PbPageResponse` | `ThreadViewModel` via `PbPageRepository` |
| T10 | `POST /c/f/pb/floor?cmd=302002&format=protobuf` | sub-posts | `kz`, `pid`, `pn`, `spid`, `forum_id`, `is_comm_reverse` | `PbFloorResponse` | `SubPostsViewModel` |
| T11 | `POST /c/c/post/add?cmd=309731&format=protobuf` | reply (App endpoint) | `content`, `fid`, `tid`, `kw`, `quote_id`, `sub_post_id`, `reply_uid`, `post_from` 13/0, `name_show`, `tbs`, `vcode_tag=12` | `AddPostResponse` | `ReplyViewModel` via `AddPostRepository` |
| T12 | `POST /c/s/searchSug?cmd=309438&format=protobuf` | search suggestions | `word`, `isforum` | `SearchSugResponse` | `SearchViewModel:119` |
| T13 | `POST /c/f/forum/getforumdetail?cmd=303021&format=protobuf` | forum detail | `forum_id` | `GetForumDetailResponse` | `ForumDetailViewModel` |
| T14 | `POST /c/f/forum/getBawuInfo?cmd=301007&format=protobuf` | moderators | `forum_id` | `GetBawuInfoResponse` | **unused** |
| T15 | `POST /c/f/forum/getLevelInfo?cmd=301005&format=protobuf` | level rules | `forum_id` | `GetLevelInfoResponse` | **unused** |
| T16 | `POST /c/f/forum/getMemberInfo?cmd=301004&format=protobuf` | member stats | `forum_id` | `GetMemberInfoResponse` | **unused** |
| T17 | `POST /c/f/forum/forumRuleDetail?cmd=309690&format=protobuf` | forum rules | `forum_id` | `ForumRuleDetailResponse` | `ForumRuleDetailViewModel:51` |
| T18 | `POST /c/u/feed/userpost?cmd=303002&format=protobuf` | user threads/replies | `uid`, `rn=20`, `pn`, `is_thread`, `need_content=1`, `is_view_card` | `UserPostResponse` | `UserPostViewModel` |
| T19 | `POST /c/u/user/getuserinfo?cmd=303024&format=protobuf` | user info (refresh) | `uid`, `scr_w` | `GetUserInfoResponse` | `AccountUtil` |
| T20 | `POST /c/f/forum/gethistoryforum?cmd=309601&format=protobuf` | forum browse history (server) | `history` | `GetHistoryForumResponse` | **unused** |

`cmd` values and paths: `SRC/api/retrofit/interfaces/OfficialProtobufTiebaApi.kt:30-127`.

### 2.4 Upload pipelines

| Mode | Trigger | Wire format | Limits | Source |
|---|---|---|---|---|
| App chunked upload | Reply with images | multipart, 512,000-byte chunks, repeated `POST /c/s/uploadPicture`; each chunk has `chunkNo`, `isFinish`, `resourceId = md5+chunkSize`, `size`, `width/height`, `saveOrigin`, `pic_water_type` | normal 5 MiB, origin 10 MiB; downscale to 1080p if >5 MiB; quality 95 | `SRC/components/ImageUploader.kt:29-175` |
| Web base64 upload | legacy path | `POST /mo/q/cooluploadpic?type=ajax&r=…`, field `pic` = base64 of file/stream | same image limits | `SRC/api/interfaces/impls/MixedTiebaApiImpl.kt:702-722` |
| Avatar | Edit profile | multipart `POST /c/c/img/portrait`, part `pic` filename `file`, plus `_client_version=11.10.8.6` | cropped square via uCrop | `MixedTiebaApiImpl.kt:925-937` |
| Watermark | All uploads | `pic_water_type`: `0` none, `1` username, `2` forum name (default `"2"`) | pref `pic_watermark_type` | `ImageUploader.kt:45-47`, `AppPreferencesUtils.kt` |
| Post body image refs | After upload | `upload_img_info` / `imgInfo` JSON built from upload response | — | `SRC/ui/page/reply/ReplyViewModel.kt` |

### 2.5 WebView / external URL endpoints

| URL | Purpose | Source |
|---|---|---|
| `https://wappass.baidu.com/passport?login&u=https%3A%2F%2Ftieba.baidu.com%2Findex%2Ftbwise%2Fmine` | login | `SRC/ui/page/login/LoginPage.kt:72-73` |
| `https://tieba.baidu.com/p/{tid}` | thread share/copy link; deep-link routing | `ThreadPage.kt:1245-1250` |
| report URL returned by `checkjubao` | opens `WebViewPage` | `SRC/utils/TiebaUtil.kt:119-137` |
| generic `WebViewPage(initialUrl)` | all external links when `useWebView` is on | `SRC/ui/page/webview/WebViewPage.kt:94` |
| `https://github.com/HuanCheng65/TiebaLite` | About → source code | `SRC/ui/page/settings/about/AboutPage.kt:102` |
| `http://static.tieba.baidu.com/tb/editor/images/client/{id}.png` | emoticon assets | `SRC/utils/EmoticonManager.kt:303` |
| `http://tb.himg.baidu.com/sys/portrait/item/{portrait}` and `.../portraith/item/...` | avatars | `SRC/utils/StringUtil.kt:154-166` |

`launchUrl` routing rules (`SRC/utils/utils.kt:151-228`):
1. `tiebaclient://…?action=preview_file&url=` → recurse; other actions toast “feature unavailable”.
2. `path == /mo/q/checkurl` → unwrap `url` query (fixes `http://https://`).
3. `tieba.baidu.com/p/{id}` → in-app `ThreadPage`.
4. Hosts `tieba.baidu.com`, `wappass.baidu.com`, `ufosdk.baidu.com`, `m.help.baidu.com` → in-app `WebViewPage`; otherwise Custom Tabs if `use_custom_tabs`, else system browser. `useWebView=true` sends **all** links to `WebViewPage`.

### 2.5.1 CDN / image / static hosts

| Host | Serves | Notes | Source |
|---|---|---|---|
| `http://tb.himg.baidu.com/sys/portrait/item/{portrait}` | small avatars | 36–56 dp avatars | `SRC/utils/StringUtil.kt:154-166` |
| `http://tb.himg.baidu.com/sys/portraith/item/{portrait}` | large avatars | profile header 96 dp | same |
| `http://static.tieba.baidu.com/tb/editor/images/client/{id}.png` | emoticon sprites | mapped from `#(name)` | `SRC/utils/EmoticonManager.kt:303` |
| `https://tiebac.baidu.com/...` | thread image `src` (protobuf) | returned directly in `PbContent.src` | `PbContent.proto` |
| `http://imgsrc.baidu.com/forum/pic/item/{file}` | original image | substituted when bigPic is `.hiphotos.`/`imgsrc.` | `SRC/api/caster/ForumBeanCaster.java:145-148` |
| `http://imgsa.baidu.com/forum/pic/item/{file}` | original image (alt CDN) | fallback for non-`imgsrc` bigPic | same |
| `http://tieba.baidu.com/voice/...` | voice messages | streamed by ExoPlayer/MediaPlayer | `Voices.kt` |

All images go through Sketch with a shared `ImagePipeline`: memory + disk cache (default Sketch policy), placeholders from `ImageUtil.getPlaceHolder`, and optional night mask. No custom CDN/proxy rewriting beyond the origin-image substitution above.

### 2.6 DoH / proxy / network switching

- **None.** No DNS-over-HTTPS, no proxy, no host failover. Two HTTP hosts are hard-coded: `c.tieba.baidu.com` (HTTP), `tiebac.baidu.com` (HTTPS), `tieba.baidu.com` (HTTPS).
- Cleartext is explicitly allowed (`usesCleartextTraffic=true`).
- Network behavior switches only at the UI level: `use_webview`, `use_custom_tabs`, and `image_load_type` (smart/origin/no-image) + `load_picture_when_scroll`.
- Connectivity is checked after failure (`ConnectivityInterceptor`), not before requests.

### 2.7 Pagination conventions

| Surface | Page unit | Default size | “has more” signal |
|---|---|---|---|
| Personalized (`/c/f/excellent/personalized`, T1) | `pn` 1-based, `load_type` 1/2 | 11–15 | response list size / `page.has_more` |
| Forum `frsPage` (T6) | `pn` 1-based | `rn=90`, `rn_need=30` | `page.has_more` |
| Forum `threadList` (T7) | `pn` 1-based | 30 | `page.has_more` |
| Thread page (T9) | `pn`, plus `pid`/`last_pid` cursor | `rn=15` | `page.has_more`, `page.new_total_page` |
| Sub-posts (T10) | `pn` 1-based | 20 | `page.has_more` |
| Bookmarks (`threadstore`) | `offset = pageSize*page` | 20 | list size |
| Notifications | `pn` | 20 | list size |
| Search threads | `pn` | 20–30 | list size |
| Concern feed (T2) | `pageTag` + `lastRequestUnix` cursor | — | `pageTag` empty |
| Image album | `pic_index` + `prev/next=10` | 10 | `picAmount` |
| User posts (T18) | `pn` | 20 | `has_more` |
| History (local) | page × 100 rows | 100 | local count |

Sources: each request builder in `SRC/api/interfaces/impls/MixedTiebaApiImpl.kt`; `Page.proto` (`page_size, offset, current_page, total_page, has_more, has_prev, new_total_page`).

### 2.8 Request/response model inventory

- JSON DTOs (~45): `SRC/api/models/*.kt` — `PersonalizedBean`, `ForumPageBean`, `ThreadContentBean`, `SubFloorListBean`, `ProfileBean`, `UserPostBean`, `ThreadStoreBean`, `MessageListBean`, `MsgBean`, `Search*Bean`, `PicPageBean`, `CommonResponse`, `AgreeBean`, `SignResultBean`, `MSignBean`, `UploadPictureResultBean`, `WebReplyResultBean`, `WebUploadPicBean`, `CheckReportBean`, `LoginBean`, `InitNickNameBean`, `GetForumListBean`, `LikeForumResultBean`, `FollowBean`, `Sync`, `Sofa/SofireResponse`, `OAID`, `ParamBean`.
- Web DTOs: `SRC/api/models/web/` — `ForumBean`, `ForumHome`, `Profile`, `HotMessageListBean`, `HotTopic*Bean`.
- Protobuf packages (generated from `app/src/main/protos/`): 20 namespaces — `addPost`, `forumRecommend`, `forumRuleDetail`, `frsPage`, `getBawuInfo`, `getForumDetail`, `getHistoryForum`, `getLevelInfo`, `getMemberInfo`, `getUserInfo`, `hotThreadList`, `pbFloor`, `pbPage`, `personalized`, `profile`, `searchSug`, `threadList`, `topicList`, `userLike`, `userPost`; messages live in root package `tieba` (`Post`, `ThreadInfo`, `User`, `SimpleForum`, `PbContent`, `Page`, `Anti`, `SubPostList`, …).
- Key rendering fields: `Post.id/floor/time/content[]/author/sub_post_number/sub_post_list/agree`, `ThreadInfo.id/title/replyNum/author/collectStatus/collectMarkPid/firstPostId/pids/agree`, `User.id/name/nameShow/portrait/level_id/bawu_type/ip/is_login`, `PbContent.type/text/link/src/bsize/originSrc/showOriginalBtn/voiceMD5/duringTime/uid`.
- Content-type mapping (`SRC/api/models/protos/Extensions.kt:222-350`): `0/9/27` text, `1` link, `2` emoticon `#(name)`, `3` image, `4` @user, `5` video, `10` voice, `20` image.

### 2.9 Error codes

`SRC/api/HttpConstant.kt:8-16`:

| Code | Meaning |
|---|---|
| `10` | network error |
| `-1` | unknown |
| `-2` | parse / empty data (`EmptyDataException`) |
| `11` | not logged in (`TiebaNotLoggedInException`) |
| `12` | login expired |
| `100` | update disabled |

Server codes are surfaced as `error_code`/`error_msg` (e.g. `TiebaApiException`), shown in snackbars with a “retry” action on like failures (`ForumThreadListPage.kt:288-304`).

---

## 3. Pages / routes inventory

### 3.1 Route table (Compose Destinations)

`@Destination` route name = function name unless noted. Generated routes live in `com.huanchengfly.tieba.post.ui.page.destinations` (KSP). Arguments are serialized by navigation.

| # | Screen | Declaration | Args | Nav style / deep link | Purpose |
|---|---|---|---|---|---|
| 1 | `MainPage` | `.../ui/page/main/MainPage.kt:95-98` | — | root, start | 4-tab app shell |
| 2 | `HomePage` | `.../ui/page/main/home/HomePage.kt:386` | `canOpenExplore`, `onOpenExplore` | embedded tab | followed-forum grid |
| 3 | `ExplorePage` | `.../ui/page/main/explore/ExplorePage.kt:113` | — | embedded tab | 关注/推荐/热榜 |
| 4 | `HotPage` | `.../ui/page/main/explore/hot/HotPage.kt:71-73` | — | destination + embedded tab | hot topics/threads |
| 5 | `NotificationsPage` | `.../ui/page/main/notifications/NotificationsPage.kt:39-45` | `initialTab: Int = 0` | `tblite://notifications/{initialTab}` | 回复/提到 |
| 6 | `UserPage` | `.../ui/page/main/user/UserPage.kt:233` | — | embedded tab | “我” |
| 7 | `ForumPage` | `.../ui/page/forum/ForumPage.kt:359-365` | `forumName: String` | `tblite://forum/{forumName}` | forum home |
| 8 | `ForumThreadListPage` | `.../ui/page/forum/threadlist/ForumThreadListPage.kt:260` | `forumId`, `forumName`, `isGood` | embedded pager page | latest/good lists |
| 9 | `ForumDetailPage` | `.../ui/page/forum/detail/ForumDetailPage.kt:59-61` | `forumId: Long` | push | forum intro/stats |
| 10 | `ForumRuleDetailPage` | `.../ui/page/forum/rule/ForumRuleDetailPage.kt:41-43` | `forumId: Long` | push | 吧规 |
| 11 | `ForumSearchPostPage` | `.../ui/page/forum/searchpost/ForumSearchPostPage.kt:202-204` | `forumName`, `forumId` | push | in-forum search |
| 12 | `ThreadPage` | `.../ui/page/thread/ThreadPage.kt:477-483` | `threadId`, `forumId?`, `postId=0`, `seeLz=false`, `sortType=0`, `from=""`, `extra?`, `threadInfo?`, `scrollToReply=false` | `tblite://thread/{threadId}` | thread reader |
| 13 | `SubPostsPage` | `.../ui/page/subposts/SubPostsPage.kt:95-97` | `threadId`, `forumId`, `postId`, `subPostId`, `loadFromSubPost` | push | 楼中楼 full screen |
| 14 | `SubPostsSheetPage` | `.../ui/page/subposts/SubPostsPage.kt:119-123` | same | bottom sheet | 楼中楼 sheet |
| 15 | `ReplyPage` | `.../ui/page/reply/ReplyPage.kt:740-742` | `forumId`, `forumName`, `threadId`, `postId?`, `subPostId?`, `replyUserId?`, `replyUserName?`, `replyUserPortrait?`, `tbs?` | bottom sheet | reply composer |
| 16 | `CopyTextDialogPage` | `.../ui/page/dialogs/CopyDialogPage.kt:46-50` | `text: String` | full-screen dialog | long-press free copy |
| 17 | `UserProfilePage` | `.../ui/page/user/UserProfilePage.kt:120-122` | `uid: Long` | push | user profile |
| 18 | `UserPostPage` | `.../ui/page/user/post/UserPostPage.kt:72` | `uid`, `isThread`, `fluid`, `enablePullRefresh` | embedded pager | user's threads/replies |
| 19 | `UserLikeForumPage` | `.../ui/page/user/likeforum/UserLikeForumPage.kt:49` | `uid`, `fluid`, `enablePullRefresh` | embedded pager | followed forums |
| 20 | `SearchPage` | `.../ui/page/search/SearchPage.kt:117-123` | — | `tblite://search` | unified search |
| 21 | `SearchForumPage` | `.../ui/page/search/forum/SearchForumPage.kt:51` | `keyword` | embedded tab | 搜吧 |
| 22 | `SearchThreadPage` | `.../ui/page/search/thread/SearchThreadPage.kt:37` | `keyword`, `initialSortType` | embedded tab | 搜贴 |
| 23 | `SearchUserPage` | `.../ui/page/search/user/SearchUserPage.kt:54` | `keyword` | embedded tab | 搜人 |
| 24 | `ThreadStorePage` | `.../ui/page/threadstore/ThreadStorePage.kt:78-84` | — | `tblite://favorite` | bookmarks |
| 25 | `HistoryPage` | `.../ui/page/history/HistoryPage.kt:44-50` | — | `tblite://history` | local history |
| 26 | `HotTopicListPage` | `.../ui/page/hottopic/list/HotTopicListPage.kt:158-160` | — | push | topic ranking |
| 27 | `LoginPage` | `.../ui/page/login/LoginPage.kt:76-78` | — | push | WebView login |
| 28 | `SettingsPage` | `.../ui/page/settings/SettingsPage.kt:106-108` | — | push | settings root |
| 29 | `BlockSettingsPage` | `.../ui/page/settings/block/BlockSettingsPage.kt:35-37` | — | push | blocking root |
| 30 | `BlockListPage` | `.../ui/page/settings/block/blocklist/BlockListPage.kt:70-72` | — | push | black/white lists |
| 31 | `CustomSettingsPage` | `.../ui/page/settings/custom/CustomSettingsPage.kt:60-62` | — | push | theme/icon/UI |
| 32 | `HabitSettingsPage` | `.../ui/page/settings/habit/HabitSettingsPage.kt:47-49` | — | push | reading habits |
| 33 | `MoreSettingsPage` | `.../ui/page/settings/more/MoreSettingsPage.kt:50-52` | — | push | webview/update/cache |
| 34 | `OKSignSettingsPage` | `.../ui/page/settings/oksign/OKSignSettingsPage.kt:53-55` | — | push | one-key sign |
| 35 | `AppThemePage` | `.../ui/page/settings/theme/AppThemePage.kt:93-95` | — | push | theme picker |
| 36 | `AboutPage` | `.../ui/page/settings/about/AboutPage.kt:45-47` | — | push | about |
| 37 | `AccountManagePage` | `.../ui/page/settings/account/AccountManagePage.kt:56-58` | — | push | multi-account |
| 38 | `WebViewPage` | `.../ui/page/webview/WebViewPage.kt:92-94` | `initialUrl: String` | push | in-app browser |
| 39 | `MonetTestPage` | `.../ui/page/MonetTestPage.kt:23-25` | — | dev | theme/color test |

Non-destination screens: `PhotoViewActivity`, `EditProfileActivity`, `AppFontSizeActivity`, `TranslucentThemeActivity`, `OKSignActivity`.

### 3.2 Main shell

#### MainPage — `SRC/ui/page/main/MainPage.kt:98`

- **Layout:** `Row { drawer | rail | Column }`; content is `MyScaffold(bottomBar = BottomNavigation)` with `LazyLoadHorizontalPager(userScrollEnabled=false)`; drawer/rail rendered by `NavigationWrapper` (`MainPage.kt:72-118`). Drawer/rail header: 56.dp account avatar + display name (logged in), then the same nav items; selected item = primary @25 % pill background.
- **Navigation model chosen by width** (`MainPage.kt:213-238`): Compact → bottom nav; Medium → navigation rail; Expanded → permanent drawer unless book posture → rail. Content position TOP for compact height, CENTER otherwise (`MainPage.kt:245-262`).
- **Items** (`MainPage.kt:163-210`): 首页 (`title_main`, animated icon `ic_animated_rounded_inventory_2`), 动态 (`title_explore`, `ic_animated_toy_fans`, hidden if `hideExplore`), 消息 (`title_notifications`, `ic_animated_rounded_notifications`, badge with unread count), 我 (`title_user`, `ic_animated_rounded_person`).
- **Interactions:** tapping current tab emits `GlobalEvent.Refresh(item.id)`; badge clears on notification tab tap; system back from any non-zero page scrolls to Home (`MainPage.kt:281-288`).
- **State:** no loading state; the shell always renders; unread count from `MainViewModel` + `NotifyJobService` broadcast.

#### HomePage — `SRC/ui/page/main/home/HomePage.kt:386`

- **Top bar:** `Toolbar` title 首页, leading account avatar (`accountNavIconIfCompact`), actions: OK-sign icon (`ic_oksign`) and list/grid toggle (`Icons.Outlined.ViewAgenda`).
- **Body:** `SearchBox` (fake input → SearchPage), then `StateScreen` → `MyLazyVerticalGrid`:
  - 经过贴吧 section (collapsible `LazyRow` of history forum chips) when `homePageShowHistoryForum` and history exists; chevron rotates 0→90°.
  - 置顶 section: `Header("置顶")` + top-forum items.
  - 关注 section (`forum_list_title` = 关注) + forum items.
  - `ForumItem` = avatar + name + level/member text; overflow/long-press menu: 置顶/取消置顶, 复制吧名, 取消关注 (confirm dialog).
- **Grid metrics:** `GridCells.Adaptive(180.dp)`, or 1 column when `listSingle` (`HomePage.kt:108-114`).
- **States:** loading skeleton grid (shimmer placeholders), empty logged-out state (Lottie astronaut + 去登录 + optional 去逛逛), empty logged-in, error screen with reload; pull-to-refresh.
- **Nav:** forum item → ForumPage; search box → SearchPage; avatar → drawer/account.

#### ExplorePage — `SRC/ui/page/main/explore/ExplorePage.kt:113`

- **Top bar:** `Toolbar` title 动态, leading account avatar, action search; custom `TabRow` inside toolbar (width 76.dp × pages) with `PagerTabIndicator`.
- **Tabs:** 关注 (only logged in), 推荐, 热门; initial tab 1 when logged in else 0 (`ExplorePage.kt:138`).
- Re-tapping active tab refreshes that tab; global `Refresh("explore")` forwards to active tab.
- **Pages:** `ConcernPage`, `PersonalizedPage`, `HotPage`.

#### ConcernPage — `.../explore/concern/ConcernPage.kt:41`

- Follow-feed of `FeedCard`s: user header, optional origin-thread card, content/media, footer actions reply/agree/share.
- Pull-to-refresh; infinite scroll via `LoadMoreLayout`; refresh key `concern`; items can be blocked (block tip replaces content).
- No own top bar (hosted by ExplorePage).

#### PersonalizedPage — `.../explore/personalized/PersonalizedPage.kt:83`

- Same feed card list; each card has a “不感兴趣” caret (`DislikeBtn.kt:54`) opening a 2-column reason grid with multi-select and submit; submitting hides the thread locally.
- Pull-to-refresh; `loadEnd=false` (endless); on refresh success shows “更新了 N 条动态” for 2 s and scrolls to top.
- Hidden ids tracked in `PersonalizedUiState.hiddenThreadIds`.

#### HotPage — `.../explore/hot/HotPage.kt:73`

- **Body:** 话题榜 header + 2-column ranked topic grid (rank color: 1 `RedA700`, 2 `OrangeA700`, 3 `Yellow`, rest secondary; Bebas font; tags 热/新), “更多话题” row → `HotTopicListPage`, divider.
- **Tab strip:** 5-column `VerticalGrid` of hot tab names from `hotThreadList.tabList`; selecting refreshes thread list by `tabCode`.
- **Thread list:** numbered rows (rank, title, hot value), click → ThreadPage; pull-to-refresh.
- No toolbar of its own when embedded.

#### NotificationsPage — `SRC/ui/page/main/notifications/NotificationsPage.kt:45` (destination) / `:117` (embedded variant)

- **Layout:** `TitleCentredToolbar` 消息 (back) + `TabRow` 回复我的 / 提到我的; `LazyLoadHorizontalPager`.
- Embedded variant uses `Toolbar` with account avatar + search action instead of back.
- **NotificationsListPage** (`.../notifications/list/NotificationsListPage.kt:53`): pull-to-refresh list of message cards: `UserHeader` (avatar, name, relative time), content text (`EmoticonText`), quoted block (thread title or floor quote), click quote → `SubPostsPage` (if `isFloor == "1"`) else `ThreadPage`; blocked messages collapse to “已屏蔽” tip.
- **States:** loading/empty/error handled by list emptiness + pull indicator; no explicit empty Lottie.

#### UserPage (“我”) — `SRC/ui/page/main/user/UserPage.kt:233`

- **Layout:** scroll column; profile card (avatar/name/intro) → own `UserProfilePage`; stats card (关注/粉丝/发帖, animated counts); menu:
  - 我的收藏 → ThreadStorePage
  - 浏览记录 → HistoryPage
  - 主题选择 → AppThemePage, with trailing dark-mode `Switch`; if `followSystemNight`, toggling opens “保持跟随 / 取消跟随” dialog.
  - 服务中心 (only when logged in) → WebView `hybrid-main-service/uegServiceCenter`
  - divider
  - 设置 → SettingsPage
  - 关于 → AboutPage
- **States:** logged-out → `LoginTipCard`; loading → placeholders; pull-to-refresh; night-mode switch is disabled? (always enabled).

### 3.3 Forum stack

#### ForumPage — `SRC/ui/page/forum/ForumPage.kt:365`

- **Top bar (`ForumToolbar`, `:971`):** back; title “{name}吧” appears only after the header collapses (`showTitle = !isShowTopBarArea`); actions: 吧内搜索 (`btn_search_in_forum`) when `forumId` known, overflow (`btn_more`): 分享 / 发送到桌面 (shortcut) / 取消关注 (confirm).
- **Header (`ForumHeader`, ~line 214):** large avatar, forum name row (tap → ForumDetailPage; the chevron icon is commented out), “LVx 关注 N” when liked; action button cycles 关注 → 签到 → 已签N天; stats row is commented out.
- **Collapsing header:** custom `NestedScrollConnection` moves header by scroll delta, clamped to `-headerHeight`; header content aligned bottom.
- **Tabs:** `ScrollableTabRow` with 最新 (tap opens sort menu 回复时间/发贴时间) and 精华; `HorizontalPager` per tab; `PagerTabIndicator`.
- **FAB:** behavior from `forumFabFunction` pref: `post` (default; shows + but toasts “该功能尚未实现”), `refresh` (refresh + scroll top), `back_to_top`, `hide` (no FAB).
- **Pull-to-refresh:** fake 1 s spinner that dispatches `ForumThreadListUiEvent.Refresh`.
- **States:** loading placeholder header + 4 feed placeholders; error/empty via `StateScreen`; snackbars for sign/like/unlike results.

#### ForumThreadListPage — `SRC/ui/page/forum/threadlist/ForumThreadListPage.kt:260`

- **Good tab:** horizontal classify `Chip` row (all + categories) at top (`GoodClassifyTabs`, ~line 125); “全部” is `goodClassifyId=0`.
- **List:** `ThreadList` (`:166`): optional 吧规 banner item (`TopThreadItem` with chip “吧规”), optional top thread item, then flat `FeedCard` items capped to 50 % width on Expanded screens; 1.dp `VerticalDivider` between items, 8.dp vertical / 16.dp horizontal padding.
- **Actions per item:** click → ThreadPage (with `threadInfo` preloaded); reply button → ThreadPage `scrollToReply=true`; agree → `opAgree`; origin thread → ThreadPage; user → profile; forum rule → rule page.
- **Paging:** first load vs refresh vs load-more intents; load more sends known `threadListIds` to fill gaps (`threadList` endpoint).
- **States:** pull indicator, load-more indicator, snackbar on agree failure with 重试 action.

#### ForumDetailPage — `SRC/ui/page/forum/detail/ForumDetailPage.kt:61`

- Loads protobuf `getforumdetail`; `TitleCentredToolbar` “吧信息” (sic, `title_forum_info`), scroll column.
- Header: forum name, avatar, stats (关注/主题), 吧简介 chip + slogan/intro; error/loading via `StateScreen`.

#### ForumRuleDetailPage — `SRC/ui/page/forum/rule/ForumRuleDetailPage.kt:43`

- Toolbar 吧规; scroll column: title, publish time, preface, author header, rule chapters (`ForumRuleItemData` title+content), all text selectable? (plain Text).
- `StateScreen` with loading/error/empty.

#### ForumSearchPostPage — `SRC/ui/page/forum/searchpost/ForumSearchPostPage.kt:204`

- **Top bar:** custom `SearchBox` in a 64.dp bar (back arrow as prepend icon, placeholder “在{forum}吧内搜索”).
- **Filters:** sort 时间/相关 and filter 全部/仅主题贴, exposed as `TabClickMenu`/`ListSinglePicker` chips (see `ForumSearchPostUiState.sortType/filterType`).
- **Body:** before search → search history list (`combinedClickable`: tap to search, long-press delete; clear all); after search → `LoadMoreLayout` list of `SearchThreadItem` cards with keyword highlighting (`HighlightText`) and media thumbnails.
- **States:** `StateScreen` + pull refresh + empty keyword state.

### 3.4 Thread stack

#### ThreadPage — `SRC/ui/page/thread/ThreadPage.kt:483`

**Layout**

| Area | Content |
|---|---|
| Top bar (`TopBar`, `:1598`) | centered pill (`RoundedCornerShape(100)`, `chip` color) with forum avatar + “{name}吧”, clickable → ForumPage; back icon |
| List | `MyLazyColumn`: first post item → sticky “回复 N” header (`title_thread_header`, N = replyNum-1) → [desc: latest posts above] → load-previous row → posts / empty tip → [asc: latest posts below] |
| First post | `PostCard` (title if floor ≤ 1 and `is_ntitle != 1`), optional `OriginThreadCard` for share threads, thick `VerticalDivider` |
| Sticky header | 13.sp bold “回复 N”; right side 全部 (`text_all`) / 只看楼主 toggle (selected = bold/text, other = secondary) |
| Load previous | row with `Icons.Rounded.AlignVerticalTop` + “查看上一页” (`btn_load_previous`) when `hasPrevious` |
| Empty | Lottie `lottie_empty_box` + 刷新 button |
| Bottom bar (`BottomBar`, `:1646`) | avatar + fake reply field 评论一番 (`tip_reply_thread`; hidden when `hideReply` or logged out); agree button (count, filled when agreed); `MoreVert` |
| Bottom sheet (`ThreadMenu`, `:2104`) | 2×2 switch grid: 只看楼主, 已收藏/未收藏, 沉浸阅读, 倒序浏览; list: 跳页, 分享, 复制链接, 举报, 删除 (owner only) |

**Behavior**

- **Paging:** `Load` uses `pn`/`pid` cursor + `last_pid`; `currentPageMax/totalPage/hasMore/hasPrevious/nextPagePostId` in `ThreadUiState` (`ThreadViewModel.kt:1168-1190`); desc mode reverses page math (`ThreadPage.kt:1305-1320`).
- **Jump page:** `PromptDialog` numeric-only validation, message “当前 x/y 页” (`ThreadPage.kt:820-840`).
- **SeeLz / sort / immersive:** each sends `LoadFirstPage` with new flags; immersive hides avatars/header padding and forces seeLz (`ThreadPage.kt:1195-1215`).
- **Favorite:** adds current last-visible floor; if already collected, back press shows “本次阅读到第 N 楼，是否更新收藏楼层？” confirm and calls `addStoreFlow` before `navigateUp` (`ThreadPage.kt:733-770`).
- **Delete:** owner-only menu; confirm dialog “你确定要删除第 N 楼吗？” / “你确定要删除本贴吗？” (`message_confirm_delete`); on success post removed locally/thread pops.
- **Agree:** thread-level on first post id via `AgreeThread`; per-post on cards; optimistic partial changes with rollback on failure (snackbar? only favorites show).
- **Reply success:** `GlobalEvent.ReplySuccess` triggers `LoadMyLatestReply` and scroll to it (`ThreadPage.kt:712-740`).
- **History:** saves `History` on every visible-post change with `isSeeLz`, `pid`, `forumName`, `floor` (thread `LaunchedEffect` ~`:870-905`).
- **Store entry:** if opened from bookmarks with a newer `maxPid`, shows snackbar “贴子更新到了第 N 楼” + action 加载最新 (`ThreadPage.kt:842-860`).
- **Load more:** prefetches when 1 item from the end; if no more posts, loads “latest replies” (`LoadLatestPosts`) (`ThreadPage.kt:1300-1330`).
- **States:** `StateScreen` (empty/error/loading) around the list; separate empty tip inside list when page 2+ returns nothing; `isRefreshing` drives `PullRefreshIndicator`.

**PostCard** (`:1731`)

- `LongClickMenu` (tap = reply, long-press = menu) wrapping a `Card`:
  - tap: open reply composer (unless `hideReply`).
  - long-press menu: 回复, 复制, 举报, 收藏到此楼/取消收藏 (labels `title_collect_floor`/`title_collect_on`), 删除 (own post only).
- Header: avatar 36.dp, annotated username (level chip colored by level, 吧务 chip, 楼主 chip), desc = relative time · 第 N 楼 · IP.
- Body: collected-floor chip (star + “已收藏”), then rendered content; sub-posts card (`floorCard` bg, 6.dp radius) with up to N preview sub-posts, each 4-line ellipsis; “查看全部 N 条回复” link.
- Blocked post: `BlockableContent` + `BlockTip` “已屏蔽 N 楼的内容” (hidden entirely if `hideBlockedContent`).

**Sub-post item** (`:1991`)

- 13.sp, 4-line ellipsis, inline 楼主 chip; single tap → `SubPostsSheetPage`; long-press menu: 回复, 复制, 举报.

#### SubPostsPage / SubPostsSheetPage — `SRC/ui/page/subposts/SubPostsPage.kt:97,123`

- **Top bar:** centered “{floor}楼的回复” / “楼中楼”; close icon in sheet mode, back otherwise; “查看原帖” (`OpenInBrowser`) only in full-screen mode.
- **Body:** `LoadMoreLayout` + `MyLazyColumn`: original post preview card (collapsible?), then sub-post cards with agree buttons, then reply rows.
- **Bottom bar:** avatar + “回复楼主…” field (hidden when `hideReply`/logged out).
- **Actions:** tap sub-post → reply dialog (quick reply sheet) unless blocked; long-press → reply/copy/report/delete; delete confirm “你确定要删除第 N 楼吗？” / “你确定要删除本条回复吗？”.
- **Paging:** `pbFloorFlow`; scrolls to target `subPostId` on load (`SubPostsPage.kt:213-217`).
- **Reply** uses in-place `ReplyDialog` (same composer, `isDialog=true`).

#### ReplyPage — `SRC/ui/page/reply/ReplyPage.kt:742`

- **Presentation:** `DestinationStyleBottomSheet`; global bottom sheet nav with 12.dp top corners, transparent scrim in ThreadPage, 32 % black scrim from MainActivity.
- **Header row:** “回复” bold + character counter (`textLength`, no enforced max).
- **Editor:** legacy `UndoableEditText` inside `AndroidView` (undo/redo), min 1–5 lines height, max height ~5 lines then internal scroll; hint “回复 {user}” for sub-post replies; `#(emoticon)` tokens converted to images on send; IME nested scroll.
- **Emoji panel:** `LazyVerticalGrid(GridCells.Adaptive(48.dp))` of cached emoticons, tap inserts `#(name)`.
- **Image panel (top-level replies only):** horizontal row of selected images with remove `X`, “+” when `< 9` launches system photo picker (max 9, images only); “原图” checkbox.
- **Send:** disabled when text empty and no images; uploads first then posts; spinner replaces send icon while sending.
- **Warning dialog:** shown once per open when `postOrReplyWarning` (default true): title “建议使用官方途径回贴”, message (可能失败/验证码/封禁风险), buttons 使用官方客户端回贴 / 无视风险，继续回贴 / 放弃回贴 (`ReplyPage.kt:712-732`).
- **Draft:** text persisted per `(threadId, postId, subPostId)` MD5 hash every 500 ms, deleted on success.
- **Reply content construction:** sub-post replies prefix `回复 #(reply, {portrait}, {name}) :` (`ReplyPage.kt:572-585`).

#### CopyTextDialogPage — `SRC/ui/page/dialogs/CopyDialogPage.kt:50`

- Full-screen dialog with `TitleCentredToolbar` “复制” and scrollable selectable text; hint “长按自由复制”; copy-all button.

#### PhotoViewActivity — `SRC/ui/page/photoview/PhotoViewActivity.kt:106`

- Black `Surface`, `HorizontalPager` of `SketchZoomAsyncImage` (pinch/double-tap zoom provided by zoomimage), tap closes.
- Bottom gradient bar: “index / total” (when >1), share (downloads then `ACTION_SEND`), download (saves to gallery via `ImageUtil.download`).
- Prefetch: when at first/last page and `hasPrev/hasNext`, loads adjacent `picPage` chunk (10 images) (`PhotoViewActivity.kt:143-165`).
- Loads progress ring with percent over the image.

### 3.5 User stack

#### UserProfilePage — `SRC/ui/page/user/UserProfilePage.kt:122`

- **Top bar:** back + (for others) block menu: 加入黑名单 / 加入白名单 (toast on success).
- **Normal layout:** collapsible header (96.dp): big avatar 96.dp, action button (编辑资料 for self / 关注 / 取消关注 outlined), name (bold h6), stats row 关注/粉丝/获赞, intro (1 line), 吧主/大神 verification row, chips: sex ♂/♀/?, 贴吧ID (copy icon → copy), IP属地, 吧龄.
- **Tabs:** 贴子 N / 回复 N (self only) / 关注吧 N, counts via `getShortNumString` (`title_profile_*_tab`); `ScrollableTabRow` + `LazyLoadHorizontalPager`.
- **Expanded layout:** two-pane — left profile column, right tabs+content (75 % width, 1:2 weights).
- **States:** `StateScreen`; fake pull refresh dispatching `Refresh("user_profile")`; follow/unfollow errors via snackbar/toast.
- **Self detection:** `account.uid == uid`; self button opens `EditProfileActivity`.

#### UserPostPage — `SRC/ui/page/user/post/UserPostPage.kt:72`

- Two modes: threads (`is_thread=1`) and replies (`is_thread=0`, `need_content=1`, `subtype=0`).
- List of cards: title/content preview, forum chip, time, agree/reply counts; reply mode shows the quoted thread title + replied content; click → ThreadPage (with `postId` for replies).
- `LoadMoreLayout`, pull-refresh when `enablePullRefresh`, agree action per item.

#### UserLikeForumPage — `SRC/ui/page/user/likeforum/UserLikeForumPage.kt:49`

- Grid/list of followed forums (avatar, name, member/level?), click → ForumPage; load-more.

#### EditProfileActivity — `SRC/ui/page/user/edit/EditProfileActivity.kt:105`

- Legacy View UI (not Compose): toolbar with save action; avatar + “上传头像” (uCrop then multipart); fields 用户名 (read-only), 昵称, 性别 (dialog 男/女), 简介 (`CounterTextField`, max 500, toast on overflow); save calls `profileModifyFlow`.

### 3.6 Search

#### SearchPage — `SRC/ui/page/search/SearchPage.kt:123`

- **Top bar:** custom 64.dp `SearchBox` (rounded 6.dp, prepend back arrow, clear button, IME action Search).
- **Idle state:** keyword empty → suggestions (if input non-empty, 500 ms debounce) else search history (expand/collapse, delete, clear all; tap or long-press).
- **Result state:** 3 tabs 搜吧/搜贴/搜人; 搜贴 tab supports a sort menu (新贴在前/旧贴在前/相关度).
- **Back:** if keyword non-empty, first back clears keyword; second exits (`MyBackHandler`, `SearchPage.kt:158-166`).
- **Empty keyword + suggestions:** `SearchSuggestionList` rows with search icon.
- **Deep link:** `tblite://search`.

#### SearchForumPage / SearchThreadPage / SearchUserPage

- **Forum** (`SearchForumPage.kt:51`): list of forum rows (avatar, name, member count, intro), click → ForumPage; empty/error `StateScreen`.
- **Thread** (`SearchThreadPage.kt:37`): `SearchThreadList` of `SearchThreadItem` cards: quote/main post cards, media grid (1–3 images/video), forum + time + author, keyword highlighting; sort switching via `SearchThreadUiEvent.SwitchSortType`; `LoadMoreLayout`.
- **User** (`SearchUserPage.kt:54`): user rows (avatar, name, level, intro); click → UserProfilePage.
- All share `keyword` from SearchPage; each has its own refresh/load-more state.

### 3.7 Collections, history, topics

#### ThreadStorePage — `SRC/ui/page/threadstore/ThreadStorePage.kt:84`

- Toolbar 我的收藏 (back), pull-to-refresh, `LoadMoreLayout` list of `StoreItem`.
- **StoreItem:** `LongClickMenu` (tap opens thread at `markPid`, long-press → 取消收藏), author header, title, abstract/content preview, update badge “更新到 N 楼” when `count/postNo`, deleted badge when `isDeleted`.
- Open args: `seeLz = collectThreadSeeLz`, `sortType = DESC if collectThreadDescSort`, `from=store_thread`, `extra(maxPid,maxFloor)`.
- Delete confirm? No — long-press immediately removes (snackbar success/failure).

#### HistoryPage — `SRC/ui/page/history/HistoryPage.kt:50`

- `TitleCentredToolbar` 浏览记录 + delete-all icon (immediate clear + snackbar); tabs 贴子记录 (`title_history_thread`) / 经过贴吧 (`title_history_forum`); `HorizontalPager`.
- **HistoryListPage** (`.../history/list/HistoryListPage.kt:50`): sticky headers 今天早些时候 (`title_history_today`) / 昨天或更早 (`title_history_before`), `Chip` labels; `HistoryItem` rows (avatar, title, subtitle/count, delete X); click → ForumPage or ThreadPage with saved `pid/seeLz/from=history`; delete per row; load more by page (100 rows).
- **States:** empty list is plain empty (no Lottie), snackbars for delete success/failure.

#### HotTopicListPage — `SRC/ui/page/hottopic/list/HotTopicListPage.kt:160`

- Toolbar 话题榜 (back); non-paged list of topic rows: rank number (Bebas, top-3 colored), optional 2.39:1 cover image, topic name + 热/新 tag, description (3 lines for top 3, else 1), discussion count. **Rows are display-only — no click handler in `HotPage` or `HotTopicListPage`.**
- No explicit loading/empty/error branch: renders whatever `topicList` holds (`Scaffold` + list).

### 3.8 Auth, settings, misc

#### LoginPage — `SRC/ui/page/login/LoginPage.kt:78`

- Toolbar: page title (WebView title) + host subtitle when external; back; overflow 刷新.
- WebView with JS, DOM storage, zoom; `LoginWebViewClient` detects cookies and completes login; indefinite “请稍候” snackbar during account fetch; success snackbar then `navigateUp` after 1.5 s.
- Progress: `LinearProgressIndicator` with animated progress.

#### SettingsPage — `SRC/ui/page/settings/SettingsPage.kt:108`

- Centered toolbar 设置; `PrefsScreen` with `NowAccountItem` (avatar/name → AccountManagePage) then rows: 屏蔽设置, 个性化, 使用习惯, 一键签到, 更多设置 (all with icons + summaries).

#### CustomSettingsPage — `.../settings/custom/CustomSettingsPage.kt:62`

Rows (in order): 字体大小 (`title_custom_font_size`) → AppFontSizeActivity; 夜间模式主题 (list; values blue_dark/grey_dark/amoled_dark); 应用图标 (3 icon choices with previews); 应用图标使用动态取色 (`title_settings_use_themed_icon`, Android 12+, only for new icon); 跟随系统夜间模式; 状态栏遮罩 (`title_settings_status_bar_darker`); 顶栏颜色跟随主题色 (`tip_toolbar_primary_color`; summary “修改重启后生效”); 吧列表单列显示; 隐藏首页「动态」入口; 全面屏优化 (`title_lift_up_bottom_bar`; 16.dp min height above nav bar).

#### HabitSettingsPage — `.../settings/habit/HabitSettingsPage.kt:49`

Rows: 图片加载设置 (智能省流量/智能无图/始终高质量/始终无图), 图片添加水印 (无/用户名/吧名), 夜间模式压暗缩略图, 吧默认排序方式 (回复时间/发贴时间), 吧页面悬浮按钮功能 (发贴/刷新/回到顶部/隐藏), 收起贴子列表的图片和视频 (`hideMedia`), 收藏贴自动开启只看楼主, 收藏贴自动开启倒序浏览, 同时显示用户名和昵称, 首页显示最近逛的吧, 发贴回贴风险提示, 隐藏回贴入口, 不使用原生照片选择器.

#### MoreSettingsPage — `.../settings/more/MoreSettingsPage.kt:52`

Rows: 接收自动构建版本更新 (`title_check_ci_update`, AppCenter track), 使用内置浏览器, 使用 Custom Tabs (disabled when built-in browser on via `dependNot`), 清除图片缓存 (shows size), 关于 (version summary).

#### OKSignSettingsPage — `.../settings/oksign/OKSignSettingsPage.kt:55`

Rows: 慢速模式, 使用官方一键签到, 自动签到, 自动签到时间 (TimePicker, enabled only when auto sign), 忽略“电池优化” (opens system dialog), plus a warning text block (`tip_start` + `tip_auto_sign`).

#### AppThemePage — `.../settings/theme/AppThemePage.kt:95`

- Theme picker applies immediately (no save button): dynamic-color row (Android 12+, `useDynamicColorTheme`), 自定义主题 row (opens color dialog), 透明主题 row (launches `TranslucentThemeActivity` for bg image + alpha + blur), then a grid of 9 themes from `theme_values`/`themeNames`: 深海蓝 `tieba`, 清新蓝 `blue`, 高级黑 `black`, 少女粉 `pink`, 新年红 `red`, 星空紫 `purple`, 静谧蓝 `blue_dark`, 深邃灰 `grey_dark`, 纯黑 `amoled_dark`; current theme shows a check.
- 自定义主题 dialog: HarmonyColorPicker + hex input, switches 顶栏跟随主题色 / 状态栏字体深色, buttons 完成 (`button_finish`) applies `customPrimaryColor` then `switchTheme(custom)` / 取消 resets the picker (`AppThemePage.kt:120-300`).

#### BlockSettingsPage — `.../settings/block/BlockSettingsPage.kt:37`

Rows: 屏蔽词管理 (`title_block_list`) → BlockListPage; 彻底隐藏被屏蔽的内容 (`settings_hide_blocked_content`); 不看视频贴 (`settings_block_video`, summary “隐藏动态页面和吧页面的所有视频贴”).

#### BlockListPage — `.../settings/block/blocklist/BlockListPage.kt:72`

- Tabs 黑名单/白名单; bottom bar with 添加黑名单 / 添加白名单 actions (two equal buttons); `PromptDialog` with hint “可用空格分隔多个关键词”; lists show keyword groups/users with delete.
- Add accepts space-separated keywords, stored as JSON array; user blocks are added from profile menu.

#### AboutPage — `.../settings/about/AboutPage.kt:47`

- Centered toolbar 关于; app icon/logo, app name, 开源代码 (`source_code`) button → GitHub, version footer 当前版本：%s (`tip_about`). 7 taps on the version footer within 500 ms toggles `showExperimentalFeatures` with a toast.

#### AccountManagePage — `.../settings/account/AccountManagePage.kt:58`

- Toolbar 账号管理; list of accounts (avatar, name, “当前登录” summary, switch on tap), 添加账号 → LoginPage, warning text about expired login, 退出登录 (immediate, no confirm) → clears account.

#### WebViewPage — `SRC/ui/page/webview/WebViewPage.kt:94`

- Toolbar: title + external host subtitle; back; overflow: 复制链接, 在浏览器内打开, 刷新.
- WebView JS/DOM/zoom; progress bar; cookies injected on page start (BDUSS replaced with current account’s), `shouldOverrideUrlLoading` routes `tblite://` and intents; file chooser, JS alert/confirm dialogs, geolocation prompt.
- `isInternalHost` = contains `tieba.baidu.com` / `baidu.com` (see `WebViewPage.kt:271-286`).

#### MonetTestPage — `SRC/ui/page/MonetTestPage.kt:25` (dev only)

- No toolbar/back; not reachable from any UI. Android 12+: `LazyColumn` of `TonalPalette` colors (32.dp swatch + property name), useful for dynamic-color QA; older devices show “Only available on Android 12+”.

### 3.9 State variants (shared pattern)

| State | Trigger | Typical UI |
|---|---|---|
| Initial loading | `isLoading=true`, empty data | Lottie `lottie_loading_paperplane` (2:1) centered; forum page uses skeleton header + 4 `FeedCardPlaceholder`; Home uses grid skeleton |
| Empty | `isEmpty && !isLoading && !isError` | Lottie `lottie_empty_box` + “这里什么都没有” + 刷新 (if reload available); Home has custom logged-out/astronaut state |
| Error | `isError` | `ErrorScreen` (network/error/bug/not-logged-in Lottie + message + 重试) or `ErrorTipScreen`; some screens snackbar-only |
| Refreshing | pull gesture | `PullRefreshIndicator` at top, colored `pullRefreshIndicator` / primary |
| Loading more | reaching end / pull-up | pill indicator (rounded surface, small elevation) with spinner + 正在加载… / 继续上拉加载 / 松开加载 / 没有更多了 |
| Content | data present | list/grid |
| Blocked | per item | `BlockTip` with “已屏蔽” text or hidden entirely |

---

## 4. Components / buttons inventory

### 4.1 Design-system primitives (`SRC/ui/widgets/compose/`)

| Component | Signature / key params | Source | Visual / behavior notes |
|---|---|---|---|
| `Toolbar` | `title: String` / `title: @Composable`, `navigationIcon`, `actions`, `backgroundColor`, `contentColor`, `content` | `Toolbar.kt:280,297` | Material `TopAppBar`, elevation 0, bg `ExtendedColors.topBar`, title h6 bold; `content` slot hosts a tab row |
| `TitleCentredToolbar` | `title`, `navigationIcon`, `actions`, `insets`, `content` | `Toolbar.kt:206,227` | centered title (h6 bold), used by all secondary screens |
| `AccountNavIcon` | `onClick`, `spacer`, `size=Sizes.Small` | `Toolbar.kt:71-158` | 36.dp avatar (app icon when logged out); tap = caller action (drawer); long-press menu lists all accounts (当前 = check overlay) + 添加账号 |
| `accountNavIconIfCompact` | no params, returns `(@Composable () -> Unit)?` | `Toolbar.kt:66-68` | compact → `AccountNavIcon()`; medium/expanded → null |
| `ActionItem` | `icon`, `contentDescription`, `onClick` | `Toolbar.kt:162-176` | `IconButton` 48.dp, tint `onTopBar` |
| `BackNavigationIcon` | `onBackPressed` | `Toolbar.kt:178-188` | `ic_round_arrow_back`, 48.dp, tint `onTopBar` |
| `TabRow` / `ScrollableTabRow` | `tabs`, `selectedTabIndex`, `indicator` | `Tabs.kt:140,234` | transparent bg; `PagerTabIndicator` animates underline width/offset |
| `PagerTabIndicator` / `TabIndicator` | `pagerState`, `tabPositions` | `Tabs.kt:397,433` | 2.dp rounded primary underline |
| `TabClickMenu` | `tabs`, `selectedTab`, `onTabClick` | `Tabs.kt:456,501` | tab that opens a `DropdownMenu` anchored under it (forum 最新) |
| `ClickMenu` | `menuContent`, `content` | `Menu.kt:50` | tap opens dropdown |
| `LongClickMenu` | `menuContent`, `onClick`, `onLongClick` | `Menu.kt:110` | `combinedClickable`; menu anchored at press offset; ripple with 100.dp round shape |
| `Chip` | `text`, `prefixIcon`, `appendIcon`, `onClick`, `invertColor`, `shape=100.dp` | `Chip.kt:27-34` | height ~24.dp, 12.sp; `invertColor`: light = primary bg + onPrimary; night = primary @30 % bg + primary text (`ThemeExtensions.kt:32-38`) |
| `Button` | Material2 wrapper | `Buttons.kt:34` | rounded 100.dp, min height 36.dp, 12.dp horizontal padding |
| `TextButton` | — | `Buttons.kt:82` | 36.dp height |
| `Switch` | `checked`, `onCheckedChange`, `enabled` | `Switch.kt:34` | primary track when checked |
| `BaseTextField` | `value`, `onValueChange`, `placeholder`, `singleLine`, `imeAction`, `keyboardOptions` | `TextFields.kt:34` | 1.dp border `divider`, 8.dp radius, focused border primary |
| `CounterTextField` | `maxLength`, `onOverflow` | `TextFields.kt:101` | character counter under field, red when over |
| `CheckBox` / `Checkbox` | — | `CheckBox.kt` | small 18.dp for multi-select lists |
| `ListMenuItem` | `icon`, `text`, `summary`, `onClick`, `trailing` | `Lists.kt:22` | 56.dp min height, leading 24.dp icon, optional trailing content (switch, chevron, text) |
| `GroupHeader` | `text` | `Lists.kt` | 13.sp secondary, 8.dp top padding |
| `Header` | `text`, `action` | `Headers.kt` | section header with optional trailing action |
| `HorizontalDivider` / `VerticalDivider` | `color` | `Dividers.kt` | 1.dp `divider` color |
| `TipScreen` | `icon`, `text`, `action` | `Errors.kt:39` | centered column, icon 96.dp secondary |
| `ErrorScreen` | `error: Throwable`, `showReload`, `actions` | `Errors.kt:96-143` | maps NoConnectivity→NETWORK (`lottie_no_internet`), TiebaApiException→SERVER (`lottie_error`), TiebaNotLoggedInException→NOT_LOGGED_IN (`lottie_astronaut`), else UNKNOWN (`lottie_bug_hunting`); each 2:1 Lottie + title + message + 重试 |
| `ErrorTipScreen` | `text`, `onRetry`, `modifier` | `Errors.kt:120,143` | compact inline error row for list footers |
| `DefaultLoadingScreen` | — | `states/States.kt:26` | Lottie `lottie_loading_paperplane`, aspect 2:1, 50 % width |
| `DefaultEmptyScreen` | `text`, `action` | `states/States.kt:45` | Lottie `lottie_empty_box` + text + button |
| `StateScreen` | `isEmpty`, `isError`, `isLoading`, `onReload`, `clickToReload`, `emptyScreen`, `errorScreen`, `loadingScreen`, `content` | `states/States.kt:78` | content renders whenever `!isEmpty`; inside empty: loading → error → empty |
| `LoadMoreLayout` | `isLoading`, `onLoadMore`, `loadEnd`, `lazyListState`, `isEmpty`, `content` | `LoadMore.kt:61` | pull-up trigger at 70.dp from end (`LoadDistance` `:57`), 500 ms sample → `onLoadMore`; shows footer indicator |
| `PullToRefreshLayout` / `rememberPullRefreshState` | `refreshing`, `onRefresh`, `refreshThreshold` 0.75, max 72.dp | `PullToRefresh.kt:36,123` | custom swipeable (spring) + arrow indicator |
| `SwipeableState` | `anchors`, `velocityThreshold` 125.dp, spring | `Swipeable.kt:678-687` | underpins pull-refresh/bottom-sheet drag |
| `LazyLoad` | `shouldLoad`, `content` | `LazyLoad.kt:28,42` | defers first intent until composed |
| `ProvideShouldLoad` | CompositionLocal | `LazyLoad.kt:57` | — |
| `LazyLoadHorizontalPager` | `state`, `userScrollEnabled`, `content` | `LazyLoad.kt:76` | only loads pages within 1 offscreen |
| `MyScaffold` | `topBar`, `bottomBar`, `snackbarHost`, `content` | `Scaffold.kt:52` | swipe-to-dismiss snackbar host (`:33`) |
| `Avatar` | `data`, `size`, `contentDescription`; Sizes Tiny 24 / Small 36 / Medium 48 / Large 56 | `Avatars.kt:33-38` | circle clip, placeholder initial, crossfade |
| `PreviewImage` / `NetworkImage` | `data`, `modifier`, `shouldLoad` | `Images.kt:74,224,335` | tap → PhotoView; long-press preview; `shouldLoadImage` honors image mode + scroll |
| `EmoticonText` | `text`, `style`, `color`, `maxLines`, `overflow` | `Texts.kt:65,111` | parses `#(name)` into inline 18.sp images; used for all user content |
| `HighlightText` | `text`, `keyword` | `Texts.kt:406,457` | primary-colored keyword spans for search |
| `IconText` | `icon`, `text` | `Texts.kt:179` | 14.sp secondary |
| `buildChipInlineContent` | — | `Texts.kt:349` | inline “楼主/吧务” chips inside annotated strings |
| `UserNameText` | `user`, `style` | `ThreadPage.kt:2064` | name + level chip + 吧务/楼主 chips |
| `Grid` / `VerticalGrid` | `columns`, `content` | `Grid.kt:109` | non-lazy vertical grid for chips/menus |
| `BlockableContent` / `BlockTip` | `isBlocked`, `content` | `Block.kt` | replaces content with tip; `hideBlockedContent` removes entirely |
| `VideoPlayer` | `data` (video info), `modifier` | `FeedCard.kt:968`, `video/VideoPlayer.kt:290` | ExoPlayer surface, play/pause center button, duration text, thumbnail before play |
| `MediaControlGestures` | `onDoubleTap`, `onSeek…` | `video/MediaControlGestures.kt:309` | double-tap play/pause, horizontal drag seek |
| `ShadowedIconButton` | — | `video/` | white icon with shadow over video |
| `SeekBar` | `progress`, `onSeek` | `video/SeekBar.kt:235` | draggable thumb, buffered bar |
| `AnyPopDialog` | `state`, `content` | `dialogs/AnyPopDialog.kt` | anchored popup with arrow |
| `VoiceView` | `voiceMD5`, `duringTime` | `Voices.kt` | play icon + duration, tap streams from `http://tieba.baidu.com/voice/...` |

### 4.2 Composite content widgets

| Widget | Source | Anatomy |
|---|---|---|
| `FeedCard` | `FeedCard.kt:749,831` | **flat Column, no card/elevation**: `UserHeader`, title + abstract, `ThreadMedia`, `OriginThreadCard`, `ThreadForumInfo`, then 3-button action row (share/reply/agree, each `weight(1f)`); caller supplies 16.dp horizontal + 8.dp vertical padding and a 1–2.dp `VerticalDivider` between items (`Card` helper `:207` = 16.dp horizontal padding, 8.dp child spacing) |
| `FeedCardPlaceholder` | `FeedCard.kt:317` | shimmer blocks: avatar circle, two text bars, 3-line body, 120.dp media rect |
| `UserHeader` | `FeedCard.kt:114,158` (variant) | avatar 36.dp + name + time; `UserHeaderPlaceholder` `Headers.kt:30` |
| `ThreadMedia` | `FeedCard.kt:431,594` | 1 image full-width 16:9; 2–3 images row; 4+ 3-column grid with “+N”; video → `VideoPlayer`; tap → PhotoView with index |
| `OriginThreadCard` | `FeedCard.kt:609` | quoted-thread mini card: forum chip, title, 2-line abstract, `surface` bg 4.dp |
| `ThreadReplyBtn` | `FeedCard.kt:666` | icon + count, tap → reply (or thread) |
| `ThreadAgreeBtn` | `FeedCard.kt:692` | thumb icon, primary when agreed, count, tap toggles |
| `ThreadShareBtn` | `FeedCard.kt:723` | share icon → system share sheet with thread link |
| `QuotePostCard` | `Search.kt:71` | quoted floor: author, floor/date, 3-line content |
| `MainPostCard` | `Search.kt:114` | search-result main post: title, 4-line content, media |
| `SearchThreadItem` | `Search.kt:225` | `SearchThreadUserHeader`, optional `QuotePostCard`, `MainPostCard`, footer forum/time/agree |
| `SearchMedia` | `Search.kt:323` | 1/2/3-image grid for search results |
| `SearchBox` | `Search.kt:396` | rounded 6.dp, height 40.dp, `surface` bg, prepend icon, placeholder, clear |
| `ForumInfoChip` | `FeedCard.kt:362` | small avatar + “{name}吧” pill |
| `GoodClassifyTabs` | `ForumThreadListPage.kt:125` | `LazyRow` of `Chip`s, 8.dp gaps |
| `TopThreadItem` | `ForumThreadListPage.kt:156` | 3.dp radius chip (“置顶”/“吧规”) + one-line title |
| `StoreItem` | `ThreadStorePage.kt` | long-click wrapper, header, title, 3-line abstract, update/deleted badges |
| `HistoryItem` | `HistoryPage.kt` | avatar, title, subtitle, delete X |
| `NotificationCard` | `NotificationsListPage.kt` | header, body, quoted block |
| `PrefsScreen` / `PrefsListItem` | `ui/common/prefs/PrefsScreen.kt:29`, `PrefsListItem.kt:15` | LazyColumn of pref rows with group headers/dividers |
| `SwitchPref`, `TextPref`, `ListPref`, `SliderPref`, `EditTextPref`, `CheckBoxPref`, `DropDownPref`, `MultiSelectListPref`, `TimePickerPerf` | `ui/common/prefs/widgets/*` | row = title + optional summary + control |
| `BlockListDialog` | `ui/page/settings/block/BlockListDialog.kt` | add-keyword prompt |
| `DislikeBtn` + reason grid | `ui/page/main/explore/personalized/DislikeBtn.kt:54` | 2-column multi-select reasons, submit/cancel |

### 4.3 Top-bar action matrix (every visible action)

| Screen | Action | Label / content-desc | Icon | Placement | Enabled / visibility | Semantics |
|---|---|---|---|---|---|---|
| Main (all) | open drawer / switch account | 切换账号 / 长按切换账号 | avatar (app icon when logged out) | top-bar leading (compact) | always | tap drawer; long-press account menu (switch/add) |
| Home | OK sign | `title_oksign` | `ic_oksign` | top-bar trailing | always (toast “签到完成” / service if official) | no confirm |
| Home | toggle grid/list | 切换至单列/双列 (`title_switch_list_single`) | `ViewAgenda` | top-bar trailing | always | persists `listSingle` |
| Home | search | `title_search` | fake SearchBox | below toolbar | always | navigates |
| Home | forum overflow | 置顶 / 取消置顶 / 取消关注 | `MoreVert` | item trailing | long-press too | unfollow confirm dialog |
| Explore | search | `title_search` | `Search` | toolbar trailing | always | → SearchPage |
| Explore | account | 切换账号 / 长按切换账号 | avatar | leading (compact) | always | tap drawer; long-press account menu |
| Explore | tab re-tap | — | — | tab | always | refresh tab |
| Notifications (embedded) | search | `title_search` | `Search` | trailing | always | → SearchPage |
| Forum | back | — | arrow | leading | always | back |
| Forum | title | `%s吧` | text | toolbar title | header collapsed | display-only (not clickable) |
| Forum | search in forum | `title_search` | `Search` | trailing | `forumId != null` | → ForumSearchPostPage |
| Forum | overflow | 分享 / 发送到桌面 / 取消关注 | `MoreVert` | trailing | unfollow only when `is_like==1` | unfollow → confirm; desktop → shortcut |
| Forum | follow/sign button | 关注 / 签到 / 已签N天 | — | header right | always shown; press dereferences `account!!.tbs` (logged-out press crashes — do not copy) | like or sign, then snackbar |
| ForumThreadList | item agree | 点赞 | thumb | card footer | logged in only? (tap prompts login) | optimistic toggle |
| ForumThreadList | item reply | `tip_reply_thread` | comment | card footer | `!hideReply` | opens thread with composer |
| ForumThreadList | 吧规 banner | 吧规 chip | text chip | list top | rule exists | → rule page |
| Thread | back | — | arrow | leading | always | close sheet → update-favorite dialog → up |
| Thread | forum pill | `%s吧` | avatar + text, 100.dp pill on `chip` bg, 14.sp | centered | forum loaded | → ForumPage |
| Thread | bottom reply field | `tip_reply_thread` (“评论一番，提高自己的姿势β…”) | — | bottom bar | logged in && `!hideReply` | reply sheet; not destructive |
| Thread | thread agree | 点赞 + count | thumb | bottom bar | thread loaded | optimistic toggle |
| Thread | more | `MoreVert` | — | bottom bar | always | opens `ThreadMenu` sheet |
| Thread | menu toggles | 只看楼主 / 收藏 / 沉浸阅读 / 倒序浏览 | icon+label | bottom sheet 2×2 | always; favorite disabled while loading | each reloads first page; favorite calls `addStoreFlow` |
| Thread | menu actions | 跳页 / 分享 / 复制链接 / 举报 / 删除 | text rows | bottom sheet | delete only when `isMyPost` | delete → confirm dialog (destructive); report → WebView |
| Thread | load previous | 查看上一页 | align-top icon | list top | `hasPrevious` | paging |
| Thread | scroll-to-reply FAB? | — | — | — | none | — |
| Post card | tap | — | — | whole card | logged in && `!hideReply` | opens reply sheet |
| Post card | long-press | 回复 / 复制 / 举报 / 收藏到此楼·取消收藏 / 删除 | text rows | anchored dropdown | delete own only; collect label flips (`title_collect_floor` ↔ `title_collect_on`) | delete → confirm (destructive) |
| Sub-post | tap | — | — | row | not blocked | open `SubPostsSheetPage` |
| Sub-post | long-press | 回复 / 复制 / 举报 / 删除 | text rows | dropdown | delete own only | delete → confirm |
| SubPosts | open origin thread | `btn_open_origin_thread` (“查看原贴”) | `OpenInBrowser` | toolbar trailing | full-screen mode only | push ThreadPage |
| SubPosts | close | — | X | toolbar leading | sheet mode | dismiss |
| SubPosts | reply field | `tip_reply_thread` | avatar | bottom bar | logged in && `!hideReply` | in-place `ReplyDialog` |
| Reply | send | — | send icon / spinner | toolbar trailing | text non-empty or images selected; disabled while sending/uploading | posts reply |
| Reply | emoji toggle | — | emoji face | toolbar leading | always | switches panel |
| Reply | image add | — | `AddPhotoAlternate` | image strip | top-level only, `< 9` images | system picker / matisse |
| Reply | 原图 | 原图 checkbox | checkbox | image strip | images > 0 | upload origin |
| User (self) | profile card | — | — | body | always | → UserProfilePage |
| User | 我的收藏, 浏览记录, 主题选择, 服务中心, 设置, 关于 | see labels | outlined icons | menu rows | 服务中心 only logged in | navigation |
| User | night switch | 夜间 | `Switch` | row trailing | always | if follow-system → dialog |
| UserProfile | back | — | arrow | leading | always | back |
| UserProfile | block options | 屏蔽选项 | `MoreVert` | trailing | other users only | dropdown 加入黑名单/加入白名单 |
| UserProfile | follow button | 关注 / 取消关注 | add icon for follow | header right | not self | no confirm |
| UserProfile | edit | 编辑资料 | `Edit` icon | header right | self | EditProfileActivity |
| UserProfile | copy ID | 贴吧ID: N + copy icon | `ContentCopy` | chip | always | copies, toast |
| UserPost | agree | 点赞 | thumb | card footer | item loaded | toggle |
| Search | back/clear | — | arrow / X | leading/trailing of box | X only when text non-empty | first back clears text |
| Search | search IME | 搜索 | IME action | keyboard | always | runs search |
| Search | sort (thread tab) | 新贴在前/旧贴在前/相关度 | text + arrow | above list | thread tab | reruns query |
| Search | clear history | 清空 | text | history header | history non-empty | immediate |
| SearchForum/Thread/User | item | — | — | row | — | navigate |
| ThreadStore | item | — | — | card | — | open at `markPid` |
| ThreadStore | long-press | 取消收藏 | text row | dropdown | — | immediate remove |
| History | clear all | `title_history_delete` | `Delete` | toolbar trailing | always | **no confirm**, snackbar only |
| History | delete item | — | X | row trailing | — | immediate |
| HotTopicList | item | — | — | row | — | open topic (WebView) |
| Settings pages | rows | see §3.8 | — | list | some via `depend` | immediate persist |
| AccountManage | switch | 当前登录 / 切换账号 | avatar | row | — | switches + toast |
| AccountManage | add | 添加账号 | — | list row | — | LoginPage |
| AccountManage | logout | 退出登录 | — | list row | current account | **no confirm**, immediate |
| About | source code | 开源代码 | — | button | always | browser |
| About | version tap ×7 | — | — | version text | — | toggles experimental prefs |
| WebView | overflow | 复制链接 / 在浏览器内打开 / 刷新 | `MoreVert` | toolbar trailing | always | — |
| Login | overflow refresh | 刷新 | `Refresh` | toolbar trailing | always | reload WebView |
| AppTheme | custom-theme dialog | 完成/取消 | text buttons | dialog footer | 自定义主题 selected | apply custom color vs reset picker |
| PhotoView | share | `title_share_pic` | share | bottom bar | image loaded | download then `ACTION_SEND` |
| PhotoView | download | `desc_download_pic` | download | bottom bar | image loaded | save to gallery |
| EditProfile | save | 保存 | check | toolbar | nickname/intro valid | PATCH profile |

### 4.4 Menus (anchored / bottom sheet)

| Menu | Trigger | Items (exact labels) | Source |
|---|---|---|---|
| Thread bottom sheet | `MoreVert` in thread bottom bar | 只看楼主 / 未收藏·已收藏 / 沉浸阅读 / 倒序浏览 (switches); 跳页 / 分享 / 复制链接 / 举报 / 删除 | `ThreadPage.kt:2104-2260` |
| Post long-press | long-press post card | 回复 / 复制 / 举报 / 收藏到此楼·取消收藏 / 删除 | `ThreadPage.kt:1770-1860` |
| Sub-post long-press | long-press sub-post | 回复 / 复制 / 举报 / 删除 | `ThreadPage.kt:1920-1990` |
| Forum overflow | `MoreVert` in forum toolbar | 分享 / 发送到桌面 / 取消关注 | `ForumPage.kt:1000-1040` |
| Forum item long-press | long-press forum grid item | 置顶·取消置顶 / 复制吧名 / 取消关注 | `HomePage.kt` forum item |
| Thread sort menu | tap 最新 tab | 回复时间排序 / 发贴时间排序 | `ForumPage.kt:600-640` |
| Search sort menu | 搜贴 tab trailing | 新贴在前 / 旧贴在前 / 相关度 | `SearchPage.kt` |
| Block profile menu | `MoreVert` on other user's profile | 加入黑名单 / 加入白名单 | `UserProfilePage.kt` |
| Store long-press | long-press bookmark | 取消收藏 | `ThreadStorePage.kt` |
| History long-press/tap X | item | 删除 | `HistoryPage.kt` |
| Search history | long-press chip | 删除 | `SearchPage.kt:420-470` |
| Reply composer | in reply sheet | 表情 / 图片 / 原图 | `ReplyPage.kt` |

### 4.5 Dialogs and destructive semantics

| Dialog | Trigger | Title / message | Buttons | Destructive? | Source |
|---|---|---|---|---|---|
| Unfollow forum | overflow / item menu | 确定要取消关注%s吧吗？ | 取消 / 确定 | yes | `ForumPage.kt`, `HomePage.kt` |
| Delete post/floor | long-press → 删除 | 你确定要删除第 N 楼吗？ / 你确定要删除本条回复吗？ | 取消 / 删除 | yes | `ThreadPage.kt:800-812` |
| Delete thread | thread menu → 删除 | 你确定要删除本贴吗？ | 取消 / 删除 | yes | `ThreadPage.kt:805-812` |
| Update favorite mark | back while collected | 本次阅读到第 N 楼，是否更新收藏楼层？ | 取消 / 确定 | no | `ThreadPage.kt:733-770` |
| Jump page | thread menu → 跳页 | 当前 x/y 页 + numeric field | 取消 / 确定 (disabled unless 1..total) | no | `ThreadPage.kt:820-840` |
| Reply warning | open composer once | 建议使用官方途径回贴 + long warning | 使用官方客户端回贴 / 无视风险，继续回贴 / 放弃回贴 | informational | `ReplyPage.kt:712-732` |
| Follow-system night | toggle dark switch when following system | 您已开启跟随系统夜间模式，手动切换日夜模式需要关闭跟随系统，确定要取消跟随吗？ | 保持跟随 / 取消跟随 | no | `UserPage.kt:251-263,355-364` |
| Battery optimization | app start when `auto_sign` on, not already ignored, not dismissed | 请忽略“电池优化” + Android 12+ background-start explanation | 好的，去忽略 / 取消 / 不再提示 | no | `MainActivityV2.kt:424-447` |
| Clipboard link | app foreground with tieba URL in clipboard (once per link) | 是否要打开剪贴板中的链接 | 取消 / 打开 | no | `MainActivityV2.kt:349-420` |
| Permission | WebView geolocation/file | 要允许 %1$s 访问您的%2$s吗？ | 允许 / 禁止 / 不再询问 | — | `strings.xml:119-121` |
| Update (AppCenter self-build) | AppCenter callback | 发现新版本 %s | 下载 / 下次再说 | no | `App.kt:210-240` |
| Add block keywords | 添加黑/白名单 | hint 可用空格分隔多个关键词… | 取消 / 添加 | no | `BlockListPage.kt` |
| Custom theme | AppTheme → 自定义 | 设置自定义主题 (color picker, hex, 2 switches) | 取消 / 完成 | no | `AppThemePage.kt:120-300` |
| Clear image cache | Settings row | snackbar only (size) | — | yes (cache) | `MoreSettingsPage.kt:120-135` |
| Clear history | History toolbar | — (no dialog) | — | yes, unconfirmed | `HistoryPage.kt:74-92` |
| Logout | AccountManage row | — (no dialog) | — | yes, unconfirmed | `AccountManagePage.kt` |

### 4.6 Floating action button (forum)

`FloatingActionButton` 56.dp, primary container, bottom-end 16.dp margin, behavior from `forumFabFunction`:

| Value | Icon | Action |
|---|---|---|
| `post` (default) | `Add` | toast “该功能尚未实现” (posting a new thread is **not implemented**) |
| `refresh` | `Refresh` | dispatch refresh + animate scroll to top |
| `back_to_top` | `ArrowUpward` | animate scroll to top (only when scrolled) |
| `hide` | — | no FAB |

Source: `ForumPage.kt:700-760`.

### 4.7 Empty / loading / error components

| Where | Component | Detail |
|---|---|---|
| Full screen lists | `StateScreen` | loading Lottie paper plane, empty Lottie box + reload, error `ErrorScreen` |
| Home | skeleton grid | 8 `ForumItemPlaceholder` + header placeholders |
| Forum | skeleton header + 4 feed placeholders | `FeedCardPlaceholder` |
| Thread | empty Lottie in list when page 1 empty, with 刷新 | `ThreadPage.kt:1120-1160` |
| List footer | `DefaultIndicator` | spinner + 加载中… / 松开加载 / 上拉加载 / 没有更多了 |
| Blocked | `BlockTip` | 由于你的屏蔽设置，第 N 楼已被屏蔽 / 该回复已被屏蔽 / 该贴已被屏蔽 / 该消息已被屏蔽 |
| Inline error | `ErrorTipScreen` | 加载失败 + 重试 button |

---

## 5. Gestures / interactions

### 5.1 Back handling

| Context | First back | Second back | Source |
|---|---|---|---|
| Any tab ≠ 首页 | switch to 首页 (no exit) | exit | `MainPage.kt:281-288` |
| Main page root | system back → activity finish (default) | — | — |
| ThreadPage, plain state | navigateUp | — | `ThreadPage.kt` MyBackHandler |
| ThreadPage with bottom sheet open | close sheet | — | Compose Destinations sheet |
| ThreadPage, thread collected | dialog “本次阅读到第 N 楼，是否更新收藏楼层？” → 确定/取消 | navigateUp on cancel | `ThreadPage.kt:733-770` |
| SearchPage with keyword | clear keyword + results | navigateUp | `SearchPage.kt:158-166` |
| LoginPage while loading | blocked (snackbar “正在获取账号信息”) | — | `LoginPage.kt` |
| SubPostsSheetPage | dismiss sheet | — | sheet nav |
| PhotoViewActivity | finish (returns to list) | — | activity |
| Reply sheet | dismiss; draft retains text | — | sheet |
| AppThemePage | restore previous theme + up | — | `AppThemePage.kt` |

`MyBackHandler` is destination-scoped: a handler only fires when the current destination’s `baseRoute` matches, so nested sheets don’t leak handlers (`SRC/ui/widgets/compose/BackHandler.kt:10-27`).

### 5.2 Gesture matrix

| Surface | Gesture | Effect | Condition / pref | Source |
|---|---|---|---|---|
| Bottom-nav tab | tap | switch page; re-tap current tab → `GlobalEvent.Refresh(id)` | — | `MainPage.kt:291-310` |
| Explore tab | tap | select; re-tap → refresh that tab | — | `ExplorePage.kt:196-210` |
| Drawer (compact) | edge swipe / hamburger tap | open drawer | width Compact | `MainPage.kt:213-238` |
| Drawer item | tap | switch page + close | — | `MainPage.kt:120-160` |
| Forum header | vertical scroll (nested) | collapse/expand header by delta, clamp to header height | — | `ForumPage.kt:390-470` |
| Forum header | tap forum name/arrow | → ForumDetailPage | — | `ForumPage.kt:237-243` |
| Forum tab 最新 | tap | open sort dropdown (回复时间/发贴时间) | — | `ForumPage.kt:600-640` |
| Good classify chip | tap | reload good list with `class_id` | 精华 tab | `ForumThreadListPage.kt:125-153` |
| List | pull down | refresh (threshold 75 % of 72.dp) | screens with `PullRefreshLayout` | `PullToRefresh.kt:36-123` |
| List | pull up near end (70.dp) | load more after 500 ms dwell | `hasMore` | `LoadMore.kt:57-160` |
| Thread list | tap post card | open reply composer | logged in && `!hideReply` | `ThreadPage.kt:1770` |
| Thread post | long-press card | anchored menu (回复/复制/举报/收藏到此楼/删除) | — | `ThreadPage.kt:1770-1860` |
| Thread sub-post | tap | open sub-posts sheet | not blocked | `ThreadPage.kt:1930` |
| Thread sub-post | long-press | menu (回复/复制/举报/删除) | — | `ThreadPage.kt:1920-1990` |
| Thread header 全部/只看楼主 | tap | reload first page with `seeLz` toggle | — | `ThreadPage.kt:1090-1110` |
| Thread load-previous row | tap | load previous page and keep position | `hasPrevious` | `ThreadPage.kt:1050-1080` |
| Thread bottom bar agree | tap | optimistic like toggle | thread loaded | `ThreadPage.kt:1660-1700` |
| Thread back gesture | system back | close sheet → favorite-mark dialog → up | — | §5.1 |
| Thread menu toggles | tap | reload with new flag; sheet closes | — | `ThreadPage.kt:2104-2200` |
| Post “收藏到此楼” | menu tap | `addStoreFlow` with floor | logged in | `ThreadPage.kt` |
| Comment count link | tap “查看全部 N 条回复” | open sub-posts sheet | sub-post count > 0 | `ThreadPage.kt:1900` |
| Sub-posts list | pull up | load more floors | `hasMore` | `SubPostsPage.kt:399` |
| Sub-posts bottom bar | tap | open `ReplyDialog` | logged in && `!hideReply` | `SubPostsPage.kt:342-380` |
| Reply editor | typing | draft save every 500 ms (debounced) | text non-empty | `ReplyPage.kt:271-293` |
| Reply editor | scroll inside | nested scroll with IME; panel height preserved | — | `ReplyPage.kt:600-680` |
| Emoji grid | tap | insert `#(name)` at caret | — | `ReplyPage.kt:540-570` |
| Image strip | tap X | remove selected image | image selected | `ReplyPage.kt` |
| Image strip | tap + | open picker (max 9) | top-level reply | `ReplyPage.kt:430-480` |
| Reply 原图 | tap checkbox | toggle origin upload | images > 0 | `ReplyPage.kt` |
| Search box | IME Search | run search | text non-empty | `SearchPage.kt` |
| Search history chip | tap / long-press | search / delete entry | — | `SearchPage.kt:420-470` |
| Search result | tap | open forum/thread/user | — | `Search.kt` |
| Search thread tab | sort chip | re-query with sort | — | `SearchThreadPage.kt` |
| Any image | tap | open `PhotoViewActivity` (pager at index) | image loaded | `Images.kt:299-310` |
| Any image (not loaded) | tap | load image (no navigation) | smart-no-image mode | `Images.kt:302-306` |
| Any image | long-press (hold) | **peek preview**: image animates from its slot to center (80/60/40 % width by size class), origin image crossfades in, 6.dp corners; release → spring back | `enablePreview` | `Images.kt:74-215,288-297` |
| Any image | drag after long-press | no-op (logged) | — | `Images.kt:315-319` |
| PhotoView | horizontal swipe | previous/next image, prefetch at ends | >1 image | `PhotoViewActivity.kt:170-250` |
| PhotoView | pinch / double-tap | zoom (zoomimage `SketchZoomAsyncImage`) | — | `PhotoViewActivity.kt:180` |
| PhotoView | single tap | close activity | — | `PhotoViewActivity.kt` |
| Video | tap | show controls (auto-hide 5 s) | — | `MediaControlGestures.kt:103`, `DefaultVideoPlayerController.kt:264-285` |
| Video | double-tap left 40 % | quick rewind | — | `MediaControlGestures.kt:92-100` |
| Video | double-tap right 60 % | quick forward | — | `MediaControlGestures.kt:92-100` |
| Video | horizontal drag | pause + scrub (max 60 s per screen width), seek 200 ms after drag stops, resume if was playing | — | `MediaControlGestures.kt:110-150` |
| Video | drag seek bar thumb | seek with buffered indicator | — | `video/SeekBar.kt:235` |
| Video | center play/pause button | toggle playback | — | `video/MediaContaonButtons.kt` |
| Snackbar | swipe | dismiss (Material host) | — | `Scaffold.kt:33` |
| Bottom sheet | drag down | dismiss sheet | — | Accompanist sheet |
| FAB | tap | per `forumFabFunction` | — | `ForumPage.kt:700-760` |
| Home forum item | long-press | menu 置顶/取消置顶, 复制吧名, 取消关注 | — | `HomePage.kt` |
| Home history header | tap chevron | collapse/expand history row (chevron rotates 90°) | history exists | `HomePage.kt:470-520` |
| Thread store item | long-press | 取消收藏 menu | — | `ThreadStorePage.kt` |
| Thread store item | tap | open thread at saved `markPid` | — | `ThreadStorePage.kt` |
| History item | tap X | delete row immediately | — | `HistoryPage.kt` |
| Notification quoted block | tap | open sub-posts or thread | — | `NotificationsListPage.kt` |
| Dislike reasons | tap | multi-select toggles; submit hides thread | personalized card | `DislikeBtn.kt` |
| Block list row | tap X | remove keyword/user | — | `BlockListPage.kt` |
| Any selectable text (copy dialog) | long-press | native selection handles inside `SelectionContainer` | — | `CopyDialogPage.kt:129` |

### 5.3 Keyboard / IME actions

| Field | IME action | Behavior | Source |
|---|---|---|---|
| SearchBox | `ImeAction.Search` | perform search, hide keyboard | `Search.kt:396-430` |
| In-forum search box | `ImeAction.Search` | search in forum | `ForumSearchPostPage.kt` |
| Jump-page prompt | numeric keyboard (`KeyboardType.Number`) | confirm enabled only for 1..totalPage | `ThreadPage.kt:820-840` |
| Reply editor | default (multi-line) | Enter inserts newline; send only via send button | `ReplyPage.kt` |
| Add block keywords | default | Enter not special; space splits keywords | `BlockListPage.kt` |
| Theme/custom hex field | `ImeAction.Done` | commit color | prefs widgets |
| Edit profile intro | default | counter, max 500 | `EditProfileActivity.kt` |
| Any dialog with single-line field | `ImeAction.Done` | dismiss keyboard | `Dialogs.kt` |

There are no hardware keyboard shortcuts (`onKeyEvent` is only used to intercept `KEYCODE_BACK` in `FullScreen.kt:115-122` and legacy `KeyEventManager`).

### 5.4 System entry points

| Entry | Action | Source |
|---|---|---|
| Launcher long-press → 一键签到 | start `OKSignActivity` trampoline | `res/xml/shortcut_new.xml` |
| Launcher → 我的收藏 | `tblite://favorite` | same |
| Launcher → 搜索 | `tblite://search` | same |
| Launcher → 消息 | `tblite://notifications/0` | same |
| Quick Settings tile | start OK sign service | `OKSignTileService.java` |
| `com.baidu.tieba://unidispatch/frs?kw=` | open ForumPage | `MainActivityV2.kt:234-260` |
| `com.baidu.tieba://unidispatch/pb?tid=` | open ThreadPage | same |
| `tblite://thread/{id}` etc. | deep links | nav graph |
| Clipboard tieba URL | prompt to open (dedup by URL, once per session) | `MainActivityV2.kt:349-420` |
| Share sheet (external → app) | not supported (no `ACTION_SEND` intent filter) | manifest |

### 5.5 Multi-select

| Surface | Selection | Limit | Confirm | Source |
|---|---|---|---|---|
| Reply images | grid of chosen images, each removable | 9 | implicit on send | `ReplyPage.kt` |
| System photo picker | `PickMultipleVisualMedia` | 9 | picker “完成” | `MainActivityV2.kt:421-505` |
| Matisse fallback | album multi-select | 9 | “完成” | `ImagePickerActivity` |
| Dislike reasons | 2-column grid, multiple | none | 不感兴趣 button | `DislikeBtn.kt` |
| Block keywords | space-separated text | none | 添加 | `BlockListPage.kt` |
| Multi-account | single-select switch | — | immediate | `AccountManagePage.kt` |

### 5.6 Copy / share / download matrix

| Content | Copy path | Share path |
|---|---|---|
| Post/sub-post text | long-press → 复制 → `CopyTextDialogPage` (selectable, 长按自由复制) | long-press → 分享? (post menu has no share; thread menu has 分享) |
| Thread link | thread menu → 复制链接 (`https://tieba.baidu.com/p/{tid}`) | thread menu → 分享 → `Intent.ACTION_SEND` text |
| Forum name | forum overflow (legacy) → 复制吧名 | — |
| User ID | profile chip → copy + toast | — |
| Image | — | PhotoView share (downloads temp file then `ACTION_SEND` image/*) |
| Image | — | PhotoView download → `MediaStore` Pictures/TiebaLite |
| Voice | sub-post menu → 保存语音 (`menu_save_audio`) | — |
| BDUSS | account sheet → 复制 BDUSS (debug-ish) | — |
| Web page | WebView overflow → 复制链接 | overflow → 在浏览器内打开 |

### 5.7 Scroll behaviors

| Behavior | Detail | Source |
|---|---|---|
| Collapsing toolbar | header offset follows scroll, clamped; content moves up to `-headerHeight`; toolbar title appears at threshold | `ForumPage.kt:390-470` |
| Sticky thread header | `stickyHeader` “回复 N” + 全部/只看楼主, 13.sp | `ThreadPage.kt:1080-1130` |
| Sticky date headers | 今天 / 昨天或更早 chips in history | `HistoryListPage.kt` |
| Scroll to top | FAB `back_to_top` / `refresh`; `GlobalEvent.ScrollToTop` on tab re-tap (personalized/concern) | `FeedList.kt`, `PersonalizedPage.kt` |
| Preserve position on reload | load previous inserts above without jump (uses `LazyListState` index/offset) | `ThreadPage.kt:1300-1330` |
| Descending mode | list reversed; “以下为最新回复” marker after latest block | `ThreadPage.kt:1150-1170` |
| Load-more prefetch | when last visible index ≥ size-2 | `LoadMore.kt:61-150` |
| Nested scroll | toolbar + header consume before list; IME nested scroll in reply | `ForumPage.kt`, `ReplyPage.kt` |
| Pager | horizontal swipe between forum tabs, explore tabs, notifications, profile tabs, search result tabs; `userScrollEnabled` false only for main shell | various |
| Overscroll | platform stretch (no custom glow) | — |

---

## 6. Theme / design metrics

### 6.1 Theme model

- Compose Material **2**. `TiebaLiteTheme` (`SRC/ui/common/theme/compose/Theme.kt:452`) reads `ThemeUtil.themeState`, optional dynamic color (`useDynamicColorTheme` pref, Android 12+), and builds an `ExtendedColors` object published via `LocalExtendedColors`/`ExtendedTheme.colors` (`Theme.kt:488-492`).
- On top it also installs a Material `Colors` whose `primary/primaryVariant/secondary/surface/background/onX` map to the extended tokens (`Theme.kt:470-486`).
- Base themes are Android XML themes (`AppTheme`, `TiebaLite.White`, `TiebaLite.Translucent.Light/Dark`, `TiebaLite.Blue.Dark`, `TiebaLite.Grey.Dark`, `TiebaLite.Amoled.Dark`, `TiebaLite.Black`), resolved per-attribute by `App.ThemeDelegate.getColorByAttr(context, R.attr.…, theme)` — Compose reads them, no hard-coded copy (`Theme.kt:315-450`).
- Selectable themes (`ThemeUtil.kt:65-77`): `translucent`, `translucent_light`, `translucent_dark`, `custom`, `tieba` (a.k.a. white), `black`, `blue`, `purple`, `pink`, `red`, `blue_dark`, `grey_dark`, `amoled_dark`.
- Night mode is a property of the theme (`isNightMode` in `ExtendedColors`), not a separate flag; `follow_system_night` resolves `systemNight` on the fly. Dark-mode switch triggers `AppCompatDelegate` night mode + activity recreate.
- Translucent themes use `TranslucentThemeActivity` to set a background image (crop, blur 0–25, alpha 0–255) drawn behind transparent surfaces; `windowBackground` becomes the image.
- The “custom” theme = color picker chosen primary/accent + translucency sub-options, stored as hex strings.

### 6.2 Color tokens (`ExtendedColors`, `Theme.kt:28-58`)

| Token | Used for | Light (tieba/white) | Dark blue_dark | grey_dark | amoled_dark |
|---|---|---|---|---|---|
| `primary` | selected tabs/buttons | **default `tieba`: #000000** (`theme_color_new_primary_light`); other light themes: `theme_color_primary_<theme>` (#4477E0 blue, #FF9A9E pink, #C51100 red, #512DA8 purple, #000 black) | #5588D7 (`theme_color_new_primary_night`) | #5588D7 | #5588D7 |
| `accent` | links, highlights, retry | `theme_color_accent_<theme>` (#4477E0 for tieba/white/blue, #FF9A9E pink, #C51100 red, #512DA8 purple, #000 black) | #4477E0 | #4477E0 | #4477E0 |
| `onPrimary` / `onAccent` | text on accent | #FFFFFF (`theme_color_on_accent_light`) | #17212B | #202020 | #000000 |
| `topBar` | toolbar bg | #FFFFFF | #17212B | #202020 | #000000 |
| `onTopBar` | toolbar icons/title | #474B54 (`colorToolbarText`) | #FFFFFF | #FFFFFF | #FFFFFF |
| `onTopBarSecondary` | subtitle/hint | #808080 | #CCEEEEEE | #CCEEEEEE | #CCEEEEEE |
| `onTopBarActive` | active action | accent #4477E0 | #FFFFFF | #FFFFFF | #FFFFFF |
| `topBarSurface` | pill/search bg | #F8F8F8 | #242F3D | #2C2C2C | #1E1E1E |
| `onTopBarSurface` | text on pill | #BFBFBF | #626C79 | #5C5C5C | #5C5C5C |
| `bottomBar` | bottom nav bg | #FFFFFF (`colorNavBar`) | #1B2733 | #303030 | #171717 |
| `bottomBarSurface` | reply bar surface | #F3F7FA | #141F2A | #242424 | #282828 |
| `onBottomBarSurface` | reply placeholder | #8D9194 | #5C5C5C | #5C5C5C | #5C5C5C |
| `text` | primary text | #000000 | #EEEEEE | #EEEEEE | #EEEEEE |
| `textSecondary` | metadata | #808080 | #808080 | #808080 | #808080 |
| `textDisabled` | disabled | #696969 | #CC808080 | #CC808080 | #CC808080 |
| `background` | screen bg | #FFFFFF | #17212B | #202020 | #000000 |
| `windowBackground` | behind content | #F8F8F8 | #17212B | #202020 | #1E1E1E |
| `card` | card container | #FFFFFF | #202B37 | #2A2A2A | #101010 |
| `floorCard` | sub-post / quote bg | #F8F8F8 | #242F3D | #1E1E1E | #1E1E1E |
| `chip` | chips / pill bg | #F8F8F8 | #242F3D | #323232 | #1E1E1E |
| `onChip` | chip text | #808080 | #68737E | #808080 | #808080 |
| `unselected` | inactive tab/badge | #CCCCCC | #5A6670 | #808080 | #808080 |
| `divider` | 1.dp rules | #F5F5F5 | #242F3D | #1E1E1E | #1E1E1E |
| `indicator` | tab underline area | #FFFFFF | #202B37 | #252525 | #1C1C1C |
| `shadow` | elevation tint | #E9E9E9 | #191919 | #191919 | #191919 |
| `placeholder` | skeleton / image placeholder | #F0F0F0 | #99000000 | #99000000 | #99000000 |

Dynamic color variants derive every token from `TonalPalette` (light: primary40/neutralVariant99; dark: primary80/neutralVariant10; black: neutralVariant0) (`Theme.kt:210-310`). Skeleton shimmer uses `placeholder` + `indicator`.

Derived tokens (`SRC/ui/common/theme/compose/ThemeExtensions.kt`): `pullRefreshIndicator` and `loadMoreIndicator` = `windowBackground` on translucent themes else `indicator`; `threadBottomBar` = `windowBackground` on translucent else `bottomBar`; `menuBackground` = `windowBackground` on translucent else `card`; `invertChipBackground`/`invertChipContent` as above.

### 6.3 Typography

Material 2 defaults, only three styles overridden (`SRC/ui/common/theme/compose/Type.kt:9-26`):

| Style | Spec |
|---|---|
| `body1` | 16.sp normal |
| `subtitle1` | 16.sp **bold**, letterSpacing 0.15.sp |
| `button` | 14.sp medium, letterSpacing 0.15.sp |

Everything else = Material 2 defaults: h4 34/regular, h5 24/regular, h6 20/medium, subtitle2 14/medium, body2 14/regular, caption 12/regular, overline 10/regular. Notable local overrides: thread sticky header 13.sp bold, sub-post body 13.sp, top-bar title h6 bold, thread forum pill 14.sp, chip 12.sp, snackbar 14.sp, timeline metadata caption 12.sp.

### 6.4 Shape, size, spacing

| Token | Value | Source |
|---|---|---|
| Shape.small | 4.dp | `Shape.kt:7` |
| Shape.medium | 12.dp | `Shape.kt:8` |
| Shape.large | 0.dp (unused; cards use custom 6.dp) | `Shape.kt:9` |
| Bottom sheet top corners | 12.dp | sheet nav config |
| Feed media / origin card / floor card | 6.dp | `FeedCard.kt:794`, `ThreadPage.kt:1590` |
| Chips | 100.dp pill (some 3.dp for 置顶 label) | `Chip.kt`, `ForumThreadListPage.kt:164` |
| Buttons | 100.dp pill, 36.dp min height | `Buttons.kt:34` |
| Search box | 6.dp, 40.dp height, `topBarSurface` | `Search.kt:396-430` |
| Dialog | 8.dp radius (`radius` dimen) | `styles.xml:170` |
| Toolbar | 56.dp; `space_toolbar_top` 45.dp for status inset | `Toolbar.kt`, `dimens.xml:3` |
| Card margin | 12.dp (legacy) / list padding 16.dp horizontal, 8.dp vertical | `dimens.xml:10` |
| Card content padding | 16.dp horizontal, 16.dp vertical, 8.dp child gap | `FeedCard.kt:207-236` |
| Avatar sizes | 24 / 36 / 48 / 56 / 96.dp (profile) | `Avatars.kt:33-38` |
| FAB | 56.dp, 16.dp margin | `ForumPage.kt` |
| Bottom nav | 56.dp + nav-bar inset | Material |
| Icon default | 24.dp, 20.dp in chips, 18.dp inline level | various |
| List divider | 1.dp `divider`; feed separators 2.dp in personalized | `ForumThreadListPage.kt:242`, `PersonalizedPage.kt:365` |
| Reply fields min height | 40.dp (fake), editor 1–5 lines | `ThreadPage.kt:1660`, `ReplyPage.kt` |
| Load-more trigger | 70.dp before end | `LoadMore.kt:57` |
| Pull-refresh distance | 72.dp, threshold 0.75 | `PullToRefresh.kt:123` |

### 6.5 Elevation / strokes / icons

- Material elevation is minimal: app bar 0.dp, cards 0.dp (flat design), dialogs 8.dp shadow, FAB default 6.dp, bottom sheet 8.dp, snackbar 6.dp.
- Borders: 1.dp `divider` on text fields, 1.dp `onTopBar` tint on outlined buttons, 1.dp `divider` between list items.
- Icons are Material Rounded/Outlined (`Icons.Rounded.*`, `Icons.Outlined.*`), 24.dp; filled state = agree active (`Icons.Rounded.ThumbUp`), outline otherwise; animated vector drawables for the 4 bottom-nav icons (`res/drawable/ic_animated_rounded_*.xml`); `ic_oksign` for sign.
- Level badges: compact colored chip text (LV + number), colors by level bucket (1–3 grey, 4–9 blue, 10–15 orange, 16+ red/purple) rendered via `LevelBadge` (see `ThreadPage.kt` user header).

### 6.6 Dark mode / AMOLED

- Three dark themes: `blue_dark` (default night, #17212B surfaces), `grey_dark` (#202020), `amoled_dark` (pure black toolbar/background, #101010 cards).
- `follow_system_night` overrides manual switch; toggling while followed asks to stop following.
- Images can be dimmed at night (`imageDarkenWhenNightMode`, mask `#99000000` via Sketch `MaskTransformation`, `Images.kt:239-244`).
- Status-bar icons: light in dark themes; `status_bar_darker` pref can darken the status bar scrim; edge-to-edge with transparent bars and contrast enforcement disabled.
- Splash/window background follows theme `windowBackground`; activity recreation on theme change.

### 6.7 Adaptive / tablet / posture

| Behavior | Rule | Source |
|---|---|---|
| Window size class | `calculateWindowSizeClass` at activity level (`LocalWindowSizeClass`) | `BaseComposeActivity.kt:88` |
| Main navigation | Compact → bottom nav; Medium → rail; Expanded → permanent drawer; book posture → rail | `MainPage.kt:213-238` |
| Content alignment | TOP for Compact height, CENTER otherwise | `MainPage.kt:245-262` |
| Home grid | `Adaptive(180.dp)`; 1 column when `listSingle` | `HomePage.kt:108-114` |
| Forum thread list | items capped to 50 % width on Expanded, centered | `ForumThreadListPage.kt:177-181` |
| Feed lists | `Container` width fraction by size class (100/80/60 %) | `ui/widgets/compose/Containers.kt` |
| User profile | Expanded → two-pane (profile column + tabs 1:2) | `UserProfilePage.kt:200-260` |
| Image peek width | 80 % Compact / 60 % Medium / 40 % Expanded | `Images.kt:93-99` |
| Sheets | full width on phones; no explicit max-width wrapper in reference | `MainActivityV2.kt` sheet nav |
| Multi-window | state preserved via ViewModel + `rememberSaveable`; no special layout | — |
| Insets | status/nav padded manually; IME padding in reply; `liftUpBottomBar` adds 16.dp min height | `ReplyPage.kt`, `ThreadPage.kt:1670` |

### 6.8 Motion

| Animation | Spec | Source |
|---|---|---|
| Nav push/pop | horizontal slide only (no fade), `spring(StiffnessMediumLow, IntOffset.VisibilityThreshold)` | `MainActivityV2.kt:563-598` |
| Bottom sheet | slide up with `spring(StiffnessMediumLow)`, `skipHalfExpanded=true`; scrim 32 % black from MainActivity, transparent over thread | `MainActivityV2.kt:598-606` |
| Tab indicator | animated width/offset (`animateDpAsState`) | `Tabs.kt:433` |
| Home history chevron | `animateFloatAsState` rotate 0°→90° (default spring) | `HomePage.kt:523-556` |
| Image peek | scale/translate spring `StiffnessMedium`, 6.dp corners, origin crossfade at end | `Images.kt:120-215` |
| Dislike removal | `shrinkVertically() + fadeOut()`, enter none | `PersonalizedPage.kt:330-340` |
| Snackbar | Material slide/fade + swipe dismiss | `Scaffold.kt` |
| Loading | Lottie paper plane (loop), skeleton shimmer for home/forum | `states/States.kt`, placeholders |
| Nav icon | animated vector (AVD) crossfade on select | `ic_animated_rounded_*` |
| Pull refresh | spring settle, indicator arrow rotates | `PullToRefresh.kt` |
| Theme switch | activity recreate (no shared-element) | `ThemeUtil.switchNightMode` |
| FAB scroll-to-top | `animateScrollToItem(0)` (default spring) | `ForumPage.kt` |

### 6.9 Assets

- Lottie (`app/src/main/res/raw`): `lottie_astronaut.json` (home logged-out), `lottie_audio_wave.json`, `lottie_bug_hunting.json` (error detail), `lottie_empty_box.json`, `lottie_error.json`, `lottie_hide.json`, `lottie_loading_paperplane.json`, `lottie_no_internet.json`.
- Launcher icons: 4 variants (`ic_launcher`, `ic_launcher_new`, `ic_launcher_new_themed`, `ic_launcher_new_invert`), plus round/adaptive XML and 4 activity aliases.
- Placeholders: `ImageUtil.getPlaceHolder(context, type)` (grey rounded rect), avatar initial circle.
- Illustration colors follow `primary`/`placeholder`, so Lottie tinting is consistent across themes.

---

## 7. Feature matrix

Legend: ✅ full · ◐ partial/quirky · ▣ display-only · ✗ absent. “Source” = primary implementation site.

### 7.1 Identity, accounts, session

| Feature | Status | Behavior / limits | Source |
|---|---|---|---|
| WebView login | ✅ | wappass login, cookie scrape, account fetch, snackbar, auto-close 1.5 s | `LoginPage.kt:240-320` |
| Cookie-based session | ✅ | BDUSS/STOKEN/BAIDUID + derived web cookies; no refresh token | `AccountUtil.kt:142-220` |
| Multi-account | ✅ | unlimited LitePal rows; switch updates global account flow + broadcast; UI switches immediately | `AccountUtil.kt:40-140`, `AccountManagePage.kt` |
| Account switching UI | ✅ | drawer/rail avatar long-press or account sheet; AccountManagePage | `Toolbar.kt:71`, `AccountManagePage.kt` |
| Logout | ◐ | immediate, no confirmation, clears account + cookie | `AccountManagePage.kt` |
| Session-expiry handling | ◐ | `force_login` endpoints throw `TiebaNotLoggedInException`; UI toasts 请先登录; no auto re-login | `ForceLoginInterceptor.kt` |
| Anonymous read | ✅ | forum/thread/search work without account (server-dependent); writes prompt login | throughout |
| Account stats refresh | ✅ | profile fetch on login and user page refresh | `AccountUtil.fetchAccountFlow` |
| BDUSS copy | ✅ | account sheet action (debug/backup) | `title_copy_bduss` |

### 7.2 Forums

| Feature | Status | Behavior / limits | Source |
|---|---|---|---|
| Forum home | ✅ | header, follow/sign, latest/good tabs, sort menu | `ForumPage.kt` |
| Latest list | ✅ | `frsPage` + `threadList` gap fill, 30/page, pull refresh | `ForumThreadListViewModel.kt` |
| Good/essence list | ✅ | classify chips, `is_good=1`, refresh per class | `ForumThreadListPage.kt:125` |
| Sort 回复时间/发贴时间 | ✅ | `sort_type` 0/1, persisted per forum? (global `default_sort_type`) | `ForumPage.kt:600-640` |
| Follow / unfollow | ✅ | optimistic + snackbar; unfollow confirm; logged-out header press **NPEs** on `account!!.tbs` (`ForumPage.kt:746-762`) | `ForumViewModel` |
| Sign in (single) | ✅ | `forum/sign`, button label 已签N天 | `ForumViewModel` |
| Forum detail | ✅ | name/avatar/intro/stats | `ForumDetailPage.kt` |
| Forum rules (吧规) | ✅ | banner + rule chapters | `ForumRuleDetailPage.kt` |
| In-forum search | ✅ | keyword + sort 时间/相关 + only-thread filter | `ForumSearchPostPage.kt` |
| Forum level/member/bawu info | ✗ | protobuf endpoints exist but no UI | `OfficialProtobufTiebaApi.kt:95-110` |
| Forum management/moderation | ✗ | no ban/mute/置顶/加精; only delete own content | — |
| Send forum to desktop | ✅ | launcher shortcut via `ShortcutManager` | `ForumPage.kt` |
| Forum stats row | ▣ | source code exists but commented out in header | `ForumPage.kt:246-330` |
| Create forum | ✗ | — | — |

### 7.3 Threads, floors, sub-posts

| Feature | Status | Behavior / limits | Source |
|---|---|---|---|
| Thread reader | ✅ | first post, floors, sticky header, bottom bar | `ThreadPage.kt` |
| Ascending / descending | ✅ | toggle reloads first page; markers “以下/以上为最新回复” | `ThreadPage.kt:1150-1170` |
| 只看楼主 | ✅ | `lz=1` reload | `ThreadPage.kt:1090` |
| Immersive reading | ✅ | hides avatars/metadata, forces seeLz | `ThreadPage.kt:1195-1215` |
| Jump to page | ✅ | numeric prompt, 1..totalPage | `ThreadPage.kt:820-840` |
| Load previous page | ✅ | prepends without scroll jump | `ThreadPage.kt:1300-1330` |
| Load more / latest replies | ✅ | auto prefetch; `LoadLatestPosts` fallback | `ThreadPage.kt` |
| Sub-posts preview | ✅ | inline 4-line ellipsis, 楼主 chip | `ThreadPage.kt:1900-1990` |
| Sub-posts full / sheet | ✅ | two presentations, target scroll, reply | `SubPostsPage.kt` |
| Sub-post agree | ✅ | optimistic toggle | `SubPostsPage.kt:662` |
| Rich content | ◐ | text, link, image, video, voice, emoticon, @; no polls/lottery/table/barrge | `Extensions.kt:222-350` |
| Image grid | ✅ | 1–9 images, +N overflow, preview/zoom | `FeedCard.kt:431-594` |
| Video playback | ✅ | ExoPlayer, gestures, 5 s controls | `video/` |
| Voice playback | ✅ | stream from voice URL, duration | `Voices.kt` |
| Thread title/abstract | ✅ | title hidden when `is_ntitle=1` | `ThreadPage.kt:940` |
| Share thread | ✅ | system share text link | `ThreadPage.kt:2104` |
| Copy thread link | ✅ | `https://tieba.baidu.com/p/{tid}` | same |
| Bookmark / favorite floor | ✅ | add store with `markPid`/floor, update-on-back | `ThreadViewModel` |
| Thread history | ✅ | saves pid/seeLz/from/history | `ThreadPage.kt:870-905` |
| Report thread/post | ✅ | `checkjubao` URL → WebView | `TiebaUtil.reportPost` |
| Delete own thread/post | ✅ | confirm dialog | `ThreadViewModel:476` |
| Edit own post | ✗ | no edit endpoint/UI | — |
| New thread composer | ✗ | FAB shows “该功能尚未实现” (`toast_feature_unavailable`) | `ForumPage.kt:620-630` |
| Poll/vote | ✗ | — | — |
| Thread “hot” sort | ✗ | constant exists (`SORT_TYPE_HOT=2`), no UI | `ThreadViewModel.kt:1220-1225` |

### 7.4 Posting / reply

| Feature | Status | Behavior / limits | Source |
|---|---|---|---|
| Reply to thread | ✅ | protobuf `addPost` (App), `post_from=13` | `AddPostRepository.kt:25` |
| Reply to floor (楼中楼) | ✅ | `sub_post_id` + quote prefix | `ReplyPage.kt:572-585` |
| Quote reply | ✅ | @-style quote token `#(reply, portrait, name)` | same |
| @ mention | ◐ | can type/insert text; no user picker | — |
| Emoji | ✅ | emoji panel, `#(name)` tokens, built-in 300+ set | `ReplyPage.kt:540`, `EmoticonManager.kt` |
| Images in reply | ✅ | max 9, chunked upload, watermark, 原图 | `ReplyPage.kt`, `ImageUploader.kt` |
| Draft autosave | ✅ | per target key, 500 ms debounce, deleted on success | `ReplyPage.kt:271-293` |
| Draft manager | ✗ | no screen to list/restore drafts | — |
| Reply warning | ✅ | blocking dialog, 3 choices, pref-gated | `ReplyPage.kt:712-732` |
| Official-client handoff | ✅ | `com.baidu.tieba://unidispatch` intent, toast if absent | `ReplyPage.kt:695-710` |
| Reply success sync | ✅ | global event, reload latest, scroll to it | `ThreadPage.kt:712-740` |
| Character limit | ◐ | shows counter, no hard max; server may reject | `ReplyPage.kt` |
| Rich text editor | ✗ | plain text + emoji tokens only; no bold/color/@ picker | — |
| Video/GIF upload | ✗ | images only | — |
| Reply to sub-post from sheet | ✅ | in-place `ReplyDialog` | `SubPostsPage.kt` |

### 7.5 Reactions, reports, blocks

| Feature | Status | Behavior / limits | Source |
|---|---|---|---|
| Agree thread/post | ✅ | optimistic, rollback on error, snackbar retry | `ThreadViewModel:411-439` |
| Agree sub-post | ✅ | same | `SubPostsPage.kt` |
| Agree count display | ✅ | short-number formatting | `getShortNumString` |
| Disagree | ✗ | no API usage | — |
| Report post/thread | ✅ | category=1 checkjubao → WebView report form | `TiebaUtil.kt:119-137` |
| Report user | ✗ | only posts | — |
| Block keywords | ✅ | black/white lists, space-separated, JSON storage | `BlockManager.kt` |
| Block user | ✅ | from profile or block list; black/white | `UserProfilePage.kt`, `BlockListPage.kt` |
| Hide blocked content | ✅ | pref: tip vs fully hidden | `BlockableContent` |
| Block video | ✅ | hides video threads in feeds/forum | `blockVideo` |
| Block category meanings | ✅ | 黑名单 always hide; 白名单 un-hide (see `BlockManager.shouldBlock`) | `BlockManager.kt` |
| Admin exclusions (ban/mute) | ✗ | not implemented | — |

### 7.6 Search & suggestions

| Feature | Status | Behavior / limits | Source |
|---|---|---|---|
| Unified search | ✅ | 搜吧/搜贴/搜人 tabs | `SearchPage.kt` |
| Forum search | ✅ | web/hybrid `/mo/q/search/forum` | `SearchForumViewModel` |
| Thread search | ✅ | hybrid, `tt=1`, sort 新贴在前/旧贴在前/相关度, keyword highlight | `SearchThreadViewModel` |
| User search | ✅ | `/mo/q/search/user` | `SearchUserViewModel` |
| In-forum search | ✅ | `fname` + only-thread filter | `ForumSearchPostViewModel` |
| Search suggestions | ✅ | protobuf `searchSug`, 500 ms debounce | `SearchViewModel:119` |
| Search history | ✅ | LitePal SearchHistory/SearchPostHistory, delete/clear | `SearchViewModel` |
| Suggestion from history | ✅ | tapping history runs search | `SearchPage.kt` |
| Media in results | ✅ | 1–3 image grid, video badge | `Search.kt:323` |
| Pagination | ✅ | `pn` 1-based, load more | each VM |
| Empty/typo tolerance | ✗ | no “did you mean” | — |

### 7.7 Feeds & discovery

| Feature | Status | Behavior / limits | Source |
|---|---|---|---|
| Personalized feed | ✅ | protobuf, endless, refresh tip, hidden threads | `PersonalizedPage.kt` |
| Dislike feedback | ✅ | reasons grid (multi-select), `submitDislike`, local hide | `DislikeBtn.kt`, `PersonalizedViewModel:116` |
| Following feed | ◐ | logged-in only; `pageTag` + `lastRequestUnix` cursor; pull-refresh + load-more | `ConcernPage.kt` |
| Hot threads | ✅ | tab strip (`all` + codes), ranked list | `HotViewModel` |
| Topic ranking | ▣ | 2-column ranks + full list; **not clickable** (no topic detail) | `HotPage.kt`, `HotTopicListPage.kt` |
| Topic detail | ✗ | `topicDetail` endpoint unused | `AppHybridTiebaApi.kt:120` |
| Recommended users | ✗ | — | — |
| Recommended forums | ✅ | `forumrecommend` in home | `HomeViewModel` |

### 7.8 Inbox / notifications

| Feature | Status | Behavior / limits | Source |
|---|---|---|---|
| Replies to me | ✅ | `/c/u/feed/replyme`, paged | `NotificationsListViewModel` |
| @ me | ✅ | `/c/u/feed/atme` | same |
| Likes me | ✗ | endpoint defined, no tab/screen | `NewTiebaApi.kt` |
| Unread badge | ✅ | `/c/s/msg` poll + broadcast + nav badge | `NotifyJobService.kt` |
| Background polling | ✅ | WorkManager/JobScheduler every 30 min, persisted, any network | `NotifyJobService.kt:23-120` |
| Push (FCM) | ✗ | none | — |
| Notification channels | ✅ | messages channel (importance default) | `NotifyJobService.kt` |
| Mark read | ✗ | no read/unread management; badge count only | — |
| Reply from notification | ◐ | tap opens thread/sub-posts; no inline reply | `NotificationsListPage.kt` |

### 7.9 Bookmarks & history

| Feature | Status | Behavior / limits | Source |
|---|---|---|---|
| Bookmarks list | ✅ | paged, update badge, deleted badge | `ThreadStorePage.kt` |
| Bookmark floor | ✅ | `addStoreFlow` with `markPid`/floor | `ThreadViewModel:367` |
| Update bookmark | ✅ | dialog on back; “加载最新” snackbar | `ThreadPage.kt:750-860` |
| Remove bookmark | ✅ | long-press, immediate | `ThreadStorePage.kt` |
| Bookmark sort/prefs | ✅ | seeLz/desc prefs for collected threads | `collectThreadSeeLz`, `collectThreadDescSort` |
| Thread history | ✅ | local, per-account? (History has no uid column — global) | `History.kt` |
| Forum history | ✅ | visit records, 经过贴吧 tab | `HistoryPage.kt` |
| History continue | ✅ | opens at saved pid + seeLz | `HistoryListPage.kt` |
| Delete one / clear all | ✅ | clear all unconfirmed | `HistoryPage.kt:74-92` |
| History sync | ✗ | local only | — |

### 7.10 Profiles

| Feature | Status | Behavior / limits | Source |
|---|---|---|---|
| View profile | ✅ | header, stats, tabs | `UserProfilePage.kt` |
| Own profile edit | ✅ | nickname, sex, intro (≤500), avatar | `EditProfileActivity.kt`, `EditProfileViewModel` |
| Birthday edit | ◐ | API accepts birthday; no field in UI | `profileModify` params |
| Avatar upload/crop | ✅ | uCrop square → `/c/c/img/portrait` | `EditProfileViewModel:200-260` |
| Follow/unfollow user | ✅ | button + snackbar | `UserProfileViewModel` |
| User threads | ✅ | protobuf `userpost` `is_thread=1` | `UserPostViewModel` |
| User replies | ✅ | `is_thread=0`, quoted thread | same |
| Followed forums tab | ✅ | `/c/f/forum/like` | `UserLikeForumViewModel` |
| Fans/following lists | ✗ | counts only | — |
| User IP/age/level | ✅ | chips + level badge | `UserProfilePage.kt:940-980` |
| Copy user ID | ✅ | chip → clipboard + toast | same |
| Block from profile | ✅ | menu | same |

### 7.11 Media & upload

| Feature | Status | Behavior / limits | Source |
|---|---|---|---|
| Image viewer | ✅ | pager, zoom, tap close, share/download | `PhotoViewActivity.kt` |
| Album paging | ✅ | `/c/f/pb/picpage` +10 chunks, prefetch | `PhotoViewActivity.kt:143-165` |
| Image long-press peek | ✅ | animated full-screen peek | `Images.kt` |
| Image picker | ✅ | system `PickMultipleVisualMedia` or matisse, max 9 | `MainActivityV2.kt:421-505` |
| Chunked upload | ✅ | 512 KB chunks, resourceId, finish flag | `ImageUploader.kt:29-175` |
| Web base64 upload | ◐ | legacy path only | `MixedTiebaApiImpl.kt:702-722` |
| Original image upload | ✅ | `saveOrigin=true`, ≤10 MiB | `ImageUploader.kt` |
| Watermark | ✅ | none/username/forum | pref |
| Image compression | ✅ | >5 MiB downscale 1080p, JPEG 95 | `ImageUploader.kt` |
| Video upload | ✗ | — | — |
| Voice recording | ✗ | playback only | — |
| Save image | ✅ | MediaStore `Pictures/TiebaLite` | `PhotoViewActivity.kt:236-250` |
| Save voice | ◐ | menu item exists (`menu_save_audio`) | strings |

### 7.12 One-key sign & background

| Feature | Status | Behavior / limits | Source |
|---|---|---|---|
| Manual OK sign | ✅ | all followed forums, progress notification | `OKSignService.kt` |
| Slow mode | ✅ | 1 s delay between forums | pref `oksign_slow_mode` |
| Official App signer | ✅ | `msign` endpoint; fallback web signer | `OKSignService.kt:120-200` |
| Auto sign | ✅ | alarm at `auto_sign_time` | `AutoSignAlarm`, `BootCompleteSignReceiver` |
| QS tile | ✅ | `OKSignTileService` | manifest |
| Battery-optimization prompt | ✅ | dialog when auto-sign enabled and optimization not ignored; 3 actions, dismissible forever | `MainActivityV2.kt:424-447` |
| Sign result notification | ✅ | success/fail summary with expandable lines | `OKSignService.kt:200-260` |
| Auto sign on boot | ✅ | receiver | manifest |

### 7.13 Settings & customization

| Feature | Status | Details | Source |
|---|---|---|---|
| Theme picker | ✅ | 9 fixed themes + dynamic color + custom + 3 translucent variants | `AppThemePage.kt` |
| Night mode | ✅ | per-theme dark, follow system | `UserPage.kt` |
| AMOLED | ✅ | pure black theme | `ThemeUtil.kt` |
| Font scale | ✅ | ruler seek bar 0.8–1.3 (step 0.05) + live preview | `AppFontSizeActivity.kt:60-117` |
| App icon | ✅ | 4 variants + themed icon (A12) | `CustomSettingsPage.kt` |
| Home list single column | ✅ | `listSingle` | `HomePage.kt` |
| Hide 动态 tab | ✅ | `hideExplore` | `MainPage.kt:163-210` |
| Image load mode | ✅ | 4 modes, wifi check | `Images.kt:62-71` |
| Night image dim | ✅ | mask | `Images.kt:239-244` |
| Media hidden | ✅ | `hideMedia` | feeds |
| Default forum sort | ✅ | 回复/发贴 | `HabitSettingsPage.kt` |
| Forum FAB behavior | ✅ | 4 options | `ForumPage.kt` |
| Collected thread prefs | ✅ | seeLz/desc | `ThreadPage.kt` |
| Show username+nickname | ✅ | `show_both_username_and_nickname` | `StringUtil` |
| Home history row | ✅ | `homePageShowHistoryForum` | `HomePage.kt` |
| Reply warning | ✅ | `postOrReplyWarning` | `ReplyPage.kt` |
| Hide reply entry | ✅ | `hideReply` | thread/subposts |
| Custom picker | ✅ | `doNotUsePhotoPicker` | `MainActivityV2` |
| Built-in browser | ✅ | `use_webview` | `utils.kt:151-228` |
| Custom Tabs | ✅ | `use_custom_tabs` (disabled when webview on) | `MoreSettingsPage.kt` |
| Clear image cache | ✅ | Sketch cache size + clear | `MoreSettingsPage.kt:120-135` |
| Update check (CI) | ◐ | AppCenter only in self-build; pref toggles track | `App.kt:96` |
| Experimental features | ◐ | 7-tap version toggles pref | `AboutPage.kt` |
| Translucent theme | ✅ | bg image crop/blur/alpha | `TranslucentThemeActivity` |
| Status-bar darkening | ✅ | `status_bar_darker` | theme |
| Toolbar follows primary | ✅ | `custom_toolbar_primary_color` | theme |
| Language | ✗ | Chinese-only resources (no values-en) | `res/` |
| Backup/restore | ✗ | no export of accounts/settings | — |
| DoH/proxy | ✗ | none | — |

### 7.14 Platform integrations

| Feature | Status | Details | Source |
|---|---|---|---|
| Deep links (`tblite://`) | ✅ | thread/forum/favorite/search/history/notifications | nav graph |
| Official `unidispatch` links | ✅ | frs/pb | `MainActivityV2.kt:234-260` |
| Launcher shortcuts | ✅ | 4 shortcuts | `shortcut_new.xml` |
| Quick settings tile | ✅ | OK sign | manifest |
| Clipboard URL prompt | ✅ | tieba URLs only, dedup | `MainActivityV2.kt:349-420` |
| In-app WebView | ✅ | JS, cookies, file chooser, dialogs | `WebViewPage.kt` |
| Custom Tabs | ✅ | optional | `utils.kt` |
| Share target (receive) | ✗ | no `ACTION_SEND` filter | manifest |
| Home-screen widget | ✗ | none | — |
| Tablet/adaptive | ◐ | rail/drawer/two-pane; no dedicated layouts | §6.7 |
| Multi-window | ✅ | state survives via VM | — |
| Predictive back | ✗ | uses legacy `BackHandler` | — |
| Edge-to-edge | ✅ | transparent bars, manual insets | `MainActivityV2.kt` |

### 7.15 Known defects / traps (do not copy blindly)

| Issue | Detail | Source |
|---|---|---|
| Agree `obj_type` appears swapped | `AgreeThread` sends `objType=3`, `AgreePost` sends `objType=1`, matching Tieba's documented inverse (thread=1, post=3); verify against live API before porting | `ThreadViewModel.kt:411-439` |
| Duplicate `PostCard` | local `:912` and top-level `:1731` in ThreadPage; only one used per branch | `ThreadPage.kt` |
| Duplicate `NotificationsPage` | destination `:45` + embedded `:117`; duplicated toolbar logic | `NotificationsPage.kt` |
| `Clock.System.now()` without import | ~10 files; build breaks unless kotlinx-datetime added | §1.1 |
| History clear-all unconfirmed | single tap deletes all local history | `HistoryPage.kt:74-92` |
| Logout unconfirmed | single tap logs out | `AccountManagePage.kt` |
| Forum FAB “post” | shows add icon but only toasts unavailable | `ForumPage.kt:620-630` |
| Topic list not clickable | rows look interactive but have no onClick | `HotPage.kt:140-190` |
| `ThreadPage` first-post title logic | title shown when `floor<=1 && is_ntitle!=1`; shared threads use origin card | `ThreadPage.kt:940` |
| Search `pn` semantics | web forum page uses byte offset; other endpoints use page numbers | `WebTiebaApi.kt:95` |
| `upload_img_info` legacy | web reply path needs JSON built from web upload result | `MixedTiebaApiImpl.kt` |
| Logged-out forum follow/sign press | `account!!.tbs` dereferences null when no account is logged in | `ForumPage.kt:746-762` |
| no `contentResolver` MIME filter | picker accepts images only; no video | `MainActivityV2.kt` |

---

## 8. Thread absorption checklist

Conventions: **[S]** = source-specific (Tieba protocol/UX quirk — copy deliberately, verify live) · **[G]** = generic (portable pattern Thread should own regardless of backend). Order is implementation-safe: transport → auth → models → shell → screens → polish.

### 8.1 Transport & protocol

- [ ] **[S]** Two HTTP origins: `http://c.tieba.baidu.com` (cleartext) and `https://tiebac.baidu.com`; web origin `https://tieba.baidu.com`. Allow cleartext only for the first.
- [ ] **[S]** Identify by UA families (`bdtb for Android` v7 mini / v8 new / v11 / v12 / v12-post); server behavior depends on it.
- [ ] **[S]** Sign every JSON request: sorted `k=v` concatenation + `"tiebaclient!!!"` → MD5 → `sign`; multipart signs non-file parts only, file parts appended after.
- [ ] **[S]** Emulate `st` anti-bot block (`stTime` 100–850, occasionally `stErrorNums/Method/Mode/TimesNum/Size`); suppress with `no_st_params: true` on hybrid/web clients.
- [ ] **[S]** Cookie matrix: `ka=open` (mini), full web cookie incl. `BDUSS_BFESS`/`BAIDUID_BFESS`/`BAIDUZID`/`STOKEN`, protobuf `Cookie` with `CUID`/`TBBRAND`, `client_user_token=uid` for web.
- [ ] **[S]** Protobuf requests: multipart `data` part + `_client_version` (v11) + optional `stoken`; `cmd` in query; Wire-generated models from `app/src/main/protos`.
- [ ] **[S]** Use `tbs` from thread `anti.tbs` when available, else account `tbs`; required by delete/follow/sign/store.
- [ ] **[G]** Centralize error mapping (`error_code`→typed exception), so UI never parses strings.
- [ ] **[G]** Pagination contract per surface (page-number vs cursor vs offset); expose `hasMore`, `nextPage`, `lastPid` in state.
- [ ] **[G]** Upload abstraction with progress, chunking, cancellation, retry, and size/quality policy (5 MiB/1080p/JPEG 95, origin ≤10 MiB).
- [ ] **[S]** No DoH/proxy/host failover in reference; if Thread adds one, keep it behind a toggle and never silently downgrade TLS.
- [ ] **[G]** Request de-duplication + optimistic UI with rollback for agree/bookmark/follow.

### 8.2 Auth & accounts

- [ ] **[S]** Login only via `wappass` WebView + cookie scrape; detect `tieba.baidu.com/index/tbwise/*` completion.
- [ ] **[S]** After cookies: `initNickname` → `login` → `getuserinfo` → `profile` → persist LitePal `Account` (uid, name, bduss, stoken, portrait, tbs, zid, cookie JSON).
- [ ] **[G]** Multi-account store keyed by uid, switch without app restart, global account flow + broadcast.
- [ ] **[G]** Session-expiry UX: detect `force_login`, show 请先登录, offer re-login instead of empty screens.
- [ ] **[G]** Logout confirmation (reference lacks it — Thread should add).
- [ ] **[S]** Never log BDUSS/STOKEN; redact cookies in error reporting.

### 8.3 Domain models & rendering

- [ ] **[S]** Map protobuf `Post`/`ThreadInfo`/`User`/`PbContent`/`SubPostList`/`Page`/`Anti`.
- [ ] **[S]** Content-type switch: 0/9/27 text, 1 link, 2 emoticon, 3 image, 4 @, 5 video, 10 voice, 20 image.
- [ ] **[S]** Emoticon token grammar `#(name)` with image URL `static.tieba.baidu.com/tb/editor/images/client/{id}.png`, cached list.
- [ ] **[S]** Username display rules: `name` vs `nameShow`, level chip, 吧务 chip, 楼主 chip, IP, 吧龄.
- [ ] **[G]** Immutable holder/stable keys so long lists don’t recompose wholesale.
- [ ] **[G]** Level color buckets + short-number formatting (万/亿).
- [ ] **[G]** Blocked-content wrapper that can either replace or fully hide an item.

### 8.4 App shell & navigation

- [ ] **[G]** Single activity + Compose navigation; 4 root tabs (首页/动态/消息/我).
- [ ] **[G]** Width-adaptive nav: bottom bar (compact) / rail (medium) / drawer (expanded); posture-aware rail.
- [ ] **[G]** Back policy: non-home tab back → home; search back → clear query; thread back → sheet → favorite-update dialog → up.
- [ ] **[G]** Deep links + launcher shortcuts + QS tile; official-app `unidispatch` handling is **[S]**.
- [ ] **[G]** Global event bus limited to cross-screen intents (refresh, reply success, account switch, activity result); avoid event soup.
- [ ] **[G]** One ViewModel per screen with `UiState` + `UiIntent` + `UiEvent`; partial-state collection for perf.
- [ ] **[G]** State screens: loading (Lottie/skeleton), empty, error+retry, content; pull-refresh + load-more footers.
- [ ] **[G]** Snackbar host with retry actions; destructive actions confirmed (fix reference’s unconfirmed clear/logout).

### 8.5 Screens (must exist for parity)

- [ ] **[G]** Home: search box, history forum chips, pinned forums, followed forum grid (adaptive 180.dp / single column), skeleton.
- [ ] **[S]** Home: OK-sign toolbar action; **[G]** list/grid toggle.
- [ ] **[G]** Explore: tabs 关注/推荐/热榜; follow tab only when logged in.
- [ ] **[S]** Personalized dislike reasons + `submitDislike`; **[G]** hidden-thread animation.
- [ ] **[S]** Hot: topic ranking display-only + tab-code thread list (decide whether Thread makes topics clickable).
- [ ] **[G]** Notifications: 回复/提到 tabs, quoted block routing, badge count.
- [ ] **[S]** Notifications polling (30 min) if no push; **[G]** unread badge on nav.
- [ ] **[G]** Forum: collapsing header, follow/sign button, 最新 (sort menu) / 精华 (classify chips), FAB modes, in-forum search.
- [ ] **[S]** Forum rules (吧规) + forum detail pages.
- [ ] **[G]** Thread: first post, sticky “回复 N”, 全部/只看楼主, descending markers, load previous, jump page, immersive, bottom reply bar, agree, more sheet.
- [ ] **[S]** Bookmark-floor semantics (`markPid` + update-on-back).
- [ ] **[G]** Sub-posts: inline preview + full screen + sheet, target scroll, in-place reply.
- [ ] **[G]** Reply composer: counter, emoji grid, images ≤9 + 原图, upload progress, draft autosave, warning dialog.
- [ ] **[S]** Official-client handoff intent.
- [ ] **[G]** User profile: header/stats/chips, tabs 主题帖/回复/关注吧, two-pane expanded, follow/unfollow, block menu.
- [ ] **[S]** Profile edit fields actually supported by `profileModify` (nickname, sex, intro ≤500, avatar crop).
- [ ] **[G]** Search: 搜吧/搜贴/搜人, suggestions, history, highlight, sort, in-forum filters.
- [ ] **[G]** Bookmarks: update badge, deleted badge, long-press remove, open at mark.
- [ ] **[G]** History: 贴子记录/经过贴吧 tabs, date chips, per-row delete, clear all (with confirm).
- [ ] **[S]** Login WebView; **[G]** account manage (add/switch/logout).
- [ ] **[G]** Settings: theme, habits, blocking, WebView, cache, OK sign, about.
- [ ] **[G]** AppTheme editor: fixed themes + dynamic + custom + translucent (crop/blur/alpha).
- [ ] **[G]** PhotoView: pager, zoom, tap close, share/download, album prefetch.
- [ ] **[G]** WebView page: progress, cookies, external-link menu, file chooser.
- [ ] **[S]** OK-sign settings + service/tile/receiver.

### 8.6 Components to build once

- [ ] **[G]** Toolbar + centered toolbar + action slots + back icon.
- [ ] **[G]** Tabs + animated pager indicator + tab-with-menu.
- [ ] **[G]** Chip, pill button, text button, switch, checkbox, counter text field.
- [ ] **[G]** ListMenuItem, group header, section header, dividers.
- [ ] **[G]** StateScreen, TipScreen, ErrorScreen/ErrorTipScreen, Lottie empty/loading.
- [ ] **[G]** LoadMoreLayout + pull-refresh + custom swipeable.
- [ ] **[G]** Avatar sizes, NetworkImage with long-press peek, emoticon text, highlight text.
- [ ] **[G]** FeedCard + placeholder + UserHeader + media grid + origin-thread card + action row.
- [ ] **[G]** Search box, search thread item, quote/main post cards.
- [ ] **[G]** Dialog/ConfirmDialog/PromptDialog/TimePicker + `rememberDialogState`.
- [ ] **[G]** Prefs DSL (switch/text/list/slider/edit/checkbox/dropdown/multi-select/time) with dependency gating.
- [ ] **[S]** Level/吧务/楼主 inline chips and level colors.
- [ ] **[G]** Video player wrapper with gesture layer and 5 s auto-hide controls.
- [ ] **[G]** Bottom navigation with badge + animated icons.

### 8.7 Gestures & input

- [ ] **[G]** Pull-to-refresh (72.dp, 0.75 threshold) + load-more (70.dp, 500 ms dwell, prefetch).
- [ ] **[G]** Long-press context menus anchored at press point, with tap action preserved.
- [ ] **[G]** Back handlers scoped per destination, sheet-first ordering.
- [ ] **[G]** Image tap → viewer; long-press → animated peek (spring, 6.dp); release dismiss.
- [ ] **[G]** PhotoView swipe/pinch/double-tap; video double-tap seek + drag scrub.
- [ ] **[G]** IME Search on search fields; numeric keyboard on jump page; multi-line reply with newline.
- [ ] **[G]** Multi-select ≤9 images, removable chips, original toggle.
- [ ] **[G]** Copy via selectable dialog; share/download from viewer.
- [ ] **[S]** Tab re-tap refresh, clipboard URL prompt, `unidispatch` deep links.

### 8.8 Theme & metrics

- [ ] **[G]** Token layer (`ExtendedColors`) decoupled from Material colors; every surface/text/border uses tokens.
- [ ] **[G]** Light + 3 dark variants (blue/grey/AMOLED) with exact surface ladder (window → card → floor → chip → divider).
- [ ] **[G]** Two-tier accent: light default `primary` near-black #000000 (selected tabs/buttons) while `accent` stays #4477E0 (links/counts); dark primary #5588D7. Neutral text #000/#808080; toolbar text #474B54.
- [ ] **[G]** Typography: body1 16, subtitle1 16 bold, button 14 medium; local overrides (13 sp sticky header/sub-posts).
- [ ] **[G]** Shapes: 4/12 dp Material, 6 dp cards/media, 100 dp pills, 8 dp dialogs.
- [ ] **[G]** Spacing: 16 dp horizontal list, 8 dp vertical gaps, 16 dp card padding, 8 dp child gap.
- [ ] **[G]** Motion: spring nav, animated tab underline, chevron 90°, image peek spring, shrink+fade removal.
- [ ] **[G]** Adaptive: rail/drawer, 180 dp grid, 50 % thread column, two-pane profile, 40–80 % peek width.
- [ ] **[G]** Edge-to-edge + manual insets + status-bar icon polarity.

### 8.9 Explicit non-goals / follow-ups

- [ ] **[S]** New-thread composer, polls, rich-text editor, video upload, voice recording, PM/chat, admin moderation, topic detail, likes-me tab, push notifications, i18n, backup/restore — absent in reference; decide per Thread roadmap instead of assuming parity.
- [ ] **[S]** Verify agree `obj_type` mapping and forum sign params against live Tieba before shipping.
- [ ] **[G]** Add confirmations for clear-history/logout; add edit-post if backend allows.
- [ ] **[G]** Replace `Clock.System.now()` usages or add `kotlinx-datetime` before first build.

### 8.10 Definition of done (parity gates)

| Gate | Check |
|---|---|
| G1 Transport | Logged-in session works on all 6 client families; signed JSON and protobuf requests succeed; errors surfaced typed |
| G2 Read parity | Home/forum/thread/sub-posts/search/bookmarks/history/notifications render all content types without crash |
| G3 Write parity | Reply (text/emoji/9 images/original), agree, follow, sign, bookmark, delete own post/thread all succeed |
| G4 UI parity | 39 screens reachable; 4 root tabs; adaptive nav at 3 widths; back policy matches §5.1 |
| G5 State parity | Every list has loading/empty/error/content, pull-refresh, load-more, blocked-item handling |
| G6 Theme parity | Light + 3 darks + dynamic + translucent; no hard-coded colors outside token layer |
| G7 Gesture parity | Long-press menus, image peek, video gestures, sheet-first back, multi-select ≤9 |
| G8 Robustness | No secrets logged; offline/timeout paths show retry; destructive actions confirmed |

---

## Appendix A — counts (machine-checked)

| Metric | Count |
|---|---|
| Gradle modules | 1 |
| Kotlin/Java files | 360 / 108 |
| Lines (kt+java) | 72,123 |
| `@Composable` functions | 334 |
| Navigation destinations | 30 |
| Screens inventoried (§3 rows: 30 destinations + 9 embedded) | 39 |
| Legacy activities (non-destination) | 5 |
| Distinct UI surfaces incl. activities | 44 |
| `ITiebaApi` methods | 113 |
| Unique HTTP paths | 65 |
| API client objects | 10 (9 in `RetrofitTiebaApi` + `LiteApi`) |
| Protobuf commands | 20 |
| Protobuf schemas | 302 (20 dirs) |
| Design-system primitives (§4.1) | 50 |
| Composite widgets (§4.2) | 23 |
| Screen actions inventoried (§4.3) | 67 |
| Dialog patterns (§4.5) | 15 |
| Gesture bindings (§5.2) | 57 |
| LitePal tables | 7 |
| String resources | 521 |

## Appendix B — highest-value files to read first

1. `app/src/main/java/com/huanchengfly/tieba/post/api/interfaces/impls/MixedTiebaApiImpl.kt` — every request builder, param defaults, flow adapters.
2. `app/src/main/java/com/huanchengfly/tieba/post/api/retrofit/RetrofitTiebaApi.kt` — clients, headers, converters, interceptor order.
3. `app/src/main/java/com/huanchengfly/tieba/post/ui/page/thread/ThreadPage.kt` + `ThreadViewModel.kt` — the most complex screen/state machine.
4. `app/src/main/java/com/huanchengfly/tieba/post/ui/widgets/compose/FeedCard.kt` — feed/thread card anatomy.
5. `app/src/main/java/com/huanchengfly/tieba/post/ui/common/theme/compose/Theme.kt` + `res/values/colors.xml` — all tokens.
6. `app/src/main/java/com/huanchengfly/tieba/post/ui/page/forum/ForumPage.kt` — collapsing header, tabs, FAB, sign/follow.
7. `app/src/main/java/com/huanchengfly/tieba/post/ui/page/reply/ReplyPage.kt` — composer, upload, drafts, warning.
