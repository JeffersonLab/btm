package org.jlab.btm.business.service;

import static org.junit.jupiter.api.Assertions.*;

import jakarta.ejb.SessionContext;
import jakarta.persistence.EntityManager;
import java.lang.reflect.Field;
import java.lang.reflect.Proxy;
import java.math.BigInteger;
import java.security.Principal;
import java.time.Instant;
import java.time.temporal.ChronoUnit;
import java.util.Date;
import java.util.List;
import org.hibernate.SessionFactory;
import org.hibernate.boot.MetadataSources;
import org.hibernate.boot.registry.StandardServiceRegistry;
import org.hibernate.boot.registry.StandardServiceRegistryBuilder;
import org.hibernate.envers.RevisionType;
import org.jlab.btm.business.service.audit.CcProgramIntervalAudService;
import org.jlab.btm.persistence.entity.CcProgramChangeSpan;
import org.jlab.btm.persistence.entity.CcProgramInterval;
import org.jlab.btm.persistence.entity.RevisionInfo;
import org.jlab.btm.persistence.entity.audit.CcProgramIntervalAud;
import org.jlab.btm.persistence.enumeration.TimelineProgram;
import org.jlab.btm.persistence.projection.AuditedEntityChange;
import org.jlab.btm.persistence.projection.TimelineChangeFilter;
import org.jlab.smoothness.business.exception.UserFriendlyException;
import org.jlab.smoothness.presentation.filter.AuditContext;
import org.junit.jupiter.api.AfterAll;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.testcontainers.containers.OracleContainer;
import org.testcontainers.junit.jupiter.Container;
import org.testcontainers.junit.jupiter.Testcontainers;
import org.testcontainers.utility.MountableFile;

/**
 * Tests the State Timeline's audit trail against Oracle with the project's DDL: that each add,
 * change and removal of an interval leaves a version saying who made it and when, and that the
 * trail can be read back.
 *
 * <p>Envers writes versions when a transaction commits, so unlike the other integration tests these
 * commit, as the end of a request does in WildFly, and delete what they wrote afterwards.
 */
@Testcontainers
class CcProgramIntervalAuditIT {
  private static final Instant T0 = Instant.parse("2026-01-01T00:00:00Z");
  private static final Instant T1 = Instant.parse("2026-01-02T00:00:00Z");
  private static final Instant T2 = Instant.parse("2026-01-03T00:00:00Z");

  @Container
  private static final OracleContainer ORACLE =
      new OracleContainer("gvenzl/oracle-xe:21.3.0")
          .withUsername("BTM_OWNER")
          .withPassword("btm_test_password")
          .withEnv("TZ", "America/New_York")
          .withLabel("org.jlab.btm.test-owner", "state-timeline-audit-integration-tests")
          .withCopyFileToContainer(
              MountableFile.forHostPath("container/oracle/initdb.d/02_ddl.sql"),
              "/container-entrypoint-initdb.d/02_ddl.sql");

  private static SessionFactory factory;
  private EntityManager em;
  private CcProgramIntervalService timeline;
  private CcProgramIntervalAudService history;
  private RevisionInfoService revisions;

  @BeforeAll
  static void openFactory() {
    StandardServiceRegistry registry =
        new StandardServiceRegistryBuilder()
            .applySetting("hibernate.connection.url", ORACLE.getJdbcUrl())
            .applySetting("hibernate.connection.username", ORACLE.getUsername())
            .applySetting("hibernate.connection.password", ORACLE.getPassword())
            .applySetting("hibernate.hbm2ddl.auto", "none")
            .applySetting("jakarta.persistence.validation.mode", "none")
            // WildFly holds queries to the JPA specification, which is stricter than Hibernate
            .applySetting("hibernate.jpa.compliance.query", "true")
            // As in persistence.xml
            .applySetting("hibernate.id.db_structure_naming_strategy", "single")
            .applySetting("org.hibernate.envers.store_data_at_delete", "true")
            .applySetting("org.hibernate.envers.revision_on_collection_change", "false")
            .build();
    try {
      factory =
          new MetadataSources(registry)
              .addAnnotatedClass(CcProgramInterval.class)
              .addAnnotatedClass(CcProgramChangeSpan.class)
              .addAnnotatedClass(CcProgramIntervalAud.class)
              .addAnnotatedClass(RevisionInfo.class)
              .buildMetadata()
              .buildSessionFactory();
    } catch (RuntimeException | Error e) {
      StandardServiceRegistryBuilder.destroy(registry);
      throw e;
    }
  }

