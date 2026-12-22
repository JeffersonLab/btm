package org.jlab.btm.presentation.util;

import org.hibernate.envers.RevisionListener;
import org.jlab.btm.persistence.entity.RevisionInfo;
import org.jlab.smoothness.presentation.filter.AuditContext;

/**
 * Stamps a new revision with the request's user and computer.
 *
 * <p>A change the app makes itself, outside a request, has no audit context: the program recorder's
 * timer adding a State Timeline interval. Its revision is left without a user and computer.
 */
public class RevisionInfoListener implements RevisionListener {

  @Override
  public void newRevision(Object o) {
    RevisionInfo revisionInfo = (RevisionInfo) o;

    AuditContext context = AuditContext.getCurrentInstance();

    if (context == null) {
      return;
    }

    revisionInfo.setAddress(context.getIp());
    revisionInfo.setUsername(context.getUsername());
  }
}
