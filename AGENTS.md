# Working on the demo

Read the platform build instructions and [testing guide](docs/testing.md) before
changing native code. Check the resolved Ditto SDK versions in each platform;
examples must match those APIs rather than assume a newer SDK.

Use the relevant [official Ditto agent guidance](https://github.com/getditto/agent-skills):
`swift-sdk` or `kotlin-sdk` for native integration, `write-dql` for queries,
`data-modeling` for CRDT/document changes and `sync-subscriptions` for replication.
Check examples against the pinned SDK and current documentation when they disagree.

Keep local-store opening and observer decoding off the UI thread. Extract plain
values before an SDK result callback returns, preserve update order and deliver
UI changes on the platform's UI dispatcher. UI observations belong to visible
views; sync subscriptions have a broader app/location lifetime.

Validate nontrivial DQL with `dittosh` in a disposable store using the current
document shapes and parameter types. Use `EXPLAIN`/profiling when performance
matters, and measure before adding indexes or query complexity.

Tests must exercise application decisions and integration boundaries. Native
store tests use unique offline stores without credentials, encryption keys,
license tokens or sync, and never launch the real demo apps. CLI checks do not
replace native SDK tests or physical peer/attachment acceptance.