  @AfterAll
  static void closeFactory() {
    if (factory != null) {
      factory.close();
    }
  }

  @BeforeEach
  void beginTransaction() throws ReflectiveOperationException {
    em = factory.createEntityManager();
    em.getTransaction().begin();

    timeline = new CcProgramIntervalService();
    history = new CcProgramIntervalAudService();
    revisions = new RevisionInfoService();

    // Supply what WildFly normally injects, without changing app code.
    injectEntityManager(timeline);
    injectEntityManager(history);
    injectEntityManager(revisions);

    as("jdoe");
  }

  @AfterEach
  void deleteWhatWasCommitted() {
    TestAudit.use(null);

    if (em != null) {
      try {
        if (em.getTransaction().isActive()) {
          em.getTransaction().rollback();
        }

        em.getTransaction().begin();
        em.createNativeQuery("delete from BTM_OWNER.CC_PROGRAM_CHANGE_SPAN").executeUpdate();
        em.createNativeQuery("delete from BTM_OWNER.CC_PROGRAM_INTERVAL_AUD").executeUpdate();
        em.createNativeQuery("delete from BTM_OWNER.REVISION_INFO").executeUpdate();
        em.createNativeQuery("delete from BTM_OWNER.CC_PROGRAM_INTERVAL").executeUpdate();
        em.getTransaction().commit();
      } finally {
        em.close();
      }
    }
  }

  @Test
  void keepsWhoAddedAnInterval() throws UserFriendlyException {
    Instant before = Instant.now().minusSeconds(1);

    timeline.add(TimelineProgram.PHYSICS, T0);
    commit();

    List<CcProgramIntervalAud> changes = history.filterList(TimelineChangeFilter.ALL, 0, 10);

    assertEquals(1, changes.size());
    assertEquals(1, history.countFilterList(TimelineChangeFilter.ALL));

    CcProgramIntervalAud added = changes.get(0);

    assertEquals(RevisionType.ADD, added.getType());
    assertEquals(TimelineProgram.PHYSICS, added.getProgram());
    assertEquals(T0, added.getStartTime());
    assertEquals(timeline.findCurrent().getCcProgramIntervalId(), added.getCcProgramIntervalId());
    assertNull(added.getPrevious());
    assertEquals("jdoe", added.getRevision().getUsername());
    assertEquals("192.0.2.1", added.getRevision().getAddress());
    assertFalse(added.getRevision().getRevisionDate().toInstant().isBefore(before));
  }

  @Test
  void keepsTheProgramAndStartFromBeforeAChange() throws UserFriendlyException {
    timeline.add(TimelineProgram.OFF, T0);
    timeline.add(TimelineProgram.PHYSICS, T1);
    commit();

    BigInteger id = timeline.findCurrent().getCcProgramIntervalId();

    as("csmith");
    timeline.edit(id, TimelineProgram.STUDIES, T1.plusSeconds(600));
    commit();

    List<CcProgramIntervalAud> changes = history.filterList(TimelineChangeFilter.of(id), 0, 10);

    assertEquals(2, changes.size());
    assertEquals(2, history.countFilterList(TimelineChangeFilter.of(id)));
    assertEquals(3, history.countFilterList(TimelineChangeFilter.ALL));

    CcProgramIntervalAud changed = changes.get(0);

    assertEquals(RevisionType.MOD, changed.getType());
    assertEquals(TimelineProgram.STUDIES, changed.getProgram());
    assertEquals(T1.plusSeconds(600), changed.getStartTime());
    assertEquals("csmith", changed.getRevision().getUsername());
    assertNotNull(changed.getPrevious());
    assertEquals(TimelineProgram.PHYSICS, changed.getPrevious().getProgram());
    assertEquals(T1, changed.getPrevious().getStartTime());

    CcProgramIntervalAud added = changes.get(1);

    assertEquals(RevisionType.ADD, added.getType());
    assertEquals("jdoe", added.getRevision().getUsername());
  }

