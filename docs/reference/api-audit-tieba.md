# Tieba API-usage audit (Thread vs TiebaLite 4.0-dev)

Read-only audit. No production code was modified.

## 1. Scope and method

Two references were used:

- **T** = this repo (`/home/jichang/workspace/github/0-saniou/Thread`).
- **R** = `TiebaLite-4.0-dev/app/src/main/java/com/huanchengfly/tieba/post/` (reference client).

Method: enumerated every HTTP call reachable from `TiebaSource`, `TiebaCapabilityConnectors`,
`TiebaTrendSource`, `TiebaSearchConnector`, `TiebaForumDetailService`, `TiebaForumRuleService`,
`TiebaTopicHubService`, `TiebaUserRelationConnector`, `TiebaChannelMembership`,
`TiebaChannelSign`, `TiebaThreadStoreSync`, `TiebaInboxSync`, `TiebaReportService`,
`TiebaReactionConnector`, `TiebaUserLikeForumSync`, `TiebaImageUploader`, `TiebaLoginConnector`,
`TiebaSession`; then compared the exact request against the reference's production path
(`MixedTiebaApiImpl` + the calling ViewModel/Repository, not just the interface declaration).
38 distinct endpoint/method bindings are reachable (protobuf 12, JSON-official 8, NewTieba 3, mini 10,
hybrid 4, web 1); the table groups a few that share one request shape.
`core-data/src/commonMain/proto/**` is byte-identical to `TiebaLite-4.0-dev/app/src/main/protos`
except `ThreadInfo.proto` (Thread adds `isVote=11`, `pollInfo=74`), so response field names were
checked only where Thread maps fields by hand.

**Excluded (declared in Thread, zero production call sites):** `threadContent` (both overloads),
`personalized` (mini + official JSON), `forumPage`, `floor`, `forumRecommend` (mini), `sync`,
`login`, `initNickName`, `getForumList`, `unfavolike`, `delThread`, `delPost`, `threadStore`, `msg`,
`webReply`, `webUploadPic`, `getForumHome`, `frs` (web), web `searchThread`/`searchForum`,
`hotTopic*`, `hotMessageList`, `getMemberInfoFlow`, `getBawuInfoFlow`, `getHistoryForumFlow`,
`getUserInfoFlow`, `profileFlow`, `userPostFlow`, `threadListFlow`, official `userLikeForum`, and
`TiebaConcernPagingSource`/`syncUserForums(userId != self)` (never constructed / never called).
`AppHybridTiebaApi.topicDetail` and `MiniTiebaApi.picPage` are live in Thread but the reference
4.0-dev tree has no caller for either.

## 2. Call-by-call verdicts

