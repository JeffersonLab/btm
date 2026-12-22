package org.jlab.btm.persistence.projection;

import java.text.SimpleDateFormat;
import java.time.Instant;
import java.time.temporal.ChronoUnit;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import org.jlab.btm.persistence.entity.CcAccHour;

/**
 * Compares a shift's reported accelerator program hours with the hours calculated from the State
 * Timeline and DTM, hour by hour: see {@link TimelineHourCrossCheck}.
 *
 * <p>The shift passes only if every checked hour does. Totals aren't compared, since time reported
 * in the wrong hour of a shift still ends up on the wrong side of a report's range.
 */
public class CcTimelineCrossCheck {

  private final List<TimelineHourCrossCheck> hourList = new ArrayList<>();
  private final boolean checked;
  private final boolean passed;
  private final String message;

  /**
   * @param reportedHours The shift's hours as reported: saved, or as shown to be saved
   * @param calculatedHours The hours that the State Timeline covers, as it and DTM give them
   * @param now The present; an hour that hasn't ended isn't checked, since the timeline has only
   *     part of it
   */
  public CcTimelineCrossCheck(
      List<CcAccHour> reportedHours, List<CcAccHour> calculatedHours, Instant now) {
    Map<Long, CcAccHour> calculatedByHour = new HashMap<>();

    for (CcAccHour hour : calculatedHours) {
      calculatedByHour.put(hour.getDayAndHour().getTime(), hour);
    }

    boolean anyChecked = false;
    List<String> failedHours = new ArrayList<>();
    SimpleDateFormat hourFormat = new SimpleDateFormat("HH");

    for (CcAccHour reported : reportedHours) {
      Instant end = reported.getDayAndHour().toInstant().plus(1, ChronoUnit.HOURS);

      CcAccHour calculated =
          end.isAfter(now) ? null : calculatedByHour.get(reported.getDayAndHour().getTime());

      TimelineHourCrossCheck hourCheck =
          new TimelineHourCrossCheck(reported.getDayAndHour(), reported, calculated);

      hourList.add(hourCheck);

      anyChecked = anyChecked || hourCheck.isChecked();

      if (!hourCheck.isPassed()) {
        failedHours.add(hourFormat.format(reported.getDayAndHour()));
      }
    }

    this.checked = anyChecked;
    this.passed = failedHours.isEmpty();
    this.message =
        passed
            ? null
            : "Reported accelerator program time differs from the State Timeline with DTM blocked"
                + " event down in hour"
                + (failedHours.size() == 1 ? " " : "s ")
                + String.join(", ", failedHours);
  }

  /**
   * @return A check for each reported hour, in the same order
   */
  public List<TimelineHourCrossCheck> getHourList() {
    return hourList;
  }

  /**
   * @return Whether any hour could be checked; false for a shift the State Timeline doesn't cover
   */
  public boolean isChecked() {
    return checked;
  }

  public boolean isPassed() {
    return passed;
  }

  /**
   * @return Which hours differ, or null if the check passed
   */
  public String getMessage() {
    return message;
  }
}