  @Test
  void keepsARemovedIntervalAsItWas() throws UserFriendlyException {
    timeline.add(TimelineProgram.OFF, T0);
    timeline.add(TimelineProgram.PHYSICS, T1);
    commit();

    BigInteger id = timeline.findCurrent().getCcProgramIntervalId();

    as("csmith");
    timeline.remove(id);
    commit();

    assertEquals(1, timeline.count());

    List<CcProgramIntervalAud> changes = history.filterList(TimelineChangeFilter.of(id), 0, 10);

    assertEquals(2, changes.size());

    CcProgramIntervalAud removed = changes.get(0);

    assertEquals(RevisionType.DEL, removed.getType());
    assertEquals(TimelineProgram.PHYSICS, removed.getProgram());
    assertEquals(T1, removed.getStartTime());
    assertEquals("csmith", removed.getRevision().getUsername());
    assertEquals(RevisionType.ADD, changes.get(1).getType());
  }

  /** Removing the Studies between two Offs leaves one Off: the second Off's row goes too. */
  @Test
  void keepsAnIntervalThatAMergeRemoved() throws UserFriendlyException {
    timeline.add(TimelineProgram.OFF, T0);
    timeline.add(TimelineProgram.STUDIES, T1);
    timeline.add(TimelineProgram.OFF, T2);
    commit();

    BigInteger studies = timeline.findPage(0, 10).get(1).getCcProgramIntervalId();
    BigInteger secondOff = timeline.findCurrent().getCcProgramIntervalId();

    as("csmith");
    timeline.remove(studies);
    commit();

    assertEquals(1, timeline.count());

    List<CcProgramIntervalAud> changes = history.filterList(TimelineChangeFilter.ALL, 0, 2);

    assertEquals(5, history.countFilterList(TimelineChangeFilter.ALL));
    assertEquals(RevisionType.DEL, changes.get(0).getType());
    assertEquals(RevisionType.DEL, changes.get(1).getType());
    assertEquals(changes.get(0).getRev(), changes.get(1).getRev());
    assertEquals("csmith", changes.get(0).getRevision().getUsername());

    // Latest first, and within a revision the later interval first
    assertEquals(secondOff, changes.get(0).getCcProgramIntervalId());
    assertEquals(TimelineProgram.OFF, changes.get(0).getProgram());
    assertEquals(T2, changes.get(0).getStartTime());
    assertEquals(studies, changes.get(1).getCcProgramIntervalId());
    assertEquals(TimelineProgram.STUDIES, changes.get(1).getProgram());
    assertEquals(T1, changes.get(1).getStartTime());
  }

  /**
   * Changing Studies to the program before it merges the two: the Studies row is removed. Its last
   * version must be the Studies it was, not the Physics it was asked to become.
   */
  @Test
  void keepsAnIntervalThatAnEditMergedAwayAsItWas() throws UserFriendlyException {
    timeline.add(TimelineProgram.PHYSICS, T0);
    timeline.add(TimelineProgram.STUDIES, T1);
    commit();

    BigInteger studies = timeline.findCurrent().getCcProgramIntervalId();

    as("csmith");
    timeline.edit(studies, TimelineProgram.PHYSICS, T1.plusSeconds(600));
    commit();

    assertEquals(1, timeline.count());

    List<CcProgramIntervalAud> changes =
        history.filterList(TimelineChangeFilter.of(studies), 0, 10);

    assertEquals(2, changes.size());
    assertEquals(RevisionType.DEL, changes.get(0).getType());
    assertEquals(TimelineProgram.STUDIES, changes.get(0).getProgram());
    assertEquals(T1, changes.get(0).getStartTime());
    assertEquals("csmith", changes.get(0).getRevision().getUsername());
  }

