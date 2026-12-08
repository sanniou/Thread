# Live probes (opt-in)

Fixtures prove a mapper is *wired*; only real traffic proves the payload still maps to values a
reader accepts. Every mapper bug found in this project so far came from real data — a hardcoded
comment floor, a required protobuf section the server omits, a `#No.<id> / 991` total — and none
of them was visible to a fake.

    ./tools/live-probe.sh            # all sources
    ./tools/live-probe.sh nmb        # one source

The probes live in `core-data/src/jvmTest/kotlin/ai/saniou/thread/data/live/` and are gated on
`THREAD_LIVE_PROBE=1` (JUnit `Assume`), so `./gradlew jvmTest` and CI never touch the network.

## What each probe asserts

| Probe | Real request | Invariants |
|---|---|---|
| `NmbLiveProbeTest` | `GET api.nmb.best/api/thread?id=65471637&page=1` | replies decode; the Tips sentinel never reaches `Topic.comments`; no reply carries floor `1`; a reply's floor is either `0` (unknown preview) or its own post id; a reply by the OP's hash is `isPo` |
| `DiscourseLiveProbeTest` | `GET meta.discourse.org/latest.json` | the whole payload decodes (topic rows carry real payload); every topic author comes from `users[]`, never `Anonymous`/`Unknown`; listed topics have titles |
| `TiebaLiveProbeTest` | `GET tieba.baidu.com/f?kw=java&pn=0` | a forum page maps to topics; every row has a tid and a canonical URL containing it |

## Network refusals are skips, not passes

Baidu answers `403` with an HTML anti-bot page from datacenter IPs, and Discourse can rate-limit
an address. Those cases print the refusal and **skip** with the reason. A decoded payload that
violates an invariant **fails**. That split is the point: "the site blocked me" and "the shape
changed" must not look the same.

## Found by the probes

1. **Discourse `tags` shape** — a current site returns `tags: [{id,name,slug}]`; the DTO declared
   `List<String>`, so `latest.json` failed to decode and the feed was empty. Fixed by
   `DiscourseTagNamesSerializer` (accepts both shapes, drops nameless entries), pinned by
   `DiscourseTagShapeTest`.
2. **Decode errors were unreadable** — the converter reported `rawBody.split(":").last()`, i.e. a
   JSON fragment such as `null}]}]}}`, hiding the decoder's own "missing field at path".
   Fixed by `decodeFailureMessage` (decoder detail + bounded body excerpt), which is how the tag
   bug above became visible at all.

## Limits

- No credentials are used. Anything that needs a login is out of scope.
- The Tieba probe currently skips from this network (Baidu 403); run it from a residential IP.
- `pbPage` (protobuf) is not probed yet: its request body needs the full device-parameter builder.
  The forum JSON above covers the `frs` shape only.
