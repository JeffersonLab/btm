package org.jlab.btm.presentation.util;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNull;

import org.jlab.btm.persistence.entity.RevisionInfo;
import org.jlab.smoothness.presentation.filter.AuditContext;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;

class RevisionInfoListenerTest {

  @AfterEach
  void clearContext() {
    TestAudit.use(null);
  }

  @Test
  void stampsARevisionWithTheRequestsUserAndComputer() {
    TestAudit.use(new TestAudit("jdoe", "192.0.2.1"));

    RevisionInfo revision = new RevisionInfo();

    new RevisionInfoListener().newRevision(revision);

    assertEquals("jdoe", revision.getUsername());
    assertEquals("192.0.2.1", revision.getAddress());
  }

  /** The program recorder's timer changes the State Timeline outside a request. */
  @Test
  void leavesARevisionMadeOutsideARequestWithoutAUser() {
    TestAudit.use(null);

    RevisionInfo revision = new RevisionInfo();

    new RevisionInfoListener().newRevision(revision);

    assertNull(revision.getUsername());
    assertNull(revision.getAddress());
  }

  /** The request's address and user, as Smoothness's audit filter would set them. */
  private static class TestAudit extends AuditContext {
    TestAudit(String username, String ip) {
      setIp(ip);
      setUsername(username);
    }

    static void use(AuditContext context) {
      setCurrentInstance(context);
    }
  }
}