  @Test
  void aSaveThatChangesNothingLeavesNoVersion() throws UserFriendlyException {
    timeline.add(TimelineProgram.PHYSICS, T0);
    commit();

    as("csmith");
    timeline.edit(timeline.findCurrent().getCcProgramIntervalId(), TimelineProgram.PHYSICS, T0);
    commit();

    assertEquals("csmith", timeline.findCurrent().getModifiedBy());
    assertEquals(1, history.countFilterList(TimelineChangeFilter.ALL));
  }

  /** The program recorder's timer runs outside a request: there is no user or computer. */
  @Test
  void recordsAChangeFromTheProgramPvWithoutAUser() {
    TestAudit.use(null);

    assertTrue(timeline.recordMeasured(TimelineProgram.PHYSICS, T0));
    commit();

    List<CcProgramIntervalAud> changes = history.filterList(TimelineChangeFilter.ALL, 0, 10);

    assertEquals(1, changes.size());
    assertEquals(RevisionType.ADD, changes.get(0).getType());
    assertNull(changes.get(0).getRevision().getUsername());
    assertNull(changes.get(0).getRevision().getAddress());

    RevisionInfo revision = changes.get(0).getRevision();

    revision.setChangeList(revisions.findEntityChangeList(revision.getId()));

    assertTrue(revision.isRecordedFromEpics());
  }

  /**
   * The Activity Audit's Transactions list names each change of a revision. 01:30 happens twice on
   * the night daylight saving time ends; the second one is 06:30 UTC.
   */
  @Test
  void namesTimelineChangesAmongARevisionsChanges() throws UserFriendlyException {
    timeline.add(TimelineProgram.OFF, T0);
    timeline.add(TimelineProgram.RESTORE, Instant.parse("2026-11-01T06:30:15Z"));
    commit();

    CcProgramIntervalAud restore = history.filterList(TimelineChangeFilter.ALL, 0, 1).get(0);

    List<AuditedEntityChange> changes =
        revisions.findEntityChangeList(restore.getRevision().getId());

    assertEquals(2, changes.size());

    AuditedEntityChange change =
        changes.stream()
            .filter(c -> c.getEntityId().equals(restore.getCcProgramIntervalId()))
            .findFirst()
            .orElseThrow();

    assertEquals(CcProgramInterval.class, change.getEntityClass());
    assertEquals(RevisionType.ADD, change.getType());
    assertEquals("NPES RESTORE from 2026-11-01 01:30:15", change.getName());
    assertEquals(
        "/reports/activity-audit/cc-program-interval?entityId=" + restore.getCcProgramIntervalId(),
        change.getUrl());

    RevisionInfo revision = restore.getRevision();

    revision.setChangeList(changes);

    assertFalse(revision.isRecordedFromEpics());
  }

  @Test
  void pagesChangesLatestFirst() throws UserFriendlyException {
    timeline.add(TimelineProgram.OFF, T0);
    commit();
    timeline.add(TimelineProgram.RESTORE, T1);
    commit();
    timeline.add(TimelineProgram.PHYSICS, T2);
    commit();

    assertEquals(3, history.countFilterList(TimelineChangeFilter.ALL));
    assertEquals(
        TimelineProgram.PHYSICS,
        history.filterList(TimelineChangeFilter.ALL, 0, 1).get(0).getProgram());
    assertEquals(
        TimelineProgram.RESTORE,
        history.filterList(TimelineChangeFilter.ALL, 1, 1).get(0).getProgram());
    assertEquals(
        TimelineProgram.OFF,
        history.filterList(TimelineChangeFilter.ALL, 2, 1).get(0).getProgram());
    assertTrue(history.filterList(TimelineChangeFilter.ALL, 3, 1).isEmpty());
  }

  /*
   * The time a change affects. A shift below is the day shift of 2 January 2026, 07:00 to 15:00
   * (12:00 to 20:00 UTC), unless a test says otherwise.
   *
   * Each test first builds a timeline as jdoe. Those adds are changes too, and each reached from
   * its start to the end of the timeline, which was today: jdoe affected every time range below.
   * What a test checks is whether the change it then makes, as someone else, is found with it.
   */

