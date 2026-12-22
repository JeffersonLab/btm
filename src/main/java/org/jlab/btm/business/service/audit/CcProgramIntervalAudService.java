package org.jlab.btm.business.service.audit;

import jakarta.annotation.security.PermitAll;
import jakarta.ejb.Stateless;
import jakarta.persistence.EntityManager;
import jakarta.persistence.PersistenceContext;
import jakarta.persistence.TypedQuery;
import java.math.BigInteger;
import java.util.List;
import org.hibernate.envers.RevisionType;
import org.jlab.btm.business.service.AbstractService;
import org.jlab.btm.persistence.entity.audit.CcProgramIntervalAud;

/**
 * Reads the State Timeline's audit trail: every add, change and removal of an interval, with who
 * made it and when.
 */
@Stateless
public class CcProgramIntervalAudService extends AbstractService<CcProgramIntervalAud> {
  @PersistenceContext(unitName = "webappPU")
  private EntityManager em;

  @Override
  protected EntityManager getEntityManager() {
    return em;
  }

  public CcProgramIntervalAudService() {
    super(CcProgramIntervalAud.class);
  }

  /**
   * Finds changes to the timeline, latest first.
   *
   * <p>A change of an interval comes with the version it replaced, so that both the old and the new
   * program and start can be shown. A removal already is the interval as it was.
   *
   * @param entityId The interval to list the changes of, which may have been removed since; null
   *     for every interval
   * @param offset How many changes to skip
   * @param max The most changes to return
   * @return The changes, each with its revision loaded
   */
  @PermitAll
  public List<CcProgramIntervalAud> filterList(BigInteger entityId, int offset, int max) {
    TypedQuery<CcProgramIntervalAud> q =
        em.createQuery(
            // No alias on the fetch join: WildFly's Hibernate holds queries to the JPA
            // specification
            "select a from CcProgramIntervalAud a join fetch a.revision "
                + (entityId == null
                    ? ""
                    : "where a.ccProgramIntervalAudPK.ccProgramIntervalId = :entityId ")
                + "order by a.ccProgramIntervalAudPK.rev desc, "
                + "a.ccProgramIntervalAudPK.ccProgramIntervalId desc",
            CcProgramIntervalAud.class);

    if (entityId != null) {
      q.setParameter("entityId", entityId);
    }

    List<CcProgramIntervalAud> changeList =
        q.setFirstResult(offset).setMaxResults(max).getResultList();

    for (CcProgramIntervalAud change : changeList) {
      if (change.getType() == RevisionType.MOD) {
        change.setPrevious(findPrevious(change));
      }
    }

    return changeList;
  }

  /**
   * @param entityId The interval to count the changes of; null for every interval
   * @return How many changes there are
   */
  @PermitAll
  public long countFilterList(BigInteger entityId) {
    TypedQuery<Long> q =
        em.createQuery(
            "select count(a) from CcProgramIntervalAud a "
                + (entityId == null
                    ? ""
                    : "where a.ccProgramIntervalAudPK.ccProgramIntervalId = :entityId"),
            Long.class);

    if (entityId != null) {
      q.setParameter("entityId", entityId);
    }

    return q.getSingleResult();
  }

  private CcProgramIntervalAud findPrevious(CcProgramIntervalAud change) {
    List<CcProgramIntervalAud> previous =
        em.createQuery(
                "select a from CcProgramIntervalAud a "
                    + "where a.ccProgramIntervalAudPK.ccProgramIntervalId = :entityId "
                    + "and a.ccProgramIntervalAudPK.rev < :rev "
                    + "order by a.ccProgramIntervalAudPK.rev desc",
                CcProgramIntervalAud.class)
            .setParameter("entityId", change.getCcProgramIntervalId())
            .setParameter("rev", change.getRev())
            .setMaxResults(1)
            .getResultList();

    return previous.isEmpty() ? null : previous.get(0);
  }
}