| # | Thread call | Reference call | Verdict | Sev | Evidence (T / R) |
|---|---|---|---|---|---|
| 1 | `fetchChannels` → `forumRecommendFlow` (V11) | `forumRecommendNewFlow(sortType=1)` | mismatch | High | `T:.../tieba/TiebaSource.kt:105-135` / `.../MixedTiebaApiImpl.kt:1020-1035`, `ui/page/main/home/HomeViewModel.kt:75` |
| 2 | `getChannelTopicsPage` → `frsPageFlow` | `FrsPageRepository.frsPage(kw,pn,loadType,sortType,cid)` | mismatch | Med | `T:TiebaSource.kt:197-232` / `MixedTiebaApiImpl.kt:1038-1084`, `ui/page/forum/threadlist/ForumThreadListViewModel.kt:96-130` |
| 3 | `getTopicCommentsPage` → `pbPageFlow` | `PbPageRepository.pbPage(...)` | mismatch | Med | `T:TiebaSource.kt:292-332` / `repository/PbPageRepository.kt:23-45`, `MixedTiebaApiImpl.kt:1209-1275` |
| 4 | `getTopicDetail` → `pbPageFlow` | `PbPageRepository.pbPage(0, …)` | mismatch | Med | `T:TiebaSource.kt:383-415` / `MixedTiebaApiImpl.kt:1209-1275` |
| 5 | `getSubComments` → `pbFloorFlow` | `pbFloorFlow(threadId,pid,forumId,page,spid)` | mismatch | Med | `T:TiebaSource.kt:431-464` / `MixedTiebaApiImpl.kt:1278-1305` |
| 6 | sub-comment "has more" (UI) | `data.page.current_page < total_page` | mismatch | Med | `feature-forum/src/commonMain/kotlin/ai/saniou/forum/workflow/topicdetail/TopicRepliesStateHolder.kt:153` / `ui/page/subposts/SubPostsViewModel.kt:92-120` |
| 7 | `fetchHotThread` → `hotThreadListFlow` | `hotThreadListFlow("all")` (`tabId=1`) | mismatch | Med | `T:TiebaTrendSource.kt:96-115` / `MixedTiebaApiImpl.kt:990-1008`, `ui/page/main/explore/hot/HotViewModel.kt:54` |
| 8 | `fetchTopicList` → `topicListFlow` | `call_from=newbang,list_type=all,need_tab_list=0,fid=0` | mismatch | Low | `T:TiebaTrendSource.kt:118-137` / `MixedTiebaApiImpl.kt:1010-1018` |
| 9 | `fetchConcern` → `userLikeFlow` | `pageTag`/`lastRequestUnix`/`followType=1` cursor | mismatch | High | `T:TiebaTrendSource.kt:140-160` / `MixedTiebaApiImpl.kt:970-985`, `ui/page/main/explore/concern/ConcernViewModel.kt:59,72` |
| 10 | `fetchRecommend` → `personalizedFlow` | `page_thread_count=11, q_type=1, scr_*, app_pos` | mismatch | Med | `T:TiebaTrendSource.kt:163-183` / `MixedTiebaApiImpl.kt:149-180` |
| 11 | `searchTopics`/`searchComments` → hybrid `searchThread` | `searchThreadFlow(keyword,page,sortType)` | mismatch | Med | `T:TiebaSearchConnector.kt:44-66,150-155` / `ui/page/search/thread/SearchThreadViewModel.kt:49,63,153-157` |
| 12 | `searchChannelTopics` → mini `searchPost(sm=1)` | mini `searchPost` (no 4.0 caller) | unknown | Low | `T:TiebaSearchConnector.kt:103-116` / `api/retrofit/interfaces/MiniTiebaApi.kt:385-394` |
| 13 | `getUserTopics/Comments` → mini `userPost` | proto `userPostFlow` (V12) | mismatch (path) | Low | `T:TiebaCapabilityConnectors.kt:33-38` / `MixedTiebaApiImpl.kt:1399-1424` |
| 14 | `createThread/createReply` → JSON `addPost` | proto `addPostFlow` (`cmd=309731`) | mismatch | Med | `T:TiebaCapabilityConnectors.kt:110-185` / `repository/AddPostRepository.kt:13-35`, `MixedTiebaApiImpl.kt:1123-1174`… see §3.5 |
| 15 | `TiebaChannelSign.sign` → mini `sign(kw,tbs)` | `signFlow(fid,kw,tbs)` (official) | mismatch | Low | `T:TiebaChannelSign.kt:29` / `ui/page/forum/ForumViewModel.kt:97-98`, `OfficialTiebaApi.kt:293-305` |
| 16 | `syncCurrentUserFavorites` → mini `userLikeForum` | `uid=myUid,friend_uid=null,is_guest=null` | match | — | `T:TiebaUserLikeForumSync.kt:21-28` / `MixedTiebaApiImpl.kt:1424-1432` |
| 17 | `signFavorites` → `mSign(forum_ids,tbs,user_id)` | `mSign` | match | — | `T:TiebaChannelSign.kt:62-68` / `utils/OKSigner.kt:148` |
| 18 | `follow`/`unfollow` user | `followFlow`/`unfollowFlow` | match | — | `T:TiebaUserRelationConnector.kt:52-79` / `MixedTiebaApiImpl.kt:631-648`, `OfficialTiebaApi.kt:127-160` |
| 19 | `profileModify` | `profileModify` | match | — | `T:TiebaUserRelationConnector.kt:89-97` / `OfficialTiebaApi.kt:236-253` |
| 20 | `uploadPortrait` (`imgPortrait`) | `imgPortrait` | mismatch | Med | `T:TiebaUserRelationConnector.kt:117-140` / `MixedTiebaApiImpl.kt:951-962`, `api/retrofit/interceptors/CommonParamInterceptor.kt:87-107` |
| 21 | `TiebaImageUploader.upload` (`uploadPicture`) | `ImageUploader.uploadSinglePicture` | mismatch | Med | `T:TiebaImageUploader.kt:46-104` / `components/ImageUploader.kt:119-160` |
| 22 | `checkReport` | `checkReport(category=1,pid)` | match | — | `T:TiebaReportService.kt:25-31` / `MixedTiebaApiImpl.kt:908-914` |
| 23 | `submitDislike` | `submitDislikeFlow(DislikeBean)` | match | — | `T:TiebaReactionConnector.kt:86-96` / `models/DislikeBean.kt:5-11` |
| 24 | `upvote` → mini `agree` | `opAgreeFlow(objType=3)` for thread | match | — | `T:TiebaReactionConnector.kt:29-41`, `ReactionRepositoryImpl.kt:14-16,41-56` / `ui/page/thread/ThreadViewModel.kt:411-430` |
| 25 | `downvote` → mini `disagree(agree_type=5,op_type=0)` | `disagreeFlow(agree_type=5,op_type=1)` (no 4.0 caller) | mismatch | Low | `T:TiebaReactionConnector.kt:47-63` / `api/retrofit/interfaces/MiniTiebaApi.kt:145-160` |
| 26 | `likeForum`/`unlikeForum` | `likeForumFlow`/`unlikeForumFlow` | match | — | `T:TiebaChannelMembership.kt:28-53` / `ui/page/forum/ForumViewModel.kt:123,130` |
| 27 | `replyMe`/`atMe`/`agreeMe` | `replyMeFlow()` default `pn=0` | mismatch | Med | `T:TiebaInboxSync.kt:25-52` / `NewTiebaApi.kt:60-112`, `NotificationsListViewModel.kt:72-73` |
| 28 | `login` → web `myInfo` | `loginFlow` + `initNickNameFlow` + `getUserInfoFlow` | mismatch | Med | `T:TiebaLoginConnector.kt:15-50` / `utils/AccountUtil.kt:142-190` |
| 29 | `ensureTbs` → web `myInfo` | `loginBean.anti.tbs` | mismatch | Low | `T:TiebaSession.kt:8-18` / `utils/AccountUtil.kt:137-139` |
| 30 | `suggest` → `searchSugFlow` | `searchSuggestionsFlow` | match | — | `T:TiebaSearchConnector.kt:126-147` / `MixedTiebaApiImpl.kt:1308-1322` |
| 31 | `getForumDetail` (303021 + 301005) | `getForumDetailFlow` + `getLevelInfoFlow` | match | — | `T:TiebaForumDetailService.kt:35-82` / `MixedTiebaApiImpl.kt:1324-1383` |
| 32 | `forumRules` → `forumRuleDetailFlow` | `forumRuleDetailFlow(forumId)` (V12 + `common`) | mismatch | High | `T:TiebaForumRuleService.kt:23-30`, `data/di/Di.kt:239-242` / `MixedTiebaApiImpl.kt:1375-1395`, `ui/page/forum/rule/ForumRuleDetailViewModel.kt:51` |
| 33 | `getTopicHub` → hybrid `topicDetail` | no 4.0-dev caller | unknown | — | `T:TiebaTopicHubService.kt:27-33` / `api/retrofit/interfaces/AppHybridTiebaApi.kt:55-65` |
| 34 | `fetchTopicImagePage` → mini `picPage(objType="thread")` | `picPage(...)` (no 4.0-dev caller) | unknown | Low | `T:TiebaSource.kt:467-505` / `MiniTiebaApi.kt:253-270` |
| 35 | protobuf multipart envelope (all `*Flow`) | body only `data`+`_client_version`+`stoken` | mismatch | Low | `T:remote/TiebaProtoBuilder.kt:22-77` / `api/ProtobufRequest.kt:28-46`, `api/retrofit/RetrofitTiebaApi.kt:254-277` |
| 36 | JSON common params | `timestamp`,`active_timestamp`,`android_id`,`baiduid` | mismatch | Low | `T:data/di/Di.kt:523,597,670-677` / `api/HttpConstant.kt:61-99` |
| 37 | `ClientVersion` strings | `12.52.1.0` / `12.35.1.0` | mismatch | Low | `T:remote/ClientVersion.kt:3-6` / `api/Enums.kt:3-6` |