  @Test
  void anAddAffectsTheTimeUntilTheNextInterval() throws UserFriendlyException {
    timeline.add(TimelineProgram.OFF, T0);
    timeline.add(TimelineProgram.STUDIES, at("2026-01-02T18:00:00Z"));
    commit();

    as("csmith");
    timeline.add(TimelineProgram.PHYSICS, at("2026-01-02T14:00:00Z"));
    commit();

    List<CcProgramIntervalAud> changes = history.filterList(TimelineChangeFilter.ALL, 0, 1);

    assertSpans(changes.get(0), "2026-01-02T14:00:00Z/2026-01-02T18:00:00Z OFF>PHYSICS");

    // In the shift, in the hours before it, and not in the hours it left alone
    assertEquals(List.of("csmith", "jdoe"), whoChanged(SHIFT_START, SHIFT_END));
    assertEquals(
        List.of("csmith", "jdoe"), whoChanged("2026-01-02T14:00:00Z", "2026-01-02T15:00:00Z"));
    assertEquals(List.of("jdoe"), whoChanged("2026-01-02T18:00:00Z", "2026-01-02T19:00:00Z"));
    assertEquals(List.of("jdoe"), whoChanged("2026-01-02T12:00:00Z", "2026-01-02T14:00:00Z"));
  }

  /** No start is in the shift, but its program changes: what a filter on starts would miss. */
  @Test
  void removingAnIntervalThatBeganBeforeAShiftAffectsTheShift() throws UserFriendlyException {
    timeline.add(TimelineProgram.OFF, at("2025-12-30T00:00:00Z"));
    timeline.add(TimelineProgram.PHYSICS, at("2025-12-31T00:00:00Z"));
    timeline.add(TimelineProgram.STUDIES, at("2026-01-05T00:00:00Z"));
    commit();

    assertEquals(List.of("jdoe"), whoChanged(SHIFT_START, SHIFT_END));

    BigInteger physics = timeline.findPage(0, 10).get(1).getCcProgramIntervalId();

    as("csmith");
    timeline.remove(physics);
    commit();

    CcProgramIntervalAud removed =
        history.filterList(TimelineChangeFilter.of(physics), 0, 1).get(0);

    assertEquals(RevisionType.DEL, removed.getType());
    assertSpans(removed, "2025-12-31T00:00:00Z/2026-01-05T00:00:00Z PHYSICS>OFF");
    assertEquals(List.of("csmith", "jdoe"), whoChanged(SHIFT_START, SHIFT_END));

    // Not the time before the interval, or from the next one on
    assertEquals(List.of("jdoe"), whoChanged("2025-12-30T12:00:00Z", "2025-12-31T00:00:00Z"));
    assertEquals(List.of("jdoe"), whoChanged("2026-01-05T00:00:00Z", "2026-01-05T08:00:00Z"));
  }

  /** Studies between two Offs: removing it removes the second Off too, and only Studies changes. */
  @Test
  void aRemovalThatMergesAffectsOnlyTheRemovedIntervalsTime() throws UserFriendlyException {
    timeline.add(TimelineProgram.OFF, T0);
    timeline.add(TimelineProgram.STUDIES, at("2026-01-02T13:00:00Z"));
    timeline.add(TimelineProgram.OFF, at("2026-01-02T14:00:00Z"));
    timeline.add(TimelineProgram.PHYSICS, at("2026-01-02T19:00:00Z"));
    commit();

    as("csmith");
    timeline.remove(timeline.findPage(0, 10).get(2).getCcProgramIntervalId());
    commit();

    assertEquals(2, timeline.count());

    List<CcProgramIntervalAud> changes = history.filterList(TimelineChangeFilter.ALL, 0, 2);

    // Both removals are of the one change
    assertSpans(changes.get(0), "2026-01-02T13:00:00Z/2026-01-02T14:00:00Z STUDIES>OFF");
    assertSpans(changes.get(1), "2026-01-02T13:00:00Z/2026-01-02T14:00:00Z STUDIES>OFF");
    assertEquals(
        List.of("jdoe"), whoChanged("2026-01-02T14:00:00Z", "2026-01-02T19:00:00Z"), "the Off");
  }

