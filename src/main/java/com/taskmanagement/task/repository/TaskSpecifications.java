package com.taskmanagement.task.repository;

import java.util.Collection;
import java.util.Locale;

import org.springframework.data.jpa.domain.Specification;

import com.taskmanagement.task.domain.Task;
import com.taskmanagement.task.domain.TaskPriority;
import com.taskmanagement.task.domain.TaskStatus;

/**
 * Composable task predicates. Each returns "no restriction" when its input is empty, so callers can combine all of
 * them with AND (BR-18).
 */
public final class TaskSpecifications {

    static final char LIKE_ESCAPE = '\\';

    private TaskSpecifications() {
    }

    public static Specification<Task> ownedBy(Long ownerId) {
        return (root, query, cb) -> cb.equal(root.get("ownerId"), ownerId);
    }

    /**
     * Phrase, partial, case-insensitive, accent-sensitive match on title OR description (BR-16). Blank input means
     * no restriction (BR-17).
     */
    public static Specification<Task> textContains(String phrase) {
        if (phrase == null || phrase.isBlank()) {
            return noRestriction();
        }
        String pattern = toLikePattern(phrase);
        return (root, query, cb) -> cb.or(
                cb.like(cb.lower(root.get("title")), pattern, LIKE_ESCAPE),
                cb.like(cb.lower(root.get("description")), pattern, LIKE_ESCAPE));
    }

    public static Specification<Task> statusIn(Collection<TaskStatus> statuses) {
        if (statuses == null || statuses.isEmpty()) {
            return noRestriction();
        }
        return (root, query, cb) -> root.get("status").in(statuses);
    }

    public static Specification<Task> priorityIn(Collection<TaskPriority> priorities) {
        if (priorities == null || priorities.isEmpty()) {
            return noRestriction();
        }
        return (root, query, cb) -> root.get("priority").in(priorities);
    }

    /**
     * Lower-cases with {@link Locale#ROOT}, escapes the LIKE metacharacters {@code \ % _} so they match literally
     * (AC-07.6) and wraps the phrase in {@code %...%}.
     */
    public static String toLikePattern(String phrase) {
        String lower = phrase.toLowerCase(Locale.ROOT);
        StringBuilder escaped = new StringBuilder(lower.length() + 2).append('%');
        for (int i = 0; i < lower.length(); i++) {
            char c = lower.charAt(i);
            if (c == LIKE_ESCAPE || c == '%' || c == '_') {
                escaped.append(LIKE_ESCAPE);
            }
            escaped.append(c);
        }
        return escaped.append('%').toString();
    }

    private static Specification<Task> noRestriction() {
        return (root, query, cb) -> cb.conjunction();
    }
}
