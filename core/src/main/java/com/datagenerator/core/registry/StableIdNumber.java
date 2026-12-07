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

import java.time.LocalDate;
import java.util.Map;
import java.util.WeakHashMap;
import net.datafaker.Faker;
import net.datafaker.providers.base.BaseProviders;
import net.datafaker.providers.base.TimeAndDate;

/**
 * National ID numbers ({@code stable_ssn}) that do not depend on the run date.
 *
 * <p>Why it exists: Datafaker's ID number generators draw the birth date from {@code
 * LocalDate.now()}, so {@code ssn} yields different values for the same seed as time passes, in the
 * 13 SeedStream geolocations whose ID number encodes the birth date (italy, france, sweden, ...).
 *
 * <p>Contract: {@link #generate(Faker)} returns exactly what Datafaker 3.0.0's {@code
 * faker.idNumber().valid()} returns when today is {@link #REFERENCE_DATE}: same values, same random
 * draws (the stream is left at the same place), whatever the real clock says. {@link
 * #REFERENCE_DATE} is part of the reproducibility contract: changing it changes generated data and
 * is a breaking change.
 *
 * <p>Implementation: a per-{@code Faker} shadow faker shares the original's {@code
 * FakeValuesService} and context (hence the same random stream) but supplies a {@link TimeAndDate}
 * whose {@code birthday(min, max)} is anchored at {@link #REFERENCE_DATE} (same algorithm and draws
 * as Datafaker). Datafaker's own {@code idNumber().valid()} then runs on it, keeping its country
 * selection and US SSN fallback.
 *
 * <p>Sweden special case: {@code SwedenIdNumber.generateSymbol} reads {@code LocalDate.now()}
 * directly to pick the century separator ('+' when the person is over 100), so anchoring the birth
 * date is not enough: after 2062 the real clock would flip '-' to '+'. At the reference date the
 * generated ages are 18..65, so the separator is always '-'. The separator (index 6) is excluded
 * from the Swedish checksum ({@code calculateChecksum} uses digits 0..5 and 7..9), so replacing it
 * leaves the number valid and consumes no extra random draws.
 */
final class StableIdNumber {

  static final LocalDate REFERENCE_DATE = LocalDate.of(2026, 1, 1);

  private static final int SWEDISH_SEPARATOR_INDEX = 6;

  private static final ThreadLocal<Map<Faker, Faker>> ANCHORED =
      ThreadLocal.withInitial(WeakHashMap::new);

  private StableIdNumber() {}

  static String generate(Faker faker) {
    // The shadow holds the shared services, not the original Faker, so WeakHashMap entries are
    // released once the original is collected.
    Faker anchored = ANCHORED.get().computeIfAbsent(faker, StableIdNumber::anchor);
    String id = anchored.idNumber().valid();
    if ("SE".equals(faker.getContext().getLocale().getCountry())
        && id.length() > SWEDISH_SEPARATOR_INDEX
        && id.charAt(SWEDISH_SEPARATOR_INDEX) == '+') {
      return id.substring(0, SWEDISH_SEPARATOR_INDEX)
          + '-'
          + id.substring(SWEDISH_SEPARATOR_INDEX + 1);
    }
    return id;
  }

  private static Faker anchor(Faker original) {
    return new AnchoredFaker(original);
  }

  /** Shares the original's services and random stream; only the clock is replaced. */
  private static final class AnchoredFaker extends Faker {
    private final TimeAndDate anchoredTime = new AnchoredTimeAndDate(this);

    AnchoredFaker(Faker original) {
      super(original.fakeValuesService(), original.getContext());
    }

    @Override
    public TimeAndDate timeAndDate() {
      return anchoredTime;
    }
  }

  /** Datafaker's {@code birthday(min, max)} with {@code now} fixed to {@link #REFERENCE_DATE}. */
  private static final class AnchoredTimeAndDate extends TimeAndDate {
    AnchoredTimeAndDate(BaseProviders faker) {
      super(faker);
    }

    @Override
    public LocalDate birthday(int minAge, int maxAge) {
      LocalDate start = REFERENCE_DATE.minusYears(maxAge);
      if (minAge == maxAge) {
        return start;
      }
      return LocalDate.ofEpochDay(
          faker
              .random()
              .nextLong(start.toEpochDay(), REFERENCE_DATE.minusYears(minAge).toEpochDay()));
    }
  }
}