## 3. Detailed mismatches

### 3.1 `forumRecommend` (T:TiebaSource.kt:109-121) → empty followed-forum list

Reference sends `like_forum=1, recommend=1, sort_type=1, topic=0` (`MixedTiebaApiImpl.kt:1026-1031`,
default `sortType=1` in `api/interfaces/ITiebaApi.kt:1316`). Thread sends only `common`, so all four
fields are proto3 zero. Home reads `data.like_forum` (`HomeViewModel.kt:77`);
`T:TiebaMapper.kt:55-76` maps exactly that list into `Channel` rows. If the server treats
`like_forum=0` as "omit", the channel drawer renders empty and `fetchChannels()` writes nothing.
Fix: set the four fields to the reference values (sortType 1 = level order).

### 3.2 `frsPage` (T:TiebaSource.kt:197-229) — the highest-shape-divergence read

| field | Thread | Reference |
|---|---|---|
| `kw` | raw `forumName` | `forumName.urlEncode()` (`MixedTiebaApiImpl.kt:1061`) |
| `rn` / `rn_need` | `30` / absent | `90` / `30` (1067-1068) |
| `st_type` | absent (="") | `recom_flist` (1074) |
| `with_group` | absent (0) | `1` (1076) |
| `load_type` | `0` always | `1` first load, `2` load-more (`ForumThreadListViewModel.kt:96-130,166-172`) |
| `sort_type` | `0` | UI sort, `-1` for 精品 (same lines) |

