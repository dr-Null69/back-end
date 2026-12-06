package com.example.anml.audit;

import org.hibernate.envers.RevisionListener;

public class AuditRevisionListener implements RevisionListener {

    @Override
    public void newRevision(Object revisionEntity) {
        if (revisionEntity instanceof AuditRevisionEntity revision) {
            revision.setAuthor(SecurityAuditorAware.resolveCurrentAuditor());
        }
    }
}
