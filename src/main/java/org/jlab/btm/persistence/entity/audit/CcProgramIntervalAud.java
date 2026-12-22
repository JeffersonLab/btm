package org.jlab.btm.persistence.entity.audit;

import jakarta.persistence.*;
import jakarta.validation.constraints.NotNull;
import java.io.Serializable;
import java.math.BigInteger;
import java.time.Instant;
import java.util.Date;
import java.util.List;
import org.hibernate.envers.RevisionType;
import org.jlab.btm.persistence.entity.CcProgramChangeSpan;
import org.jlab.btm.persistence.entity.RevisionInfo;
import org.jlab.btm.persistence.enumeration.TimelineProgram;

/**
 * A version of a State Timeline interval: the interval as a revision added or changed it, or as it
 * was when the revision removed it. Envers writes these; this entity reads them.
 */
@Entity
@Table(name = "CC_PROGRAM_INTERVAL_AUD", schema = "BTM_OWNER")
public class CcProgramIntervalAud implements Serializable {
  private static final long serialVersionUID = 1L;

  @EmbeddedId protected CcProgramIntervalAudPK ccProgramIntervalAudPK;

  /**
   * Envers' representation of the revision type: 0 added, 1 changed, 2 removed. Read as a number,
   * since Hibernate doesn't convert the column to a RevisionType field by itself.
   */
  @NotNull
  @Column(name = "REVTYPE")
  private Integer typeRepresentation;

  @Basic(optional = false)
  @NotNull
  @Column(name = "START_TIME", nullable = false)
  private Instant startTime;

  @Basic(optional = false)
  @NotNull
  @Enumerated(EnumType.STRING)
  @Column(name = "PROGRAM", nullable = false, length = 16)
  private TimelineProgram program;

  @JoinColumn(
      name = "REV",
      referencedColumnName = "REV",
      insertable = false,
      updatable = false,
      nullable = false)
  @NotNull
  @ManyToOne(optional = false, fetch = FetchType.LAZY)
  private RevisionInfo revision;

  /** The version before this one; null for the first. Set by the service. */
  @Transient private CcProgramIntervalAud previous;

  /** The time the revision affected. Set by the service. */
  @Transient private List<CcProgramChangeSpan> spanList = List.of();

  public CcProgramIntervalAud() {}

  public BigInteger getCcProgramIntervalId() {
    return ccProgramIntervalAudPK == null ? null : ccProgramIntervalAudPK.getCcProgramIntervalId();
  }

  /**
   * @return The number of the revision that made this version
   */
  public BigInteger getRev() {
    return ccProgramIntervalAudPK == null ? null : ccProgramIntervalAudPK.getRev();
  }

  /**
   * @return Whether this version added, changed or removed the interval
   */
  public RevisionType getType() {
    return typeRepresentation == null
        ? null
        : RevisionType.fromRepresentation(typeRepresentation.byteValue());
  }

  public Instant getStartTime() {
    return startTime;
  }

  /**
   * @return The start as a Date, for JSTL's formatDate
   */
  public Date getStartDate() {
    return startTime == null ? null : Date.from(startTime);
  }

  public TimelineProgram getProgram() {
    return program;
  }

  public RevisionInfo getRevision() {
    return revision;
  }

  public CcProgramIntervalAud getPrevious() {
    return previous;
  }

  public void setPrevious(CcProgramIntervalAud previous) {
    this.previous = previous;
  }

  /**
   * @return The time whose program this version's revision changed; empty if it was made before
   *     that was recorded. A revision's versions share these: they are of the change as a whole.
   */
  public List<CcProgramChangeSpan> getSpanList() {
    return spanList;
  }

  public void setSpanList(List<CcProgramChangeSpan> spanList) {
    this.spanList = spanList;
  }

  @Override
  public int hashCode() {
    return ccProgramIntervalAudPK != null ? ccProgramIntervalAudPK.hashCode() : 0;
  }

  @Override
  public boolean equals(Object object) {
    if (!(object instanceof CcProgramIntervalAud)) {
      return false;
    }

    CcProgramIntervalAud other = (CcProgramIntervalAud) object;

    return ccProgramIntervalAudPK != null
        && ccProgramIntervalAudPK.equals(other.ccProgramIntervalAudPK);
  }
}
