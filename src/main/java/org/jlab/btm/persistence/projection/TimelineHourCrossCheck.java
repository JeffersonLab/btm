package org.jlab.btm.persistence.projection;

import java.util.ArrayList;
import java.util.Date;
import java.util.List;
import org.jlab.btm.persistence.entity.CcAccHour;
import org.jlab.btm.persistence.enumeration.DurationUnits;
import org.jlab.btm.presentation.util.BtmFunctions;

/**
 * Compares an hour of the Crew Chief's reported accelerator program time with what the State
 * Timeline gives for it, with DTM's downtime during Studies, NPES Restore and ACC as Internal Down.
 *
 * <p>The reports use the reported hours, so an hour that differs (entered by hand, or saved before
 * the timeline or a DTM event was corrected) brings back the disagreement between BTM and DTM that
 * calculating the hours from the timeline removes.
 */
public class TimelineHourCrossCheck {

  /** One hundredth of an hour: what the calculated hours are rounded to. */
  static final int TOLERANCE_SECONDS = 36;

  private final Date dayAndHour;
  private final boolean checked;
  private final boolean passed;
  private final String message;

  /**
   * @param dayAndHour The hour
   * @param reported The hour as reported: saved, or as shown to be saved
   * @param calculated The hour as the State Timeline and DTM give it; null if the timeline doesn't
   *     cover the hour or the hour hasn't ended, in which case nothing is checked
   */
  public TimelineHourCrossCheck(Date dayAndHour, CcAccHour reported, CcAccHour calculated) {
    this.dayAndHour = dayAndHour;
    this.checked = calculated != null;

    List<String> differences = new ArrayList<>();

    if (checked) {
      addIfDifferent(differences, "PHYSICS", reported.getUpSeconds(), calculated.getUpSeconds());
      addIfDifferent(
          differences, "STUDIES", reported.getStudiesSeconds(), calculated.getStudiesSeconds());
      addIfDifferent(
          differences,
          "NPES RESTORE",
          reported.getRestoreSeconds(),
          calculated.getRestoreSeconds());
      addIfDifferent(differences, "ACC", reported.getAccSeconds(), calculated.getAccSeconds());
      addIfDifferent(
          differences, "INTERNAL DOWN", reported.getDownSeconds(), calculated.getDownSeconds());
      addIfDifferent(
          differences, "OFF (SAM)", reported.getSadSeconds(), calculated.getSadSeconds());
    }

    this.passed = differences.isEmpty();
    this.message =
        passed
            ? null
            : "Reported accelerator program time differs from the State Timeline with DTM blocked"
                + " event down: "
                + String.join(", ", differences);
  }

  private static void addIfDifferent(
      List<String> differences, String label, int reportedSeconds, int calculatedSeconds) {
    if (Math.abs(reportedSeconds - calculatedSeconds) > TOLERANCE_SECONDS) {
      differences.add(
          label
              + " "
              + BtmFunctions.formatDuration(reportedSeconds, DurationUnits.HOURS)
              + " vs "
              + BtmFunctions.formatDuration(calculatedSeconds, DurationUnits.HOURS)
              + " hours");
    }
  }

  public Date getDayAndHour() {
    return dayAndHour;
  }

  /**
   * @return Whether the hour could be checked: the State Timeline covers it and it has ended
   */
  public boolean isChecked() {
    return checked;
  }

  /**
   * @return true if the hour wasn't checked, or each reported value is within a hundredth of an
   *     hour of the calculated one
   */
  public boolean isPassed() {
    return passed;
  }

  /**
   * @return What differs, or null if the check passed
   */
  public String getMessage() {
    return message;
  }
}