`forum_name` header is percent-encoded in both (T test asserts it). Thread's `kw` is not encoded —
the only field value in the whole Tieba read path that differs in *encoding*. Impact: either the
forum lookup fails (empty/`吧不存在`) or the server decodes it itself; UNVERIFIED which (see §6).
`load_type=0` is never sent by the reference; `rn=30` (instead of 90+`rn_need=30`) yields fewer real
threads per request once ads occupy slots. Fix: reuse the encoded string for both `kw` and header;
add `rn=90, rn_need=30, st_type="recom_flist", with_group=1`; pass load_type 1/2 from the adapter.

### 3.3 `pbPage` (T:TiebaSource.kt:292-323, 383-406) — reader request is a strict subset

Reference fields absent in Thread: `forum_id` (R:1231), `pid` (1227), `last_pid` (1238), `back`
(1240), `st_type` (1267), `mark` (1237), `source_type=2` (1266), `floor_sort_type=1` (1244),
`ad_param.is_req_ad=1/refresh_count=1` (1232-1236), and on the OP request `with_floor=1/floor_rn=4`.
Thread sends `ad_param = AdParam()` (all zero) — no ads, which is benign.

Why it matters: without `forum_id` the server cannot return forum-scoped recommendations/ad shape;
without `back`+`last_pid` there is no reverse cursor (Thread re-derives pages by arithmetic);
without `source_type=2`/`floor_sort_type=1` the payload shape may differ from the reference's
pbPage contract that the mappers were written against. Page size also differs: `rn=15` in R:1260 vs
`rn=30` in T (`TIEBA_PAGE_SIZE`, T:TiebaSource.kt:514). Thread's floor→page jump (`(floor-1)/30`,
T:TiebaSource.kt:370) is consistent only with its own 30/page choice; if the server pins 30
floors per `pn` regardless of `rn`, then the reference's pn=1… layout is the 31-60 window and
Thread's 30 matches the web layout. This is a *deliberate* divergence that must be documented, not
patched blindly.

Fix: pass `forum_id` (channel id is already known), `pid` for jump-to-floor, `last_pid`+`back=1`
for backwards paging, `source_type=2`, `floor_sort_type=1`, `mark=1` when opened from a bookmark
(reference `PbPageRepository.kt:38-43`); add `with_floor=1, floor_rn=4` to `getTopicDetail`.

### 3.4 `pbFloor` (T:TiebaSource.kt:441-464) — missing `forum_id`, `spid`, and wrong paging signal

