package org.jlab.btm.persistence.projection;

import java.math.BigInteger;
import java.util.Date;

/**
 * Which changes to the State Timeline to find. Every part is optional; a change must match all that
 * are given.
 *
 * @param entityId The interval the changes are of, which may have been removed since
 * @param affectedStart The start of a time range: only changes that changed the program of some
 *     time in the range
 * @param affectedEnd The end of that range, exclusive
 * @param byHand Whether to leave out changes recorded from the program PV
 * @param madeAfter Only changes made after this time
 */
public record TimelineChangeFilter(
    BigInteger entityId, Date affectedStart, Date affectedEnd, boolean byHand, Date madeAfter) {

  /** Every change. */
  public static final TimelineChangeFilter ALL =
      new TimelineChangeFilter(null, null, null, false, null);

  /**
   * @param entityId An interval's ID
   * @return The changes of that interval
   */
  public static TimelineChangeFilter of(BigInteger entityId) {
    return new TimelineChangeFilter(entityId, null, null, false, null);
  }

  /**
   * @param start The start of a time range, such as a shift
   * @param end The end of the range, exclusive
   * @return The changes that changed the program of some time in the range
   */
  public static TimelineChangeFilter affecting(Date start, Date end) {
    return new TimelineChangeFilter(null, start, end, false, null);
  }

  /**
   * @return This filter, without changes recorded from the program PV
   */
  public TimelineChangeFilter byHandOnly() {
    return new TimelineChangeFilter(entityId, affectedStart, affectedEnd, true, madeAfter);
  }

  /**
   * @param time A time, such as when a timesheet was signed
   * @return This filter, with only changes made after the time
   */
  public TimelineChangeFilter madeAfter(Date time) {
    return new TimelineChangeFilter(entityId, affectedStart, affectedEnd, byHand, time);
  }
}
