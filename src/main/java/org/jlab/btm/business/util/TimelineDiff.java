package org.jlab.btm.business.util;

import java.time.Instant;
import java.util.ArrayList;
import java.util.List;
import java.util.TreeSet;
import org.jlab.btm.persistence.enumeration.TimelineProgram;

/**
 * Compares the State Timeline before and after a change, to say which time got a different program.
 *
 * <p>A change to an interval doesn't say this by itself: an interval has a start but no end, so the
 * time a change affects depends on its neighbors. Removing an interval that began two days ago
 * changes the program of all the time until the next one.
 */
public final class TimelineDiff {

  private TimelineDiff() {}

  /** The start of an interval: from then on, until the next point, the program is this one. */
  public record Point(Instant start, TimelineProgram program) {}

  /**
   * A time range whose program changed.
   *
   * @param start The start of the range
   * @param end The end of the range, exclusive; null if it runs to the end of the timeline
   * @param before The program before the change; null if no interval covered the range
   * @param after The program after the change; null if no interval covers the range
   */
  public record Span(Instant start, Instant end, TimelineProgram before, TimelineProgram after) {}

  /**
   * @param before The timeline before the change, earliest first: the point in effect at "from", if
   *     any, and every later one before "until"
   * @param after The same of the timeline after the change
   * @param from The start of the time to compare
   * @param until The end of the time to compare, exclusive; null for the end of the timeline
   * @return The ranges in which the program differs, earliest first; neighboring ranges differ in
   *     the program before or after
   */
  public static List<Span> diff(
      List<Point> before, List<Point> after, Instant from, Instant until) {
    TreeSet<Instant> cuts = new TreeSet<>();

    cuts.add(from);

    for (List<Point> timeline : List.of(before, after)) {
      for (Point point : timeline) {
        if (point.start().isAfter(from) && (until == null || point.start().isBefore(until))) {
          cuts.add(point.start());
        }
      }
    }

    List<Instant> starts = new ArrayList<>(cuts);
    List<Span> spans = new ArrayList<>();

    for (int i = 0; i < starts.size(); i++) {
      Instant start = starts.get(i);
      Instant end = i + 1 < starts.size() ? starts.get(i + 1) : until;

      if (end != null && !end.isAfter(start)) {
        continue; // Nothing to compare: "until" is no later than "from"
      }

      TimelineProgram programBefore = programAt(before, start);
      TimelineProgram programAfter = programAt(after, start);

      if (programBefore == programAfter) {
        continue;
      }

      Span last = spans.isEmpty() ? null : spans.get(spans.size() - 1);

      if (last != null
          && start.equals(last.end())
          && last.before() == programBefore
          && last.after() == programAfter) {
        spans.set(spans.size() - 1, new Span(last.start(), end, programBefore, programAfter));
      } else {
        spans.add(new Span(start, end, programBefore, programAfter));
      }
    }

    return spans;
  }

  private static TimelineProgram programAt(List<Point> timeline, Instant time) {
    TimelineProgram program = null;

    for (Point point : timeline) {
      if (point.start().isAfter(time)) {
        break;
      }

      program = point.program();
    }

    return program;
  }
}