  @Test
  void movingAStartAffectsTheTimeBetweenTheOldAndNewStart() throws UserFriendlyException {
    timeline.add(TimelineProgram.OFF, T0);
    timeline.add(TimelineProgram.PHYSICS, at("2026-01-02T11:30:00Z"));
    commit();

    BigInteger physics = timeline.findCurrent().getCcProgramIntervalId();

    // Across the start of the shift, 12:00
    as("csmith");
    timeline.edit(physics, TimelineProgram.PHYSICS, at("2026-01-02T12:30:00Z"));
    commit();

    assertSpans(
        history.filterList(TimelineChangeFilter.of(physics), 0, 1).get(0),
        "2026-01-02T11:30:00Z/2026-01-02T12:30:00Z PHYSICS>OFF");
    assertEquals("csmith", whoChanged(SHIFT_START, SHIFT_END).get(0));
    assertEquals("csmith", whoChanged("2026-01-02T04:00:00Z", SHIFT_START).get(0), "the owl shift");

    // Earlier again, within the owl shift only
    as("alee");
    timeline.edit(physics, TimelineProgram.PHYSICS, at("2026-01-02T11:00:00Z"));
    commit();

    assertSpans(
        history.filterList(TimelineChangeFilter.of(physics), 0, 1).get(0),
        "2026-01-02T11:00:00Z/2026-01-02T12:30:00Z OFF>PHYSICS");
    assertEquals("alee", whoChanged(SHIFT_START, SHIFT_END).get(0));

    as("bkim");
    timeline.edit(physics, TimelineProgram.PHYSICS, at("2026-01-02T10:00:00Z"));
    commit();

    assertEquals("alee", whoChanged(SHIFT_START, SHIFT_END).get(0), "the day shift is as it was");
    assertEquals("bkim", whoChanged("2026-01-02T04:00:00Z", SHIFT_START).get(0));
  }

  @Test
  void changingProgramAndStartAffectsEachTimeDifferently() throws UserFriendlyException {
    timeline.add(TimelineProgram.OFF, T0);
    timeline.add(TimelineProgram.PHYSICS, at("2026-01-02T13:00:00Z"));
    timeline.add(TimelineProgram.ACC, at("2026-01-02T17:00:00Z"));
    commit();

    BigInteger physics = timeline.findPage(0, 10).get(1).getCcProgramIntervalId();

    timeline.edit(physics, TimelineProgram.STUDIES, at("2026-01-02T14:00:00Z"));
    commit();

    assertSpans(
        history.filterList(TimelineChangeFilter.of(physics), 0, 1).get(0),
        "2026-01-02T13:00:00Z/2026-01-02T14:00:00Z PHYSICS>OFF",
        "2026-01-02T14:00:00Z/2026-01-02T17:00:00Z PHYSICS>STUDIES");
  }

  /**
   * Changing Studies to the Physics before it merges the two: the time that was Studies changes,
   * and is found although the interval is gone.
   */
  @Test
  void anEditThatMergesAffectsTheTimeTheIntervalHad() throws UserFriendlyException {
    timeline.add(TimelineProgram.PHYSICS, T0);
    timeline.add(TimelineProgram.STUDIES, at("2026-01-02T13:00:00Z"));
    timeline.add(TimelineProgram.OFF, at("2026-01-02T16:00:00Z"));
    commit();

    BigInteger studies = timeline.findPage(0, 10).get(1).getCcProgramIntervalId();

    as("csmith");
    timeline.edit(studies, TimelineProgram.PHYSICS, at("2026-01-02T13:30:00Z"));
    commit();

    assertSpans(
        history.filterList(TimelineChangeFilter.of(studies), 0, 1).get(0),
        "2026-01-02T13:00:00Z/2026-01-02T16:00:00Z STUDIES>PHYSICS");
    assertEquals("csmith", whoChanged(SHIFT_START, SHIFT_END).get(0));
  }

