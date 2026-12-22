package org.jlab.btm.business.service.audit;

import jakarta.annotation.security.PermitAll;
import jakarta.ejb.Stateless;
import jakarta.persistence.EntityManager;
import jakarta.persistence.PersistenceContext;
import jakarta.persistence.TypedQuery;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.stream.Collectors;
import org.hibernate.envers.RevisionType;
import org.jlab.btm.business.service.AbstractService;
import org.jlab.btm.persistence.entity.CcProgramChangeSpan;
import org.jlab.btm.persistence.entity.audit.CcProgramIntervalAud;
import org.jlab.btm.persistence.projection.TimelineChangeFilter;

/**
 * Reads the State Timeline's audit trail: every add, change and removal of an interval, with who
 * made it and when, and the time whose program it changed.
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
   * program and start can be shown. A removal already is the interval as it was. Each comes with
   * the time its revision affected.
   *
   * @param filter Which changes
   * @param offset How many changes to skip
   * @param max The most changes to return
   * @return The changes, each with its revision loaded
   */
  @PermitAll
  public List<CcProgramIntervalAud> filterList(TimelineChangeFilter filter, int offset, int max) {
    Map<String, Object> parameters = new LinkedHashMap<>();

    // No alias on the fetch join: WildFly's Hibernate holds queries to the JPA specification
    TypedQuery<CcProgramIntervalAud> q =
        em.createQuery(
            "select a from CcProgramIntervalAud a join fetch a.revision "
                + where(filter, parameters)
                + "order by a.ccProgramIntervalAudPK.rev desc, "
                + "a.ccProgramIntervalAudPK.ccProgramIntervalId desc",
            CcProgramIntervalAud.class);

    parameters.forEach(q::setParameter);

    List<CcProgramIntervalAud> changeList =
        q.setFirstResult(offset).setMaxResults(max).getResultList();

    Map<Integer, List<CcProgramChangeSpan>> spans = findSpans(changeList);

    for (CcProgramIntervalAud change : changeList) {
      if (change.getType() == RevisionType.MOD) {
        change.setPrevious(findPrevious(change));
      }

      change.setSpanList(spans.getOrDefault(change.getRevision().getId(), List.of()));
    }

    return changeList;
  }

  /**
   * @param filter Which changes
   * @return How many changes there are
   */
  @PermitAll
  public long countFilterList(TimelineChangeFilter filter) {
    Map<String, Object> parameters = new LinkedHashMap<>();

    TypedQuery<Long> q =
        em.createQuery(
            "select count(a) from CcProgramIntervalAud a " + where(filter, parameters), Long.class);

    parameters.forEach(q::setParameter);

    return q.getSingleResult();
  }

  /**
   * @param filter Which changes
   * @param parameters Receives the values of the clause's parameters
   * @return The where clause, with a trailing space; empty if the filter selects every change
   */
  private String where(TimelineChangeFilter filter, Map<String, Object> parameters) {
    List<String> conditions = new ArrayList<>();

    if (filter.entityId() != null) {
      conditions.add("a.ccProgramIntervalAudPK.ccProgramIntervalId = :entityId");
      parameters.put("entityId", filter.entityId());
    }

    if (filter.affectedStart() != null || filter.affectedEnd() != null) {
      List<String> overlaps = new ArrayList<>();

      overlaps.add("s.revision = a.revision");

      if (filter.affectedEnd() != null) {
        overlaps.add("s.startTime < :affectedEnd");
        parameters.put("affectedEnd", filter.affectedEnd().toInstant());
      }

      if (filter.affectedStart() != null) {
        // A span with no end reached to the end of the timeline, which was the time the change
        // was made: later time got its program from the change, but was not changed by it
        overlaps.add(
            "(s.startTime >= :affectedStart or s.endTime > :affectedStart "
                + "or (s.endTime is null and s.revision.ts > :affectedStartMillis))");
        parameters.put("affectedStart", filter.affectedStart().toInstant());
        parameters.put("affectedStartMillis", filter.affectedStart().getTime());
      }

      conditions.add(
          "exists (select s from CcProgramChangeSpan s where "
              + String.join(" and ", overlaps)
              + ")");
    }

    if (filter.byHand()) {
      conditions.add("a.revision.username is not null");
    }

    if (filter.madeAfter() != null) {
      conditions.add("a.revision.ts > :madeAfterMillis");
      parameters.put("madeAfterMillis", filter.madeAfter().getTime());
    }

    return conditions.isEmpty() ? "" : "where " + String.join(" and ", conditions) + " ";
  }

  private Map<Integer, List<CcProgramChangeSpan>> findSpans(List<CcProgramIntervalAud> changeList) {
    List<Integer> revisions =
        changeList.stream().map(change -> change.getRevision().getId()).distinct().toList();

    if (revisions.isEmpty()) {
      return Map.of();
    }

    return em
        .createQuery(
            "select s from CcProgramChangeSpan s where s.revision.id in :revisions "
                + "order by s.startTime asc",
            CcProgramChangeSpan.class)
        .setParameter("revisions", revisions)
        .getResultList()
        .stream()
        .collect(Collectors.groupingBy(span -> span.getRevision().getId()));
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
