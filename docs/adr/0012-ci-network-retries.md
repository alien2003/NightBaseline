# ADR 0012: CI network retries and the Gradle cache

Status: accepted (2026-11-29)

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
