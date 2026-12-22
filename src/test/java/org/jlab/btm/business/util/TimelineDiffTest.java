package org.jlab.btm.business.util;

import static org.jlab.btm.persistence.enumeration.TimelineProgram.ACC;
import static org.jlab.btm.persistence.enumeration.TimelineProgram.OFF;
import static org.jlab.btm.persistence.enumeration.TimelineProgram.PHYSICS;
import static org.jlab.btm.persistence.enumeration.TimelineProgram.STUDIES;
import static org.junit.jupiter.api.Assertions.assertEquals;

import java.time.Instant;
import java.util.List;
import org.jlab.btm.business.util.TimelineDiff.Point;
import org.jlab.btm.business.util.TimelineDiff.Span;
import org.jlab.btm.persistence.enumeration.TimelineProgram;
import org.junit.jupiter.api.Test;

/** Times are minutes after an arbitrary hour. */
class TimelineDiffTest {

  @Test
  void anAddedIntervalChangesTheTimeUntilTheNext() {
    assertEquals(
        List.of(span(10, 20, OFF, PHYSICS)),
        TimelineDiff.diff(
            List.of(point(0, OFF)), List.of(point(0, OFF), point(10, PHYSICS)), at(10), at(20)));
  }

  @Test
  void aChangeOfTheLastIntervalHasNoEnd() {
    assertEquals(
        List.of(new Span(at(10), null, OFF, PHYSICS)),
        TimelineDiff.diff(
            List.of(point(0, OFF)), List.of(point(0, OFF), point(10, PHYSICS)), at(10), null));
  }

  @Test
  void aRemovedFirstIntervalLeavesNoProgram() {
    assertEquals(
        List.of(span(10, 20, PHYSICS, null)),
        TimelineDiff.diff(List.of(point(10, PHYSICS)), List.of(), at(10), at(20)));
  }

  @Test
  void aFirstIntervalHadNoProgramBefore() {
    assertEquals(
        List.of(new Span(at(10), null, null, PHYSICS)),
        TimelineDiff.diff(List.of(), List.of(point(10, PHYSICS)), at(10), null));
  }

  @Test
  void aStartMovedEarlierChangesTheTimeItGained() {
    assertEquals(
        List.of(span(5, 10, OFF, PHYSICS)),
        TimelineDiff.diff(
            List.of(point(0, OFF), point(10, PHYSICS)),
            List.of(point(0, OFF), point(5, PHYSICS)),
            at(5),
            at(30)));
  }

  @Test
  void aStartMovedLaterWithAnotherProgramChangesTwoRanges() {
    assertEquals(
        List.of(span(10, 15, PHYSICS, OFF), span(15, 30, PHYSICS, STUDIES)),
        TimelineDiff.diff(
            List.of(point(0, OFF), point(10, PHYSICS)),
            List.of(point(0, OFF), point(15, STUDIES)),
            at(10),
            at(30)));
  }

  @Test
  void rangesWithTheSameChangeAreOne() {
    assertEquals(
        List.of(span(10, 30, STUDIES, PHYSICS)),
        TimelineDiff.diff(
            List.of(point(0, OFF), point(10, STUDIES)),
            List.of(point(0, OFF), point(10, PHYSICS), point(20, PHYSICS)),
            at(10),
            at(30)));
  }

  @Test
  void rangesWithDifferentProgramsBeforeStayApart() {
    assertEquals(
        List.of(span(10, 20, STUDIES, PHYSICS), span(20, 30, ACC, PHYSICS)),
        TimelineDiff.diff(
            List.of(point(0, OFF), point(10, STUDIES), point(20, ACC)),
            List.of(point(0, OFF), point(10, PHYSICS)),
            at(10),
            at(30)));
  }

  @Test
  void unchangedTimeBetweenChangedRangesIsLeftOut() {
    assertEquals(
        List.of(span(10, 15, OFF, PHYSICS), span(20, 30, OFF, STUDIES)),
        TimelineDiff.diff(
            List.of(point(0, OFF)),
            List.of(point(0, OFF), point(10, PHYSICS), point(15, OFF), point(20, STUDIES)),
            at(10),
            at(30)));
  }

  @Test
  void theSameTimelineHasNoChange() {
    List<Point> timeline = List.of(point(0, OFF), point(10, PHYSICS));

    assertEquals(List.of(), TimelineDiff.diff(timeline, timeline, at(5), at(30)));
    assertEquals(List.of(), TimelineDiff.diff(timeline, timeline, at(5), null));
    assertEquals(List.of(), TimelineDiff.diff(List.of(), List.of(), at(5), null));
  }

  @Test
  void pointsOutsideTheComparedTimeAreNotRanges() {
    // The interval at 30 is beyond the compared time, and the one at 0 only gives the program
    assertEquals(
        List.of(span(10, 20, OFF, PHYSICS)),
        TimelineDiff.diff(
            List.of(point(0, OFF), point(30, ACC)),
            List.of(point(0, OFF), point(10, PHYSICS), point(30, STUDIES)),
            at(10),
            at(20)));
  }

  @Test
  void anEmptyTimeHasNoChange() {
    assertEquals(
        List.of(),
        TimelineDiff.diff(List.of(point(0, OFF)), List.of(point(0, PHYSICS)), at(10), at(10)));
  }

  private static Instant at(int minute) {
    return Instant.parse("2026-01-01T12:00:00Z").plusSeconds(60L * minute);
  }

  private static Point point(int minute, TimelineProgram program) {
    return new Point(at(minute), program);
  }

  private static Span span(int start, int end, TimelineProgram before, TimelineProgram after) {
    return new Span(at(start), at(end), before, after);
  }
}