Reference (`MixedTiebaApiImpl.kt:1288-1304`): `forum_id`, `spid`, `is_comm_reverse=0`,
`ori_ugc_type=0`, and `needSToken=false`. Thread sends `kz/pid/pn/scr_*` only, keeps `stoken`
(the builder defaults `needSToken=true`, T:remote/TiebaProtoBuilder.kt:24,49-52), and never sends
`spid` — so a "reply to a 楼中楼" flow cannot address the sub-post, and the server cannot scope the
thread's forum (affects ad/anti/forum payload). Additionally the UI infers `hasMore` from
`comments.size >= 10` (`TopicRepliesStateHolder.kt:153,188`, constant at 234) although the request
sets no `rn`; the reference reads `data.page.current_page < data.page.total_page` and
`total_count` (`SubPostsViewModel.kt:92-120`). If the server returns 20 sub-posts per page, Thread
shows "load more" forever on a full last page; if it returns <10, Thread hides real remaining pages.
Fix: add `forum_id`, `spid`, `needSToken=false`; consume `PbFloorResponse.data.page`.

### 3.5 Posting goes through the JSON endpoint

TiebaLite's only live posting path is protobuf:
`AddPostRepository.addPost` → `addPostFlow` → `c/c/post/add?cmd=309731&format=protobuf` on
`OFFICIAL_PROTOBUF_TIEBA_POST_API` (`AddPostRepository.kt:23-35`, `MixedTiebaApiImpl.kt:1123-1174`,
`RetrofitTiebaApi.kt:279-330`). Thread calls the legacy JSON form `POST /c/c/post/add`
(`OfficialTiebaApi.addPost`, T:TiebaCapabilityConnectors.kt:163-180) which exists in the reference
but has **no caller**. Concrete losses: no `sub_post_id` (cannot reply into a 楼中楼),
`post_from` fixed to `3` instead of `13`(new thread)/`0`(reply), no `floor_num`, `is_pictxt`,
`show_custom_figure`, no `V12_POST` common block (`device_score`, `applist`, `tbs`, `z_id`).
The reference's `vcode_tag=12/new_vcode=1` are shared, so only the reply-shape fields differ.
Fix: port `buildCommonRequest(TIEBA_V12_POST)` (already present, T:remote/TiebaProtoBuilder.kt:187-250)
and call `addPostFlow`; map `data.pid/tid`.

### 3.6 Concern feed cursor (`userLike`)

Reference keeps the server cursor: refresh sends `loadType=1, pageTag=""`, then stores
`data.pageTag` + `data.requestUnix`; load-more sends that stored `pageTag`, the stored
`lastRequestUnix`, and `loadType=2`, always with `followType=1`
(`ConcernViewModel.kt:59-80`, `MixedTiebaApiImpl.kt:970-985`). Thread sends
`pageTag = if (page==1) "" else page.toString()` and `loadType = 1/2`, with
`lastRequestUnix=0`, `followType=0` (T:TiebaTrendSource.kt:141-149; same bug duplicated in the
dead `TiebaConcernPagingSource.kt:28-30`). `pageTag` is an opaque token, not a page number, so page
2 either returns page 1 again or empty. Fix: thread `(pageTag, requestUnix)` through `TrendParams`/
cursor instead of an integer page.

### 3.7 `forumRuleDetail` is sent without `common` on the V11 client

T:TiebaForumRuleService.kt:23-30 builds `ForumRuleDetailRequestData(forum_id = forumId)` — no
`common` — and then `ClientVersion.TIEBA_V11`. DI injects the **V11** protobuf client
(`Di.kt:239-242`), whose headers/UA are `bdtb for Android 11.10.8.6` and which has no param/sign
plugin (`Di.kt:720-744`). Reference calls `forumRuleDetailFlow(forumId)` on the V12 client with
`common = buildCommonRequest(TIEBA_V12)` (`MixedTiebaApiImpl.kt:1384-1398`); the reference only
exercises cmd 309690 on the V12 client. The missing `common` also removes BDUSS/stoken from the
protobuf payload. User-visible
symptom: 吧规 page fails or returns login-required. Fix: add `common`, switch clientVersion and DI
tag to V12.

