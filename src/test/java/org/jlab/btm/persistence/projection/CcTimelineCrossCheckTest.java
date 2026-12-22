package org.jlab.btm.persistence.projection;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.sql.Timestamp;
import java.time.Instant;
import java.util.Date;
import java.util.List;
import org.jlab.btm.persistence.entity.CcAccHour;
import org.junit.jupiter.api.Test;

/** Tests run in America/New_York, which the hours in the messages are in. */
class CcTimelineCrossCheckTest {
  /** Long after every hour in these tests, so that each has ended. */
  private static final Instant LATER = Instant.parse("2027-01-01T00:00:00Z");

  private static final String HOUR_07 = "2026-01-01T12:00:00Z";
  private static final String HOUR_08 = "2026-01-01T13:00:00Z";
  private static final String HOUR_09 = "2026-01-01T14:00:00Z";

  @Test
  void hourPassesWhenReportedEqualsCalculated() {
    TimelineHourCrossCheck check =
        hourCheck(hour(HOUR_07, 0, 1800, 0, 0, 1800, 0), hour(HOUR_07, 0, 1800, 0, 0, 1800, 0));

    assertTrue(check.isChecked());
    assertTrue(check.isPassed());
    assertNull(check.getMessage());
  }

  @Test
  void hourPassesWithinAHundredthOfAnHour() {
    TimelineHourCrossCheck check =
        hourCheck(hour(HOUR_07, 0, 1836, 0, 0, 1764, 0), hour(HOUR_07, 0, 1800, 0, 0, 1800, 0));

    assertTrue(check.isPassed());
  }

  @Test
  void hourFailsBeyondAHundredthOfAnHour() {
    TimelineHourCrossCheck check =
        hourCheck(hour(HOUR_07, 0, 1837, 0, 0, 1763, 0), hour(HOUR_07, 0, 1800, 0, 0, 1800, 0));

    assertTrue(check.isChecked());
    assertFalse(check.isPassed());
  }

  @Test
  void hourFailsWhenInternalDownIsReportedHigherThanDtmHasIt() {
    // The existing Low Program check passes this: it only fails when DTM has more downtime
    TimelineHourCrossCheck check =
        hourCheck(hour(HOUR_07, 0, 900, 0, 0, 2700, 0), hour(HOUR_07, 0, 2700, 0, 0, 900, 0));

    assertFalse(check.isPassed());
    assertEquals(
        "Reported accelerator program time differs from the State Timeline with DTM blocked event"
            + " down: STUDIES 0.25 vs 0.75 hours, INTERNAL DOWN 0.75 vs 0.25 hours",
        check.getMessage());
  }

  @Test
  void hourMessageNamesEveryProgramThatDiffers() {
    TimelineHourCrossCheck check =
        hourCheck(hour(HOUR_07, 3600, 0, 0, 0, 0, 0), hour(HOUR_07, 0, 0, 1800, 900, 0, 900));

    assertEquals(
        "Reported accelerator program time differs from the State Timeline with DTM blocked event"
            + " down: PHYSICS 1 vs 0 hours, NPES RESTORE 0 vs 0.5 hours, ACC 0 vs 0.25 hours,"
            + " OFF (SAM) 0 vs 0.25 hours",
        check.getMessage());
  }

  @Test
  void hourWithoutACalculationIsNotChecked() {
    TimelineHourCrossCheck check = hourCheck(hour(HOUR_07, 3600, 0, 0, 0, 0, 0), null);

    assertFalse(check.isChecked());
    assertTrue(check.isPassed());
    assertNull(check.getMessage());
  }

  @Test
  void shiftPassesWhenEveryHourMatches() {
    CcTimelineCrossCheck check =
        new CcTimelineCrossCheck(
            List.of(hour(HOUR_07, 3600, 0, 0, 0, 0, 0), hour(HOUR_08, 0, 3600, 0, 0, 0, 0)),
            List.of(hour(HOUR_07, 3600, 0, 0, 0, 0, 0), hour(HOUR_08, 0, 3600, 0, 0, 0, 0)),
            LATER);

    assertTrue(check.isChecked());
    assertTrue(check.isPassed());
    assertNull(check.getMessage());
    assertEquals(2, check.getHourList().size());
  }

  @Test
  void shiftFailsWhenOneHourDiffersAndNamesIt() {
    CcTimelineCrossCheck check =
        new CcTimelineCrossCheck(
            List.of(hour(HOUR_07, 3600, 0, 0, 0, 0, 0), hour(HOUR_08, 0, 3600, 0, 0, 0, 0)),
            List.of(hour(HOUR_07, 3600, 0, 0, 0, 0, 0), hour(HOUR_08, 0, 1800, 0, 0, 1800, 0)),
            LATER);

    assertTrue(check.isChecked());
    assertFalse(check.isPassed());
    assertEquals(
        "Reported accelerator program time differs from the State Timeline with DTM blocked event"
            + " down in hour 08",
        check.getMessage());
    assertTrue(check.getHourList().get(0).isPassed());
    assertFalse(check.getHourList().get(1).isPassed());
  }

