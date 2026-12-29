# Changelog

All notable changes to SeedStream will be documented in this file.

The format is based on [Keep a Changelog](https://keepachangelog.com/en/1.0.0/),
and this project adheres to [Semantic Versioning](https://semver.org/spec/v2.0.0.html).

---

## [Unreleased]

### Added
- **CI: Windows job for the Windows-only tests (#573)** — `FilePermissionValidatorTest` has two `@EnabledOnOs(OS.WINDOWS)` tests (`shouldNotWarnOnWindowsEvenForReadableFile`, `shouldSkipAllChecksOnWindows`) that the `ubuntu-latest` build always skipped, so the Windows branch of the permission validator was never exercised. A `windows-os-specific` job in `build.yml` now runs that test class on `windows-latest`, in parallel with the Linux build, and uploads its results as `test-results-windows`. The full suite stays on Linux: it needs Testcontainers (Linux containers), which Windows runners do not provide.

### Security
- **snappy-java force bumped 1.1.10.12 → 1.1.10.13 (#572)** — keeps the force in `build.gradle.kts` (added in #435 because kafka-clients 4.4.0 pulls snappy-java 1.1.10.7, vulnerable to GHSA-q233-g92q-qxp6, GHSA-gwq9-9ffj-mvrv and GHSA-xqrx-qh46-34m7) on the latest patch release. 1.1.10.13 fixes no new advisory: it adds a pure-Java BitShuffle fallback and build updates. The shipped `cli` and `benchmarks` runtimes resolve 1.1.10.13.

## [0.9.0] - 2026-12-14

### Highlights

- **`inspect` output loads without hand edits** — keys state their ceiling (`serial[1..32767]` for
  `smallint`), foreign keys become `ref[t.c]` with a `counts.yaml` skeleton, `CHECK` lists become
  `enum`/`cycle`, nullable columns get `nullable: 0.05`, name-hinted text gets `max_length`, and
  `ALTER TABLE` constraints, `CREATE UNIQUE INDEX`, `INHERITS`, `CREATE SCHEMA` and T-SQL control flow
  are read. The Northwind use case drops from 17 required hand edits to 1.
- **New types and field options** — `unique[...]` (collision-free keys), `serial` / `serial[min..max]`,
  `cycle[...]`, self-references (`ref[t.c]` inside `t`), `nullable: <rate>`, `max_length` /
  `length_unit`, and `stable_ssn` (a national ID that does not change with the run date).
- **Reproducibility, fixed and scoped** — different seeds no longer collide (#343), fields follow
  declaration order (#374), `currency` and Avro files are stable across runs (#458, #358), and the
  guarantee now states its two clock-dependent exceptions (`now` timestamp bounds and `ssn`, #541).
- **Databases** — `truncate_before_insert` / `restart_identity` on MySQL/MariaDB and SQL Server, quoted
  identifiers, and a failed batch is no longer re-run on `flush()` / `close()`.
- **Security** — netty removed from every classpath; patched guava, snappy-java, lz4-java and
  httpclient5 forced over vulnerable transitives.

> ### ⚠️ Generated data changes when you upgrade from 0.8.0
>
> For the same seed, 0.9.0 produces different values than 0.8.0: per-record seeds are derived with
> SplitMix64 (#343), fields draw in declaration order (#374), Datafaker 3.0.0 changes faker-backed
> values, and `currency` picks from a fixed ISO 4217 list (#458). Regenerate golden files and recorded
> fixtures. `serial` and `unique` keys are unaffected. Within 0.9.0 the same seed still gives identical
> output on any machine, thread count and run date, except `now` timestamp bounds and `ssn` (use
> absolute bounds and `stable_ssn`).

> ### ⚠️ Configuration that used to be accepted now fails
>
> Job and record YAML keys are snake_case only (#387); an unreadable `file` / `env` / `remote` seed
> source fails the job instead of falling back (#364); duplicate YAML keys, a seedless `embedded`
> seed, `--count` / `--threads` below 1, inverted ranges and a record name that does not match its
> file are rejected at startup (#385, #363, #359). Fix the config the error names and re-run.

### Added
- **`stable_ssn`: a national ID number that does not change with the run date (#541)** — Datafaker's ID generators derive the birth date from today (`LocalDate.now()`), so `ssn` gives a different value for the same seed on a different day wherever the ID encodes it: italy, france, mexico, sweden, norway, poland, hungary, romania, china, korea, ukraine, south-africa, singapore. `stable_ssn` runs Datafaker's own algorithm as if today were **2026-01-01** (birth dates 18–65 years before it), so the value depends only on seed and locale; Sweden's `+`/`-` century separator, which Datafaker also reads from the clock, is computed against the same date. The reference date is part of the reproducibility contract: changing it would be a breaking change. `ssn` is unchanged and still follows Datafaker. A test replays `stable_ssn` with the clock moved to 2026, 2062, 2100 and 2150 for 19 locales, so a future Datafaker release that reads the clock fails the build. `SeededFakerOutputGoldenTest` now pins `stable_ssn` instead of `ssn` (its italy hash broke three days after it was pinned) and also covers france and poland.
- **`inspect` keeps name hints and caps them at the column length (#440, #452)** — a hinted `varchar(n)` (and OpenAPI / JSON Schema string with `maxLength`) now emits `city` + `max_length: n` instead of an overflowing hint or a lost hint; Oracle `VARCHAR2(n)` / `n BYTE` gets `length_unit: bytes`; an email that cannot fit `maxLength` is `email` + `max_length` with no review note.
- **`max_length` / `length_unit`: cap a text field's length (#440)** — `city: { datatype: city, max_length: 15 }` regenerates a too-long value (up to 8 attempts), then truncates at a code point boundary and strips trailing whitespace; `length_unit: bytes` counts UTF-8 bytes for Oracle `VARCHAR2(n BYTE)` / SQL Server. Allowed on `char[...]` and faker types only, validated at startup; combines with `nullable`. Once a cap triggers, later values of the record can change (regeneration consumes draws); structures without `max_length` are byte-identical.
- **`inspect` omits nullable binary columns (#439)** — `bytea`, `BLOB`, `VARBINARY`, `IMAGE`, `RAW` and friends have no SeedStream type, and the `char` fallback failed on insert. Nullable columns (or ones with a `DEFAULT`) are now left out so the database fills them, with a warning; `NOT NULL`, primary-key and foreign-key binary columns are kept and warned about. A `bytes` type is still open. Oracle `MODIFY (c NOT NULL)` (any number of columns) now counts as NOT NULL, so those columns no longer get `nullable`.
- **`truncate_before_insert` and `restart_identity` on MySQL/MariaDB and SQL Server (#454)** — reseeding is no longer PostgreSQL/Oracle only. Same meaning everywhere: the table and every table referencing it, transitively, are emptied (found through JDBC FK metadata). MySQL switches foreign-key checks off for the job's connection and `TRUNCATE`s (with `restart_identity`) or `DELETE`s each table; SQL Server `DELETE`s children first and, with `restart_identity`, reseeds used identity columns so the next row gets the identity seed (a never-used table is left alone, so its first row is not 0). A SQL Server FK cycle between distinct tables is rejected. PostgreSQL and Oracle statements are unchanged; generated data is unchanged.
- **Self-references: `ref[t.c]` inside `t` (#213)** — a field can reference its own structure's key (`reports_to`, `parent_task_id`): record `i` gets the key of a random earlier record, so the referenced row is always written first and cycles are impossible; FK constraints stay enforced, no second pass or deferred constraints (verified on PostgreSQL with small batches, every transaction strategy, 1 and 4 threads). Record 0 is NULL when the field is `nullable`, otherwise itself. The choice is a hash of (seed, field, index), so other fields don't change. `inspect` emits the bare form for single-column self-FKs.
- **`inspect` emits `nullable: 0.05` on nullable columns (#492)** — DDL columns without `NOT NULL` (inline, `ALTER … SET NOT NULL` or inherited through `INHERITS`), outside primary keys and not emitted as a key type, plus nullable plain FKs; OpenAPI 3.0 `nullable: true` and OpenAPI 3.1 / JSON Schema `type: [..., "null"]`. Inspected data now has ~5% NULLs where the schema allows them. Existing structures are unaffected.
- **Nullable fields: `nullable: <rate>` (#492)** — any field can be null with the given probability (`nullable: 0.05` ≈ 5%; `0` never, `1` always), including whole `object[...]` / `array[...]` fields. The field's value is still generated and the null decision is a hash of (seed, record index, field), not a draw from the record's random stream, so adding `nullable` changes no other value; structures without it are byte-identical. Real nulls in every output: JSON `null`, empty CSV cell, Avro `["null", T]` from the structure, unset Protobuf field, typed SQL `NULL`. Key types reject `nullable` > 0 at startup.
- **`inspect` emits `ref[t.c]` and a `counts.yaml` skeleton (#442)** — foreign keys the engine can resolve (single-column, to another top-level table keyed by `serial[...]`, a plain `unique[...]` or a unique FK) are written as `ref[t.c]` / `ref[t.c, unique]` / `ref[t.c, unique=g]` instead of `ref[t.c, 1..count...]`, so they draw from the parent's real key pool. `inspect -o <dir>` also writes `<dir>/counts.yaml` with every top-level table at a placeholder 100 (skipped if it exists, unless `--force`); jobs point at it with `counts:`. Self-FKs, multi-column FKs, unresolvable parents and a plain FK to a table named `parent` keep the old form. The Northwind use case drops its 12 hand-edited FK ranges: `structures/counts.yaml` now drives both `seed.sh` and the references (generated data unchanged).
- **`ref[t.c]` — references that follow the parent (#442)** — a reference without a range takes its pool from the parent key and the parent's row count, so FK ranges no longer have to be hand-synced with the seeding script (`ref[t.c, 1..count]` used the *child's* `--count`). Counts come from a counts file named by the job (`counts: counts.yaml`, relative to the job file) and/or `--counts customers=90000,...` (CLI wins per entry). `serial`, `serial[min..max]`, `unique[1..count]` and exactly-sized `unique[a..b]` parents are supported; a sparse `unique[a..b]`, a non-key parent field, a missing count and self-references are rejected at startup, before any truncate. `ref[t.c, unique]` / `ref[t.c, unique=g]` do the same for 1:1 and composite FKs. The resolved field generates exactly what the explicit range would; existing structures are unchanged.
- **`serial[min..max]` — a key with a ceiling (#440)** — same values as `serial[min]`, but a job whose `--count` exceeds `max − min + 1` is rejected at startup, before anything is truncated or written. A `smallint` key no longer fails at row 32,768 after the earlier batches were committed.
- **`inspect`: keys state their ceiling, text keys become numeric strings (#440, #441)** — a single-column integer PK is emitted as `serial[1..ceiling]` from its column type (`smallint` → `serial[1..32767]`, `integer` → `serial[1..2147483647]`, `NUMBER(p,0)` → `serial[1..10^p − 1]`; `bigint` stays `serial`), so an oversized `--count` fails at startup instead of mid-load. Text keys (`char(n)`, `varchar(n)`, `nvarchar(n)`, `VARCHAR2(n)`, …) are no longer random `char[...]` that collide and cannot be referenced: a text PK becomes `serial[1..10^n − 1]` (`varchar(5)` → `serial[1..99999]`), text UNIQUE columns and composite-key parts take the `unique[...]` forms, and FK columns pointing at them now match. Comment: `text key generated as numeric strings — max N rows`. A name-hinted text UNIQUE column outside the PK (`email`) keeps its semantic type for now (#455). Inspector output only; generated data for a given structure is unchanged.
- **`cycle[...]` type: an enum that lists each value once (#456)** — `cycle[a,b,c]` gives record `i` the value `values[i mod n]`, so a lookup table seeded with `--count n` contains every value exactly once (a plain `enum[...]` samples randomly and can repeat values in a small table). Same value-list syntax as `enum[...]`; index-based like `serial` — independent of seed and thread count, consumes no random draws, wraps when `--count` exceeds the number of values, and is rejected at startup inside `array[...]`. Existing types are unaffected.
- **Northwind at scale use case** — `use-cases/northwind-inspect/`: Microsoft's Northwind schema (SeedStream's PostgreSQL conversion of `instnwnd.sql` from microsoft/sql-server-samples, MIT; shipped as a real `pg_dump --schema-only`) bootstrapped with `inspect` and seeded to 3.7M rows (1M orders, 2.6M order lines) into PostgreSQL with all 13 FK and 10 CHECK constraints enforced, or to JSON/CSV files. Every post-inspect hand edit is commented with the inspector gap that causes it (#376, #439, #440, #441, #442, #449, #213), so the walkthrough doubles as the inspector's to-do list for zero-edit `pg_dump` inspection.
- **`inspect` accepts an `http(s)://` URL for OpenAPI / JSON Schema (#198)** — point `inspect` at a published spec or schema-registry URL instead of `curl`-ing it to a temp file first (`inspect https://api.example.com/openapi.yaml -o config/structures/`). The document is downloaded to a temp file and fed to the existing pipeline, so format auto-detection is unchanged. Hardened once in a single fetch layer: TLS verified, redirects not followed, a 10 MiB size cap and connect/request timeouts, and an **SSRF guard** that refuses loopback / link-local / private-range hosts unless `--allow-private-urls` is passed (needed for a homelab/internal schema URL). Protected specs authenticate with `--auth bearer|basic|api_key` and the matching credential flags (`--token`, `--username`/`--password`, `--header-name`/`--header-value`), mirroring the seed `remote` auth surface; credentials are never logged. Local-file input is unchanged.
- **`unique` value type for collision-free generated keys (#212)** — `unique[min..max]` or `unique[group, min..max]` generates 64-bit integers that never repeat within a job, identical for a given seed and count on any thread count. Fields sharing a group name form one composite key, so an M:N join table can now carry `UNIQUE(a, b)`, and the `dev-env-bootstrapping` use case does. The range size (for a group, the product of range sizes) must be ≥ `--count`; this is checked at startup, before any table is truncated. Not allowed inside `array[...]`, whose elements share their record's index. Implemented as a keyed Feistel permutation of the global record index, so it consumes no random draws and leaves other fields' values unchanged. Database destinations bind it as `BIGINT`. Output for structures that do not use `unique` is byte-identical to 0.8.0.

  Performance (reference laptop, 6 cores / 12 threads): 29–43M values/s in JMH (11.5–12.8M worst case, when the range size is just above a power of four), against 63–73M for `int`. End to end on a primitives-only structure, a `unique` field costs the same as an `int` field at 1–4 threads, but **11–12% less throughput at 8 threads**, once workers outnumber physical cores. The likely cause is SMT threads contending for the core's multiplier; this has not been confirmed with hardware counters. The default `--threads` counts logical CPUs, so on SMT machines `--threads <physical cores>` may be as fast or faster for `unique`-heavy jobs. Details in `docs/PERFORMANCE.md`
- **`unique[1..count]` — dynamic-range unique keys** — extends the fixed-range `unique[1..N]` with a `count` keyword, so the range scales to the job's `--count` at runtime. `unique[1..count]` is **not** prefix-stable (changing --count reshuffles the entire sequence), unlike fixed `unique[1..N]` which is prefix-stable. Same seed + same count = byte-identical output.
- **`serial` / `serial[min]` — auto-increment keys** — ties a value to the record's position (`min + record index`, default `min=1`), independent of seed and thread count. Prefix-stable by design; deterministic across runs and machines. Database destinations bind it as `BIGINT`. JMH: 216–221M ops/s (one add, no RNG draw) vs 60–76M for `int` in the same run.
- **`ref[t.c, R, unique]` / `ref[t.c, R, unique=g]` — foreign keys with unique constraint** — documents that the FK column is itself a unique/primary key in the child table (1:1 relationship). Behaves identically to `unique[R]` / `unique[g, R]` but clarifies referential intent. `R` can be fixed (`1..N`) or dynamic (`1..count`); prefix stability follows the range type.
- **DDL inspector key mapping (#212)** — `inspect` now emits `serial`, `unique`, and `ref[…, unique]` when mapping database keys: single-column integer PK → `serial`; `SERIAL`/`BIGSERIAL` column → `serial`; single-column integer `UNIQUE` → `unique[1..count]`; FK that is a single-column PK/UNIQUE (1:1) → `ref[p.c, 1..count, unique]`; composite PK/UNIQUE → members tagged `unique[pk|uq1, 1..count]` or FK members `ref[…, unique=pk|uq1]` (group name matches the constraint); non-integer/non-FK keys → types unchanged with field comment "not enforced — values may collide" and warning. Composite groups of k members on `1..count` fail at startup if count^k overflows a long.
- **DDL inspector omits `GENERATED ALWAYS AS IDENTITY` primary keys (#215)** — a single-column `GENERATED ALWAYS AS IDENTITY` PK is now omitted from the emitted structure, since the database rejects a client-supplied value and assigns the column itself (previously it was mapped to `serial`, whose value failed to insert); a warning is logged. If another table's FK references that column, it is instead kept as `serial` with a warning, because omitting it would leave the child `ref[…]` dangling — the referenced case needs DB-assigned ordered generation (#400). `GENERATED BY DEFAULT AS IDENTITY`, `SERIAL`/`BIGSERIAL`, non-identity PKs, and composite PKs are unchanged.
- **Prefix-stability test** — `PrefixStabilityTest` validates that fixed-range `unique[1..N]` and `serial` remain prefix-stable when --count increases (first N records unchanged), and that dynamic-range `unique[1..count]` reshuffles correctly.
- **Reproducibility contract test for `unique`** — `UniqueSequenceReproducibilityTest` (unit suite) asserts byte-identical output across two runs and across 1/4/8 threads, and pins the exact seed-42 sequence. Any change to the permutation fails it, so a change in output for a given seed must be a deliberate, CHANGELOG-noted break
- **Slow end-to-end tests against PostgreSQL** (`./gradlew :cli:slowTest`) — `UniqueDatabaseE2EIT` seeds the `dev-env-bootstrapping` use case with its `UNIQUE(task_id,label_id)` constraint, checks thread-count determinism, and proves an oversized `--count` is rejected before `truncate_before_insert` empties the table. `InspectToExecuteE2EIT` runs DDL → `inspect` → `execute` → PostgreSQL, verifying that emitted `serial` and `unique` types round-trip correctly.
- **`UniqueGeneratorBenchmark`** (JMH) — `unique` against the `int` baseline across best-case and worst-case range sizes
- **Reproducibility contract for seeded fields** — `SeededOutputGoldenTest` pins the exact seed-42 records for every primitive kind end to end (1 and 4 threads) and checks that adjacent seeds share no record; `RandomProviderTest` pins the SplitMix64 record seeds (cross-checked against a reference implementation) and checks 64 seeds × 1024 indices never collide; `GenerationEngineTest` pins engine output on both the single- and multi-threaded paths. A change in seeded output now fails the build and must be a deliberate, CHANGELOG-noted break

### Changed
- **⚠️ Reproducibility promise: now scoped explicitly to run dates, with two documented exceptions (#541)** — "same seed → byte-for-byte identical output" was stated without qualification, but two kinds of value read the clock: `timestamp[...]` bounds written with `now` (resolved when each run starts, so they differ on every run — a deliberate trade-off, now stated in the type reference) and `ssn`, whose Datafaker ID numbers encode a birth date computed from today in 13 geolocations (italy, france, mexico, sweden, norway, poland, hungary, romania, china, korea, ukraine, south-africa, singapore). The guarantee now reads: same version + same job and structure files + same seed + same `--count` → identical output on any machine, thread count **and run date**, except those two. For data that must be regenerated later (fixtures, golden files, audit evidence) use absolute timestamp bounds and `stable_ssn`. `ssn` itself is unchanged and keeps following Datafaker. See *Scope of the guarantee* in `docs/DESIGN.md`; README, `config/README.md` (Reproducibility, troubleshooting) and the DORA use case are updated.
- **`seedstream-config` Claude skill follows the reproducibility scope (#541)** — the configuration wizard (`.claude/skills/seedstream-config/`) now defaults to `stable_ssn` instead of `ssn`. When the user mentions reproducibility, CI fixtures, golden files or audits it never emits `timestamp[...now...]` or `ssn`, and when it does emit them it warns that their values change between runs. Its type list also gains the registered types `stable_ssn`, `random_bic` and `locale_currency`, which it did not offer before.
- **⚠️ Datafaker 2.7.0 → 3.0.0: faker-backed values change for a given seed** — Datafaker 3.0.0 changes some data files and the number of random draws per value, so semantic types (`phone`, `domain`, `url`, `ticker`, `stock`, …) produce different values at the same seed, and in records that contain them later fields can change too. Primitives, `serial`, `unique`, `ref` and `cycle` are unaffected. Regenerate fixtures that pin faker output. A new `SeededFakerOutputGoldenTest` pins the seed-42 output of every built-in faker type in `usa`, `italy` and `germany`, so a future Datafaker bump that changes values fails the build. Performance: `name`, `city`, `company` and `address` generate about 3× faster (JMH), and end-to-end throughput rises about 30% for structures without bank types; `bic`/`swift`/`random_iban` and `domain`/`url` are slower upstream (Datafaker's `finance().bic()` −63%, random-country `iban()` −31%, `internet().domainName()` −57%), so a structure dominated by those runs about 15% slower.
- **`io.netty` is gone from every classpath (#484, #487)** — Azure Key Vault now runs on the JDK `HttpClient` (`azure-core-http-jdk-httpclient`) instead of `azure-core-http-netty`, and the AWS SDK's `netty-nio-client` (only used by async clients; the Secrets Manager resolver is sync) is excluded. This unblocks azure-identity 1.19.0 and azure-keyvault-secrets 4.13.1 (whose netty 4.2 clashed with the netty 4.1 CVE force), removes that force, and drops `reactor-netty` 1.2.18 (CVE-2026-47874, below gate). GCP Secret Manager keeps gRPC's own relocated copy (`grpc-netty-shaded`), unchanged. Secret resolution behaves the same.
- **Northwind use case: re-inspected, 1 required hand edit left (#440, #439)** — the 14 `varchar(n)` overflow edits (Northwind enums, `street_name`) are replaced by what `inspect` now emits: the name-hinted type plus `max_length` (`city` + `max_length: 15`, `address` + `max_length: 60`, …), and the other hinted text columns get their caps too. The two binary columns are left out by `inspect` itself. `products.units_in_stock` / `units_on_order` / `reorder_level` follow their `CHECK (>= 0)` (`int[0..32767]`). Only `orders.order_id` stays hand-edited, because `scale.sql` widens it. Required hand edits drop from 17 to 1. **Northwind's generated data changes** for `customers`, `suppliers`, `employees`, `orders` and `products`: cities, countries, first names and titles are Datafaker values instead of the original Northwind ones.
- **Northwind use case: real NULLs and a real reporting chain (#492, #213)** — the 56 nullable columns carry `nullable: 0.05` (as a fresh `inspect` emits them), and `employees.reports_to` uses the self form `ref[employees.employee_id]` instead of the `1..1` hand edit, so each employee reports to an earlier one and the first is the `NULL` root. Hand edits drop from 18 to 17. **Northwind's generated data changes** for every table with a nullable column and for `employees`; `verify.sql` no longer counts orders with a `NULL` customer as orphans.
- **⚠️ Generated data for a given seed differs from 0.8.0 (#343)** — per-record seed derivation now uses SplitMix64 (see Fixed). Every seeded field (everything except `serial` and `unique`) produces different values than 0.8.0 for the same `--seed`. Output is still deterministic and thread-count-invariant; regenerate any fixtures or golden files that were captured with 0.8.0.
- **⚠️ Fields are generated and written in declaration order (#374)** — structures used to be loaded into a hash map, so fields came out (and drew their random values) in hash order. They now follow the order declared in the structure YAML. Seeded values for structures with more than one field change once more versus earlier 0.9 builds (still deterministic and thread-count-invariant); regenerate fixtures and fingerprints.
- **⚠️ An unreadable configured seed source now fails the job (#364)** — when the job's `seed` is `file`, `env` or `remote` and cannot be read (missing/non-numeric file, unset variable, remote error), `execute` exits 1 with `Cannot resolve the configured seed (...)` instead of logging an error and silently generating with seed `0`. `--seed` still overrides the configured source; a job with no seed configuration at all still defaults to `0` with a warning.
- **⚠️ Job and record YAML keys are snake_case only (#387)** — the parser also bound Java field names, so camelCase keys such as `structuresPath` were silently accepted as undocumented aliases (and won over `structures_path` when both were set). The naming strategy is now fixed to snake_case: a camelCase key fails parsing as an unknown key. Rename any camelCase keys to their documented snake_case form.
- **Lower memory footprint on the file/NDJSON write path** — the coalescing write path now serializes each chunk (default 256 records) in a single streaming pass through a per-worker reused buffer (`DestinationAdapter.serializeChunk`) instead of serializing each record to its own `byte[]` and concatenating them. **Output is byte-for-byte identical** (pinned by a raw-SHA-256 golden across thread counts); only allocation changes: **−76% bytes allocated per chunk** (152,377 → 36,625 B/op in JMH, ≈595 → 143 B/record), allocation rate −69%, with ~28% higher serialization throughput as a side effect. This is a footprint optimization for running many generation jobs in one shared (cloud) process. The previous `coalesce` / `ChunkFolder` fold path is now deprecated but retained. Detail in `docs/MEMORY-PROFILING.md`.

### Fixed
- **`inspect` kept `GENERATED ALWAYS AS IDENTITY` columns outside the primary key (#466)** — #215 omitted such a column only when it was the single-column primary key, so `CREATE TABLE t (i int GENERATED ALWAYS AS IDENTITY, v int)` (or the same column added with `ALTER … ADD GENERATED ALWAYS AS IDENTITY`) came out as `int[...]` and every insert failed with `cannot insert a non-DEFAULT value into column "i"`. The column is now omitted whatever its key status, with the same warning, like SQL Server `IDENTITY` (#444). A column an FK references, or one inside a composite primary key, is kept with a #400 warning as before.
- **`inspect` modelled tables inside T-SQL routine bodies (#469)** — a `;` inside a `CREATE|ALTER PROC|PROCEDURE|FUNCTION|TRIGGER` body without `$$` ended the statement, so a `CREATE TABLE` later in the body became a structure for a table that does not exist, with no warning. In a script batched with `GO`, such a routine now runs to the next `GO` or end of file (T-SQL requires a routine to be alone in its batch). Scripts without `GO` — PostgreSQL, MySQL, Oracle — split as before, so a body-less PostgreSQL `CREATE TRIGGER … EXECUTE FUNCTION f();` never swallows the next statement.
- **A failed batch insert was re-run on `flush()` / `close()` (#498)** — after `executeBatch` failed, the batch stayed buffered and a later `flush()` or `close()` executed it again. With `auto_commit` the batch's good rows were already committed, so the re-run duplicated them in tables without a primary key. The failed batch is now dropped and the open transaction rolled back (non-auto-commit); later `flush()` / `close()` still fail, with `an earlier batch insert ... failed` and the original error as cause, without touching the database again.
- **Database destination quotes table and column names when needed (#446)** — `Order Details`, a table called `order`, or a column called `user` couldn't be written. They are now quoted automatically, using the driver's quote character, in `INSERT` and `TRUNCATE`. `table` can be schema-qualified, and `quote_identifiers: true` keeps exact case for names such as `"Orders"`. Plain names are sent as before, and quotes, `;` and other punctuation stay rejected.
- **`inspect` emits `cycle[...]` for a key with a value list (#456)** — a text PRIMARY KEY or UNIQUE with a CHECK list or MySQL `ENUM` came out as `enum[...]`, which collides on the key however few rows you ask for. It now gets each value once, up to `--count` n, and a warning states the limit.
- **`inspect` honours `CHECK` constraints (#449, #214)** — they were ignored, so inserts failed with `violates check constraint` / `ORA-02290` / `The INSERT statement conflicted with the CHECK constraint`. `IN` lists now become `enum[...]`, and ranges narrow numeric and date columns, in the forms SQL Server and `pg_dump` normalise them to. Conditions it can't be sure about keep the type and get a review comment. Only `inspect` output changes: existing structures generate the same data.
- **`inspect` finds tables inside `CREATE SCHEMA` and T-SQL control flow (#459)** — `CREATE SCHEMA s CREATE TABLE t (…)` and `IF … DROP TABLE x` followed by `CREATE TABLE x (…)` with no separator silently lost the table; `IF … CREATE TABLE y (…)` and `IF … BEGIN CREATE TABLE z (…) END` aborted strict mode. All are now read as if written separately. `CREATE PROC`, `CREATE OR ALTER` and `CREATE TYPE … AS TABLE` no longer abort strict mode.
- **`inspect` applies `CREATE UNIQUE INDEX` (#450)** — a separate unique index now counts as a key, like an inline `UNIQUE (…)`: an integer column becomes `unique[...]` instead of colliding on insert, and a text one gets the same "not enforced" warning. Partial and expression indexes declare no key and get a warning.
- **`inspect` reads PostgreSQL `INHERITS` (#451)** — a child table now gets its parents' columns instead of silently losing them, and a child with no own columns (`CREATE TABLE c () INHERITS (p)`, as `pg_dump` prints it) no longer aborts strict mode. Keys and the identity property are not inherited, as in PostgreSQL.
- **`inspect` applies constraints declared with `ALTER TABLE` (#376)** — primary keys, unique constraints and foreign keys added after the table (the layout of `pg_dump`, SSMS, Oracle and MySQL exports) now produce the same `serial` / `unique` / `ref[...]` output as inline constraints, including `--nest`. Unparseable `ALTER`s and ones for unknown tables are warnings, never a strict-mode failure; structure changes (`ADD COLUMN`, `RENAME`, …) are warned about and not applied.
- **`REFERENCES t` without a column list (#437)** — now resolves to `t`'s primary key instead of crashing (table-level) or guessing `id` (inline).
- **`currency` was not reproducible (#458)** — it was generated by Datafaker's `money().currencyCode()`, which indexes into `List.copyOf(Currency.getAvailableCurrencies())`: a `HashSet` of `java.util.Currency`, whose identity hash codes make the order depend on JVM state. The same seed therefore produced different currency codes between ordinary re-runs (parallel workers), classpaths and JVM flags. `currency` and the fallback of `locale_currency` now pick from an embedded, sorted list of the 233 ISO 4217 codes (snapshot of the JDK's set — identical on JDK 21, 25 and 27) with the same single random draw, so **`currency` values change once** for existing structures and are stable from now on; every other field keeps its exact values. An audit of all registered types under re-runs, identity-hash perturbation (`-XX:hashCode=3`), classpath changes, another vendor (Temurin 21) and JDK 25/27 found no other unstable type.
- **`inspect` failed on real-world DDL dumps (#436, #443)** — two or more consecutive empty lines inside a statement (the layout of every `pg_dump` and most SSMS scripts) made JSQLParser reject it; runs of empty lines are now collapsed outside quotes, comments and dollar bodies. psql meta-command lines (`\connect`, `\restrict`, `\.`) and a leading UTF-8 BOM no longer break the table that follows. Statements are classified on their comment- and literal-free text: routine bodies (`CREATE FUNCTION|PROCEDURE|TRIGGER|PACKAGE|EVENT`) and `GRANT|REVOKE|DENY` are skipped silently, tables without a column list (`AS SELECT`, `PARTITION OF`, `LIKE`) are skipped with a warning, and everything else that mentions `CREATE … TABLE` is parsed — modelled or a loud strict-mode failure, never silently dropped.
- **`inspect` mis-mapped vendor type spellings (#448, #447)** — quoted type names (`"int"`, `` `int` ``, SQL Server's original scripts), Oracle `VARCHAR2(n BYTE|CHAR)` lengths, zero-length `VARCHAR(0)` (now `char[0..0]` instead of an unloadable inverted range), MySQL `ENUM`/`SET` (now `enum[...]`, with a `char` fallback for members `enum[...]` cannot express) and `TINYINT(1)` (now `boolean`). Exact numerics with scale 0 (`NUMBER(p)`, `NUMBER(p,0)`, `DECIMAL(p,0)`, `NUMERIC(p,0)`) are now integers, so Oracle keys become `serial` / `unique` / `ref[...]` instead of unenforced decimals.
- **SQL Server `IDENTITY` columns were emitted as `serial` (#444)** — SQL Server rejects explicit values for them. They now follow the `GENERATED ALWAYS AS IDENTITY` rules: omitted when nothing references them, kept with a #400 warning when an FK does.
- **FK targets in PascalCase / UPPERCASE schemas were unparseable (#445)** — `ref[employees.EmployeeID, …]` is now `ref[employees.employee_id, …]` (the referenced column is snake-cased, a schema prefix on the referenced table is dropped); field keys keep the declared case. A warning names columns that snake-case to the same target.
- **OpenAPI / JSON Schema string lengths (#452)** — `minLength` is now honoured (`char[min..max]`), `format: uuid` / `email` fall back to `char[min..max]` with a review comment when the declared lengths cannot fit the format, and `minLength > maxLength` is flagged and warned instead of silently ignored.
- **`--job jobs/x.yaml` (relative) ignored the sibling `structures/` dir (#438)** — the job path is made absolute before the `jobs/` → `../structures/` inference. When the sibling lacks the file but `config/structures/` has it, or both have it, the choice is logged as a warning; when neither has it, the error lists every location tried. Explicit `structures_path:` is unchanged (relative to the working directory).
- **Different seeds produced the same data, reordered (#343)** — `RandomProvider.deriveRecordSeed` combined the index into the master seed before mixing (`masterSeed ^ index`), so `(s, i)` and `(s', i')` collided whenever `s ^ i == s' ^ i'`: `--seed 1` reproduced `--seed 0`'s records pairwise swapped, and seeds differing only in low bits gave permutations of one dataset. Now `mix64(mix64(masterSeed) + index · φ)` (SplitMix64), so different master seeds yield unrelated record streams.
- **Avro: null list elements and type drift (#348)** — Avro `array` fields are now `array<["null","string"]>`, so lists containing `null` elements serialize and round-trip the nulls (previously a raw `NullPointerException`). A later record whose value does not match the schema inferred from the first record now fails with a `SerializationException` naming the field, instead of a raw `ClassCastException`. Applies to the `avro` format, Avro container files, and `avro-registry` (the registered schema changes accordingly).
- **CSV header repeated on append (#344)** — with `append: true`, every run wrote the CSV header row again in the middle of the existing file (`headerWritten` was per-instance state). The header is now skipped when appending to a non-empty file, including gzip-compressed CSV; a missing or empty target still gets a header.
- **Avro append corrupted the file (#354)** — `append: true` with the `avro` format wrote a second container header mid-file, making the whole file unreadable (`Invalid sync!`) and losing earlier runs' data. Appending to an existing container now reuses its header, sync marker and codec (`DataFileWriter.appendTo`); if the new records' schema differs from the file's, the write fails with a `DestinationException` and the file is left untouched.
- **Timestamp bounds ignored their UTC offset (#345)** — `timestamp[2024-01-01T05:00:00+05:00..…]` was read as `05:00Z` (the offset was parsed and silently dropped), shifting the generated range by the offset. Bounds with an offset (`Z`, `+05:00`, `-03:30`) now resolve to the correct instant; bounds without one are still UTC. Range validation compares the resolved instants, so a range whose offsets put min after max is now rejected.
- **Overflowing type bounds crashed with a stack trace (#346)** — `array[…, 1..99999999999]` and `ref[t.c, 1..<beyond Long.MAX_VALUE>]` threw a raw `NumberFormatException` instead of the documented `TypeParseException`, so config loading printed a stack trace instead of a field error. They now fail with a `TypeParseException` naming the bound, the limit and the type string.
- **Encryption key accepted `+` signs (#347)** — `AesGcmCrypto.hexToKey` decoded each byte with `Integer.parseUnsignedInt`, which accepts a leading `+`, so a malformed 64-character key such as `+1+1…` was silently decoded instead of rejected. Keys are now parsed with `HexFormat`, which accepts only `[0-9a-fA-F]`.
- **`inspect` dropped review comments for many field names (#349)** — inline review comments (e.g. unknown-type hints) were attached by matching field keys against `\w+`, so fields named like `postal-code`, `@type`, `a:b`, `città`, `123start` or `has space` (kept verbatim from OpenAPI / JSON Schema) silently lost their comment. Comments are now matched by field position, whatever the key spelling or YAML quoting.
- **Names with digits rejected in `object[...]` / `ref[...]` (#355)** — structure and field names in `object[...]`, `ref[...]` (all forms) and `ref[parent.…]` only accepted `[a-z_]+`, so `object[item2]`, `ref[orders.address_line1, 1..5]` or `ref[t2.c3, 1..count, unique]` failed with "Unsupported type syntax". `inspect` keeps digits when snake-casing (`Item2`, `addressLine1`, table `store_v1`), so it could emit structures that `execute` refused. All name positions now use `[a-z_][a-z0-9_]*`, as `unique` groups already did.
- **Protobuf `inspect` overwrote same-named messages (#350)** — structures were named after the message's short name, so `Order.Item` and `Invoice.Item` (or `v1.Item` and `v2.Item`) both became `item`: one structure silently overwrote the other and `object[item]` references were ambiguous. Colliding names are now qualified by their enclosing messages (`order_item`, `invoice_item`) and, if still ambiguous, by package (`shop_v1_item`); `object[...]` references use the same names, each rename is reported as a warning, and names that stay ambiguous fail with a clear error. Non-colliding messages keep their short names.
- **Avro files were not byte-reproducible (#358)** — the Avro container writer filled the 16-byte sync marker with random bytes, so two runs with the same seed produced files that decoded identically but differed byte-wise (breaking checksums and golden files). The marker is now derived from the schema (first 16 bytes of its SHA-256 parsing fingerprint), so the same seed yields byte-identical Avro files across runs and thread counts.
- **Invalid field range truncated existing output (#359)** — range constraints (`int[10..1]`, inverted `date`/`timestamp`/`char`/`decimal` ranges, including inside arrays and nested structures) were only checked when the first value was generated, after the destination had been opened — so an existing output file was already truncated (or a table already emptied by `truncate_before_insert`) when the run failed. `execute` now checks every reachable field's constraints before creating or opening the destination.
- **Protobuf: lists of objects were written as Java map syntax (#360)** — elements of `array[object[...]]` fields were encoded with `toString()`, producing unparseable strings like `{sku=A, q=1}`. Object and nested-list elements are now JSON-encoded, matching nested-map fields and the Avro format (#284).
- **Custom types named like a built-in were silently ignored (#361)** — built-in aliases resolve before types, so a `--faker-types` entry named e.g. `phone` (built-in alias of `phone_number`) loaded fine but was never used. Custom type and alias names that collide with a built-in type or alias are now rejected at load with a message listing them (see `config/README.md`); the registry is left unchanged.
- **CLI errors hid their cause (#362)** — the CLI printed only the outermost message, e.g. `Failed to load structure: bad` without the offending datatype, or `Failed to read job config file` without the unknown YAML key. Each distinct cause is now printed on a `caused by:` line.
- **`--count` / `--threads` below 1 (#363)** — `--count 0` exited 0 but still truncated an existing output file; `--threads 0` failed with the cryptic `1 > 0` (or was silently ignored on small jobs). Both options must now be ≥ 1: smaller values are a usage error (exit 2) reported before anything is opened.
- **OpenAPI/JSON Schema numeric bounds (#366)** — one-sided bounds past the default produced inverted, unusable ranges (`maximum: 0` → `int[1..0]`, `minItems: 20` → `array[…, 20..10]`); `exclusiveMinimum`/`exclusiveMaximum` were ignored; tiny decimal bounds were written as `1.0E-7`. The missing side now keeps the default span instead of inverting, exclusive bounds move the bound inward, and decimals use plain notation.
- **OpenAPI/JSON Schema type resolution (#367)** — `type: [T, "null"]` lost its type (flagged `char[1..50]`), `enum` on integers/numbers was ignored, and a bare-file `$ref: Address.yaml` produced `object[address.yaml]`. Nullable type arrays map as `T`, numeric enums map to `enum[...]`, and bare-file refs use the file's base name.
- **Schemas silently overwrote each other (#368)** — `LineItem` and `line_item` both became `line_item.yaml`, one silently lost. `inspect` now stops with an error naming every clashing group (OpenAPI `components.schemas` and JSON Schema definitions).
- **Generated CSV could not be loaded into the table it was made for (#374)** — CSV columns, JSON keys, the Avro schema and protobuf field numbers followed hash order instead of the structure's declaration order: for a structure inspected from `CREATE TABLE customers (id, first_name, …)` the CSV header came out `balance, birth_date, last_name, …`, so position-based loaders (`COPY … CSV HEADER` before PostgreSQL 15, MySQL `LOAD DATA`, SQL Server `BULK INSERT`) put values into the wrong columns. Every format now follows declaration order, including nested structures and fields declared between scalars.
- **DDL inspect mapping gaps (#377)** — `PRIMARY KEY ([id] ASC)` (SSMS's default scripting) lost `serial` because the sort direction stuck to the column name; SQL Server `DATETIME2`/`DATETIMEOFFSET` and `BIT` fell back to `char[1..50]`; Oracle `RAW(n)` aborted the whole script in strict mode; and default ranges overflowed narrow columns (`SMALLINT`, `TINYINT`, `DECIMAL(4,2)` got `int[1..999999]` / `decimal[0.0..9999.99]`). Key columns now ignore `ASC`/`DESC`, the types map to timestamp/boolean, `RAW(n)` parses as a flagged unknown type, and defaults are capped to the column's capacity (`SMALLINT` → `1..32767`, `TINYINT` → `1..127`, `DECIMAL(p,s)` → `0..10^(p-s) − 10^-s`).
- **Datafaker types crashed the job when a locale lacks their data (#379)** — e.g. a `suffix` field with `geolocation: italy` failed with `name.suffix resulted in null expression` (Datafaker has no Italian name suffixes). Such types now fall back to en-US data with the same seeded random, so output stays deterministic; a new test checks every built-in type against every supported geolocation.
- **`credit_card_type` generated card numbers (#380)** — it was wired to `finance().creditCard().split(" ")[0]`, but `creditCard()` returns a dashed number with no spaces, so fields of this type got values like `4367-8421-4888-0796`. It now uses Datafaker's `business().creditCardType()` (`visa`, `american_express`, …).
- **Job config accepted unusable `conf` and incomplete remote seed `auth` (#383)** — `conf:` with no value (or a scalar) passed validation and failed deep inside the destination; a remote seed `auth` without `type` was only rejected when the seed was resolved. Both now fail at parse time with a message naming the property (`conf: must be a mapping …`, `seed.auth.type: must not be null`).
- **Record definitions are loaded by their name, which must match the file (#385)** — `execute` read the job's `source` file, then loaded the root a second time as `<name>.yaml` from the record's own `name:` field: a mismatched `name` failed with a confusing "Failed to load structure", and a path-like one (`../x`) silently generated from a different file. The shipped `db_invoice.yaml` declared `name: invoice`, so its e2e database job had been generating `invoice.yaml`. `name` must now be a lowercase identifier equal to the file name, and the root is parsed once and reused instead of read twice.
- **Duplicate YAML keys and seedless embedded seeds were silently accepted (#385)** — a duplicated key in a job or record file kept the last value and dropped the first; an `embedded` seed without `value` became seed `0`. Both are now rejected with a message naming the key.

### Security
- **Patched guava and snappy-java forced over vulnerable transitives (#435)** — google-cloud-secretmanager pulled guava 33.6.0-jre (GHSA-xxph-c9ww-hj94, high) and kafka-clients 4.4.0 pulled snappy-java 1.1.10.7 (GHSA-q233-g92q-qxp6, GHSA-gwq9-9ffj-mvrv high; GHSA-xqrx-qh46-34m7 medium). Both reach the shipped `cli` runtime; they are now forced to patched versions (currently guava 33.8.0-jre, snappy-java 1.1.10.12).
- **netty forced to 4.1.138.Final to clear CVE-2026-89044** (superseded: netty has since been removed from every classpath, see Changed — #484, #487) — the 2026-10-11 Security Scan surfaced CVE-2026-89044 against all ~20 `io.netty:netty-*` 4.1.137 artifacts (pulled transitively via `awssdk:netty-nio-client`): HTTP request smuggling (CWE-444) from the final transfer coding in `Transfer-Encoding` not being validated; affects 4.1.133 → 4.1.137, fixed in 4.1.138.Final. CVSS 6.5 (below the 7.0 gate, so not a gate blocker) but a real flaw, so the netty force in `build.gradle.kts` is bumped 4.1.137 → 4.1.138, matching the httpclient5 / httpcore5-h2 real-fix pattern — not suppressed. CVE-2026-47874 (reactor-netty 1.2.18 HTTP/1.1 pipelining DoS, MEDIUM) appeared in the same report and is accepted below-gate: the OSS fix is in the 1.3.x line (`1.3.7`; the 1.2.x fix `1.2.19` is enterprise-only), benchmark-only transitive, not worth a minor-line jump for a sub-gate finding — re-assess if NVD re-scores it
- **Four CPE false-positive suppressions re-triaged and extended to 2027-01-08** — the 2026-10-11 Security Scan re-flagged all four entries (CVE-2026-33117, CVE-2022-3171, CVE-2023-36415, CVE-2024-7254) when their 2026-10-10 expiry passed — the policy's no-permanent-suppressions design working as intended, not a regression. NVD data was fresh (API key honored 10/10, `dependencyCheckUpdate` succeeded on the refreshed cache). Each was re-verified against upstream advisories and remains a CPE false positive with the genuinely vulnerable artifact absent from the tree: CVE-2026-33117's fix is in azure-security-keyvault-*keys* 4.10.6 (not pulled; we use keyvault-*secrets*); the protobuf CVEs' real `protobuf-java` is forced to 4.36.2 (flagged artifact is `dev.cel:protobuf` 0.13.0, a CPE collision); azure-identity 1.18.6 / msal4j 1.23.1 are past their ranges. All four `until` dates extended +90 days; full triage in the suppression file header and the README Security section
- **Compressed file output followed symlinks (#357)** — the refuse-to-write-through-a-symlink check ran on `<path>.<format>`, but with `compress: true` the destination then appended `.gz` and opened that path without any check, so a symlink at `<path>.<format>.gz` let a run overwrite an arbitrary file writable by the user with gzip data. `FileDestination` now checks the final path it opens (every format, with or without compression or append) and opens it with `NOFOLLOW_LINKS`, so a symlink planted between the check and the open is refused by the OS as well.

## [0.8.0] - 2026-09-28

### Highlights

- **Determinism restored in five places** — the same-seed, byte-identical guarantee
  was silently false on five paths, all fixed: database `TIMESTAMP` columns bound in
  the JVM's default zone (#80) and re-converted server-side by MySQL's session zone
  (#218); `timestamp[now-Nd..now]` bounds re-resolved against the wall clock on every
  record (#255); CBEFF `creation_date` writing `Instant.now()` (#281); and `FakerCache`
  serving a stale-seeded `Faker` instead of failing (#261). The first was caught by the
  new CI seeding use case, whose fingerprint differed between a local run and GitHub
  Actions. See the upgrade notes below for rows written by an earlier version.
- **`use-cases/` goes from one to five** — CI-pipeline seeding (#80), SaaS demo
  environments (#82), performance and load testing (#81) and dev-env bootstrapping (#79)
  join the ISO 20022 SEPA payments scenario (#83). The CI one runs in its own workflow
  against a PostgreSQL service container and asserts two consecutive seeds match each
  other and the committed fingerprint.
- **Failures that were silent are now loud** — Kafka `username`/`password` were read by
  nobody and are now synthesized into `sasl.jaas.config` with fail-fast validation (#292);
  Kafka async reported success while dropping failed records (#258); an unrecognized
  `geolocation` fell back to US English, and nine documented locale names never matched
  at all (#295); and the Security Scan stayed green while uploading no CVE report.
- **Correctness and hangs** — `decimal[min..max]` never emitted `max` (#260); `int` ranges
  wider than 2³¹ spun a core forever (#254); a dying writer thread deadlocked the whole
  run instead of failing (#282); Avro stringified object arrays (#284) and froze
  null-first fields to `STRING` (#285).
- **New capability** — `inspect` bootstraps structures from a standalone JSON Schema (#89);
  `bic` honours `geolocation` with the old behaviour kept as `random_bic` (#177, #208) and
  a new `locale_currency` type (#208); opt-in parallel gzip via `compress_mode: per_chunk`
  (#210); `GeneratorContext` entered once per worker rather than per record (#286); and a
  `./seedstream` launcher wrapper.
- **Security** — `httpclient5` forced to 5.6.4 (CVE-2026-71290, CVSS 9.1: TLS hostname
  verification silently disabled on the async transport), netty 4.1.137 (CVE-2026-62380),
  log4j 2.26.1; two dead CVE suppressions removed.

> ### ⚠️ Stored timestamps change if your JVM is not on UTC
>
> Database timestamp columns are now written in UTC instead of the JVM's default zone (see *Fixed*).
> Rows written by an earlier version on a non-UTC machine hold a wall-clock value shifted by that
> machine's offset; re-run the job to normalise them. Values written on a UTC machine are unchanged,
> as are `TIMESTAMP WITH TIME ZONE` columns.

> ### ⚠️ `decimal` output changes for a given seed
>
> `decimal[min..max]` fields now draw from a discrete uniform grid so the upper bound `max` is
> actually reachable (see *Changed*). This changes which value a given seed produces for **every**
> `decimal` field. If you depend on byte-identical output across versions — golden files, recorded
> fixtures, contract tests — regenerate them. Determinism *within* this version is unchanged: a
> given seed still yields byte-identical output on any thread count.

> ### ⚠️ MySQL `TIMESTAMP` columns re-normalise to UTC
>
> MySQL sessions are now pinned to `time_zone = '+00:00'` on every connection, so `TIMESTAMP`
> columns store the same instant regardless of the host's zone (see *Fixed*). A job that previously
> ran against MySQL on a non-UTC machine stored a `TIMESTAMP` value shifted by that machine's
> session-zone conversion; re-run the job to normalise it. `DATETIME` columns and other database
> engines are unaffected.

> ### ⚠️ `bic` output changes under `geolocation`, and unknown `geolocation` now errors
>
> `bic` is now locale-aware (see *Fixed*), so the same seed produces a **different BIC** for any
> structure that sets `geolocation` and uses `bic`; switch the field to `random_bic` to keep the old
> locale-independent value. Separately, a non-blank `geolocation` that is not a recognized name now
> **fails the job** with a `GeneratorException` instead of silently falling back to US English — a
> previously-silent typo or unsupported locale will now stop a run. An unset/blank `geolocation`
> still defaults to US English.

### Changed
- **`decimal` generator now reaches its inclusive `max` (#260)** — the old algorithm was
  `min + nextDouble() * (max - min)`, and `nextDouble()` returns `[0.0, 1.0)`, so `max` was
  approached but never emitted; at higher scale (e.g. `decimal[0.000000..100.000000]`) it was
  effectively unreachable, contradicting the documented inclusive-both-ends contract. The generator
  now draws a uniform integer `k` in `[0, steps]` where `steps = (max - min) * 10^scale`, then maps
  it to `min + k * 10^-scale` — so both `min` (k=0) and `max` (k=steps) are reachable and the
  distribution is uniform over the representable grid. **Breaking:** output differs from prior
  versions for the same seed on any `decimal` field. A pathological grid that overflows `long`
  (`(max-min)*10^scale > ~9.2e18`) falls back to the old continuous interpolation.
- **`GeneratorContext` is now entered once per worker instead of once per record (#286)** — the CLI
  record-generator previously opened and closed a fresh `GeneratorContext` on every record (a new
  `ArrayDeque` for the parent-record stack, `Long` boxing of the job count, and four `ThreadLocal`
  set + four remove calls), all on the hottest path. The engine gained a per-worker `workerInit`
  hook (mirroring the existing `workerCleanup`); the context is now entered once per worker and torn
  down once, wrapped in `try`/`finally` on both the single- and multi-threaded paths so a failed run
  never leaks the thread-local. Behaviour and determinism are unchanged — purely removes per-record
  overhead.
- **Dependency updates** — several batched Dependabot cycles merged since 0.7.0: #237 (#225–#236),
  #252 (#239–#250), #270 (#264–#268), #288 (#273–#279), #308, #329 (#308, #321–#328) and #340
  (#331–#339), plus individual CI-action and library bumps. Regression-tested together; no new CVEs
  introduced. Security-driven version *forces* (netty,
  httpclient5, log4j) are listed under **Security** below.

### Fixed
- **Kafka `username`/`password` were silently ignored (#292)** — the Kafka destination builder never
  read the documented `username`/`password` SASL keys, so a job relying on them authenticated with
  nothing and failed against a SASL broker; credentials had to be hand-written into a raw
  `sasl_jaas_config` block, where `${...}` placeholders are not interpolated either. SeedStream now
  synthesizes `sasl.jaas.config` from `username`/`password` for the configured `sasl_mechanism`
  (`PLAIN` / `SCRAM-SHA-256` / `SCRAM-SHA-512`, default `PLAIN`), with both values honouring
  `${VAR}` / `${SECRET:path}` substitution and JAAS-escaped. An explicit `sasl_jaas_config` still
  takes precedence (with a warning). Fail-fast validation: only one of `username`/`password` set, a
  missing `security_protocol`, or a non-user/password mechanism (GSSAPI/OAUTHBEARER) is rejected at
  startup rather than producing a broken producer.
- **`bic` did not honour `geolocation` (#177, #208)** — the `bic` type emitted a random-country BIC
  regardless of the structure's locale, inconsistent with the locale-aware name/address/`iban`. It
  now splices the resolved locale's ISO country into positions 5–6 (uppercased per ISO 9362), so
  `geolocation: italy` yields an `…IT…` BIC. The prior locale-independent behaviour is preserved
  under the new **`random_bic`** type. **Behavior change:** the same seed produces different BIC
  values than before for any structure that sets `geolocation` and uses `bic`.
- **Documented `geolocation` names silently produced US-English data (#295)** — `LocaleMapper` only
  normalized underscores to hyphens, so the documented underscore spellings `saudi_arabia`,
  `new_zealand` and `south_africa` never matched the space-separated switch keys, and `ireland`,
  `czech_republic`, `slovakia`, `uae`, `pakistan`, `nigeria` had no case at all — all fell through to
  a silent `Locale.US` fallback. The mapper now also normalizes spaces to hyphens (so underscore,
  space and hyphen spellings converge) and maps the previously-missing locales to their real
  Datafaker-backed locales. `kenya` and `bangladesh` are removed from the documented list because
  Datafaker 2.7.0 ships no locale for them. **Behavior change:** a non-blank `geolocation` that is
  not recognized now fails fast with a `GeneratorException` instead of silently generating US data —
  a typo or unsupported locale surfaces at generation time. An unset/blank `geolocation` still
  defaults to US English.
- **CBEFF `creation_date` broke the same-seed byte-identical guarantee (#281, follow-up #280)** — the
  CBEFF envelope wrote `Instant.now()` into `creation_date` on every record, so output was never
  reproducible across runs despite the documented determinism contract. It is now derived
  deterministically from an FNV-1a hash of the record payload, anchored in a fixed ~10-year window,
  so the same seed yields byte-identical output. The value is synthetic (not wall-clock); a
  seed-plumbed alternative that preserves meaningful timestamps is tracked in #280.
- **`truncate_before_insert` emitted unsupported SQL on MySQL/SQL Server instead of failing fast
  (#281)** — the destination always appended `CASCADE` (and, with `restart_identity`, `RESTART
  IDENTITY`), which are PostgreSQL/Oracle-only, so a run against MySQL or SQL Server failed mid-insert
  with a driver syntax error rather than at startup. `DatabaseDestination.open()` now rejects the
  option up front for dialects that do not support the emitted clauses, matching the documented
  PostgreSQL/Oracle scope.
- **Multi-threaded writer-thread death hung the whole run instead of failing fast (#282)** — if the
  writer's destination write threw (DB constraint, disk-full, sync Kafka failure), the writer thread
  died without recording the error, workers then blocked forever on the bounded `queue.put()`, and
  `awaitTermination(Long.MAX_VALUE)` never returned — the process hung. The writer now records its
  failure into the shared error reference, workers enqueue via a poll-timeout `offer` loop that
  watches it and aborts, and the main thread rethrows the original cause, matching the single-threaded
  fail-fast behaviour. Guarded by a new timeout-bounded regression test.
- **Database destination locked flat/nested mode from the first record's runtime shape (#283)** — mode
  was auto-detected from the first written record's values, so a structure with `array[object[...],
  0..N]` whose first record happened to emit an empty array locked the destination into flat mode and
  then threw `DestinationException "does not support arrays"` on the first later record that populated
  it. Nested-ness is now decided from the declared schema (`rawFieldTypes`) in `open()` when a schema
  is supplied; runtime detection remains only as the no-schema fallback.
- **Avro encoded arrays of objects with Java `toString()` instead of JSON (#284)** — `array[object[...]]`
  elements were written as `{qty=3, sku=ABC}` (Java map syntax, non-parseable), while top-level `Map`
  fields were correctly JSON-encoded. Object-array elements now go through the same JSON path as
  top-level maps.
- **Avro froze a null-first field to `STRING` for the whole run (#285)** — the schema was inferred once
  from the first record's runtime values, so a field that was `null` on record 0 became permanently
  typed `STRING` and every later `Integer`/`Long`/`Instant` for it was silently stringified. A
  first-record-null field now gets a widened nullable union with per-record branch resolution, so
  numeric/boolean values are no longer coerced. Caveat: date/timestamp logical-type precision is not
  recovered if the true type only appears after record 0 — fully fixing that needs declared types
  plumbed from the CLI into the serializer.
- **`IntegerGenerator` hung forever on `int` ranges wider than 2^31 (#254)** — the rejection-sampling
  fallback computed `limit = 2^31 - (2^31 % range)`, which is `0` for any range in `(2^31, 2^32]`, so
  the sampling loop never terminated. `int[-2000000000..2000000000]` and the full-width
  `int[-2147483648..2147483647]` spun a CPU core indefinitely. Replaced with a single
  `min + (int) nextLong(range)` draw that covers the full width uniformly.
- **`timestamp` `now`-relative ranges were not reproducible (#255)** — `now`/`now±Nd` were re-resolved
  against the moving wall clock on every record (no bounds cache), so a fixed seed drifted across
  records within a run and between runs. Bounds are now snapshotted once per field (matching the
  other primitive generators), freezing `now` at first touch.
- **`StructureRegistry` cache was a non-thread-safe `HashMap` read/written on worker threads (#256)** —
  `ObjectGenerator.generate()` calls `loadStructure()` from parallel workers; a concurrent first-load
  of the same nested `object[...]` could corrupt the map (lost entries, resize infinite loop).
  Switched to `ConcurrentHashMap`.
- **Kafka producer leaked if the shutdown `flush()` threw (#257)** — `close()` ran `flush()` then
  `producer.close()` in one `try` with no `finally`, so an unreachable broker at shutdown leaked the
  producer's I/O thread and sockets. `producer.close()` now runs in a `finally`.
- **Kafka async mode silently dropped failed records (#258)** — async send failures were only logged,
  and `recordCount` counted submissions not acknowledgements, so a run reported success while fewer
  than `N` records landed. Failures are now counted and surfaced as a `DestinationException` at
  `close()`.
- **Database/File destinations leaked resources after a partial `open()` (#259)** — `close()`
  early-returned on `!isOpen`, but `open()` allocated the DataSource / file streams before setting
  `isOpen`, so a failure part-way through `open()` was never cleaned up. `close()` now releases any
  partially-allocated resources.
- **`FakerCache` silently served a stale-seeded `Faker` instead of failing fast (#261)** — on a reused
  thread handed a different `Random` without `FakerCache.clear()`, it logged a warning and kept the
  first job's stale RNG, silently losing reproducibility. It now throws `IllegalStateException`.
- **Database timestamps were bound in the JVM's default time zone (#80)** — `setTimestamp()` was called without a `Calendar`, so the driver rendered each `Instant` in the local zone before writing it to a `TIMESTAMP` column. The same seed therefore produced different stored wall-clock values on different machines: an instant of `12:00:00Z` landed as `14:00:00` on a CEST developer box and `12:00:00` on a UTC CI runner, breaking the cross-machine reproducibility guarantee for any structure with a `timestamp` field. Timestamps are now bound as a `LocalDateTime` taken at `ZoneOffset.UTC` — a value with no offset, so the driver has nothing to convert and the stored wall clock depends only on the seed. `date` fields were never affected. Verified on PostgreSQL, MySQL, Oracle and SQL Server. Caught by the new CI seeding use case, whose fingerprint differed between a local run and GitHub Actions. Note that zone-aware column types still apply their own conversion: PostgreSQL `timestamptz` and Oracle `TIMESTAMP WITH TIME ZONE` preserve the instant; MySQL `TIMESTAMP` also converts server-side using the connection's session zone — see #218 below for that fix.
- **MySQL `TIMESTAMP` columns still drifted despite the client-side UTC binding fix (#218)** — MySQL's `TIMESTAMP` type converts on write using the connection's session `time_zone`, which defaults to `SYSTEM` (the MySQL server host's own OS time zone, not necessarily UTC), so the #80 fix was undone server-side: the same seed stored a different instant depending on how the target MySQL server was configured. `DatabaseDestination.open()` now pins the session zone to UTC on every MySQL connection via Hikari's `connectionInitSql` (`SET time_zone = '+00:00'`), so the server has nothing left to convert. Scoped to `jdbc:mysql:` URLs only — MariaDB and other engines are unaffected.

### Added
- **Opt-in table truncation via `truncate_before_insert` (#80)** — database destinations can empty each target table with `TRUNCATE TABLE ... CASCADE` before its first insert, so a fixed seed plus a clean table yields a deterministic dataset with no external teardown script. **DESTRUCTIVE** — default `false`, PostgreSQL/Oracle only.
- **`restart_identity` for database destinations (#80)** — new opt-in job key that turns the `truncate_before_insert` statement into `TRUNCATE TABLE ... RESTART IDENTITY CASCADE`, so identity/serial sequences restart at 1 on every reseed. Without it, plain TRUNCATE leaves sequences at their high-water mark and a reseeded linked dataset breaks: children referencing a parent pool with a static `ref[parent.id, 1..N]` range hit foreign-key violations on the second run. PostgreSQL only (`RESTART IDENTITY` is not valid Oracle syntax); requires `truncate_before_insert: true` and is rejected at startup without it. Default `false`.
- **CI pipeline seeding use case (#80)** — `use-cases/ci-pipeline-seeding/`: a runnable customers/orders/order_items fixture (schema, structures, jobs, `seed.sh`, `verify.sql`) that truncates and reseeds a disposable PostgreSQL database with a fixed seed, so integration tests see byte-for-byte identical rows and dense ids on every run. The new `use-case-ci-seeding.yml` workflow executes it against a PostgreSQL service container and asserts two consecutive seeds match each other and the committed fingerprint. Replaces the standalone `docs/CI-SEEDING.md` guide (now a pointer to the use case) and the `config/**/ci_*` sample files.
- **SaaS demo environments use case (#82)** — `use-cases/saas-demo-environments/`: a runnable CRM fixture (`users · accounts · contacts · deals · activities`, schema, structures, jobs, `seed.sh`) that truncates and reseeds a disposable PostgreSQL database with a fixed seed, so a prospect-facing demo tenant gets a convincing, fully linked pipeline with no customer PII, byte-for-byte identical on every reseed.
- **Performance and load-testing use case (#81)** — `use-cases/performance-load-testing/`: a runnable analytics-event fixture (schema, structure, Kafka + Postgres jobs, `loadtest.sh`) for load-testing *your own* Kafka/Postgres at high volume — mixed-cardinality data so indexes behave like production, timed run with a records/sec summary. Distinct from the internal `benchmarks/` module, which benchmarks SeedStream itself; the README cross-links `benchmarks/README.md` and `docs/PERFORMANCE.md` rather than duplicating them. No GitHub workflow or fingerprint file — perf runs are long and excluded from CI, matching the `dora-gdpr-sepa-payments`/`dev-env-bootstrapping` use cases
- **Opt-in parallel gzip via `compress_mode: per_chunk` (#210)** — file destinations now support an alternative compression strategy: each generation chunk is gzipped independently on workers and concatenated as a multi-member RFC 1952 gzip, removing compression from the writer-thread bottleneck. Decompressed output is byte-identical to `stream` mode (default), and member boundaries depend only on chunk size and record count, never thread count — so per-chunk `.gz` files are byte-identical across parallel runs for a given seed. Compressed `.gz` bytes differ between modes due to per-member dictionary boundaries; the uncompressed stream remains the hard determinism guarantee. Requires `compress: true` and an NDJSON-style format (JSON/NDJSON only; CSV/Avro unchanged). Gated on new `compress_mode` YAML key (`stream` = default, `per_chunk` = opt-in).
- **`./seedstream` launcher wrapper** — a convenience launcher script so the CLI can be invoked as `./seedstream <command>` instead of the full `./gradlew :cli:run --args="…"` form. Docs and samples updated to the wrapper form.
- **`inspect`: standalone JSON Schema input (#89)** — the `inspect` subcommand can now bootstrap structure YAML from a plain JSON Schema document, alongside the existing OpenAPI / SQL DDL / Protobuf inputs. `$ref` → `object[...]`, arrays of `$ref` → `array[object[...], min..max]`; constructs with no clean SeedStream equivalent are flagged with a `# review` comment rather than mis-mapped.
- **`locale_currency` semantic type (#208)** — emits the ISO 4217 currency for the resolved locale's country (e.g. `italy` → `EUR`, `usa` → `USD`), falling back to a random currency when the locale has no country/currency. Complements the existing locale-independent `currency` type.
- **Developer environment bootstrapping use case (#79, #216)** — `use-cases/dev-env-bootstrapping/`: a runnable fixture that seeds a local/disposable database with a fixed seed so a freshly-cloned developer environment comes up with realistic, referentially-consistent data on first run.

### Security
- **`dev.cel:protobuf` CPE false positive suppressed (CVE-2021-22569, CVE-2022-3171, CVE-2024-7254)** —
  the 2026-09-27 `main` Security Scan failed the CVSS ≥ 7.0 gate on `:benchmarks` against
  `dev.cel:protobuf` 0.13.0, a transitive Google CEL-Java artifact pulled through the gRPC/CEL chain.
  OWASP DC matches its 0.13.0 to `cpe:google:protobuf-java:0.13.0` (and `cpe:protobuf:protobuf`),
  inheriting protobuf-java's CVEs — but 0.13.0 is dev.cel's own version, not protobuf-java's. The real
  `com.google.protobuf:protobuf-java` in the tree resolves to 4.36.2, past the fix for all three
  (CVE-2024-7254 fixed in 4.27.5; CVE-2022-3171 / CVE-2021-22569 in the 3.16.1/3.19.2/3.20.0 line), so
  no vulnerable code path is present, and the artifact is benchmark-only and never shipped in the CLI.
  Suppressed with an expiry of 2026-10-10, matching the existing time-boxed entries (now four); NVD was
  fresh for the failing scan (keyed probe 10/10, populated DB). Scoped `^pkg:maven/dev\.cel/protobuf@.*$`
- **Two dead CVE suppressions removed** — the classic-`httpcore` entry (CVE-2026-54428 / CVE-2026-54399) and the netty entry (CVE-2026-56816) were matching nothing: zero occurrences across every module's report, on `main` and on the bump branch alike, while genuinely suppressed CVEs (CVE-2023-36415, CVE-2026-33117) still showed up under *Suppressed Vulnerabilities*. NVD has narrowed both CPE ranges since the entries were added, so neither CVE is flagged against this dependency set any more. Removed as dead weight, matching the 2026-07-07 precedent; three suppressions remain, all expiring 2026-10-10. The affected artifacts are still resolved (`httpcore` 4.4.16, netty 4.1.136.Final), so a re-broadened CPE fails the CVSS ≥ 7.0 gate and forces a fresh triage instead of passing unnoticed. The full triage reasoning for both is preserved in the suppression file's header comment
- **CVE reports were silently no longer uploaded after the OWASP plugin bump** — `dependency-check-gradle` changed the `DependencyCheckExtension` `outputDirectory` default from `reports` (12.2.2) to `dependency-check` (13.0.0), so reports were written to `build/dependency-check/` while the Security Scan globbed `**/build/reports/dependency-check-report.html`. `actions/upload-artifact` only *warns* when a glob matches nothing, so the job stayed green while producing no CVE audit artifact at all. `outputDirectory` is now pinned to `build/reports` so the path no longer depends on a plugin default, and the upload uses `if-no-files-found: error` so a missing security report fails the job instead of passing unnoticed. Note that `outputDirectory` became a `DirectoryProperty` in 13.0.0 and takes a `File` rather than a `String`
- **`httpclient5` forced to 5.6.4 to clear CVE-2026-71290 (CRITICAL) and CVE-2026-64607** — the 2026-08-23 scheduled Security Scan failed the CVSS ≥ 7.0 gate on `:benchmarks` against `httpclient5` 5.6.2. CVE-2026-71290 (CVSS 9.1) silently disables TLS hostname verification on the **async** transport — `HostnameVerificationPolicy#BUILTIN` has no effect, so a network attacker can impersonate a server with a valid certificate for a different domain; affects 5.4 → 5.6.3, fixed in 5.6.4. The same 5.6.4 also fixes the previously-accepted below-gate CVE-2026-64607 (MEDIUM 5.3, connection-pool leak on invalid `Content-Encoding`; affects 5.0-alpha1 → 5.6.2). `httpclient5` is pulled transitively via AWS SDK `apache5-client` (`:benchmarks`) and Azure Key Vault secrets (`:schema`); `build.gradle.kts` now forces 5.6.4 across all configurations, matching the `httpcore5-h2` / netty real-fix pattern — not suppressed
- **CVE-2026-56816 suppressed as a netty CPE false positive** (expiry 2026-10-29) — the 2026-07-31 scan failed the CVSS ≥ 7.0 gate on `:benchmarks` against all 19 `netty` 4.1.136.Final artifacts. The flaw is `Http3FrameCodec.decodeFrame` trusting the wire-specified `payLoadLength` for reserved HTTP/3 frame types (unbounded buffering → memory-exhaustion DoS); it ships only in `netty-codec-http3` on the 4.2.x line and is fixed in 4.2.16.Final. This project forces netty 4.1.136.Final — which holds the fix for CVE-2026-44891/55831/55833 — and the 4.1.x line has no HTTP/3 support, resolving zero `netty-codec-http3` artifacts on any configuration. NVD's CPE carries `versionEndExcluding 4.2.16` with no `versionStartIncluding`, so it over-matches the entire 4.1.x line, the same shape as the existing `httpcore` 4.4.16 entry. Moving to 4.2.x is not a remedy: it is a separate release line, not a patch for 4.1.x. Confirmed not a regression from the AWS SDK 2.49.3 bump — `main` and the Dependabot branch failed identically, on fresh NVD data
- **netty forced to 4.1.137.Final (#206/#207, then #253)** — all ~20 `io.netty:netty-*` artifacts (pulled transitively via `awssdk:netty-nio-client`) are pinned across every configuration. 4.1.135 was vulnerable to CVE-2026-44891 / CVE-2026-55831 / CVE-2026-55833 (fixed in 4.1.136); 4.1.136 was in turn vulnerable to **CVE-2026-62380** (netty-codec-socks SOCKS4/5 client-encoder null-byte/CRLF/credential injection, CVSS > 7.0), fixed in 4.1.137. AWS SDK 2.54.1 already requests 4.1.137, so the force now tracks that rather than downgrading it. `netty-tcnative*` and `netty-bom` follow their own versioning and are left alone. Also bumped log4j to 2.26.1 in the same window (#207).

### Documentation
- **Closed a batch of doc/code gaps found by a coverage audit (#290, #291, #293, #294, #296, #297, #298, #299, #300, #301, #302, #303, #304, #305, #306)** — no behavior change, docs only:
  - Corrected the env-var secret syntax throughout the README/config reference from the never-implemented `${ENV:NAME}` to the actual `${NAME}` (`${SECRET:path}` unchanged) (#290)
  - Fixed the `validate` subcommand docs (README + CHANGELOG 0.4.0): it validates a positional NDJSON file of biometric records (FMR/FAC, ISO/IEC 19794, exit 0/1/2), not a job YAML — the old `validate --job` example never worked (#291)
  - Documented Kafka `batch_size` as bytes/`16384` (Kafka `batch.size`), not records/100 (#293)
  - Corrected the remote-seed API contract to a bare-integer body, not a `{"seed":…}` JSON envelope (#294)
  - Corrected the Protobuf output description to base64-per-line (NDJSON), not length-prefixed binary (#296), and the CBEFF output filename to `.cbeff`, not `.cbeff.json` (#297)
  - Fixed quickstart/reproducibility output paths from the non-existent `cli/output/` to the shipped `build/run-output/` (#298)
  - Documented previously-undocumented job keys: DB `inject_parent_fk` (#299); Kafka `ssl_truststore_*`/`ssl_keystore_*` (#300); `max_retries`/`retry_delay_ms` on Kafka and DB (#301); CBEFF `cbeff_format_owner`/`cbeff_format_type` (#303)
  - Documented the `ref[parent.<field>]` parent-reference type (#302), the CSV formula-injection neutralization / CWE-1236 (#304), and the `structures_path` sibling-`jobs/` inference rule (#305)
  - Refreshed the Datafaker type counts (52 canonical + 33 aliases; Finance 13) in the config reference and `docs/DATAFAKER-COVERAGE.md`, and linked the coverage doc from the README documentation index (#306)

---

## [0.7.0] - 2026-07-14

> ### ⚠️ Generated data changes when you upgrade
>
> **`iban` now honours `geolocation`** (#173). Before 0.7.0 it emitted an IBAN from a **random country**, ignoring the structure's locale — so `geolocation: italy` could yield a non-SEPA `KM` or `AO` IBAN. It now derives the ISO country from the resolved locale (`italy` → `IT…`).
>
> **This means the same seed produces different IBANs than 0.6.2 did**, for any structure that sets `geolocation` and uses `iban`. If you rely on byte-identical output across versions — golden files, recorded fixtures, contract tests — regenerate them, or switch the field to the new **`random_iban`** type, which preserves the old locale-independent behaviour exactly.
>
> Determinism *within* a version is unchanged: a given seed still produces byte-identical output, on any thread count.

### Changed
- **Docker image contents are now opt-in** (#194). The build previously did `COPY . .` behind a blocklist `.dockerignore`, so the image was a function of whatever happened to be in the builder's working tree — a blocklist can only exclude the noise you thought of in advance. Both the build context and the image now declare what goes *in*: `.dockerignore` denies by default, and the Dockerfile copies each path by name. Verified by building with a deliberately polluted working tree (stray blobs, an `.env.local`, private notes, leftover output) and confirming a **byte-identical image digest**. Build context drops from **91 MB to 611 kB**, and the Gradle layer no longer rebuilds when a `.md` file changes
- **The image ships a curated config instead of the whole `config/` tree** (#194). It previously baked in all 87 files — including 23 benchmark-harness jobs (`e2e_*`, `perf_probe_*`) and our own build tooling (`spotbugs-exclude.xml`, `dependency-check-suppressions.xml`, `license-header.txt`). It now ships exactly the 9 jobs the documentation tells users to run, plus the 8 structures they resolve. `benchmarks/` (the JMH harness) is no longer copied into the build stage at all
- **NFR-1 (500 MB/s file write) is now recorded as *expected but unverified*, not as met** (#193). The full pipeline reaches **306 MB/s** on the reference machine (8 threads, 526-byte records, 1M records, 6-core 15 W Ryzen). The binding constraint is **CPU** — generation + Jackson serialization, both of which already run in parallel on the workers and already stream without an intermediate `String`. Neither the disk (2.3 GB/s buffered, 1.0–1.2 GB/s sustained, no SLC cliff) nor the single writer thread (~1.85M rec/s ≈ 930 MB/s at 526 B) binds first. Reaching 500 MB/s needs ~1.6× more CPU than this laptop has, so the target is predicted to be met at **~10–12 physical cores** — a falsifiable claim, with a one-command reproduction in `docs/PERFORMANCE.md` for anyone who can test it. Previous docs claimed "600–800 MB/s, exceeding the target"; that was a projection from an optimisation plan and was never measured
- **Full performance re-run (14 Jul 2026)** — every JMH and E2E benchmark re-measured against current `main`; all perf docs refreshed from the raw results, archived in `benchmarks/results-2026-07-14/`. End-to-end throughput is unchanged (~32–39K rec/s file, ~21–31K Kafka), but several published claims did not survive:
  - **Datafaker generators are 7–65× faster** than the recorded figures (name 23K → 863K ops/s, city 14K → 921K). Cause: the thread-local `FakerCache` (`cf3492d`, Mar 2026) landed *after* the last benchmark run. Primitives and serializers are unchanged over the same period, which is the control confirming this is real. The "Datafaker is ~1,000× slower than primitives" rule of thumb is retired
  - **`DateGenerator` is 9.1× faster** (2.4M → 22M ops/s) and now clears NFR-1. Cause: commit `137caba`, whose subject is about the *inspector* but which bundles a perf pass caching parsed min/max bounds per type — previously every `generate()` call re-ran `LocalDate.parse()` on the same two range strings. Integer/Char got the same caching but barely moved (1.1×/1.0×), because their parse was already cheap
  - **Thread scaling is real but structure-dependent, and the E2E harness was hiding it**: `run_e2e_test.sh` times the whole CLI process, so ~1.5–1.7s of fixed JVM + Datafaker-locale startup — about half the wall clock of a 100K-record run — swamps any generation speedup. On the engine's own clock at **1M records**, 8 threads vs 1 gives **3.6×** (nested invoice → file), **2.1×** (passport → file), **2.1×** (primitives, hitting the ~1.5M rec/s writer ceiling), **1.7×** (Kafka). Only generation and serialization are parallel; the writer thread is serial. DESIGN.md's "3.7× / 92% efficiency" therefore still roughly holds — but only for generation-heavy structures at 8 workers, and its ~30K rec/s single-threaded baseline is 4× stale (now 122K, post-`FakerCache`). Benchmark this engine with **1M+ records**: at 100–200K, JIT warmup distorts scaling downward
  - **Kafka scales worst (1.7× vs 3.6× for file) because compression runs on the writer thread**: `KafkaProducer.send()` compresses each record into its batch buffer *on the calling thread*, and that call is made from the single writer thread — so snappy compression is serialized onto one core while the workers idle. Measured (nested invoice → Kafka, engine-only, 1M records): `snappy` 46.0K→71.6K→76.7K rec/s at 1/4/8 threads (1.67×), vs `compression: none` 47.1K→**103.5K**→103.2K (**2.19×, and +45% at 4 threads**). `KafkaProducer` is thread-safe and SeedStream's global record ordering is meaningless for Kafka (null keys → round-robin partitioning), so letting workers `send()` directly should recover most of the gap — not yet done
  - **Protobuf serialization is the *slowest* format** (1.48M/569K/307K ops/s simple/complex/nested), ~2× slower than JSON — the docs previously carried estimates of "~2.5M (est.)". It still produces 50–70% smaller output; it just costs more CPU. Measured for the first time in this run
- **Dependency updates** — Jackson 2.22.0 → 2.22.1, Logback 1.5.37 → 1.5.38, PostgreSQL driver 42.7.12 → 42.7.13, JUnit 6.1.1 → 6.1.2, AWS SDK 2.47.1 → 2.47.5, GCP Secret Manager 2.93.0 → 2.94.0, SpotBugs plugin 6.5.8 → 6.5.9, and `actions/setup-java` re-pinned to the v5.5.0 SHA. Batched into a single change (#189, superseding #181–#188) and regression-tested together; no new CVEs and no suppression became unnecessary
- **SEPA use case: structured ISO 20022 references** (#175) — `msg_id`, `end_to_end_id` and `remittance_info` in `use-cases/dora-gdpr-sepa-payments` move from random `char[10..35]` / `lorem_sentence` placeholders to structured `regex:` types (`sepa_msg_id`, `sepa_e2e_id`, `sepa_remittance`) declared in the new `use-cases/dora-gdpr-sepa-payments/faker-types.yaml`. Run the demo with `--faker-types use-cases/dora-gdpr-sepa-payments/faker-types.yaml`. ISO 20022 leaves these identifier formats to the initiating party, so the patterns are one plausible issuer scheme, documented as such. `remittance_info` stays unstructured (`RmtInf/Ustrd`) invoice-style text — a checksum-valid ISO 11649 "RF" creditor reference needs a mod-97 generator, which a regex cannot compute (#191)

### Added
- **Worker-side chunk coalescing on the file write path** (#193) — workers fold a chunk of serialized payloads into a single `byte[]`, so the writer thread issues one `write()` per chunk instead of two per record. Gated on a new `DestinationAdapter.supportsWriteCoalescing()`; Kafka opts out and is byte-for-byte unchanged (one message per payload, no newline framing). Determinism is preserved — chunk boundaries already depend only on `chunkSize` and the global record index, never on thread count, and output is verified byte-identical across 1/4/8 threads.

  ⚠️ **Honest caveat:** the measured benefit is **+12.5% on the writer-thread ceiling (1.64M → 1.85M rec/s) with 44-byte records, and nothing measurable on realistic 526-byte records**, where the saved call overhead is offset by the cost of building the blob. It was kept because that ceiling is what many-core hardware hits *next* — i.e. it helps precisely on the machines we cannot test. That is a prediction, not a measurement on any workload we can run, and it is recorded as such rather than dressed up as a win
- **`use-cases/` directory — runnable, self-contained example scenarios** (#83). Each subdirectory is one persona: a README explaining the scenario and its business value, plus the structures and jobs to run it. The flagship is **`dora-gdpr-sepa-payments`** — an ISO 20022 SEPA Credit Transfer (`pain.001`) dataset for **DORA** resilience testing and **GDPR**-safe non-production data. Field names map to real ISO 20022 / EPC rulebook elements (`GrpHdr/MsgId`, `PmtId/EndToEndId`, `Amt/InstdAmt`, `Purp/Cd`, `RmtInf/Ustrd`, `pain.002` `TxSts`, …) rather than invented ones; it ships a file job (no infrastructure required) and a Postgres job for production-scale loads, and documents its own honest limits (no `pain.001` XML envelope, no cross-field correlation)
- **`support_ticket` example structure + job** — a second, simpler domain (nested `ticket_requester`) referenced by the README, so the docs' walk-through example is actually runnable
- **`random_iban` semantic type** (alias `random_locale_iban`) — emits an IBAN from a random country, preserving the previous locale-independent `iban` behavior for use cases such as foreign/cross-border destination accounts
- **`sepa_iban` semantic type** — emits an IBAN from a random SEPA-zone country (locale-independent). Used by the SEPA use case for the creditor (destination) account, where the counterparty can be any SEPA country while the debtor stays domestic
- **Regex-based `--faker-types` (#174)** — a `regex:`-prefixed value in a `--faker-types` YAML generates strings matching a regex (e.g. `iso_msg_id: "regex:[A-Z0-9]{10,35}"`), so structures can declare patterned fields (structured IDs, ISO references) without code. Backed by RgxGen (added as a direct dependency rather than via Datafaker's shaded copy); patterns compile once at load (invalid → fail fast) and generation is deterministic under the seed. Authoring quirks (`.` = any printable ASCII, unbounded quantifiers capped at 100) documented in `config/README.md`
- **Regex performance benchmarks** — `DatafakerRegexTypeBenchmark` (6 pattern shapes, plus Datafaker-`regexify`/Datafaker-type/primitive baselines) and `DatafakerRegexCompileBenchmark` (one-off pattern compile cost). New `benchmarks/run_regex_e2e.sh` drives a regex-heavy structure and a `char[]`-substituted control through the full pipeline, so the regex cost is expressed as a delta rather than an unanchored number. Result: regex types run at **1.2–5.1M ops/s** — *cheaper than a Datafaker name field* — and cost **~6% end-to-end** for a record with 4 of 10 fields regex
- **`-PjmhFidelity=high`** — opt-in JMH config (5 warmup / 10 iterations / 2 forks) for publishable error bars. The default config (2/3/1) is retained unchanged so historical comparisons stay valid, but it is noisy enough to report error margins larger than the value itself
- **`-PjmhSuite=regex`** suite filter, and a `Regex` grouping in `benchmarks/format_results.py` (which previously would have silently dropped any benchmark class whose name didn't match a hardcoded substring)
- **`-PjmhInclude=<regex>` and `-PjmhExclude=<regex>`** — working replacements for `-Pjmh.includes` / `-Pjmh.excludes`, which `me.champeau.jmh` 0.7.x **silently ignores**, so a "filtered" run quietly becomes a multi-hour run of the entire suite. `KAFKA-BENCHMARK-GUIDE.md` and `DATABASE-BENCHMARK-GUIDE.md` documented the broken flags in **17 separate commands**, including the "skip these benchmarks when the database isn't running" escape hatch — which did not skip anything. `-PjmhSuite` only selects named groups, so the new properties cover the method-level filtering those guides needed. Both verified to actually filter

### Removed
- **Four documents deleted** — each was actively misleading rather than merely dated:
  - `docs/BASELINE-ANALYSIS.md` — a March 8 snapshot whose entire analysis rested on pre-`FakerCache` numbers (it argued from "Datafaker address: 17.7K ops/s"; the measured figure is now 260K, **14.8× off**). It did not just age, it argued for conclusions since disproved
  - `.github/copilot-instructions.md` — an unmaintained March fork of the maintainer's `CLAUDE.md`, still naming a `DataTypeGenerator` interface that does not exist. Contributors should follow the project's docs, not a stale copy of one maintainer's assistant config
  - `docs/PERFORMANCE-STATUS.md` — a *third* performance document alongside `PERFORMANCE.md` and `BENCHMARK-RESULTS.md`. The redundancy was not theoretical: it had already contradicted `BENCHMARK-RESULTS.md` on Datafaker throughput, and the same NFR-1 correction had to be hand-applied to all three. Its unique content (**Lessons Learned**) moved into `docs/PERFORMANCE.md`
  - `docs/INSPECT-NESTING-PLAN.md` — named a plan, but its own header said "✅ implemented" and it was referenced from **4 Java source files, the README and the spec**, which deferred to it for "the full algorithm and edge-case table". The FK-inversion algorithm and edge-case table were folded into `docs/INSPECT-V1-SPEC.md` §9 *before* deletion; all 7 references now point there

### Fixed
- **Two long-standing dangling links**, found by sweeping every relative link in all 31 markdown files: `SECURITY.md` pointed at `../README.md` (outside the repository root), and `docs/E2E-TEST-RESULTS.md` linked `e2e_results.csv` in its own directory when the file lives in `benchmarks/`
- **NFR-1's 500 MB/s file-write target was reported as met when it never was** — `docs/PERFORMANCE.md` and `docs/DESIGN.md` (Issue #5) both claimed "600–800 MB/s, exceeding the 500 MB/s target". That figure was a *projection* from an optimization plan, never a measurement. See the NFR-1 entry under **Changed** for what the target actually costs and why it is now recorded as *expected but unverified*
- **`docs/DESIGN.md` was stale or silent on several points** — its performance section reported ~30K rec/s single-threaded (pre-`FakerCache`; now 122K) and 3.7× scaling; it named a `DataTypeGenerator` interface that does not exist (it is `DataGenerator`); and it documented **nothing** about custom `--faker-types` or `regex:` types. All corrected, and a new "Custom & Regex Types" section added covering the RgxGen design, its cost, and its authoring constraints
- **Benchmark docs: `-Pjmh.includes` / `-Pjmh.excludes` documented as working when they are not** — `me.champeau.jmh` 0.7.3 silently ignores both, so a "filtered" run quietly becomes a full multi-hour run. They were documented as the way to select or skip benchmarks in `benchmarks/README.md`, `docs/PERFORMANCE.md` and `DatabaseBenchmark`'s javadoc. All now point at `-PjmhSuite`, which is applied inside `build.gradle.kts` and does take effect
- **`docs/PERFORMANCE.md` "Running Benchmarks" section was stale** — it documented a `--args='.*Benchmark'` invocation form and a `benchmarks/src/main/java/.../BenchmarkConfig.java` file, neither of which exists
- **`docs/PERFORMANCE-STATUS.md` contradicted `docs/BENCHMARK-RESULTS.md`** on Datafaker throughput (name 47K vs 23K, email 34K vs 24K). Both were stale. Reconciled against the July 2026 re-run — and `PERFORMANCE-STATUS.md` has since been **removed**: a third performance document was a standing invitation to exactly this kind of contradiction. Its unique content (Lessons Learned) now lives in `docs/PERFORMANCE.md`
- **`iban` now honours geolocation** (#173) — the `iban` type emitted IBANs from a random country regardless of `geolocation` (e.g. non-SEPA `KM`/`AO` IBANs under `geolocation: italy`), inconsistent with the locale-aware name/address/BIC. It now derives the ISO country from the resolved locale and uses Datafaker's country-scoped `finance().iban(country)` when supported (so `italy` → `IT…`), falling back to a random-country IBAN when the locale has no country or Datafaker has no format for it. Deterministic as before

### Security
- **httpcore5-h2 5.4 → 5.4.3** — the Azure Key Vault seed chain (`azure-identity` → `msal4j`) pulled `httpcore5` 5.4.3 but left its `httpcore5-h2` sibling at 5.4, vulnerable to **CVE-2026-54428** (HPackDecoder unbounded header list) and **CVE-2026-54399** (unbounded HTTP header length). Both are fixed in 5.4.3; a `resolutionStrategy.force` now aligns `httpcore5-h2` with the patched core artifact across all configurations
- **Four CPE false positives suppressed** (expiry 2026-10-10) after the 2026-07-12 scan re-flagged the Azure chain — CVE-2026-33117 (flaw is in keyvault-*keys* local crypto; this project uses keyvault-*secrets*), CVE-2026-54428/CVE-2026-54399 against classic `httpcore` 4.4.16 (HTTP/2 issue, 4.x has no HTTP/2), and CVE-2023-36415/CVE-2024-35255 (over-broad Azure/msal4j CPE match, confirmed in the 2026-07-07 review). README security section updated to match
- **jackson-databind forced to the catalog version on all configurations** (now 2.22.1) — `:destinations` compileClasspath resolved 2.20.0 via a transitive constraint while runtime correctly overrode it, and fresh NVD data flags 2.20.0 with **CVE-2026-54512** / **CVE-2026-54513** (CVSS > 7) + CVE-2026-54514. Same `resolutionStrategy.force` pattern as commons-lang3, so OWASP Dependency-Check never sees 2.20.0 on any configuration
- **CI: NVD cache key rotates per run** — the cache key was derived from `build.gradle.kts` hashes, so the NVD snapshot was frozen until a build file changed while every run re-downloaded (and discarded) an ever-growing delta — eventually exceeding the 20-minute update cap. The key now uses `github.run_id` so every run persists its sync progress. Also added a pre-flight probe that fails fast with a clear message when the NVD API key is invalid/deactivated instead of masquerading as an outage

---

## [0.6.2] - 2026-07-08

**Release**: Security-hardening and maintenance release. A whole-codebase security review produced 14 findings, all fixed: JDBC-URL credential redaction in logs, fail-closed Schema Registry auth, HTTPS-awareness warnings for credentialed endpoints, Vault secret-path encoding, owner-only enforcement on encryption key files, file output-path guardrails, response-body truncation in exceptions, scoped debug logging, and SHA-pinned CI Actions. Plus dependency bumps and removal of all now-unnecessary OWASP Dependency-Check suppressions (the current dependency set scans clean). No new features; no breaking changes.

### Fixed
- **`schema_registry_token` secret substitution** (#163) — the Confluent Schema Registry token in job YAML now resolves `${SECRET:...}` / `${ENV_VAR}` references through `ConfigSubstitutor`, like every other credential field (`config/README.md` already documented this; the code now matches), so it no longer has to be committed in plaintext
- **BIC/SWIFT uppercase normalization** — `bic` (and its `swift` alias) always emits an ISO 9362-conformant uppercase code. Datafaker 2.6.0 had changed `Finance.bic()` to interpolate the ISO 3166-1 alpha-2 country code (positions 5–6) from locale data, where it is stored lowercase, producing non-conformant BICs such as `UFMNmzAVSDD`. We reported the defect upstream and **Datafaker 2.7.0 — bundled in this release — fixes it at the source**, so `bic()` now returns an uppercase code directly. `DatafakerRegistry.conformantBic()` is retained as a defensive, idempotent `toUpperCase(Locale.ROOT)` guard (correct per ISO 9362 regardless of the Datafaker version)
- **Kafka SSL without a password** (#160) — a `ssl.truststore.location` / `ssl.keystore.location` configured without the corresponding password no longer throws a bare `NullPointerException` (from `Properties.put(key, null)`); the password entry is simply omitted, so PEM truststores and unencrypted stores connect

### Security

*Whole-codebase security review (findings T01–T14, all fixed):*

- **JDBC URL credential redaction** (#162, CWE-532) — `DatabaseDestination` connection failures previously logged the raw `jdbc_url` — which can carry a resolved secret as URI userinfo or a `password=` query param — in retry WARN lines and the final exception. Credentials are now masked via a shared `JdbcUrlRedactor` before any logging
- **HTTP response bodies truncated in exceptions** (#170, CWE-209) — remote-seed and Schema Registry error paths capped server response bodies at 200 chars instead of embedding the full body in exception messages that reach logs
- **Credentials excluded from `AuthConfig` toString** (#159, CWE-532) — the remote-seed `AuthConfig` (`@Value`) no longer exposes `token`, `password`, or the api-key `value` through its generated `toString()`
- **Encryption key files require owner-only permissions** (#164) — AES-256 key files loaded via `secrets.key_file` or `encrypt --key-file` are now permission-checked (fail fast on group/other-readable, `chmod 600`), matching the existing seed-file guard, and go through `PathValidator`
- **Schema Registry auth fails closed** (#158) — an unknown `schema_registry_auth` value or a missing token now throws instead of silently sending the request unauthenticated
- **TLS-awareness for credentialed endpoints** (#171, CWE-319) — new `UrlValidator.validate(url, context, httpsOnly)` overload and `isHttps` helper; remote-seed, Vault, and Schema Registry clients now emit a WARN (never logging the credential) when auth material is sent over plain `http`. Plain `http` without credentials stays allowed for internal deployments
- **Vault secret path encoding** (#161, CWE-88) — each slash-separated segment of a Vault secret path is URL-encoded before building the request URI, so a config-derived path containing `?`, `#`, or `..` cannot retarget the API call; blank / leading-slash / whitespace paths are rejected
- **Output path guardrails** (#167) — the file destination refuses symlink targets and non-regular files and WARN-logs before truncating an existing file (write paths were previously unvalidated while read paths were not)
- **`--debug` scoped to application loggers** (#165) — verbose/debug modes now elevate only `com.datagenerator`, keeping the ROOT logger at INFO so third-party libraries (HikariCP, Kafka client, cloud SDKs) don't dump connection/config detail at TRACE
- **GitHub Actions pinned to commit SHAs** (#168) — all `actions/*` workflow references are pinned to full commit SHAs (with `# vX` comments; Dependabot-compatible); `docker/*` actions were already SHA-pinned
- **Honest advisory-check docs in `FilePermissionValidator`** (#169) — dropped a no-op `FileChannel` open and corrected javadoc that overclaimed TOCTOU elimination; the permission check is documented as best-effort advisory (behavior unchanged)
- **Expired CVE suppressions removed** (#166) — all OWASP Dependency-Check suppressions expired 2026-07-05; the 2026-07-07 scan reported zero findings against the current dependency set (`azure-identity 1.18.4`, `netty 4.1.135`), so every suppression was dropped and the README security section refreshed to a no-open-CVE status
- **kafka-clients 4.3.0 → 4.3.1** — ships the fix for **CVE-2026-41115**; the OWASP Dependency-Check suppression for that CVE has been removed so the scanner re-verifies the patched version

### Changed
- **Datafaker 2.5.4 → 2.7.0** — picks up new providers and locale fixes; see the BIC normalization above for the one behavioral regression handled on our side
- **Dependency bumps** — logback-classic 1.5.34 → 1.5.37, hibernate-validator 9.1.0 → 9.1.2, junit-bom 6.1.0 → 6.1.1, aws secretsmanager 2.46.15 → 2.46.21, postgresql 42.7.11 → 42.7.12, azure-security-keyvault-secrets 4.11.0 → 4.11.1, spotless 8.7.0 → 8.8.0, Gradle wrapper 9.6.0 → 9.6.1, plus CI action bumps (docker/login-action → 4.4.0, docker/build-push-action → 7.3.0, docker/setup-qemu-action → 4.2.0, docker/setup-buildx-action → 4.2.0, docker/metadata-action → 6.2.0, actions/cache v6, action-gh-release digest)

---

## [0.6.1] - 2026-06-21

**Release**: Avro + Confluent Schema Registry formats, AES-256-GCM secret encryption with cloud backends (Vault / AWS / Azure), `inspect` subcommand (OpenAPI / DDL / Protobuf → structure YAML) with multi-dialect SQL support, parent-reference FK propagation (`ref[parent.field]`), a determinism fix making output byte-for-byte identical across thread counts, and friendlier CLI error reporting.

> First published cut of these changes. It supersedes the unreleased 0.6.0, whose release build failed before any artifact was published.

### Added

#### Inspector
- **`inspect` subcommand** — reads an OpenAPI 3.x spec (`.yaml` / `.json`) or a SQL DDL file (`.sql`) and emits one ready-to-use SeedStream structure YAML per schema object / `CREATE TABLE`
- **Protobuf input** — `inspect` now also accepts a compiled Protobuf **FileDescriptorSet** (`.desc` / `.binpb` / `.protoset`, from `protoc --descriptor_set_out` or `buf build -o`): one structure per message, nested messages → `object[...]`, `repeated` → `array[...]`, `enum` → `enum[...]`, `google.protobuf.Timestamp` → `timestamp[...]`. Protobuf carries no value bounds so scalars use default ranges; `bytes`, `map<k,v>`, dynamic well-known types (`Any`/`Struct`/…) and `oneof` members are flagged for review. (`.proto` source is not parsed — pre-compile to a descriptor set.)
- **Reason taxonomy** (`DECLARED`, `DEFAULT_RANGE`, `NAME_HINT`, `UNKNOWN_TYPE`) — every field mapping is tagged with why its type was chosen; only the two *guesses* (`NAME_HINT`, `UNKNOWN_TYPE`) receive an inline `# …` review comment on the `datatype:` line, keeping schemas with declared types noise-free
- **`--faker-types <file>`** flag — registers extra Datafaker providers before inspection so domain-specific column names (e.g. `beer_style`) resolve to custom semantic types rather than a plain `char` fallback
- **FK-inversion nesting** (`--nest[=auto|all|none]`, `--nest-default-count <min..max>`) — DDL inspector can invert `1:n`/`1:1` foreign keys into nested `array[object[child], min..max]` / `object[child]` fields on the parent instead of flat `ref[]`; cycles (incl. self-references), composite FKs and M:N junctions stay flat with a warning (`auto`) or hard-error on cycles (`all`); a `UNIQUE`/PK FK nests as `object[child]`. New `NestingPlanner`, `Pluralizer`, `NestingOptions`. OpenAPI already nests natively so the flag is ignored there. See [docs/INSPECT-V1-SPEC.md](docs/INSPECT-V1-SPEC.md) §9
- **DDL multi-word / vendor-type folding** — type names are folded through a synonym table so `CHARACTER VARYING`, `DOUBLE PRECISION`, `TIMESTAMP WITH[OUT] TIME ZONE`, `SERIAL`/`BIGSERIAL`, `INT2/4/8`, `VARCHAR2`, `LONGTEXT`, native `UUID`, etc. map to the right SeedStream type instead of the `char[1..50]` unknown fallback
- **DDL dialect handling** — new `DdlPreprocessor` and `SqlStatementSplitter` normalize dialect-specific syntax and reliably split multi-statement scripts before parsing, so `CREATE TABLE` files from Postgres, MySQL, Oracle, and SQL Server are inspected consistently
- **`CustomProviderSmokeTest`** — end-to-end test: loads non-default providers (`Beer`, `Pokemon`), inspects a DDL, asserts emitted types and exact comment placement
- Output safety: existing files skipped unless `--force`; CLI summary reports files written, skipped, and fields flagged for review

#### Formats
- **Avro serializer** (`avro`) — OCF container format with dynamic schema generation from job structure; no external dependencies
- **Avro + Confluent Schema Registry** (`avro-registry`) — Confluent wire format (magic byte + schema ID + Avro binary); registers schema on first write, caches ID in memory; supports `bearer` and `basic` auth
- **Jackson streaming JSON** — replaced tree-model serialization with `JsonGenerator` streaming API; suppresses redundant flush on `ByteArrayOutputStream` paths; ~15% throughput improvement for file/Kafka destinations

#### Secret Management
- **`${SECRET:enc:AES256GCM:<ciphertext>}`** — inline AES-256-GCM encrypted secrets in job YAML; key loaded from env var (`SEEDSTREAM_ENCRYPTION_KEY`) or key file (`--key-file`)
- **`encrypt` CLI command** — `echo -n "my-password" | seedstream encrypt` (or interactive prompt) produces a ciphertext token ready to paste into YAML; supports `--key-env` and `--key-file` flags; plaintext-as-arg form still accepted but discouraged (visible in shell history)
- **HashiCorp Vault backend** (`type: vault`) — KV v1/v2 auto-detection; field extraction via `#fieldname` suffix; bearer auth
- **AWS Secrets Manager backend** (`type: aws`) — resolves `SecretString` and `SecretBinary`; region-configurable; uses default AWS credential chain
- **Azure Key Vault backend** (`type: azure`) — resolves secrets by name/version; uses `DefaultAzureCredential`
- **Encrypted file backend** (`type: encrypted-file`) — decrypts an AES-256-GCM ciphertext file at startup; suitable for CI secrets stored in repo
- **`ConfigSubstitutor`** — resolves all `${SECRET:*}` and `${ENV:*}` placeholders in job YAML before job execution

#### Reliability
- **`RetryPolicy`** — exponential-backoff retry for destination operations (`open`, `write`, `flush`); configurable `maxAttempts` and `initialDelayMs`; Kafka and database destinations use it by default

#### Type System
- **`ref[parent.field]`** — new type syntax that copies a scalar field from the immediately enclosing parent record into a nested structure field at generation time; guarantees referential integrity without a separate generation pass or post-processing step
- **`ParentReferenceType`** — sealed `DataType` implementation for the parent-ref syntax; added to `DataType` permits clause
- **`ParentReferenceGenerator`** — stateless `DataGenerator` registered in `DataGeneratorFactory`; reads the target field from `GeneratorContext`'s parent-record stack; throws `GeneratorException` if the stack is empty or the field has not yet been generated

#### Generation Engine
- **`GeneratorContext.PARENT_RECORD_STACK`** — `ThreadLocal<Deque<Map<String,Object>>>` that tracks partial parent records during nested generation; exposes `pushParentRecord`, `popParentRecord`, `peekParentRecord`; initialized in `enter()` and cleared in `close()`

#### Database Destination
- **`NestedRecordDecomposer.injectParentFk` flag** — when `false`, suppresses automatic `{tableName}_id` FK injection into child records; use when child structures already populate the FK via `ref[parent.field]`
- **`DatabaseDestinationConfig.injectParentFk`** — boolean builder field (default `true`) that wires the decomposer flag through job configuration; set to `false` alongside `ref[parent.id]` to avoid a redundant second FK column

#### Testing
- **`EncryptCommandTest`**, **`ExecuteCommandTest`** — CLI-level unit tests via picocli `CommandLine` test harness; covers encrypt/decrypt round-trip, key errors, format dispatch, destination wiring
- **`ParentReferenceGeneratorTest`** (new, 7 tests) — supports(), integer/string field values, innermost-stack reads, empty-stack error, missing-field error, no-context error
- **`TypeParserTest`** — 2 new cases: `ref[parent.id]` and `ref[parent.author_id]` parse to `ParentReferenceType` with correct `targetField` and `describe()`
- **`GeneratorContextTest`** — 4 new cases: peek null on empty stack, peek pushed record, nested push/pop depth, stack cleared on context close
- **`ObjectGeneratorTest`** — new case: scalar `id` available to `ref[parent.id]` in a `1..1` nested array regardless of field iteration order
- **`NestedRecordDecomposerTest`** — 3 new cases: `injectParentFk=false` omits `lib_authors_id` column, produces no parent context for grandchildren, default constructor still injects
- **`GenerationEngineTest`** — new case: `workerCleanup` `Runnable` is invoked in the single-threaded path
- **`LibraryForeignKeyIT`** — full rewrite: 2-table schema (`lib_authors` + `books`), single `generate()` call with `injectParentFk=false`; 3 tests: row counts, orphan check (every `books.author_id` references an actual `lib_authors.id`), seed determinism
- **Multi-database destination ITs** — `DatabaseDestinationIT` refactored into an `AbstractDatabaseDestinationIT` base with per-engine subclasses (`...PostgresIT`, `...MySqlIT`, `...OracleIT`, `...SqlServerIT`) running against real Testcontainers; Oracle and SQL Server tagged `@slow` (run via `slowTest`). Adds Testcontainers + JDBC driver dependencies for MySQL, Oracle, and SQL Server

#### Performance & Generation Engine
- **Worker-side parallel serialization** — the engine gained an optional serialized pipeline (`RecordSerializer` + `SerializedWriter`): when a destination supports it, each worker serializes its record to bytes in parallel and the single writer thread performs ordered I/O only, moving the heaviest CPU stage off the lone writer. Enabled for byte-independent paths (file JSON, all Kafka); Avro OCF and CSV stay on the writer thread (ordered container / header dependency). New `DestinationAdapter.supportsSerializedWrite()` / `writeSerialized(byte[])` default methods; `FileDestination` and `KafkaDestination` implement them.
- **`FieldRecord` flyweight record** — replaced the per-record `LinkedHashMap` built by `ObjectGenerator` with a flyweight backed by an interned `RecordSchema` (field-name array + index, built once per structure) and a per-record `Object[]`. Eliminates the per-record hash table, the N `Node` allocations, and the repeated field-name strings — the dominant short-lived allocation at scale. It is a full `Map<String,Object>` (schema-ordered `entrySet`), so all serializers, destinations, and `ref[parent.*]` resolution are unchanged; serialization field order is byte-for-byte identical to the old map.
- **Queue chunk-batching** — workers now accumulate records into chunks (default 256) before the bounded-queue hand-off instead of one `put`/`take` per record, amortizing the queue lock + signal cost by ~chunkSize. `queueCapacity` stays record-denominated; chunk-queue capacity is derived.

### Changed
- **DDL inspector internals refactored for clarity** — `SqlStatementSplitter` is now a state machine of single-purpose `consume*` handlers instead of one large character loop, and `DdlPreprocessor`'s bracket dequoting and trailing-option truncation are split into focused helpers. Shared low-level scan primitives (comment/quote skipping) moved to a new package-private `SqlScan` utility used by both. The splitter and preprocessor unit-test suites were expanded (multi-line quotes/identifiers, escaped brackets, dollar-quote edge cases, schema-prefix and directive stripping) to lock the behaviour in. No behavioural change — same parsing, same output.
- **`utils/` → `scripts/`** — the shell-script directory was a sibling of the Gradle modules but absent from `settings.gradle.kts`; renamed so it stops masquerading as a module.
- **Scratch output consolidated to `build/run-output/`** — file-destination job configs, profiling scripts, and the e2e benchmark runner now write under a single `build/`-ignored dir (auto-cleaned by `gradle clean`) instead of four scattered `output/` locations.
- **Architecture docs reconciled** — `DESIGN.md` and the `GenerationEngine` javadoc now state that serialization runs on the writer thread (ordered/stateful destinations), and document the chunk-batching and worker-serialize pipeline. The previous diagram implied parallel serialization that did not exist.
- **E2E file benchmark jobs unified on the flat `passport` structure** across json/csv/protobuf (apples-to-apples; was a mix of invoice symlinks with csv missing). Invoice file jobs retained but unreferenced by the matrix.
- **`ObjectGenerator`** — rewrote field-generation loop as two passes: Pass 1 generates all non-nested (scalar/enum/parent-ref) fields first; Pass 2 generates nested fields (`ArrayType`, `ObjectType`) with the accumulated scalar result pushed onto the parent-record stack. Fixes a subtle ordering dependency: `id` is guaranteed to be present in the partial record when any child `ref[parent.id]` generator runs, regardless of `HashMap` iteration order.
- `KafkaDestination`, `DatabaseDestination`, `FileDestination` constructors renamed parameters to avoid CheckStyle HiddenField violations
- Switch expressions across codebase updated with `case null` branches (Codacy/PMD compliance)
- `ExecuteCommand.createSerializer()` and `createDestination()` guard against `null` format/type before `toLowerCase()` (NPE-safe)
- **Friendlier CLI errors** — a shared picocli `IExecutionExceptionHandler` (`DataGeneratorCli.friendlyExceptionHandler()`) prints a clear message to stderr and returns a non-zero exit code instead of dumping a raw stack trace; e.g. a missing `--job` file now reports the path plainly. The handler is wired into `main()` and exercised by the same instance in tests

### Fixed
- **Determinism across thread counts (byte-for-byte)** — output is now identical for the same seed regardless of worker-thread count (and therefore across machines with different core counts), matching the documented guarantee. Previously the engine seeded **per worker** (each worker drew sequentially from its own seed) and the writer emitted chunks in **arrival** order, so changing the thread count changed the generated data *and* parallel runs shuffled record order — only `--threads 1` was reproducible. Fixed by (a) seeding each record from its **global index** (`RandomProvider.deriveRecordSeed(long)`), making values partition-independent, and (b) giving each worker its own bounded queue and having the single writer **merge in global chunk order**, making byte order deterministic. Generators are unchanged (still take a `Random`). Costs ~2–3% throughput at high thread counts (per-record reseed); single-threaded is unaffected. Locked by `GenerationEngineTest.shouldProduceIdenticalOrderedOutputRegardlessOfThreadCount`.
- **`GenerationEngine` progress log** — the throughput line used SLF4J with printf specifiers (`"Progress: {} / {} ({:.1f}%) - {:.0f} records/sec"`); SLF4J only honors `{}`, so percent and records/sec rendered as the literal `{:.1f}`/`{:.0f}` text and the argument count was wrong. Now pre-formats the numbers with `String.format`, so progress renders correctly (e.g. `100.0% - 28935 records/sec`).
- **`GenerationEngine.generateSingleThreaded()`** — `workerCleanup.run()` was never called in the single-threaded path (taken when `count < singleThreadedThreshold`, default 1000). Caused `FakerCache` to retain stale `Random` references between consecutive `generate()` calls with the same seed, producing non-deterministic output on the second run.
- **`FakerCache.getOrCreate()`** — suppressed PMD `CompareObjectsWithEquals` false positive (Codacy); `Random` does not override `equals()` so identity comparison (`!=`) is correct and intentional.
- `ExecuteCommand.createDestination()` switch default referenced wrong variable (`type` instead of `normalizedType`) — compilation error after Codacy renames; fixed

### Security
- **OWASP review of the schema/secrets surface** — hardened the configuration and secret-resolution paths:
  - **SQL injection** — `DatabaseDestination` validates table/column identifiers against a strict allowlist before building INSERT SQL.
  - **SSRF** — new `core/security/UrlValidator` enforces http/https + non-empty host on all outbound URLs (remote seed API, Schema Registry, Vault, and now Azure Key Vault `vault_uri`).
  - **Path traversal** — new `core/security/PathValidator` canonicalizes file paths (`toRealPath`) with optional base-dir containment, applied to seed files and the encryption-key file.
  - **Secret handling** — remote-seed auth fields are resolved through the secret substitutor before use; the `encrypt` CLI reads plaintext via console/stdin instead of a shell argument; the `System.getProperty` fallback for env/secret lookups was removed.
  - **TOCTOU** — `FilePermissionValidator` reads permissions from an already-open `FileChannel` instead of an `exists()` check-then-act.
  - **Config strictness** — YAML parsing now rejects unknown properties (`FAIL_ON_UNKNOWN_PROPERTIES`) so mistyped/smuggled keys fail fast instead of being silently ignored.
  - **Input validation** — empty `${SECRET:}` paths and empty `${}` variable names are rejected; Vault errors no longer leak the server address and now accept any 2xx response.
- **OWASP review of the generators surface** — bounded resource allocation at generation time:
  - **Memory-exhaustion DoS** — `ArrayGenerator` and `CharGenerator` now reject a `maxLength` above `GeneratorValidation.MAX_GENERATED_SIZE` (10M) before allocating, so a crafted type bound (e.g. from an untrusted spec passed through `inspect`) raises `GeneratorException` instead of `OutOfMemoryError`.
- **OWASP review of the formats surface** — neutralized output-side injection:
  - **CSV formula injection (CWE-1236)** — `CsvSerializer` prefixes string cells/headers that begin with `= + - @`, TAB or CR with a single quote, so generated values (e.g. Datafaker phone numbers, config enums) cannot execute as spreadsheet formulas. Typed numbers/dates are unaffected.
  - **Path injection (CWE-88)** — `HttpSchemaRegistryClient` URL-encodes the Schema Registry `subject` as a single path segment, so a config-derived subject cannot break out of the request path.
- **OWASP review of the destinations surface** — kept credentials out of logs:
  - **Sensitive data exposure (CWE-532)** — `DatabaseDestinationConfig.password` and the Kafka `saslJaasConfig` / SSL store passwords are now `@ToString.Exclude`d, so the Lombok-generated `toString()` can never leak them into logs or exception messages.
- **OWASP review of the CLI surface** — kept credentials out of logs:
  - **Sensitive data exposure (CWE-532)** — `execute` now redacts JDBC URL credentials (URI userinfo and `password`/`user` query parameters) before logging, so a secret embedded in `jdbc_url` via `${SECRET:…}` substitution is masked as `****` instead of being written to the log in cleartext.
- **OWASP review of the inspector surface** — blocked arbitrary file write from untrusted specs:
  - **Path traversal (CWE-22)** — `inspect` derives output filenames from the spec's schema/table names; `StructureYamlWriter` now rejects any name that is not a plain file segment (no `/`, `\`, `..`, NUL) and verifies the resolved path stays under the output directory, so a hostile spec can no longer write YAML outside `--output`.
- **OWASP review of the core surface** — hardened remote seed fetching:
  - **SSRF via redirect (CWE-918)** — `SeedResolver` no longer follows HTTP redirects, so a `3xx` from a seed endpoint can't reach an unvalidated internal target (e.g. cloud metadata) and bypass `UrlValidator`; a redirect is now treated as a non-200 error.
  - **Resource exhaustion (CWE-400)** — every remote seed request now carries a hard read timeout, so a slow/hung endpoint can no longer block generation indefinitely.

---

## [0.5.0] - 2026-06-04

**Release**: Foreign key reference generator (`ref[]`), dynamic count-based ID pools.

### Added

#### Foreign Key Reference Generator
- **`ref[structure.field, min..max]`** — samples a uniform random `long` from the given static pool
- **`ref[structure.field, min..count]`** — dynamic variant: `count` resolves to the job's `--count` at runtime, so FK ranges scale automatically without YAML edits
- **`ReferenceGenerator`** — stateless `DataGenerator` wired into `DataGeneratorFactory`
- **`GeneratorContext.jobCount`** — new `ThreadLocal<Long>` carries the job count into each worker thread; `enter(factory, geo, count)` overload added; backward-compatible `enter(factory, geo)` overload retained
- **`JdbcTypeMapper`** — binds `ReferenceType` values as `BIGINT` (Option B schema-aware path)
- **End-to-end integration test** (`DatabaseReferenceIT`) — 3-table FK chain (`it_customer → it_order → it_order_item`) verified against a real PostgreSQL container via Testcontainers; 5 test cases covering row counts, bound assertions, determinism, and scaling

### Changed
- `ExecuteCommand` passes `count` into `GeneratorContext` so `ref[s.f, min..count]` resolves correctly in multi-threaded jobs
- `ReferenceType` gains `min`, `max`, `maxIsCount` fields; `describe()` emits the canonical syntax

---

## [0.4.0] - 2026-03-20

**Release**: Database destination complete, biometric data support, security hardening.

### Added

#### Database Destination (Stage 2)
- **Nested object auto-decomposition**: Automatically flattens nested structures into relational columns
- **JMH benchmarks** for database write throughput

#### Biometric Support
- **Biometric structure definitions**: Face and fingerprint data schemas (`config/structures/`)
- **Biometric job definitions**: Pre-built jobs for face/fingerprint test data generation
- **`BiometricValidator`**: Validates biometric field constraints (dimensions, quality scores, ISO/IEC 19794 ranges)
- **`validate` CLI subcommand**: Validates a NDJSON file of biometric records against ISO/IEC 19794 (FMR / FAC, modality auto-detected from `record_format`); exit codes 0/1/2

#### Formats
- **CBEFF format** (`CbeffSerializer`): CBEFF-like JSON envelope format for biometric payloads

#### Distribution
- **`extras/` directory**: Ships with the distribution for JDBC drivers and custom Datafaker providers; contents are automatically added to the classpath at startup

#### Security
- **File permission validation**: Startup check verifies config files are not world-writable (fails fast on unsafe permissions)

#### Build
- **Gradle configuration cache**: Enabled for faster incremental builds
- **CI consolidation**: SpotBugs moved into the security workflow alongside OWASP Dependency-Check

### Changed
- Database destination benchmark suite now supports a filter flag to run a subset of scenarios

---

## [0.3.0] - 2026-03-08

**Release**: Registry-based type system, extended Datafaker coverage, database destination (Stage 1).

### Added

#### Data Generators
- **20 new Datafaker semantic types** (Phase 1): expanded coverage for realistic data (passport, finance, biometric-adjacent fields, etc.)
- **Thread-local Faker cache**: Eliminates repeated Faker instantiation in hot paths; significant throughput improvement for Datafaker-heavy jobs

#### Database Destination (Stage 1)
- **JDBC destination**: Write generated records to any JDBC-compatible database
- **HikariCP connection pooling**: Configurable pool size, timeout, and keepalive
- **Batch SQL insert**: Configurable batch size to amortize round-trip latency

### Changed
- **Registry-based type system** (`DatafakerRegistry`): Replaces the enum-based `PrimitiveType.Kind` with a `ConcurrentHashMap`-backed registry
  - Removed 42 semantic enum values (NAME, EMAIL, ADDRESS, etc.)
  - 48+ built-in types registered at startup; 20+ aliases (lat/latitude, swift/bic, etc.)
  - `CustomDatafakerType` replaces enum-based semantic types
  - `TypeParser` simplified (~150 lines removed); `DatafakerGenerator` simplified (~220 lines removed)
  - Total reduction: ~350 lines of duplicated switch logic eliminated
  - Foundation for future plugin architecture (runtime type registration without recompilation)

### Fixed
- Removed deprecated static factory methods from generator classes
- Fixed `FakerCacheTest` ThreadLocal pollution between test cases

---

## [0.2.0] - 2026-02-01

**Major Release**: Core features complete, production-ready for file and Kafka destinations.

### Added

#### Core Functionality
- **Multi-threading engine** with deterministic seeding and backpressure handling
- **Seed resolution** from multiple sources (embedded, file, environment variable, remote API)
- **Deterministic random provider** with thread-local RNG and logical worker IDs
- **Type system** supporting primitives (int, char, decimal, boolean, date, timestamp, enum)
- **Nested structures** with `object[structure_name]` syntax
- **Variable-length arrays** with `array[type, min..max]` syntax
- **Geolocation-aware data** using Datafaker (62+ locales supported)

#### Data Generators
- **Primitive generators**: int, char, decimal, boolean, date, timestamp, enum (12-258M ops/s)
- **Datafaker integration**: 28 semantic types (name, email, address, phone, company, etc.)
- **Composite generators**: nested objects, variable-length arrays, circular reference detection
- **Performance**: 6,923 realistic records/sec validated (100K customer records benchmark)

#### Formats & Destinations
- **JSON format**: Newline-delimited JSON (RFC 7159 compliant)
- **CSV format**: RFC 4180 compliant with configurable delimiters
- **Protobuf format**: Protocol Buffers binary serialization with dynamic schema generation (50-70% smaller than JSON)
- **File destination**: NIO-based with compression (gzip), append mode, buffering (~~600-800 MB/s~~ — ⚠️ that figure was a projection, never measured; the write path was corrected to a measured **306 MB/s** in 0.7.0)
- **Kafka destination**: Async/sync modes, SASL/SSL authentication, compression, batching

#### CLI
- **Execute command**: Run job definitions with format/count/seed/threads overrides
- **Validate command**: Validate YAML configurations without execution
- **Progress logging**: Real-time throughput metrics (records/sec)
- **Verbose mode**: Detailed worker activity and destination telemetry
- **Debug mode**: `--debug` flag with intelligent trace sampling (`--trace-sample` 1-100%, default 10%)

#### Testing & Quality
- **Unit tests**: 276+ tests across all modules (70%+ coverage)
- **Integration tests**: 43 tests using Testcontainers (Kafka, file I/O)
- **Benchmarks**: JMH-based performance validation (NFR-1 compliance)
- **Code quality**: Spotless (Google Java Style), SpotBugs, JaCoCo, OWASP Dependency-Check
- **CI/CD**: GitHub Actions with automated testing and Codecov integration

#### Documentation
- **README**: Complete quickstart, type system reference, configuration guide
- **DESIGN.md**: Architecture decisions, multi-threading model, extensibility patterns
- **PERFORMANCE.md**: Comprehensive benchmarks, tuning guide, hardware recommendations
- **CONTRIBUTING.md**: Contributor workflow, code standards, PR process, style guide
- **QUALITY.md**: Code quality tools setup and troubleshooting
- **benchmarks/README.md**: Benchmark execution guide and result interpretation

### Changed
- **Module structure**: 7 modules (core, schema, generators, formats, destinations, cli, benchmarks)
- **File I/O optimization**: 64KB buffer (up from 8KB), batching (1000 records/batch)
- **Smart threading**: Automatic single-threaded mode for small jobs (< 1000 records)
- **Seed warning**: Log warning when using default seed (0) for reproducibility awareness

### Fixed
- **Thread-safety**: Logical worker IDs instead of JVM thread IDs for deterministic seeding
- **Memory leaks**: Proper resource cleanup (connection pools, file handles, Kafka producers)
- **Backpressure**: Bounded queue prevents OOM on fast generation + slow destination
- **Circular references**: Detection and prevention in nested object structures

### Performance
- **Primitive generation**: 12-258M ops/s (Boolean: 258M, Integer: 57M, Char: 12M)
- **Datafaker generation**: 13-154K ops/s (Company: 154K, Phone: 13K)
- **File I/O**: ~~600-800 MB/s~~ with optimized buffering — ⚠️ never measured; see 0.7.0 for the real number (**306 MB/s**, CPU-bound)
- **Real-world**: 100K customer records in 14.4 seconds (6,923 rec/sec, 10 threads)
- **Scaling**: 3.7× speedup with 4 workers (92% efficiency)

### Security
- **License**: Apache 2.0 (permissive, enterprise-friendly)
- **Dependencies**: OWASP Dependency-Check integrated, no known CVEs
- **Secrets**: Support for environment variables and remote auth (bearer, basic, API key)

### Breaking Changes
None (first public release).

---

## [0.1.0] - 2025-12-01

**Initial Development Release**: Internal testing and validation.

### Added
- Basic YAML configuration parsing
- Primitive data generators (int, string)
- File destination with JSON format
- Single-threaded generation engine
- CLI scaffolding with Picocli

### Notes
Not publicly released. Internal prototype for architecture validation.

---

## Roadmap

### Later (unscheduled)
- Statistical distributions (normal, Zipfian, exponential) (#85)
- Binary FMR serializer (ISO/IEC 19794-2, pending spec access)

### v1.0.0 (Planned)
- REST API module
- Plugin architecture (ServiceLoader-based extensibility)
- Data masking and anonymization
- Metrics and monitoring (Prometheus, Grafana)

---

## Contributing

See [CONTRIBUTING.md](docs/CONTRIBUTING.md) for how to contribute to SeedStream.

---

## License

Copyright 2024-2026 Marco Ferretti

Licensed under the Apache License, Version 2.0. See [LICENSE](LICENSE) for details.
