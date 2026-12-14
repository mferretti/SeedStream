# Security Policy

## Supported Versions

We release security updates for the following versions:

| Version | Supported          | Status |
| ------- | ------------------ | ------ |
| 0.9.x   | :white_check_mark: | Current stable release |
| 0.8.x   | :x:                | No longer supported |
| < 0.8   | :x:                | No longer supported |

**Recommendation**: Always use the latest release for the most up-to-date security fixes.

---

## Current Security Posture

| Metric | Status | Details |
|--------|--------|---------|
| **Known open CVEs (CVSS 7.0+)** | ⚠️ tracked | The canonical, time-stamped list of currently-open CVEs and their suppression expiry dates lives in the README's [Security](README.md#security) section (single source of truth — avoids drift between docs) |
| **Dependency Versions** | ✅ **Latest Stable** | All libraries pinned in `gradle/libs.versions.toml` |
| **OWASP Dependency-Check** | ✅ **Enabled** | Automated scanning in CI/CD pipeline (fails build on CVSS ≥ 7.0) |
| **Suppressions** | ⏳ time-boxed | Every suppression carries an expiry date; CI re-fails on expiry. See README Security section |

**Key Dependency Versions:**
- Jackson: 2.23.0
- Kafka: 4.4.0
- Protobuf: 4.37.0
- MySQL Connector: 26.10.0
- All other dependencies pinned in `gradle/libs.versions.toml`

