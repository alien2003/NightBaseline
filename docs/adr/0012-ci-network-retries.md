# ADR 0012: CI network retries and the Gradle cache

Status: accepted (2026-11-29); amended 2026-11-29 (round 2: plugin repository order, longer and selective retries)

## Context

Several CI runs failed before any build step: Maven Central answered HTTP 429 (too many requests) or the Gradle
plugin portal failed the plugin resolution of the first Gradle invocation. A rerun passed each time. The workflows
used `gradle/actions/setup-gradle` with its default cache rules (only the default branch writes) and no retry.

## Decision

1. **Gradle's own retries, longer.** Gradle 9.8.1 retries a repository request that fails with a transient error
   (HTTP 408, 429, 5xx, a reset or refused connection: `NetworkingIssueVerifier`) through
   `NetworkOperationBackOffAndRetry`, which reads the system properties
   `org.gradle.internal.network.retry.max.attempts` (default 3) and `org.gradle.internal.network.retry.initial.backOff`
   (default 1000 ms, doubled after each attempt). The names were checked in the distribution's
   `gradle-dependency-management-9.8.1.jar` (the bin distribution has no docs; the names in older documentation,
   `org.gradle.internal.repository.max.tentatives` / `initial.backoff`, belong to another class). `gradle.properties`
   sets 6 attempts from 2 s (2, 4, 8, 16, 32 s), for every build, local and CI.
2. **A retried first invocation.** Each CI job that runs Gradle starts with `.github/scripts/gradle-retry.sh help`
   (with the next step's daemon arguments, so the daemon is reused): it resolves the build's plugins and is retried up
   to three times with 30 s and 60 s pauses. A failure that Gradle's retries did not absorb (a long 429 window) then
   costs a minute, not the run.
3. **Cache scope.** In `ci.yml` every branch, pull request and tag reads the Gradle cache and only `main` and release
   tags (`v*`) write it (`cache-read-only` is explicit: false on `refs/heads/main` and `refs/tags/v*`). CI runs on
   branches only today; the rule covers a tag run if one is added.
4. **The signed build stays without a cache.** `build-apks.yml` (called by `release.yml` for `v*` tags) keeps
   `cache-disabled: true`: the build has no dependency verification metadata, so a jar from a cache written by another
   run would not be checked before it ends up in a signed APK. It gets the retried first invocation (without the
   signing values and without configuration or build cache) and Gradle's own retries instead. This deviates from the
   request to let release tags read the cache; the request's goal (no failed release on a 429) is met by the retries.
5. No new third-party actions; the pinned action SHAs are unchanged. `release.yml` runs no Gradle step of its own.

## Consequences

- A 429 or a failed plugin resolution is retried for about a minute inside Gradle and then up to twice more around the
  first invocation.
- The retry properties are internal to Gradle: a Gradle upgrade must check that the names still exist (this ADR
  records where they were found).

## Round 2 (2026-11-29): the retries did not absorb the plugin failures

Runs still failed in "Resolve the build's plugins (retried)" with
`Plugin [id: 'org.jetbrains.kotlin.jvm', version: '2.4.21'] was not found in any of the following sources`, after
searching Google, MavenRepo and Gradle Central Plugin Repository, and every attempt of the script failed the same way
within seconds of the previous one.

1. **Repository order for plugins.** `pluginManagement` lists `gradlePluginPortal()` first (it serves every plugin
   marker, the Kotlin and Android ones included, and redirects to Maven Central for artifacts published there), then
   `google()` limited to the Android and Google groups (so it is never asked for other plugins), then
   `mavenCentral()`. Before, Maven Central came before the portal, so a 429 from Central was the first answer for
   every marker; the portal was present all along (the error names it as "Gradle Central Plugin Repository").
2. **Longer pauses.** The script waits 30, 90 and 180 s between four attempts (about 5 min in total;
   `GRADLE_RETRY_PAUSES` overrides the list). A 429 window of Maven Central lasts longer than the 30 + 60 s of round 1.
3. **Retry only what is transient.** The script keeps the output of each attempt and retries only when it shows a
   repository or network failure: "was not found in any of the following sources", "Could not resolve plugin
   artifact", "Could not resolve all", "Could not GET / HEAD / download", "Received status code 408 / 429 / 5xx",
   "Too Many Requests", a reset, refused or timed-out connection, a failed TLS handshake or DNS lookup. A real build
   failure (a broken script, a compile error in a build file) ends the job at once instead of three minutes later.
4. **`--refresh-dependencies` on a retry** **[hypothesis: the reason every retry failed at once]**. Gradle records a
   module that a repository did not serve as missing in its dependency cache; a retry on the same runner reads that
   record instead of asking again. The retries pass `--refresh-dependencies`, which only the first invocation (`help`,
   plugins and build-script classpath) pays for.
5. Quick mode (`[quick]` in the head commit message, `docs/development.md`) skips the two heaviest shards, so a branch
   that iterates on CI makes fewer requests to the repositories.

Still no new actions and no mirror repository: a third-party mirror would be a new source of the build's jars without
dependency verification metadata (decision 4).