### 3.8 Trust/anti-abuse fields on multipart endpoints

Thread's `TiebaCommonParamPlugin`/`TiebaSortAndSignPlugin` only transform `FormDataContent`
(`core-network/src/commonMain/kotlin/ai/saniou/thread/network/tieba/TiebaCommonPlugins.kt:76-172`); a
`MultiPartFormDataContent` is passed through untouched. Consequences:
`profileModify` etc. are fine (form), but `imgPortrait` (T:TiebaUserRelationConnector.kt:117-140)
and `uploadPicture` (T:TiebaImageUploader.kt:46-104) carry **no** `BDUSS/_client_id/...` parts and
**no** `sign`. Reference injects all common parts into `MyMultipartBody` and signs the non-file
parts (`CommonParamInterceptor.kt:87-107`, `SortAndSignInterceptor.kt:60-90`). Chunk fields
themselves match exactly (`alt, chunkNo, forum_name, groupId, height, isFinish, is_bjh,
pic_water_type, resourceId, saveOrigin, size, small_flow_fname, width, chunk`, boundary
`--------7da3d81520810*`, chunk 512000, `resourceId=md5+512000`). Only envelope/signing differs.
Fix: extend the plugins to multipart (or add the parts in `TiebaProtoBuilder`-style helper).

### 3.9 `searchThread` sort/filter codes

Thread claims `SORT_RELEVANCE = 1` and comments "matches TiebaLite default"
(T:TiebaSearchConnector.kt:150-155). Reference: relevance is `st=2`
(`SearchThreadSortType.SORT_TYPE_RELATIVE=2`, `SearchThreadViewModel.kt:153-157`); the 4.0-dev UI
default is `st=5` (newest). Legacy `SearchThreadOrder` also puts RELEVANT=2 and NEW=1
(`api/Enums.kt:35-38`). So `st=1` is "new" in the legacy mapping, never "relevance". Also
`searchComments` reuses `tt=1` (= `ONLY_THREAD` in `api/Enums.kt:57-59`), so the "comments" tab
receives threads; no reference call uses `tt` for comment search (UNVERIFIED whether `tt=2`
returns replies). Fix: use `st=2` for relevance; pass `tt=2` for comment search and verify.

### 3.10 Trends: personalized / hot / topic

* `personalized`: reference sends `page_thread_count=11`, `q_type=1`, `need_tags=0`,
  `pre_ad_thread_count=0`, `sug_count=0`, `tag_code=0`, `need_forumlist=0`, `new_net_type=1`,
  `new_install=0`, `request_times=0`, `invoke_source=""`, `scr_*`, `app_pos`
  (`MixedTiebaApiImpl.kt:153-176`). Thread sends only `load_type` and `pn`
  (T:TiebaTrendSource.kt:164-172), so `page_thread_count=0` and `q_type=0`.
* `hotThreadList`: reference always `tabCode="all", tabId="1"` (990-1008); Thread sends neither.
* `topicList`: reference `call_from="newbang", list_type="all", need_tab_list="0", fid=0`
  (1010-1018); Thread sends only `common`.

Fix: copy the constant blocks; `page_thread_count` is the one most likely to change list length.

### 3.11 Inbox `pn` base

Reference refresh calls use the default `pn=0` (`NewTiebaApi.kt:60-112`,
`NotificationsListViewModel.kt:72-73`); Thread's `refresh(maxPages=1)` loops `1..maxPages`
(T:TiebaInboxSync.kt:25-30,35,43,51) so the first request is `pn=1`. If `replyme/atme/agreeme`
paging is 0-based, the newest page is never fetched. Reference load-more is inconsistent itself
(`page=currentPage+1` after setting `currentPage=1`), so the base is UNVERIFIED — but Thread is at
minimum one page off from the only reference refresh request.

### 3.12 Login/tbs path

