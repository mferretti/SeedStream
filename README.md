# SeedStream

> **Deterministic synthetic test data for Kafka, databases, and files — same seed, byte-for-byte identical output, every run.**

## ⚡ 60-Second Quickstart

No JDK, no Gradle, no clone — only Docker. The multi-arch image [`ghcr.io/mferretti/seedstream`](https://github.com/mferretti/SeedStream/pkgs/container/seedstream) ships on GitHub Container Registry and is pulled automatically on first run. Generate 1,000 deterministic invoices to `./out/`:

```bash
mkdir -p out
docker run --rm \
  -u "$(id -u):$(id -g)" \
  -v "$PWD/out:/work/out" \
  ghcr.io/mferretti/seedstream:latest \
  execute --job config/jobs/quickstart.yaml --count 1000 --seed 42

head -n 1 out/invoices.json
```

The job config and sample structures are baked into the image, so the first run needs nothing but Docker. `-u "$(id -u):$(id -g)"` lets the (non-root) container write the output as you.

**See the determinism for yourself** — re-run with the same `--seed 42` and the hash never changes, across runs, machines, or thread counts:

```bash
sha256sum out/invoices.json
```

Streaming into Kafka or a database instead of a file? See the [container guide](docs/CONTAINER.md). Prefer a local build? Jump to [Other Ways to Run](#other-ways-to-run).

---

[![Build Status](https://github.com/mferretti/SeedStream/actions/workflows/build.yml/badge.svg)](https://github.com/mferretti/SeedStream/actions/workflows/build.yml)
[![Security Scan](https://github.com/mferretti/SeedStream/actions/workflows/security.yml/badge.svg)](https://github.com/mferretti/SeedStream/actions/workflows/security.yml)
[![Codacy Badge](https://app.codacy.com/project/badge/Grade/5ddc8a45a98c4ea4b5a8968152634f2f)](https://app.codacy.com/gh/mferretti/SeedStream/dashboard?utm_source=gh&utm_medium=referral&utm_content=&utm_campaign=Badge_grade)
[![Java Version](https://img.shields.io/badge/Java-21-blue.svg)](https://www.oracle.com/java/technologies/javase/jdk21-archive-downloads.html)
[![Gradle](https://img.shields.io/badge/Gradle-9.5-brightgreen.svg)](https://gradle.org)
[![License](https://img.shields.io/badge/License-Apache%202.0-orange.svg)](LICENSE)
[![codecov](https://codecov.io/gh/mferretti/SeedStream/branch/main/graph/badge.svg)](https://codecov.io/gh/mferretti/SeedStream)

High-performance, seed-based test data generator for enterprise applications. Generate realistic, reproducible data to Kafka, databases, and files using simple YAML configuration.

## Contents

- [60-Second Quickstart](#-60-second-quickstart)
- [Features](#features)
- [How It Compares](#how-it-compares)
- [Proof of Determinism](#proof-of-determinism)
- [Requirements](#requirements)
- [Other Ways to Run](#other-ways-to-run)
- [Schema Inspection](#schema-inspection)
- [Performance](#performance)
- [Architecture](#architecture)
- [Documentation](#documentation)
- [Use Cases](#use-cases)
- [Secret Management](#secret-management)
- [Is This AI Slop?](#is-this-ai-slop)
- [Security](#security)
- [Contributing](#contributing)
- [License](#license)

---

## Features

- 🚀 **High Performance**: 4–252M records/sec for primitives, 108K–1.1M for realistic Datafaker data; ~32–39K rec/sec end-to-end through a real destination
- 🔄 **Reproducible**: Same seed → identical output, byte-for-byte, across machines, thread counts and run dates — except values you deliberately tie to the clock (`timestamp[now…]`, different on every run) and Datafaker's `ssn` (use `stable_ssn`); see [scope](docs/DESIGN.md#scope-of-the-guarantee)
- 🌍 **Locale-Aware**: locale-specific data via Datafaker (Italian names, US addresses, etc.) — pick a locale with `geolocation`; coverage comes from Datafaker
- 📝 **Multiple Formats**: JSON (NDJSON), CSV (RFC 4180), Protobuf (binary), Avro (OCF + Confluent Schema Registry wire format), CBEFF (biometric envelope)
- 💾 **Multiple Destinations**: File (NIO, gzip), Kafka (SASL/SSL, async/sync), JDBC databases (HikariCP, nested decomposition — integration-tested against Postgres, MySQL, Oracle, and SQL Server)
- 🔗 **Foreign Key References**: `ref[table.field]` — the pool follows the parent's key and row count (from a `counts` file or `--counts`); `ref[t.c]` inside `t` is a self-reference to an earlier row; explicit `ref[table.field, min..max]` still works
- 🔑 **Unique Keys**: `serial`, `serial[min..max]`, `unique[min..max]` / `unique[1..count]`, `unique[group, min..max]` — auto-increment, collision-free, and composite keys, all deterministic on any thread count
- 🧩 **Field options**: `nullable: <rate>` for real NULLs, `max_length` / `length_unit` to fit a column, `cycle[a,b,c]` for lookup tables with each value once — none of them change other fields' values
- ⚙️ **YAML Configuration**: Declarative structure and job definitions — no code required
- 🔌 **Extensible Type System**: 53 canonical Datafaker semantic types + 33 aliases, with runtime registration (`DatafakerRegistry`)
- 🔍 **Schema Inspection**: Bootstrap structure YAML from an existing OpenAPI 3.x spec, JSON Schema, SQL DDL, or compiled Protobuf descriptor set — no hand-writing required
- 🔐 **Secret Management**: AES-256-GCM encrypted credentials in YAML; HashiCorp Vault, AWS Secrets Manager, Azure Key Vault, Google Secret Manager backends

---

## How It Compares

People comparison-shop, so here's an honest cut. The wedge is **determinism that survives parallelism** — same seed, byte-for-byte identical output regardless of thread or machine count — combined with streaming straight into infrastructure.

| | **SeedStream** | **Mockaroo** | **Synth** | **raw Datafaker** |
|---|:---:|:---:|:---:|:---:|
| Deterministic across **runs** (seed) | ✅ | ⚠️ [¹][s1] | ✅ | ⚠️ DIY [¹⁰][s10] |
| Deterministic across **threads/machines** | ✅ | ❌ | ⚠️ single-threaded [⁴][s4] | ❌ |
| Stream into **Kafka** | ✅ | ❌ | ❌ | ❌ |
| Stream into **databases** | ✅ | ⚠️ SQL export [¹][s1] | ✅ | ❌ |
| **Foreign-key integrity** (`ref[]`) | ✅ | ⚠️ [²][s2] | ✅ | ❌ |
| **Unique / auto-increment / composite keys** | ✅ `serial`, `unique[]` | ⚠️ Row Number [¹][s1] | ⚠️ `id`, retry-based `unique` [⁶][s6] [⁷][s7] | ❌ DIY |
| **Scale / multi-threaded** | ✅ | ⚠️ hosted limits [³][s3] | ⚠️ single-threaded [⁴][s4] | ⚠️ DIY [¹⁰][s10] |
| **No-code config** | ✅ YAML | ✅ GUI | ✅ schema | ❌ you write Java |
| **Bootstrap schema from existing source** | ✅ DDL / OpenAPI / JSON Schema / Protobuf (file or URL) | ❌ | ⚠️ from data: live DB / JSON / CSV [⁵][s5] | ❌ |
| **Actively maintained** | ✅ | ✅ | ⚠️ last release 2022 [⁸][s8] | ✅ |
| **Self-hosted / offline** | ✅ | ❌ SaaS | ✅ | ✅ |
| **Locales** | ✅ via Datafaker | ✅ many | ⚠️ 4: en, fr-FR, zh-CN, zh-TW [⁹][s9] | ✅ most (built on it) |
| **License** | Apache-2.0 | Proprietary (SaaS) | Apache-2.0 | Apache-2.0 |

<sub>Sources for ⚠️ cells (checked November 2026):
¹ [Mockaroo API docs](https://www.mockaroo.com/docs) — no seed parameter; `generate.sql` endpoint; `Row Number` type ·
² [Mockaroo FAQ](https://www.mockaroo.com/help) — FKs via uploaded datasets / `Dataset Column` ·
³ [Mockaroo pricing](https://www.mockaroo.com/pricing) — free: 1,000 rows/file, 200 API requests/day; Gold: 10M rows/file ·
⁴ [Synth `main.rs`](https://github.com/shuttle-hq/synth/blob/master/synth/src/main.rs) — only spawned thread is the version check; generation runs on one thread ·
⁵ [Synth CLI docs](https://github.com/shuttle-hq/synth/blob/master/docs/docs/getting_started/cli.md) — `synth import --from` a DB URI or `json:` / `jsonl:` / `csv:` data ·
⁶ [Synth `unique`](https://github.com/shuttle-hq/synth/blob/master/docs/docs/content/unique.md) — retries the inner generator, fails after 64 repeats by default ·
⁷ [Synth `series` docs](https://github.com/shuttle-hq/synth/blob/master/docs/docs/content/series.md) — `"type": "number", "id": {}` auto-increment ·
⁸ [Synth releases](https://github.com/shuttle-hq/synth/releases) — latest v0.6.9, Nov 2022 ·
⁹ [Synth `faker.rs`](https://github.com/shuttle-hq/synth/blob/master/core/src/graph/string/faker.rs) — `enum Locale { EN, FR_FR, ZH_TW, ZH_CN }` ·
¹⁰ [Datafaker usage](https://www.datafaker.net/documentation/usage/) — seed via `new Faker(new Random(seed))`; thread safety / parallel generation undocumented</sub>

[s1]: https://www.mockaroo.com/docs
[s2]: https://www.mockaroo.com/help
[s3]: https://www.mockaroo.com/pricing
[s4]: https://github.com/shuttle-hq/synth/blob/master/synth/src/main.rs
[s5]: https://github.com/shuttle-hq/synth/blob/master/docs/docs/getting_started/cli.md
[s6]: https://github.com/shuttle-hq/synth/blob/master/docs/docs/content/unique.md
[s7]: https://github.com/shuttle-hq/synth/blob/master/docs/docs/content/series.md
[s8]: https://github.com/shuttle-hq/synth/releases
[s9]: https://github.com/shuttle-hq/synth/blob/master/core/src/graph/string/faker.rs
[s10]: https://www.datafaker.net/documentation/usage/

**Where the others win — honestly:**

- **Mockaroo** — nothing to install; a polished GUI and a huge built-in type catalog make one-off sample files the fastest path. If you don't need reproducibility-under-parallelism or streaming into infra, it's hard to beat for quick mock data.
- **Synth** — a single Rust binary that connects to a **live database (or reads JSON / CSV data files) and samples its actual data distributions**. SeedStream also bootstraps schemas — its `inspect` subcommand generates structure YAML from a SQL DDL, an OpenAPI 3.x spec, a JSON Schema, or a compiled Protobuf descriptor — but it reads the *declared schema*, not a running system's data. Synth's edge is cloning the statistical shape of data you already have in a live DB. Caveat: no release since v0.6.9 (Nov 2022) and no commits since Sep 2024, though the repo isn't archived.
- **raw Datafaker** — SeedStream is *built on* Datafaker. If you're inside a JVM app and want to call a faker in code (no YAML, no process), use Datafaker directly — it has the widest provider/locale breadth. SeedStream adds the determinism model, the YAML layer, FK integrity, unique/composite keys, scale, and the Kafka/DB/file destinations around it.

> Capability-level comparison as of November 2026; tools evolve. Spot something out of date? [Open an issue](https://github.com/mferretti/SeedStream/issues) — corrections welcome.

---

## Proof of Determinism

Determinism is abstract until you watch two hashes match. One command generates the same dataset (seed `12345`) at **1, 4, and 8 threads** and compares the SHA-256:

```bash
./scripts/determinism-demo.sh
```

![Determinism demo: identical SHA-256 across 1, 4, and 8 threads](docs/assets/determinism.gif)

```text
==> Generating 5000 records with --seed 12345, three thread counts…
    threads=1  sha256=d87c2c641609dc72488ad9bb37af068f5b315b6890e39bc63d81654ef5fa2c44
    threads=4  sha256=d87c2c641609dc72488ad9bb37af068f5b315b6890e39bc63d81654ef5fa2c44
    threads=8  sha256=d87c2c641609dc72488ad9bb37af068f5b315b6890e39bc63d81654ef5fa2c44

✅ DETERMINISTIC — identical SHA-256 across 1, 4, and 8 threads.
```

The output byte-for-byte does not depend on thread count, core count, or machine — only the seed. This is the property that makes reproducible bug reports, golden-master pipeline tests, and "ship the recipe, not the data" collaboration possible. It's locked in CI by `GenerationEngineTest.shouldProduceIdenticalOrderedOutputRegardlessOfThreadCount`. Two things read the clock and are documented exceptions: `timestamp[now…]` bounds and Datafaker's `ssn` (`stable_ssn` is the reproducible variant) — see [Scope of the guarantee](docs/DESIGN.md#scope-of-the-guarantee).

**Compressed output (gzip):** SeedStream supports two compression modes for file destinations:
- **`compress_mode: stream` (default)** — the entire output is gzipped as a single stream on the writer thread. The `.gz` file is a single gzip member; decompressed bytes are byte-identical to the uncompressed output. `.gz` bytes are byte-identical across thread counts and machines (same seed, same version, same JDK zlib).
- **`compress_mode: per_chunk` (opt-in)** — each generation chunk is gzipped independently on workers as a separate gzip member, then the writer concatenates complete members in chunk order. The resulting `.gz` file is a valid multi-member gzip (RFC 1952, transparent to `gunzip` and `GZIPInputStream`). Decompressed bytes remain byte-identical to the uncompressed output (hard determinism guarantee), but compressed `.gz` bytes differ from `stream` mode and are a function of member boundaries — which depend only on `chunkSize` and record count, never thread count. Per-chunk mode moves gzip deflate off the single writer thread onto parallel workers, with a trade-off: slightly lower compression ratio (few %) due to smaller dictionaries per member, but removes compression from the writer-thread bottleneck on large jobs.

---

## Requirements

- **Java 21+** (Amazon Corretto, OpenJDK, or GraalVM)
- **Gradle 9.5+** wrapper included — no system install needed
- **Docker** (optional, for integration tests with Testcontainers)
- **JDBC driver** (optional, for database destination — drop into `extras/`)

---

## Other Ways to Run

Prefer not to use Docker? Run from a release JAR, the distribution zip, or source.

### Option 1 — Fat JAR (no build required)

Download the release JAR and run immediately. You still need the config files, so clone first:

```bash
git clone https://github.com/mferretti/SeedStream.git && cd SeedStream
wget https://github.com/mferretti/SeedStream/releases/latest/download/seedstream-latest.jar
java -jar seedstream-latest.jar execute --job config/jobs/file_address.yaml --count 100
```

### Option 2 — Distribution zip

```bash
wget https://github.com/mferretti/SeedStream/releases/latest/download/seedstream-latest.zip
unzip seedstream-latest.zip
# Point to your own job configs or clone the repo for examples
seedstream-*/bin/seedstream execute --job /path/to/job.yaml --count 100
```

### Option 3 — Build from source

```bash
git clone https://github.com/mferretti/SeedStream.git && cd SeedStream
./gradlew :cli:run --args="execute --job config/jobs/file_address.yaml --count 100"
```

Or use the `./seedstream` wrapper — it builds a runnable jar on first use, then runs
directly with no Gradle and no `--args="…"` quoting (arguments pass straight through):

```bash
git clone https://github.com/mferretti/SeedStream.git && cd SeedStream
./seedstream execute --job config/jobs/file_address.yaml --count 100
```

### Common examples

```bash
# Generate 10,000 US customers as CSV
./gradlew :cli:run --args="execute --job config/jobs/file_customer.yaml --format csv --count 10000"

# Stream 1M events to Kafka with 8 threads
./gradlew :cli:run --args="execute --job config/jobs/kafka_events_env_seed.yaml --count 1000000 --threads 8"

# Reproducible output — same seed, same data every time
./gradlew :cli:run --args="execute --job config/jobs/file_address.yaml --seed 12345 --count 1000"

# Validate a NDJSON file of biometric records (FMR / FAC) against ISO/IEC 19794
./gradlew :cli:run --args="validate records.ndjson"

# Encrypt a credential for embedding in job YAML
export SEEDSTREAM_ENCRYPTION_KEY=$(openssl rand -hex 32)
echo -n "my-db-password" | ./gradlew :cli:run --args="encrypt"
# Or interactively (value hidden at terminal):
./gradlew :cli:run --args="encrypt"
```

> **`validate`** takes a single positional NDJSON file of **biometric records** (not a job YAML) and
> checks each record against ISO/IEC 19794. The modality is auto-detected from each record's
> `record_format` field — `FMR` (fingerprint minutiae, 19794-2) or `FAC` (face image, 19794-5);
> CBEFF-wrapped records (with a top-level `payload` key) are unwrapped automatically. Exit codes:
> `0` all valid, `1` one or more violations, `2` I/O or parse error. It does **not** validate job
> configuration.

```bash
# Output already includes the AES256GCM: prefix, e.g.:  AES256GCM:BASE64CIPHERTEXT...
# Paste it verbatim into job YAML as: password: "${SECRET:enc:<output>}"
```

### CLI options

| Option | Default | Description |
|--------|---------|-------------|
| `--job` | required | Path to job YAML |
| `--format` | `json` | `json`, `csv`, `protobuf`, `avro`, `avro-registry`, `cbeff` |
| `--count` | `100` | Records to generate (≥ 1) |
| `--seed` | from config | Override seed for this run |
| `--faker-types` | unset | YAML of extra Datafaker types to register (must match the file passed to `inspect`) |
| `--threads` | CPU cores | Worker threads (≥ 1) |
| `--verbose` | off | Detailed logging |
| `--debug` | off | Enables sampled TRACE logging (see `--trace-sample`) |
| `--trace-sample` | `10` | TRACE sampling rate 1–100 (percentage); only effective with `--debug` |

---

## Schema Inspection

Already have a live database schema, an OpenAPI spec, a JSON Schema, or compiled Protobuf? `inspect` bootstraps SeedStream structure YAML files from any of them, so you don't need to write them by hand.

```bash
# SQL DDL          (auto-detected from .sql)
./seedstream inspect schema.sql --output config/structures/

# OpenAPI 3.x      (auto-detected from .yaml / .json with an openapi/swagger root)
./seedstream inspect api.yaml --output config/structures/

# JSON Schema      (auto-detected from .schema.json, or a $schema/$defs root)
./seedstream inspect payload.schema.json --output config/structures/

# Protobuf         (compiled FileDescriptorSet: .desc / .binpb / .protoset)
./seedstream inspect schema.desc --output config/structures/

# Overwrite any existing structure files
./seedstream inspect schema.sql --output config/structures/ --force
```

Format is auto-detected from the extension, and for ambiguous `.json` / `.yaml` from the root keys (`openapi`/`swagger` → OpenAPI, else `$schema`/`$defs`/`definitions` → JSON Schema). Override with `--format openapi|jsonschema|ddl|protobuf`.

**What you get**: one `{snake_case_name}.yaml` per `CREATE TABLE` or OpenAPI schema object, written to the output directory and immediately usable in a job. For example, given:

```sql
CREATE TABLE customers (
  id       BIGINT,
  email    VARCHAR(100),
  city     VARCHAR(50),
  status   VARCHAR(10),
  balance  DECIMAL(10,2),
  joined   DATE
);
```

the inspector produces `config/structures/customers.yaml`:

```yaml
name: customers
data:
  id:
    datatype: int[1..999999]
  email:
    datatype: "email"  # guessed from column name — verify
  city:
    datatype: "city"  # guessed from column name — verify
  status:
    datatype: char[1..10]
  balance:
    datatype: decimal[0.0..9999.99]
  joined:
    datatype: date[2020-01-01..2030-12-31]
```

**Review comments** appear on fields where the inspector made a guess that a human should confirm:

| comment | what happened | action |
|---------|---------------|--------|
| `# guessed from column name — verify` | A Datafaker semantic type was inferred from the column name. | Keep it, change it, or replace with a `char[min..max]` range. |
| `# unrecognized source type, defaulted — verify` | SQL/OpenAPI type not recognized; fell back to `char[1..50]`. | Adjust the range or type. |

Fields with **no comment** were mapped from explicit schema information (declared SQL types, OpenAPI `format`, `enum`, numeric bounds) and don't need review. The CLI summary reports the total count: `inspect complete: 3 written, 0 skipped, 2 fields flagged for review (commented)`.

**Foreign keys → flat references by default**: each foreign key becomes a scalar `ref[parent_table.column]` on the child structure, so every table maps to its own independent, joinable dataset. For `customer → invoice → invoice_item` that is three flat structures (`invoice.customer_id: ref[customer.id]`, `invoice_item.invoice_id: ref[invoice.id]`). The pool comes from the parent's key and row count: `inspect -o <dir>` also writes `<dir>/counts.yaml` with every table at a placeholder 100, and the job points at it with `counts:`. A single-column self-FK becomes a self-reference; FKs the engine cannot resolve (multi-column, unresolvable parent) keep the explicit `ref[parent_table.column, 1..count]` form.

**Opt-in nesting** (`--nest`): the DDL inspector can invert `1:n` / `1:1` foreign keys into embedded documents — the same `customer → invoice → invoice_item` chain then emits a `customer` that carries `invoices: array[object[invoice], 1..10]` and an `invoice` that carries `invoice_items: array[object[invoice_item], 1..10]`:

```bash
./seedstream inspect schema.sql --nest --output config/structures/
# array multiplicity defaults to 1..10; override with --nest-default-count 2..5
```

`--nest` (= `--nest=auto`) keeps cycles, composite FKs, and M:N junction tables flat (with a warning); `--nest=all` errors on a true cycle instead. A `UNIQUE`/PK foreign key nests as `object[child]` (1:1). OpenAPI specs already declare their own nesting (`$ref` → `object[...]`, `array` of `$ref` → `array[object[...], min..max]`), so `--nest` is ignored for OpenAPI input. See [docs/INSPECT-V1-SPEC.md](docs/INSPECT-V1-SPEC.md) §9.

**After inspection**: review and adjust any commented fields, then create a job YAML pointing at the output directory and run `execute` as normal.

### JSON Schema

Standalone JSON Schema (Draft 7 / 2020-12) maps the **root** object schema plus every entry under `$defs` / `definitions` to its own structure; local `$ref` (`#/$defs/Foo`) becomes `object[foo]`. The structure name comes from `title` → `$id` → the file name.

Because `inspect` generates **data**, schema composition is *merged* rather than dropped: the fields of `allOf` / `oneOf` / `anyOf` / `if` / `then` / `else` / `dependentSchemas` subschemas are unioned into one record so nothing that could appear is lost. `allOf` (the "extends" idiom) is an exact merge; the conditional/polymorphic branches are merged too but flagged with a `# review` comment and a warning, since the flattened record no longer enforces the original constraint.

**Regex fields → suggested Datafaker types.** A `string` with a `pattern` has no inline SeedStream type, so `inspect` writes a companion `inspect-faker-types.yaml` (in the output directory) with a `regex:` entry per patterned field, and comments the field. Feed that file back to resolve those fields — and to `execute` to generate matching values:

```bash
# 1. first pass writes structures + inspect-faker-types.yaml for any pattern fields
./seedstream inspect payload.schema.json -o config/structures/

# 2. rerun with the suggestions: patterned fields now resolve to a regex generator
./seedstream inspect payload.schema.json -o config/structures/ --force \
  --faker-types config/structures/inspect-faker-types.yaml

# 3. generate — pattern-matching values, e.g. code -> "ABC-123"
./seedstream execute --job config/jobs/payload_file.yaml \
  --faker-types config/structures/inspect-faker-types.yaml --count 100
```

The companion file is never overwritten if it already exists, and never written over the `--faker-types` input you passed in. Constructs with no clean SeedStream equivalent (`const`, `not`, `patternProperties`, external / recursive `$ref`, tuple-form `items`) are flagged with a `# review` comment rather than mis-mapped. See [docs/INSPECT-V1-SPEC.md](docs/INSPECT-V1-SPEC.md) §10.

### `inspect` flags

| Flag | Default | Description |
|------|---------|-------------|
| `<input>` | required | Schema file to inspect (`.sql`, `.yaml`, `.yml`, `.json`, `.schema.json`, `.desc`, `.binpb`, `.protoset`) |
| `--output` | `config/structures/` | Directory to write structure YAML files |
| `--force` | off | Overwrite existing structure files (default: skip and warn) |
| `--format openapi\|jsonschema\|ddl\|protobuf` | auto-detect | Override format detection (by default inferred from extension/content) |
| `--faker-types <file>` | unset | YAML config of extra Datafaker types; register before inspection so name hints can target them |
| `--best-effort` | off | DDL only: emit the parseable subset and warn on tables that fail to parse, instead of aborting the whole inspection |
| `--nest[=auto\|all\|none]` | `none` | DDL only: invert `1:n`/`1:1` FKs into nested `array[object[child]]`/`object[child]`. `auto` keeps cycles/M:N/shared children flat; `all` errors on a true cycle |
| `--nest-default-count <min..max>` | `1..10` | DDL only: multiplicity for synthesized nested arrays when the schema gives no hint |

### Custom Datafaker types

The built-in name hints cover common fields (`email`, `city`, `first_name`, etc.). For domain-specific column names, register extra Datafaker providers with `--faker-types`:

```bash
./seedstream inspect schema.sql \
  --faker-types config/datafaker-types.example.yaml \
  --output config/structures/
```

The same `--faker-types` file must be passed to `execute` so those types resolve at generation time. See [config/datafaker-types.example.yaml](config/datafaker-types.example.yaml) for the format and [docs/INSPECT-V1-SPEC.md](docs/INSPECT-V1-SPEC.md) for the full type-mapping reference.

---

## Performance

Validated throughput — JMH component benchmarks plus the July 2026 end-to-end suite ([docs/E2E-TEST-RESULTS.md](docs/E2E-TEST-RESULTS.md)):

| Data type | Throughput |
|-----------|-----------|
| Primitive (int, boolean) | 4–252M records/sec |
| Regex types (`regex:` patterns) | 1.2–5.1M records/sec |
| Datafaker (names, emails, etc.) | 108K–1.1M records/sec |
| Real-world (10-field record, E2E) | ~32–39K records/sec |
| File write path (8 threads, 526-byte records) | **306 MB/s** |

**Scaling**: worker threads parallelize generation and serialization; a single writer thread then drains to the
destination. Speedup depends on how generation-heavy your structure is — measured on 1M records, 8 threads vs 1:
a nested `invoice` scales **3.6×** (file), a flatter `passport` **2.1×**. Kafka scales worst (**1.7×**) because
record compression runs on the single writer thread; `compression: none` is **+45% at 4 threads** and scales 2.2×.

> **On the 500 MB/s design target**: not met on our reference machine, and the limit is **CPU, not I/O** — the
> disk absorbs 2.3 GB/s and the writer thread sustains ~930 MB/s, but generation + serialization saturate
> 6 cores at 306 MB/s. We predict the target is met at ~10–12 cores and would like to be proven right or wrong:
> [one command, in docs/PERFORMANCE.md](docs/PERFORMANCE.md#file-io). Earlier versions of this table claimed
> "600–800 MB/s" — that was a projection from an optimisation plan, never a measurement.

> The E2E table above measures a **whole CLI process**, which carries ~1.5s of fixed JVM + locale startup — about
> half the wall clock of a 100K-record run. Engine-only throughput is 2–3× higher (passport 258K rec/s, nested
> invoice → file 185K rec/s on 8 threads). Benchmark with 1M+ records; short runs understate both throughput and
> scaling. See [PERFORMANCE.md](docs/PERFORMANCE.md#4-thread-count).

See [PERFORMANCE.md](docs/PERFORMANCE.md) for full benchmarks, tuning guide, and hardware recommendations.

---

## Architecture

```
cli → destinations → formats → generators → schema → core
cli → inspector → schema → core
              (benchmarks: JMH harness, depends on core + generators)
```

Eight modules — seven in the runtime dependency chain (`inspector` powers the `inspect` subcommand) plus `benchmarks` (JMH micro-benchmarks, excluded from production artifacts). Each layer is pluggable: add a destination by implementing `DestinationAdapter`, a format by implementing `FormatSerializer`, or a new semantic type by registering it with `DatafakerRegistry`.

See [DESIGN.md](docs/DESIGN.md) for architecture decisions, the multi-threading reproducibility model, and extension points.

---

## Documentation

| Document | Contents |
|----------|----------|
| [config/README.md](config/README.md) | Type system reference, job/structure examples, Kafka & database config |
| [docs/DATAFAKER-COVERAGE.md](docs/DATAFAKER-COVERAGE.md) | Complete Datafaker type inventory: every canonical semantic type and alias |
| [docs/INSPECT-V1-SPEC.md](docs/INSPECT-V1-SPEC.md) | `inspect` subcommand: type mapping tables, DDL / OpenAPI / JSON Schema / Protobuf rules, review comment taxonomy |
| [docs/DESIGN.md](docs/DESIGN.md) | Architecture, threading model, reproducibility, extensibility |
| [docs/CONTAINER.md](docs/CONTAINER.md) | Running in Docker/Kubernetes/CI: image, `/work` layout, resource sizing, seed-then-test recipes |
| [docs/PERFORMANCE.md](docs/PERFORMANCE.md) | Benchmarks, tuning guide, hardware recommendations |
| [docs/TROUBLESHOOTING.md](docs/TROUBLESHOOTING.md) | Common errors, debug mode, FAQ |
| [docs/CONTRIBUTING.md](docs/CONTRIBUTING.md) | Setup, development workflow, code standards |
| [docs/QUALITY.md](docs/QUALITY.md) | Coverage, SpotBugs, Spotless configuration |
| [CHANGELOG.md](CHANGELOG.md) | Release history and roadmap |

---

## Use Cases

Runnable, self-contained examples mapping SeedStream to a concrete business problem — each folder is
a "scenario README + config" unit you can copy, run in one command, and forward to a colleague.

| Use case | Persona | Status |
|----------|---------|--------|
| [DORA / GDPR resilience testing (ISO 20022 SEPA)](use-cases/dora-gdpr-sepa-payments/) | Regulated finance | **Ready** |
| [Developer environment bootstrapping](use-cases/dev-env-bootstrapping/) | Application developer | **Ready** |
| [CI pipeline database seeding](use-cases/ci-pipeline-seeding/) | Platform / DevOps | **Ready** |
| [Performance & load testing](use-cases/performance-load-testing/) | Platform / SRE | **Ready** |
| [SaaS demo environments](use-cases/saas-demo-environments/) | Sales / Solutions | **Ready** |
| [Northwind at scale (inspect → 3.7M rows)](use-cases/northwind-inspect/) | Evaluator | **Ready** |

See [use-cases/](use-cases/) for the full index.

---

## Secret Management

Database passwords, Kafka credentials, and other secrets can be stored securely instead of in plaintext YAML.

### Option 1 — AES-256-GCM inline encryption

```bash
# Generate a key (store it safely — you need it to decrypt)
export SEEDSTREAM_ENCRYPTION_KEY=$(openssl rand -hex 32)

# Encrypt a credential — pipe via stdin (value not visible in ps or shell history)
echo -n "my-db-password" | ./seedstream encrypt
# Or run without argument to be prompted interactively (value hidden at terminal)
./seedstream encrypt
# → AES256GCM:BASE64CIPHERTEXT...
```

Paste the output into your job YAML:

```yaml
conf:
  password: "${SECRET:enc:AES256GCM:BASE64CIPHERTEXT...}"
```

### Option 2 — Environment variable substitution

```yaml
conf:
  password: "${DB_PASSWORD}"
```

### Option 3 — Cloud secret backends

```yaml
secrets:
  resolver: vault          # env | vault | aws | azure_keyvault | gcp_secretmanager | encrypted_file
  vault_addr: "https://vault.example.com"
  # Vault token is read from the VAULT_TOKEN environment variable
```

Supported backends: HashiCorp Vault (KV v1/v2), AWS Secrets Manager, Azure Key Vault, Google Secret Manager, encrypted file.

See [config/README.md](config/README.md) for full secret configuration reference.

---

## Is This AI Slop?

SeedStream was built with AI assistance, openly — Claude Code is in the stack. Fair question to ask of any such project. The answer is in the verification, not the prose:

- **~106 test classes** — 90 unit + 16 integration (Testcontainers for real Kafka, and Postgres/MySQL/Oracle/SQL Server over JDBC; 3 tagged `slow`), not smoke tests.
- **70% minimum line coverage**, enforced by a JaCoCo gate — the build fails below it.
- **Static analysis on every build** — SpotBugs (bug patterns) + Spotless (Google Java Style, build fails on drift).
- **OWASP Dependency-Check on every push** (CVSS ≥ 7.0). Every known CVE is listed below with status and an **expiry date** — no silent, permanent suppressions ([Security](#security)).
- **Benchmarked, not guessed** — JMH micro-benchmarks for hot paths plus an end-to-end throughput suite ([Performance](#performance), [benchmarks/](benchmarks/)).
- **CI you can read** — [build](.github/workflows/build.yml), [security](.github/workflows/security.yml), and [release](.github/workflows/release.yml) workflows run on every push/PR.

The determinism guarantee in particular is locked by a regression test that generates the same data across 1, 2, 3, 4, 8, and 16 threads and asserts byte-for-byte identical output. Claims here are testable — `./gradlew build` runs the lot.

---

## Security

SeedStream runs continuous OWASP Dependency-Check scans on every push (CVSS threshold ≥ 7.0).

**Known open issues (as of 2026-12-14):** none exploitable and nothing at or above the CVSS 7.0
gate. Transitive fixes applied by forcing patched versions; four CPE false positives
suppressed, all expiring 2027-01-08.

The 2026-07-12 scan re-flagged the Azure Key Vault dependency chain (transitive via
`azure-security-keyvault-secrets`), and the 2026-07-31 scan added a netty match. Triage against
upstream CVE records:

| CVE | Component | Resolution |
|-----|-----------|------------|
| CVE-2026-71290, CVE-2026-64607 | `httpclient5` 5.6.2 | **Fixed** — forced to `5.6.5` (patched; first fixed in 5.6.4) in `build.gradle.kts`. CVE-2026-71290 (CVSS 9.1, gate blocker on the 2026-08-23 scan): async transport silently disables TLS hostname verification (`HostnameVerificationPolicy#BUILTIN` ineffective), MITM impersonation; affects 5.4 → 5.6.3. CVE-2026-64607 (MEDIUM 5.3, previously accepted below-gate): connection-pool leak on invalid `Content-Encoding`; affects 5.0-alpha1 → 5.6.2. Reached transitively via AWS SDK `apache5-client` (`:benchmarks`) and Azure Key Vault secrets (`:schema`) |
| CVE-2026-54428, CVE-2026-54399 | `httpcore5-h2` 5.4 | **Fixed** — resolves the patched `5.4.4` through `httpclient5` 5.6.5; the separate force in `build.gradle.kts` was removed 2026-12-03 |
| CVE-2026-89044 | netty 4.1.137 (all artifacts) | **Gone** — no `io.netty` artifact is resolved any more (2026-11-14: Azure uses the JDK HttpClient, AWS the sync client only). Before that: **fixed** — netty force bumped `4.1.137` → `4.1.138.Final` in `build.gradle.kts`. HTTP request smuggling (CWE-444): final transfer coding in `Transfer-Encoding` not validated; affects 4.1.133 → 4.1.137, fixed in 4.1.138.Final. Below the 7.0 gate (CVSS 6.5) but a real flaw, so patched proactively; transitive via AWS SDK `netty-nio-client` |
| CVE-2026-47874 | `reactor-netty-http` / `-core` 1.2.18 (`:benchmarks`) | **Gone** — `reactor-netty` came only through `azure-core-http-netty`, dropped 2026-11-14. Before that: accepted below-gate — HTTP/1.1 pipelining memory-exhaustion DoS, MEDIUM (< 7.0). OSS fix is in the 1.3.x line (`1.3.7`); the 1.2 fix `1.2.19` is enterprise-support only. Benchmark-only transitive via Azure SDK; not forced to avoid a minor-line jump for a sub-gate finding. Re-assess if NVD raises the score or an OSS 1.2.x fix ships |
| CVE-2026-54428, CVE-2026-54399 | `httpcore` 4.4.16 (classic) | False positive — HTTP/2 issue in 5.x only; 4.x has no HTTP/2. **No longer flagged**; suppression removed 2026-08-16 |
| CVE-2026-33117 | azure-core / core-http-jdk-httpclient / identity / json | False positive — flaw is in keyvault-*keys* local crypto; we use keyvault-*secrets*. Suppressed |
| CVE-2023-36415, CVE-2024-35255 | azure-identity / msal4j | CPE false positives (confirmed 2026-07-07). Suppressed |
| CVE-2026-56816 | netty 4.1.136 (19 artifacts) | False positive — flaw is in `Http3FrameCodec` (netty-codec-http3, 4.2.x only, fixed 4.2.16); we resolve netty 4.1.x with no HTTP/3 on any configuration. NVD's CPE had no `versionStartIncluding`, so it over-matched all of 4.1.x. **No longer flagged**; suppression removed 2026-08-16 |
| CVE-2021-22569, CVE-2022-3171, CVE-2024-7254 | `dev.cel:protobuf` 0.13.0 (`:benchmarks`) | False positive — protobuf-java CVEs mis-attributed by CPE to Google's CEL-Java `protobuf` artifact, whose own 0.13.0 version DC reads as `protobuf-java:0.13.0`. The real `protobuf-java` resolves to 4.36.2 (all three fixed upstream); benchmark-only, never shipped. Suppressed 2026-09-28 (CVE-2022-3171 / CVE-2024-7254 were gate blockers on the 2026-09-27 scan) |

**2026-08-16 review.** The classic-`httpcore` and netty rows stopped producing a finding at all —
zero occurrences across every module, on `main` and on the bump branch alike, while genuinely
suppressed CVEs still appeared in the reports. NVD has narrowed both CPE ranges, so their
suppressions were matching nothing and were removed. The affected artifacts are still resolved
(`httpcore` 4.4.16, netty 4.1.136.Final), so a re-broadened CPE would fail the gate and force a
fresh triage rather than passing silently.

**2026-10-11 review.** The four suppressions reached their 2026-10-10 expiry and the scan
re-flagged all of them (CVE-2026-33117, CVE-2022-3171, CVE-2023-36415, CVE-2024-7254) — expiry
working as designed, not a regression. NVD data was fresh (API key honored 10/10,
`dependencyCheckUpdate` succeeded on the refreshed cache). Re-triaged against upstream advisories:
all four remain CPE false positives with the genuinely vulnerable artifacts absent from the tree
(keyvault-*keys* fixed in 4.10.6 is not pulled; `protobuf-java` is forced to 4.36.2; azure-identity
1.18.6 / msal4j 1.23.1 are past their ranges). Expiry extended +90 days to 2027-01-08. The same
report surfaced two genuinely real but below-gate findings: CVE-2026-89044 (netty, fixed by the
`4.1.138.Final` force bump) and CVE-2026-47874 (reactor-netty, accepted below-gate) — see the table.

No permanent suppressions exist in this project — every entry in
`config/dependency-check-suppressions.xml` carries an `until` expiry that forces CI to re-fail and
trigger a fresh review.

To report a vulnerability, open a [GitHub issue](https://github.com/mferretti/SeedStream/issues) marked **security**.

---

## Built-in sample: `support_ticket`

A ready-to-run sample structure shipped in `config/`. Structure: `config/structures/support_ticket.yaml` (uses primitives, `enum[...]`, `date[...]`, and a nested `object[...]`). Job: `config/jobs/file_support_ticket.yaml` (writes JSON to a file).

```bash
./seedstream execute --job config/jobs/file_support_ticket.yaml --count 20
```

Re-running with the same `--seed` produces byte-for-byte identical output.

## Contributing

Contributions welcome — bug reports, new generators, destinations, or formats.

```bash
git clone https://github.com/mferretti/SeedStream.git
cd SeedStream
./gradlew build test
```

See [CONTRIBUTING.md](docs/CONTRIBUTING.md) for setup, workflow, and code standards.

---

## License

Copyright 2024-2026 Marco Ferretti

Licensed under the [Apache License 2.0](LICENSE).