  /**
   * A change of the current program reaches to the end of the timeline, which is the time it was
   * made: it affects the shifts up to then, and none that came after.
   */
  @Test
  void aChangeOfTheCurrentProgramAffectsTheTimeUntilItWasMade() throws UserFriendlyException {
    Instant hourAgo = Instant.now().minusSeconds(3600).truncatedTo(ChronoUnit.SECONDS);

    timeline.add(TimelineProgram.OFF, T0);
    commit();

    as("csmith");
    timeline.add(TimelineProgram.PHYSICS, hourAgo);
    commit();

    assertSpans(
        history.filterList(TimelineChangeFilter.ALL, 0, 1).get(0), hourAgo + "/null OFF>PHYSICS");

    Instant now = Instant.now();

    // A shift it began in, one it began before and was made in, and one after it was made
    assertEquals("csmith", whoChanged(hourAgo.minusSeconds(600), hourAgo.plusSeconds(600)).get(0));
    assertEquals("csmith", whoChanged(hourAgo.plusSeconds(600), now.plusSeconds(600)).get(0));
    assertEquals(List.of(), whoChanged(now.plusSeconds(600), now.plusSeconds(7200)));
    assertEquals(List.of("jdoe"), whoChanged(T0, hourAgo), "the time before it");
  }

  @Test
  void removingTheFirstIntervalLeavesItsTimeWithNoProgram() throws UserFriendlyException {
    timeline.add(TimelineProgram.OFF, T0);
    timeline.add(TimelineProgram.PHYSICS, T1);
    commit();

    BigInteger off = timeline.findPage(0, 10).get(1).getCcProgramIntervalId();

    timeline.remove(off);
    commit();

    assertSpans(
        history.filterList(TimelineChangeFilter.of(off), 0, 1).get(0), T0 + "/" + T1 + " OFF>null");
  }

  /** A change recorded from the program PV is listed, and can be left out. */
  @Test
  void leavesOutChangesFromTheProgramPvWhenAskedForThoseByHand() throws UserFriendlyException {
    TestAudit.use(null);
    assertTrue(timeline.recordMeasured(TimelineProgram.OFF, T0));
    commit();
    assertTrue(timeline.recordMeasured(TimelineProgram.PHYSICS, at("2026-01-02T13:00:00Z")));
    commit();

    assertSpans(
        history.filterList(TimelineChangeFilter.ALL, 0, 1).get(0),
        "2026-01-02T13:00:00Z/null OFF>PHYSICS");
    assertSpans(history.filterList(TimelineChangeFilter.ALL, 1, 1).get(0), T0 + "/null null>OFF");

    as("csmith");
    timeline.add(TimelineProgram.STUDIES, at("2026-01-02T15:00:00Z"));
    commit();

    TimelineChangeFilter shift = TimelineChangeFilter.affecting(date(SHIFT_START), date(SHIFT_END));

    // Not the Off: it was recorded, in this test, long after the time it starts at, and so
    // reaches into the shift; in production a recording is made as its interval starts
    assertEquals(3, history.countFilterList(shift));
    assertEquals(1, history.countFilterList(shift.byHandOnly()));
    assertEquals(
        "csmith", history.filterList(shift.byHandOnly(), 0, 10).get(0).getRevision().getUsername());
  }

  /** Changes made after a time, such as when a timesheet was signed. */
  @Test
  void findsTheChangesMadeAfterATime() throws UserFriendlyException, InterruptedException {
    timeline.add(TimelineProgram.OFF, T0);
    timeline.add(TimelineProgram.PHYSICS, at("2026-01-02T13:00:00Z"));
    commit();

    Thread.sleep(20);
    Date signed = new Date();
    Thread.sleep(20);

    TimelineChangeFilter shift = TimelineChangeFilter.affecting(date(SHIFT_START), date(SHIFT_END));

    assertEquals(2, history.countFilterList(shift));
    assertEquals(0, history.countFilterList(shift.madeAfter(signed)));

    as("csmith");
    timeline.add(TimelineProgram.STUDIES, at("2026-01-02T15:00:00Z"));
    commit();

    assertEquals(3, history.countFilterList(shift));
    assertEquals(1, history.countFilterList(shift.madeAfter(signed)));
    assertEquals(
        "csmith",
        history.filterList(shift.madeAfter(signed), 0, 10).get(0).getRevision().getUsername());
  }