Reference login performs `POST /c/s/login` + `/c/s/initNickname` (parallel) and then
`getUserInfo` (proto) to obtain uid/nameShow/portrait/tbs (`utils/AccountUtil.kt:142-190`;
interfaces at `OfficialTiebaApi.kt:187-215`). Thread only calls
`GET /mo/q/newmoindex?need_user=1` (`TiebaLoginConnector.kt:27-30`, `TiebaSession.kt:10`) and reads
`tbs` from that response. Both `login` and `initNickName` are declared in Thread but never called.
If `newmoindex` omits `tbs` (it is a web endpoint), `ensureTbs` fails and every write action
(agree/sign/store/report) fails. Also `TiebaLoginConnector` never sets `zid` (used by
`CommonRequest.z_id`), while the reference fetches it (`AccountUtil.kt:170`).

### 3.13 Lower-risk shape differences

* Envelope: for **V12** protobuf calls the reference body is only `stoken?` + `data`
  (`ProtobufRequest.kt:33-45`) and the client has no common-param/sign interceptor
  (`RetrofitTiebaApi.kt:254-277`); Thread adds 15 named parts + `sign` (`TiebaProtoBuilder.kt:32-59`).
  For **V11** the reference does add params + sign, and Thread matches the repo's captured live
  envelope (`tiebapost-success.md:1-60`); only the V12 extra `sign` is unvalidated. Thread also omits
  `_os_version` and adds `cuid_gid=""` relative to the V11 set.
* JSON clients: Thread sends `_timestamp` (`Di.kt:523`), `Active_Timestamp`, `Android_ID`,
  `Baidu_ID`; reference sends `timestamp`, `active_timestamp`, `android_id`, `baiduid`
  (`api/HttpConstant.kt:61-99`). Because Thread signs what it sends, this is inert unless the
  server keys on those names.
* `ClientVersion`: Thread `12.60.1.0`/`12.59.1.0` vs reference `12.52.1.0`/`12.35.1.0`
  (`remote/ClientVersion.kt:3-6` vs `api/Enums.kt:3-6`); echoed in `common._client_version` + UA.
* `sign` (forum check-in): Thread uses mini `kw`-only (no `fid`, UA 7.2.0.0, no
  `client_user_token`); reference uses official `fid+kw+tbs` (`ForumViewModel.kt:98`).
* `disagree`: Thread passes `op_type=0`, reference `disagreeFlow` declares `op_type=1`
  (`api/retrofit/interfaces/MiniTiebaApi.kt:145-160`). No reference caller exists → semantics
  UNVERIFIED; Thread's own code comment cites `disagreeFlow` while sending a different `op_type`.

## 4. Tests that codify the divergent behaviour

| Test | What it locks in |
|---|---|
| `core-data/src/jvmTest/.../contract/TiebaProtobufContractTest.kt:205-263` (`frsPageFlowSendsCmdAndForumHeaderAndMapsThreads`) | asserts raw `kw=="测试吧"` (261), `rn==30` (263), `load_type==0` (217) — i.e. every §3.2 divergence |
| `core-data/src/jvmTest/.../source/tieba/TiebaPagingAdapterTest.kt:45,218-238,250-334` | "pbPage pn 零基、rn=30", with_floor=1/floor_rn=4, floor jump `/30`, topic-detail `pn=page-1` — page-size decision of §3.3 |
| `core-data/src/jvmTest/.../contract/NewTiebaApiContractTest.kt:114-168` (`replyMeAtMeAndAgreeMeSendPageAndDecodeMessageLists`) | pins arbitrary `pn` 2/0/1 for replyme/atme/agreeme (§3.11) |
| `core-data/src/jvmTest/.../contract/TiebaJsonContractTest.kt:136-210` (`addPostDistinguishesNewThreadFromQuotedReply`) | pins the JSON `/c/c/post/add` shape and headers (§3.5) |
| `core-data/src/jvmTest/.../contract/MiniTiebaApiContractTest.kt:156-232` (`forumPageAndFloorSendPagingAndForumFields`) | pins mini `frs/page rn=20` / `pb/floor rn=20` for endpoints Thread never calls — misleading as a "contract" |
| `core-data/src/jvmTest/.../contract/MiniTiebaApiContractTest.kt:233-311` (`userLikeForumUserPostAndProfileSendUserFields`) | pins mini `userpost rn=30, pn=2` and `uid=target, friend_uid=null` (§3.13/§2 row 13,16) |

## 5. Fix order (by user impact)

