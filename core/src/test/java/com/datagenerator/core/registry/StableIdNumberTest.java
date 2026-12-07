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

package com.datagenerator.core.registry;

import static org.assertj.core.api.Assertions.*;
import static org.mockito.Mockito.CALLS_REAL_METHODS;
import static org.mockito.Mockito.mockStatic;

import java.time.LocalDate;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.Random;
import java.util.function.Supplier;
import java.util.stream.IntStream;
import java.util.stream.Stream;
import net.datafaker.Faker;
import net.datafaker.idnumbers.SwedenIdNumber;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.MethodSource;
import org.mockito.MockedStatic;

/**
 * Contract for {@code stable_ssn}: Datafaker's national ID number for the locale, computed as if
 * today were {@link StableIdNumber#REFERENCE_DATE}, so the value depends only on seed and locale
 * and never on the clock.
 *
 * <p>Datafaker's ID generators read {@code LocalDate.now()} (birth dates in 25 countries, and the
 * Swedish {@code +}/{@code -} century separator directly), so {@code ssn} changes with the run
 * date. These tests move the clock with a static mock: any clock read that reaches the output,
 * today or in a future Datafaker release, fails here.
 */
class StableIdNumberTest {

  /** Clocks to replay under: the reference date, the Swedish +100 flip, and far futures. */
  private static final List<LocalDate> CLOCKS =
      List.of(
          LocalDate.of(2026, 1, 1),
          LocalDate.of(2062, 6, 15),
          LocalDate.of(2100, 1, 1),
          LocalDate.of(2150, 12, 31));

  private static final Locale SWEDEN = Locale.of("sv", "SE");

  /**
   * Every SeedStream geolocation with a Datafaker ID generator (birth date in the ID, or drawn
   * only), plus one without (falls back to the US SSN).
   */
  static Stream<Locale> locales() {
    return Stream.of(
        Locale.ITALY,
        Locale.FRANCE,
        Locale.of("es", "MX"),
        SWEDEN,
        Locale.of("no", "NO"),
        Locale.of("pl", "PL"),
        Locale.of("hu", "HU"),
        Locale.of("ro", "RO"),
        Locale.CHINA,
        Locale.KOREA,
        Locale.of("uk", "UA"),
        Locale.of("en", "ZA"),
        Locale.of("en", "SG"),
        Locale.US,
        Locale.of("pt", "BR"),
        Locale.of("en", "IE"),
        Locale.of("pt", "PT"),
        Locale.of("es", "ES"),
        Locale.GERMANY);
  }

  private static Faker faker(Locale locale, long seed) {
    return new Faker(locale, new Random(seed));
  }

  /** Runs {@code action} with {@code LocalDate.now()} returning {@code today}, on this thread. */
  private static <T> T atClock(LocalDate today, Supplier<T> action) {
    try (MockedStatic<LocalDate> clock = mockStatic(LocalDate.class, CALLS_REAL_METHODS)) {
      clock.when(LocalDate::now).thenReturn(today);
      return action.get();
    }
  }

  private static List<String> stableSequence(Locale locale, long seed, int count) {
    Faker faker = faker(locale, seed);
    return IntStream.range(0, count).mapToObj(i -> StableIdNumber.generate(faker)).toList();
  }

  // ── Clock independence ─────────────────────────────────────────────────────

  @Test
  void shouldSeeTheMockedClockInDatafaker() {
    // Sanity check of the harness: the mock must reach Datafaker, or the tests below prove nothing.
    LocalDate far = LocalDate.of(2150, 12, 31);
    String atReference =
        atClock(StableIdNumber.REFERENCE_DATE, () -> faker(SWEDEN, 7).idNumber().valid());
    String atFar = atClock(far, () -> faker(SWEDEN, 7).idNumber().valid());
    assertThat(atFar).isNotEqualTo(atReference);
  }

