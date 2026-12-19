package com.taskmanagement.task.repository;

import java.util.Optional;

import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.JpaSpecificationExecutor;

import com.taskmanagement.task.domain.Task;

/** Owner-scoped persistence for tasks (BR-20). */
public interface TaskRepository extends JpaRepository<Task, Long>, JpaSpecificationExecutor<Task> {

    Optional<Task> findByIdAndOwnerId(Long id, Long ownerId);

    Optional<Task> findByOwnerIdAndIdempotencyKey(Long ownerId, String idempotencyKey);
}