1. §3.1 `forumRecommend` fields — channel drawer empty.
2. §3.6 concern cursor — the 关注 tab can only ever show page 1.
3. §3.2 `frsPage` `kw` encoding + `load_type`/`rn`/`st_type` — forum thread list.
4. §3.7 `forumRuleDetail` `common` + V12 client — 吧规 page.
5. §3.3/§3.4 `pbPage`/`pbFloor` missing ids + page-signal — reader completeness, jump-to-floor,
   sub-post pagination.
6. §3.8 multipart envelope (portrait/upload) — 403/anti-bot risk on posting with images.
7. §3.10 trend constants (`page_thread_count`, `tabCode`, `call_from`).
8. §3.9 search sort/filter codes.
9. §3.11 inbox `pn` base.
10. §3.12 login/tbs path (only if `newmoindex.tbs` is unreliable in the field).
11. §3.5 posting via protobuf `addPostFlow` (parity; also enables true 楼中楼 replies).
12. §3.13 cosmetic param/version alignment.

## 6. Accepted divergences and UNVERIFIED items

### 6.1 Accepted divergences (kept on purpose after the fix pass)

| Divergence | Where | Why it is kept |
|---|---|---|
| `frs/page.kw` is raw UTF-8, not percent-encoded | `TiebaSource.fetchForumTopicsPage` | Reference percent-encodes the same field. Thread's raw value demonstrably works in the field and is pinned by `TiebaProtobufContractTest.frsPageFlowSendsCmdAndForumHeaderAndMapsThreads`; re-encoding would be an unverified change to a working call. |
| `frs/page.rn = 30` and `pb/page.rn = 30` (reference sends 15) | `TIEBA_PAGE_SIZE` in `TiebaSource.kt` | The floor→page jump (`(floor - 1) / pageSize`) and every persisted page token are computed against 30. Changing the page size would silently shift all stored jump targets and invalidate tokens. Documented in `docs/architecture/paging-contract.md` §"Tieba page sizes are a deliberate divergence". |
| `pbFloor.spid = 0` on list calls | `TiebaSource.getSubComments` | The sub-comment list call has no sub-post context; the reference's `LoadMore` path also omits `subPostId`. Only "reply to a sub-post" carries a non-zero `spid`, and Thread has no such call yet. |
| `pbPage.mark = 0` (bookmark marker not sent) | `TiebaSource.fetchTopicCommentsPage` | `mark = 1` tells the server the reader was opened from a bookmark and switches it to the `last_pid`/`back` reverse-cursor pair. Thread has no bookmark entry point that could pass that fact down to the source, and inventing one would mean a new back-paging implementation. `forum_id`/`source_type`/`floor_sort_type` are sent; `mark` stays 0 ("not a bookmark read"). |
| `pbPage.forum_id = 0` when the topic is not cached | `TiebaSource.resolveForumId` | The call site only receives a thread id; the channel id is recovered from the cached `Topic` row. When nothing is cached, `0` ("unspecified") is sent rather than a guess. Covered by `TiebaRequestShapeContractTest.unresolvableForumIdIsSentAsZeroInsteadOfAGuess`. |

### 6.2 UNVERIFIED (needs a live cookie; not guessed)

Items resolved by this fix pass are removed; what remains is genuinely untestable without a
logged-in cookie or a reference caller.

* Whether `frsPage.kw` must be percent-encoded in the protobuf field, or the server decodes raw
  UTF-8. Reference encodes it; Thread's test asserts raw and apparently works in the field.
* Whether an extra `sign`/`_client_version` part on V12 multipart requests is rejected, ignored, or
  validated (reference sends neither).
* Whether `imgPortrait`/`uploadPicture` succeed without common parts+sign (Thread's multipart path).
* Whether `sm=1` is time or relevance for `c/s/searchpost`, and whether `tt=2` returns replies for
  `mo/q/search/thread`.
* Semantics of `op_type=0` with `agree_type=5` (downvote) — no reference caller.
* Whether `mo/q/newmoindex?need_user=1` reliably returns `tbs` (Thread's only tbs source).
* `topicDetail` (`mo/q/newtopic/topicDetail`) and `picpage` request shape: no 4.0-dev caller to
  compare against; only the interface declaration exists.
