package org.jlab.btm.persistence.entity.audit;

import jakarta.persistence.Basic;
import jakarta.persistence.Column;
import jakarta.persistence.Embeddable;
import jakarta.validation.constraints.NotNull;
import java.io.Serializable;
import java.math.BigInteger;
import java.util.Objects;

@Embeddable
public class CcProgramIntervalAudPK implements Serializable {
  @Basic(optional = false)
  @NotNull
  @Column(name = "CC_PROGRAM_INTERVAL_ID", nullable = false)
  private BigInteger ccProgramIntervalId;

  @Basic(optional = false)
  @NotNull
  @Column(name = "REV", nullable = false)
  private BigInteger rev;

  public CcProgramIntervalAudPK() {}

  public CcProgramIntervalAudPK(BigInteger ccProgramIntervalId, BigInteger rev) {
    this.ccProgramIntervalId = ccProgramIntervalId;
    this.rev = rev;
  }

  public BigInteger getCcProgramIntervalId() {
    return ccProgramIntervalId;
  }

  public BigInteger getRev() {
    return rev;
  }

  @Override
  public int hashCode() {
    return Objects.hash(ccProgramIntervalId, rev);
  }

  @Override
  public boolean equals(Object obj) {
    if (!(obj instanceof CcProgramIntervalAudPK)) {
      return false;
    }

    CcProgramIntervalAudPK other = (CcProgramIntervalAudPK) obj;

    return Objects.equals(ccProgramIntervalId, other.ccProgramIntervalId)
        && Objects.equals(rev, other.rev);
  }
}
