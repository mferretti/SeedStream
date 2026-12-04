/*
 * Copyright 2026 Marco Ferretti
 *
 * Licensed under the Apache License, Version 2.0 (the "License");
 * you may not use this file except in compliance with the License.
 * You may obtain a copy of the License at
 *
 *     http://www.apache.org/licenses/LICENSE-2.0
 *
 * Unless required by applicable law or agreed to in writing, software
 * distributed under the License is distributed on an "AS IS" BASIS,
 * WITHOUT WARRANTIES OR CONDITIONS OF ANY KIND, either express or implied.
 * See the License for the specific language governing permissions and
 * limitations under the License.
 */

package com.datagenerator.cli;

import static org.assertj.core.api.Assertions.assertThat;

import edu.umd.cs.findbugs.annotations.SuppressFBWarnings;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.util.HexFormat;
import java.util.List;
import java.util.stream.Collectors;
import org.junit.jupiter.api.io.TempDir;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import picocli.CommandLine;

/**
 * Reproducibility contract for Datafaker-backed semantic types: pins the raw bytes of seed-42
 * output for every built-in faker type in three locales, end to end through {@code execute}.
 *
 * <p>{@link SeededOutputGoldenTest} pins primitives only, so a Datafaker upgrade that changes
 * values (new data files, a different number of random draws per value) used to pass every test. A
 * change here must be a deliberate, CHANGELOG-noted break — e.g. Datafaker 2.7.0 → 3.0.0 in 0.9.0.
 */
class SeededFakerOutputGoldenTest {

  private static final List<String> FAKER_TYPES =
      List.of(
          "address",
          "bic",
          "city",
          "color",
          "company",
          "country",
          "country_code",
          "coupon",
          "credit_card",
          "credit_card_type",
          "currency",
          "cvv",
          "department",
          "domain",
          "email",
          "first_name",
          "full_name",
          "iban",
          "isbn",
          "last_name",
          "latitude",
          "lng",
          "locale_currency",
          "lorem_paragraph",
          "lorem_sentence",
          "lorem_word",
          "mac_address",
          "material",
          "name",
          "occupation",
          "password",
          "phone",
          "postalcode",
          "prefix",
          "price",
          "product",
          "promo",
          "random_bic",
          "random_iban",
          "random_locale_iban",
          "sepa_iban",
          "ssn",
          "state",
          "stock",
          "street_name",
          "street_number",
          "suffix",
          "swift",
          "ticker",
          "time_zone",
          "title",
          "url",
          "username",
          "uuid",
          "zip");

  @TempDir Path tempDir;

  @ParameterizedTest
  @CsvSource({
    "usa,     10d6e49df9831d812e2e5e86bd69a1582c10faed68b5e5676d914f112ad7309a",
    "italy,   ea8e67066e8a47a3ec759ef367be5d467534bb674bd950f0089d6490f49f82a4",
    "germany, bee69b29be81b814b08e096d35a35a5f778e060ca00167719f88e829f3bdaa77",
  })
  void shouldMatchPinnedBytesForEveryFakerTypeWhenSeedIs42(String geolocation, String sha)
      throws IOException {
    Path out = tempDir.resolve("out");
    Path job = writeJob(geolocation, out);

    int exit =
        new CommandLine(new ExecuteCommand())
            .execute("--job", job.toString(), "--count", "200", "--threads", "4");

    assertThat(exit).isZero();
    assertThat(sha256(Files.readAllBytes(out.resolve("output.json")))).isEqualTo(sha);
  }

  @SuppressFBWarnings("VA_FORMAT_STRING_USES_NEWLINE")
  private Path writeJob(String geolocation, Path out) throws IOException {
    Path structDir = tempDir.resolve("structures");
    Files.createDirectories(structDir);
    String fields =
        FAKER_TYPES.stream()
            .map(t -> "  f_%s:\n    datatype: %s\n".formatted(t, t))
            .collect(Collectors.joining());
    Files.writeString(
        structDir.resolve("fakers.yaml"),
        "name: fakers\ngeolocation: %s\ndata:\n%s".formatted(geolocation, fields));
    Path job = tempDir.resolve("job.yaml");
    Files.writeString(
        job,
        """
        source: fakers.yaml
        type: file
        structures_path: %s
        seed:
          type: embedded
          value: 42
        conf:
          path: %s/output
        """
            .formatted(structDir.toAbsolutePath(), out.toAbsolutePath()));
    return job;
  }

  private static String sha256(byte[] bytes) {
    try {
      return HexFormat.of().formatHex(MessageDigest.getInstance("SHA-256").digest(bytes));
    } catch (NoSuchAlgorithmException e) {
      throw new IllegalStateException("SHA-256 unavailable", e);
    }
  }
}
