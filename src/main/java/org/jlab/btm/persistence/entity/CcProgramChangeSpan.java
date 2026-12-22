package org.jlab.btm.persistence.entity;

import jakarta.persistence.*;
import jakarta.validation.constraints.NotNull;
import java.io.Serializable;
import java.math.BigInteger;
import java.time.Instant;
import java.util.Date;
import org.jlab.btm.persistence.enumeration.TimelineProgram;

/**
 * A time range whose program a change to the State Timeline changed, and from what to what.
 *
 * <p>The versions of an interval (CC_PROGRAM_INTERVAL_AUD) say what was done to it, but not which
 * time that affected: an interval has no end of its own. This says it, so that the changes that
 * affect a shift can be found. It belongs to the revision the versions belong to, which has who
 * made the change and when; one revision can have several, and none if it changed no program.
 */
@Entity
@Table(name = "CC_PROGRAM_CHANGE_SPAN", schema = "BTM_OWNER")
public class CcProgramChangeSpan implements Serializable {

  private static final long serialVersionUID = 1L;

  @Id
  @SequenceGenerator(
      name = "ProgramChangeSpanId",
      sequenceName = "CC_PROGRAM_CHANGE_SPAN_ID",
      allocationSize = 1)
  @GeneratedValue(strategy = GenerationType.SEQUENCE, generator = "ProgramChangeSpanId")
  @Basic(optional = false)
  @Column(name = "CC_PROGRAM_CHANGE_SPAN_ID", nullable = false, precision = 22, scale = 0)
  private BigInteger ccProgramChangeSpanId;

  @NotNull
  @ManyToOne(optional = false, fetch = FetchType.LAZY)
  @JoinColumn(name = "REV", referencedColumnName = "REV", nullable = false)
  private RevisionInfo revision;

  @Basic(optional = false)
  @NotNull
  @Column(name = "START_TIME", nullable = false)
  private Instant startTime;

  /** Null if the change reached to the end of the timeline, as a change of the current program. */
  @Column(name = "END_TIME")
  private Instant endTime;

  /** Null if no interval covered the range. */
  @Enumerated(EnumType.STRING)
  @Column(name = "PROGRAM_BEFORE", length = 16)
  private TimelineProgram programBefore;

  /** Null if no interval covers the range any more. */
  @Enumerated(EnumType.STRING)
  @Column(name = "PROGRAM_AFTER", length = 16)
  private TimelineProgram programAfter;

  public CcProgramChangeSpan() {}

  public CcProgramChangeSpan(
      RevisionInfo revision,
      Instant startTime,
      Instant endTime,
      TimelineProgram programBefore,
      TimelineProgram programAfter) {
    this.revision = revision;
    this.startTime = startTime;
    this.endTime = endTime;
    this.programBefore = programBefore;
    this.programAfter = programAfter;
  }

  public BigInteger getCcProgramChangeSpanId() {
    return ccProgramChangeSpanId;
  }

  public RevisionInfo getRevision() {
    return revision;
  }

  public Instant getStartTime() {
    return startTime;
  }

  public Instant getEndTime() {
    return endTime;
  }

  /**
   * @return The start as a Date, for JSTL's formatDate
   */
  public Date getStartDate() {
    return Date.from(startTime);
  }

  /**
   * @return The end as a Date, for JSTL's formatDate; null if the range has no end
   */
  public Date getEndDate() {
    return endTime == null ? null : Date.from(endTime);
  }

  public TimelineProgram getProgramBefore() {
    return programBefore;
  }

  public TimelineProgram getProgramAfter() {
    return programAfter;
  }

  @Override
  public int hashCode() {
    return ccProgramChangeSpanId != null ? ccProgramChangeSpanId.hashCode() : 0;
  }

  @Override
  public boolean equals(Object object) {
    if (!(object instanceof CcProgramChangeSpan)) {
      return false;
    }

    CcProgramChangeSpan other = (CcProgramChangeSpan) object;

    return ccProgramChangeSpanId != null
        && ccProgramChangeSpanId.equals(other.ccProgramChangeSpanId);
  }
}