**Forced versions for security** (in `build.gradle.kts`, overriding transitive resolution):
- httpclient5: 5.6.5 (CVE-2026-71290, CVE-2026-64607); it pulls the patched httpcore5-h2 5.4.4 (CVE-2026-54428, CVE-2026-54399), so that force was removed
- lz4-java: 1.15.0 (CVE-2026-59949)
- guava: 33.8.0-jre (GHSA-xxph-c9ww-hj94)
- snappy-java: 1.1.10.12 (GHSA-q233-g92q-qxp6, GHSA-gwq9-9ffj-mvrv, GHSA-xqrx-qh46-34m7)
- log4j: 2.26.1 (CVE-2026-49844)
- protobuf-java: 4.37.0 via a dependency constraint (CVE-2024-7254)
- netty: none — no `io.netty` artifact is resolved any more (#484, #487); Google Secret Manager's gRPC transport still ships its own relocated copy inside `io.grpc:grpc-netty-shaded`

**Dependency Management**: Centralized in `gradle/libs.versions.toml` ([Gradle Version Catalog](https://docs.gradle.org/current/userguide/platforms.html))

**Scan Yourself**: Run `./gradlew dependencyCheckAll` to verify locally. See [docs/QUALITY.md](docs/QUALITY.md) for details.

---

## Reporting a Vulnerability

**We take security seriously.** If you discover a security vulnerability in SeedStream, please report it responsibly.

### How to Report

**DO NOT** open a public GitHub issue for security vulnerabilities.

Instead, please report security issues privately:

1. **GitHub Security Advisories** (Preferred):
   - Go to https://github.com/mferretti/SeedStream/security/advisories
   - Click "Report a vulnerability"
   - Provide detailed information about the vulnerability

2. **Direct GitHub Contact** (Alternative):
   - Contact the maintainer directly via GitHub: [@mferretti](https://github.com/mferretti)
   - Include in your message:
     - Description of the vulnerability
     - Steps to reproduce
     - Potential impact
     - Suggested fix (if available)

### What to Include

Please provide as much detail as possible:

- **Type of vulnerability** (e.g., code injection, credential exposure, DoS)
- **Location** (file path, line number, affected component)
- **Steps to reproduce** (configuration files, commands)
- **Potential impact** (data exposure, system compromise, availability)
- **Affected versions** (e.g., 0.2.0, all versions)
- **Proof of concept** (if safe to share)

### Response Timeline

We aim to respond to security reports within:

- **Initial Response**: 96 hours / 4 days (acknowledgment)
- **Assessment**: 7 business days (severity evaluation)
- **Fix Timeline**: 
  - **Critical**: Within 14 days
  - **High**: Within 28 days
  - **Medium/Low**: Next scheduled release

**Note**: SeedStream is currently maintained by a single developer as a side project. Response times may be longer during holidays or personal commitments. For urgent security issues, please include "URGENT" in the subject line.

### Disclosure Policy

We follow **coordinated disclosure**:

1. You report the vulnerability privately
2. We confirm and assess severity
3. We develop and test a fix
4. We release a patch and security advisory
5. **90 days after the patch**, or when 95% of users have updated (whichever comes first), we publish full details

We will credit you in the security advisory unless you prefer to remain anonymous.

---

## Security Considerations for SeedStream

### 1. Data Generation

**SeedStream generates synthetic data only** - no real PII is involved. However:

- **Seed security**: Seeds can reproduce data. Store seeds securely if data must not be replicated.
- **Output destination**: Generated data should be treated according to your organization's data governance policies.
- **Configuration files**: Job definitions may contain connection strings or credentials.

### 2. Dependencies

We actively monitor dependencies for known vulnerabilities:

- **OWASP Dependency-Check**: Run locally with `./gradlew dependencyCheckAll`
- **Dependabot**: Enabled on GitHub for automated dependency updates
- **Gradle Version Catalog**: Centralized dependency management in `gradle/libs.versions.toml`
- **Supported libraries**: We use well-maintained dependencies (Jackson, Kafka clients, etc.)

**Check your local setup**:
```bash
./gradlew dependencyCheckAll
# View reports in each module's build/reports/dependency-check-report.html
open core/build/reports/dependency-check-report.html
```

**Current Status**: open CVEs (with suppression expiry dates) are tracked in the README [Security](README.md#security) section — the single source of truth.

### 3. Network Security

**Kafka Destination**:
- Supports SASL/SSL authentication
- Credentials should be stored in environment variables or secure vaults (not in YAML)
- Example: `bootstrap: ${KAFKA_BOOTSTRAP}` instead of hardcoded URLs

**Database Destination** (complete as of v0.4, FK references as of v0.5):
- Connection pooling via HikariCP with secure credential handling
- Use connection strings from environment variables: `url: ${DB_URL}`, `password: ${DB_PASSWORD}`

**Remote Seed API**:
- Supports bearer tokens, API keys, and basic auth
- Tokens stored in environment variables: `token: ${API_TOKEN}`

### 4. Code Security

**Static Analysis**:
- **SpotBugs**: Automatically scans for bug patterns and potential security issues
- **JaCoCo**: 70%+ test coverage ensures code paths are validated
- **Spotless**: Enforces consistent code formatting

Run security checks locally:
```bash
./gradlew spotbugsMain
./gradlew test
```

### 5. Secrets Management

**Best Practices**:
- ✅ **DO**: Use environment variables for credentials
  ```yaml
  conf:
    bootstrap: ${KAFKA_BOOTSTRAP}
    password: ${KAFKA_PASSWORD}
  ```
- ❌ **DON'T**: Hardcode credentials in YAML files
  ```yaml
  conf:
    bootstrap: kafka.example.com:9092
    password: "my-secret-password"  # DON'T DO THIS
  ```

### 6. Deployment Security

**Docker** (when using containerized deployment):
- Use official base images (e.g., `eclipse-temurin:21-jre`)
- Scan images with tools like Trivy or Snyk
- Don't run as root user

**File Permissions**:
- Configuration files containing credentials should have restrictive permissions: `chmod 600 config/jobs/*.yaml`

---

## Known Security Considerations

### Seed Reproducibility

**By Design**: Seeds enable deterministic data generation. Be aware:

- **Same seed = identical data** across runs
- **Store seeds securely** if reproducibility must be prevented
- **Rotate seeds** for different environments (dev/staging/prod)

### Template Injection Risk

**Not vulnerable**: YAML configuration is parsed, not executed. Variables like `${ENV_VAR}` are substituted before parsing, not evaluated as code.

---

## Security Updates

Security advisories are published at:
- **GitHub Security Advisories**: https://github.com/mferretti/SeedStream/security/advisories
- **CHANGELOG.md**: Security fixes are noted in release notes

Subscribe to releases:
- Watch the repository for "Releases only" notifications
- Check https://github.com/mferretti/SeedStream/releases

---

## Bug Bounty Program

We currently **do not have a bug bounty program**. However, we deeply appreciate security research and will:

- Credit you in security advisories (with your permission)
- Prioritize fixing reported vulnerabilities
- Acknowledge your contribution in release notes

---

## Security Contact

For security-related questions (not vulnerability reports):
- **GitHub Discussions**: https://github.com/mferretti/SeedStream/discussions
- **General Issues**: https://github.com/mferretti/SeedStream/issues

For vulnerability reports, use the private channels described above.

---

**Last Updated**: December 14, 2026
