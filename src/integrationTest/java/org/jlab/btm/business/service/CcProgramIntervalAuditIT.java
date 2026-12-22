package org.jlab.btm.business.service;

import static org.junit.jupiter.api.Assertions.*;

import jakarta.ejb.SessionContext;
import jakarta.persistence.EntityManager;
import java.lang.reflect.Field;
import java.lang.reflect.Proxy;
import java.math.BigInteger;
import java.security.Principal;
import java.time.Instant;
import java.util.List;
import org.hibernate.SessionFactory;
import org.hibernate.boot.MetadataSources;
import org.hibernate.boot.registry.StandardServiceRegistry;
import org.hibernate.boot.registry.StandardServiceRegistryBuilder;
import org.hibernate.envers.RevisionType;
import org.jlab.btm.business.service.audit.CcProgramIntervalAudService;
import org.jlab.btm.persistence.entity.CcProgramInterval;
import org.jlab.btm.persistence.entity.RevisionInfo;
import org.jlab.btm.persistence.entity.audit.CcProgramIntervalAud;
import org.jlab.btm.persistence.enumeration.TimelineProgram;
import org.jlab.btm.persistence.projection.AuditedEntityChange;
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

    List<CcProgramIntervalAud> changes = history.filterList(null, 0, 10);

    assertEquals(1, changes.size());
    assertEquals(1, history.countFilterList(null));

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

    List<CcProgramIntervalAud> changes = history.filterList(id, 0, 10);

    assertEquals(2, changes.size());
    assertEquals(2, history.countFilterList(id));
    assertEquals(3, history.countFilterList(null));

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

    List<CcProgramIntervalAud> changes = history.filterList(id, 0, 10);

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

    List<CcProgramIntervalAud> changes = history.filterList(null, 0, 2);

    assertEquals(5, history.countFilterList(null));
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

    List<CcProgramIntervalAud> changes = history.filterList(studies, 0, 10);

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
    assertEquals(1, history.countFilterList(null));
  }

  /** The program recorder's timer runs outside a request: there is no user or computer. */
  @Test
  void recordsAChangeFromTheProgramPvWithoutAUser() {
    TestAudit.use(null);

    assertTrue(timeline.recordMeasured(TimelineProgram.PHYSICS, T0));
    commit();

    List<CcProgramIntervalAud> changes = history.filterList(null, 0, 10);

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

    CcProgramIntervalAud restore = history.filterList(null, 0, 1).get(0);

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

    assertEquals(3, history.countFilterList(null));
    assertEquals(TimelineProgram.PHYSICS, history.filterList(null, 0, 1).get(0).getProgram());
    assertEquals(TimelineProgram.RESTORE, history.filterList(null, 1, 1).get(0).getProgram());
    assertEquals(TimelineProgram.OFF, history.filterList(null, 2, 1).get(0).getProgram());
    assertTrue(history.filterList(null, 3, 1).isEmpty());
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
