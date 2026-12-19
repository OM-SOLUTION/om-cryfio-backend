package com.omcryfio.audit;

import jakarta.persistence.criteria.Predicate;
import org.springframework.data.jpa.domain.Specification;

import java.time.Instant;
import java.util.ArrayList;
import java.util.List;
import java.util.UUID;
public class AuditEventSpecifications {
    private AuditEventSpecifications (){}
    public static Specification<AuditEvent> matching(
            AuditAction action,
            String keyName,
            String actingUser,
            UUID targetAccountId,
            AuditResult result,
            Instant from,
            Instant to
    ){
        return (root, query, cb) -> {
            List<Predicate> predicates = new ArrayList<>();
            if (action != null) {
                predicates.add(cb.equal(root.get("action"), action));
            }
            if (keyName != null) {
                predicates.add(cb.equal(root.get("keyName"), keyName));
            }
            if (actingUser != null) {
                predicates.add(cb.equal(root.get("actingUser"), actingUser));
            }
            if (targetAccountId != null) {
                predicates.add(cb.equal(root.get("targetAccountId"), targetAccountId));
            }
            if (result != null) {
                predicates.add(cb.equal(root.get("result"), result));
            }
            if (from != null) {
                predicates.add(cb.greaterThanOrEqualTo(root.<Instant>get("occurredAt"), from));
            }
            if (to != null) {
                predicates.add(cb.lessThan(root.<Instant>get("occurredAt"), to));
            }
            return cb.and(predicates.toArray(Predicate[]::new));
        };
    }
}