  /**
   * 01:00 to 02:00 happens twice on the night daylight saving time ends: 05:00 to 06:00 UTC, then
   * 06:00 to 07:00 UTC. A change in the first is not one in the second.
   */
  @Test
  void keepsTheRepeatedHoursChangesApart() throws UserFriendlyException {
    timeline.add(TimelineProgram.OFF, at("2026-10-31T00:00:00Z"));
    timeline.add(TimelineProgram.STUDIES, at("2026-11-01T05:45:00Z"));
    commit();

    as("csmith");
    timeline.add(TimelineProgram.PHYSICS, at("2026-11-01T05:30:00Z")); // 01:30 EDT
    commit();

    assertSpans(
        history.filterList(TimelineChangeFilter.ALL, 0, 1).get(0),
        "2026-11-01T05:30:00Z/2026-11-01T05:45:00Z OFF>PHYSICS");
    assertEquals(
        "csmith", whoChanged("2026-11-01T05:00:00Z", "2026-11-01T06:00:00Z").get(0), "01:00 EDT");
    assertEquals(
        List.of("jdoe"), whoChanged("2026-11-01T06:00:00Z", "2026-11-01T07:00:00Z"), "01:00 EST");
  }

  @Test
  void aSaveThatChangesNothingAffectsNoTime() throws UserFriendlyException {
    timeline.add(TimelineProgram.PHYSICS, T0);
    commit();

    as("csmith");
    timeline.edit(timeline.findCurrent().getCcProgramIntervalId(), TimelineProgram.PHYSICS, T0);
    commit();

    assertEquals(1, count("CC_PROGRAM_CHANGE_SPAN"));
    assertEquals(1, count("REVISION_INFO"));
  }

  private static final String SHIFT_START = "2026-01-02T12:00:00Z";
  private static final String SHIFT_END = "2026-01-02T20:00:00Z";

  /** Who made the changes that affect a time range, latest change first. */
  private List<String> whoChanged(String start, String end) {
    return whoChanged(at(start), at(end));
  }

  private List<String> whoChanged(Instant start, Instant end) {
    return history
        .filterList(TimelineChangeFilter.affecting(Date.from(start), Date.from(end)), 0, 100)
        .stream()
        .map(change -> change.getRevision().getUsername())
        .distinct()
        .toList();
  }

  /** Each expected span as "start/end before>after". */
  private static void assertSpans(CcProgramIntervalAud change, String... expected) {
    assertEquals(
        List.of(expected),
        change.getSpanList().stream()
            .map(
                span ->
                    span.getStartTime()
                        + "/"
                        + span.getEndTime()
                        + " "
                        + span.getProgramBefore()
                        + ">"
                        + span.getProgramAfter())
            .toList());
  }

  private long count(String table) {
    return ((Number)
            em.createNativeQuery("select count(*) from BTM_OWNER." + table).getSingleResult())
        .longValue();
  }

  private static Instant at(String instant) {
    return Instant.parse(instant);
  }

  private static Date date(String instant) {
    return Date.from(Instant.parse(instant));
  }

  /** Becomes the named user, for the service and for the audit trail. */
  private void as(String username) {
    Principal principal = () -> username;

    timeline.context =
        (SessionContext)
            Proxy.newProxyInstance(
                SessionContext.class.getClassLoader(),
                new Class<?>[] {SessionContext.class},
                (proxy, method, args) -> {
                  if ("getCallerPrincipal".equals(method.getName())) {
                    return principal;
                  }
                  throw new UnsupportedOperationException(method.getName());
                });

    TestAudit.use(new TestAudit(username));
  }

  /** Commits, as the end of a request does, and starts the next transaction. */
  private void commit() {
    em.getTransaction().commit();
    em.clear();
    em.getTransaction().begin();
  }

  private void injectEntityManager(Object service) throws ReflectiveOperationException {
    Field field = service.getClass().getDeclaredField("em");
    field.setAccessible(true);
    field.set(service, em);
  }

  /** The request's address and user, as Smoothness's audit filter would set them. */
  private static class TestAudit extends AuditContext {
    TestAudit(String username) {
      setIp("192.0.2.1");
      setUsername(username);
    }

    static void use(AuditContext context) {
      setCurrentInstance(context);
    }
  }
}