  @Test
  void shiftFailsWhenTimeIsReportedInTheWrongHourThoughTheTotalsMatch() {
    CcTimelineCrossCheck check =
        new CcTimelineCrossCheck(
            List.of(hour(HOUR_07, 0, 1800, 0, 0, 1800, 0), hour(HOUR_08, 0, 3600, 0, 0, 0, 0)),
            List.of(hour(HOUR_07, 0, 3600, 0, 0, 0, 0), hour(HOUR_08, 0, 1800, 0, 0, 1800, 0)),
            LATER);

    assertFalse(check.isPassed());
    assertEquals(
        "Reported accelerator program time differs from the State Timeline with DTM blocked event"
            + " down in hours 07, 08",
        check.getMessage());
  }

  @Test
  void shiftChecksOnlyTheHoursTheTimelineCovers() {
    CcTimelineCrossCheck check =
        new CcTimelineCrossCheck(
            List.of(hour(HOUR_07, 0, 0, 0, 0, 3600, 0), hour(HOUR_08, 3600, 0, 0, 0, 0, 0)),
            List.of(hour(HOUR_08, 3600, 0, 0, 0, 0, 0)),
            LATER);

    assertTrue(check.isChecked());
    assertTrue(check.isPassed());
    assertFalse(check.getHourList().get(0).isChecked());
    assertTrue(check.getHourList().get(1).isChecked());
  }

  @Test
  void shiftTheTimelineDoesNotCoverIsNotChecked() {
    CcTimelineCrossCheck check =
        new CcTimelineCrossCheck(
            List.of(hour(HOUR_07, 0, 0, 0, 0, 3600, 0), hour(HOUR_08, 3600, 0, 0, 0, 0, 0)),
            List.of(),
            LATER);

    assertFalse(check.isChecked());
    assertTrue(check.isPassed());
    assertEquals(2, check.getHourList().size());
  }

  @Test
  void hourThatHasNotEndedIsNotChecked() {
    // At 08:30 the timeline has half of hour 08, which a reported whole hour can't match
    CcTimelineCrossCheck check =
        new CcTimelineCrossCheck(
            List.of(hour(HOUR_07, 3600, 0, 0, 0, 0, 0), hour(HOUR_08, 3600, 0, 0, 0, 0, 0)),
            List.of(hour(HOUR_07, 3600, 0, 0, 0, 0, 0), hour(HOUR_08, 1800, 0, 0, 0, 0, 0)),
            Instant.parse("2026-01-01T13:30:00Z"));

    assertTrue(check.isPassed());
    assertTrue(check.getHourList().get(0).isChecked());
    assertFalse(check.getHourList().get(1).isChecked());
  }

  @Test
  void hourIsCheckedOnceItEnds() {
    CcTimelineCrossCheck check =
        new CcTimelineCrossCheck(
            List.of(hour(HOUR_08, 3600, 0, 0, 0, 0, 0)),
            List.of(hour(HOUR_08, 0, 3600, 0, 0, 0, 0)),
            Instant.parse(HOUR_09));

    assertTrue(check.isChecked());
    assertFalse(check.isPassed());
  }

  @Test
  void matchesHoursReadFromTheDatabaseAsTimestamps() {
    CcAccHour saved = hour(HOUR_07, 3600, 0, 0, 0, 0, 0);
    saved.setDayAndHour(new Timestamp(Instant.parse(HOUR_07).toEpochMilli()));

    CcTimelineCrossCheck check =
        new CcTimelineCrossCheck(
            List.of(saved), List.of(hour(HOUR_07, 0, 3600, 0, 0, 0, 0)), LATER);

    assertTrue(check.isChecked());
    assertFalse(check.isPassed());
  }

  private static TimelineHourCrossCheck hourCheck(CcAccHour reported, CcAccHour calculated) {
    return new TimelineHourCrossCheck(reported.getDayAndHour(), reported, calculated);
  }

  private static CcAccHour hour(
      String start, int physics, int studies, int restore, int acc, int internalDown, int off) {
    CcAccHour hour = new CcAccHour();
    hour.setDayAndHour(Date.from(Instant.parse(start)));
    hour.setUpSeconds((short) physics);
    hour.setStudiesSeconds((short) studies);
    hour.setRestoreSeconds((short) restore);
    hour.setAccSeconds((short) acc);
    hour.setDownSeconds((short) internalDown);
    hour.setSadSeconds((short) off);
    return hour;
  }
}
