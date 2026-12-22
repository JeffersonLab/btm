package org.jlab.btm.persistence.entity;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.math.BigInteger;
import java.time.Instant;
import java.util.Date;
import java.util.List;
import org.hibernate.envers.RevisionType;
import org.jlab.btm.persistence.projection.AuditedEntityChange;
import org.junit.jupiter.api.Test;

/** Tests run in America/New_York, which the names of the changes are in. */
class RevisionInfoTest {
  private static final Date START = Date.from(Instant.parse("2026-01-01T17:30:15Z"));

  @Test
  void namesAStateTimelineChangeByItsProgramAndStart() {
    AuditedEntityChange change = intervalChange();

    assertEquals("PHYSICS from 2026-01-01 12:30:15", change.getName());
    assertEquals("/reports/activity-audit/cc-program-interval?entityId=7", change.getUrl());
    assertEquals(CcProgramInterval.class, change.getEntityClass());
  }

  @Test
  void aTimelineChangeWithoutAUserWasRecordedFromEpics() {
    RevisionInfo revision = new RevisionInfo();
    revision.setChangeList(List.of(intervalChange()));

    assertTrue(revision.isRecordedFromEpics());
  }

  @Test
  void aTimelineChangeWithAUserWasNotRecordedFromEpics() {
    RevisionInfo revision = new RevisionInfo();
    revision.setUsername("jdoe");
    revision.setChangeList(List.of(intervalChange()));

    assertFalse(revision.isRecordedFromEpics());
  }

  /** An old revision without a user isn't called EPICS unless it only changed the timeline. */
  @Test
  void anotherChangeWithoutAUserWasNotRecordedFromEpics() {
    RevisionInfo revision = new RevisionInfo();
    revision.setChangeList(
        List.of(
            intervalChange(),
            new AuditedEntityChange(
                1, RevisionType.MOD, BigInteger.TWO, CcAccHour.class, START, null)));

    assertFalse(revision.isRecordedFromEpics());

    revision.setChangeList(List.of());

    assertFalse(revision.isRecordedFromEpics());

    revision.setChangeList(null);

    assertFalse(revision.isRecordedFromEpics());
  }

  private static AuditedEntityChange intervalChange() {
    return new AuditedEntityChange(
        1,
        RevisionType.ADD,
        BigInteger.valueOf(7),
        CcProgramInterval.class,
        START,
        null,
        "PHYSICS");
  }
}