  @ParameterizedTest
  @MethodSource("locales")
  void shouldGenerateIdenticalValuesWhateverTheClockSays(Locale locale) {
    for (long seed = 0; seed < 30; seed++) {
      long s = seed;
      List<String> expected = stableSequence(locale, s, 5); // real clock
      for (LocalDate today : CLOCKS) {
        assertThat(atClock(today, () -> stableSequence(locale, s, 5)))
            .as("%s seed %d clock %s", locale, s, today)
            .isEqualTo(expected);
      }
    }
  }

  // ── Datafaker's algorithm, at the reference date ───────────────────────────

  @ParameterizedTest
  @MethodSource("locales")
  void shouldEqualDatafakerSsnWhenClockIsAtReferenceDate(Locale locale) {
    for (long seed = 0; seed < 50; seed++) {
      long s = seed;
      List<String> datafaker =
          atClock(
              StableIdNumber.REFERENCE_DATE,
              () -> {
                Faker f = faker(locale, s);
                return List.of(
                    f.idNumber().valid(), f.idNumber().valid(), "" + f.random().nextLong());
              });
      Faker stable = faker(locale, s);
      List<String> actual =
          List.of(
              StableIdNumber.generate(stable),
              StableIdNumber.generate(stable),
              "" + stable.random().nextLong());
      // Same values, and the random stream left at the same place for the fields that follow.
      assertThat(actual).as("%s seed %d", locale, s).isEqualTo(datafaker);
    }
  }

  @Test
  void shouldPinReferenceDateToFirstOfJanuary2026() {
    assertThat(StableIdNumber.REFERENCE_DATE).isEqualTo(LocalDate.of(2026, 1, 1));
  }

  // ── Sweden: separator from the reference date, not the clock ───────────────

  @Test
  void shouldUseDashSeparatorAndValidSwedishNumbersEvenAfter2062() {
    // Ages 18..65 at the reference date: nobody is 100, so the separator is always '-'.
    List<String> codes = atClock(LocalDate.of(2150, 12, 31), () -> stableSequence(SWEDEN, 11, 300));
    assertThat(codes).allSatisfy(code -> assertThat(code.charAt(6)).as(code).isEqualTo('-'));
    assertThat(codes)
        .allSatisfy(code -> assertThat(SwedenIdNumber.isValidSwedishSsn(code)).as(code).isTrue());
  }

  // ── Per-Faker state ────────────────────────────────────────────────────────

  @Test
  void shouldKeepEachFakersStreamSeparateWhenInterleaved() {
    List<String> expectedA = stableSequence(Locale.ITALY, 1, 20);
    List<String> expectedB = stableSequence(SWEDEN, 2, 20);
    Faker a = faker(Locale.ITALY, 1);
    Faker b = faker(SWEDEN, 2);
    List<String> actualA = new ArrayList<>();
    List<String> actualB = new ArrayList<>();
    for (int i = 0; i < 20; i++) {
      actualA.add(StableIdNumber.generate(a));
      actualB.add(StableIdNumber.generate(b));
    }
    assertThat(actualA).isEqualTo(expectedA);
    assertThat(actualB).isEqualTo(expectedB);
  }

  // ── Registry wiring ────────────────────────────────────────────────────────

  @Test
  void shouldRegisterStableSsnAsTheStableGenerator() {
    for (long seed = 0; seed < 20; seed++) {
      assertThat(DatafakerRegistry.generate("stable_ssn", faker(SWEDEN, seed), new Random(seed)))
          .as("seed %d", seed)
          .isEqualTo(StableIdNumber.generate(faker(SWEDEN, seed)));
    }
  }

  @Test
  void shouldKeepSsnExactlyAsDatafakerIncludingClockDependence() {
    LocalDate far = LocalDate.of(2150, 12, 31);
    for (long seed = 0; seed < 20; seed++) {
      long s = seed;
      String expected = atClock(far, () -> faker(SWEDEN, s).idNumber().valid());
      String actual =
          atClock(far, () -> DatafakerRegistry.generate("ssn", faker(SWEDEN, s), new Random(s)));
      assertThat(actual).as("seed %d", s).isEqualTo(expected);
    }
  }
}
